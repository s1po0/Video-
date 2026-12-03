#!/usr/bin/env python3
"""Android/web API for same-language captions. Run one server process.

Jobs and uploads are local to this server; do not expose it to the public
internet without authentication, TLS, retention limits and a production queue.
"""
from __future__ import annotations

import threading
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from flask import Flask, jsonify, render_template, request, send_file
from werkzeug.exceptions import HTTPException

import auto_subtitle as AS

BASE = Path(__file__).resolve().parent
UPLOAD_DIR = BASE / "uploads"
OUTPUT_DIR = BASE / "outputs"
UPLOAD_DIR.mkdir(exist_ok=True)
OUTPUT_DIR.mkdir(exist_ok=True)

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 2 * 1024 * 1024 * 1024
jobs: dict[str, dict] = {}
lock = threading.Lock()
# One model at a time prevents several uploads exhausting CPU/GPU RAM.
worker = ThreadPoolExecutor(max_workers=1, thread_name_prefix="captions")
slots = threading.BoundedSemaphore(3)


def _set_job(job_id: str, **fields):
    with lock:
        job = jobs.setdefault(job_id, {})
        if "progress" in fields:
            fields["progress"] = max(job.get("progress", 0), fields["progress"])
        job.update(fields)


def _run_job(job_id: str, media_path: Path | None, opts: dict):
    _set_job(job_id, status="processing", log="Starting transcription...", progress=0)
    try:
        def progress(msg, pct=None):
            fields = {"log": msg}
            if pct is not None:
                # Transcription takes 0–90%, formatting/export takes the rest.
                fields["progress"] = max(0, min(99, int(pct * 0.9)))
            _set_job(job_id, **fields)

        result = AS.generate(media=media_path, output_dir=OUTPUT_DIR / job_id,
                             progress=progress, **opts)
        _set_job(job_id, status="done", log="Done!", progress=100, result=result)
    except Exception as exc:
        app.logger.exception("Caption job %s failed", job_id)
        _set_job(job_id, status="error", log="Transcription failed.", error=str(exc))
    finally:
        slots.release()


@app.errorhandler(HTTPException)
def http_error(exc):
    message = "File exceeds the 2 GB upload limit." if exc.code == 413 else exc.description
    return jsonify(error=message), exc.code


@app.get("/")
def index():
    return render_template("index.html", languages=AS.LANGUAGES, models=AS.MODELS,
                           has_ffmpeg=AS.has_ffmpeg(), engine=AS.pick_engine("auto"))


@app.get("/api/health")
def health():
    engine = AS.pick_engine("auto")
    return jsonify(status="ok", engine=engine, ffmpeg=AS.has_ffmpeg(),
                   ready=engine != "unavailable" and AS.has_ffmpeg(),
                   languages=AS.LANGUAGES, models=AS.MODELS,
                   task="transcribe", max_upload_bytes=app.config["MAX_CONTENT_LENGTH"],
                   note="Model weights must be cached or downloadable on first use. "
                        "Standard Whisper does not support Kurdish.")


@app.post("/api/process")
def process():
    demo = request.form.get("demo", "false").lower() == "true"
    try:
        opts = {
            "model": request.form.get("model", "base"),
            "language": request.form.get("language", "auto"),
            "fmt": request.form.get("format", "both"),
            "demo": demo,
            "duration": float(request.form.get("duration", "60") or "60"),
            "engine": request.form.get("engine", "auto"),
            "burn": request.form.get("burn", "false").lower() == "true",
            "mux": request.form.get("mux", "false").lower() == "true",
            "chunk_seconds": float(request.form.get("chunk_seconds", "600") or "0"),
        }
        AS.validate_options(opts["model"], opts["language"], opts["fmt"], opts["engine"],
                            opts["duration"], opts["chunk_seconds"], demo)
    except (ValueError, OverflowError) as exc:
        return jsonify(error=str(exc)), 400

    file = request.files.get("video")
    if not demo:
        if file is None or not file.filename:
            return jsonify(error="No video or audio file uploaded."), 400
        ext = Path(file.filename).suffix.lower()
        if ext not in AS.SUPPORTED_MEDIA:
            return jsonify(error=f"Unsupported file type: {ext}"), 400
        if (opts["burn"] or opts["mux"]) and ext in AS.SUPPORTED_AUDIO:
            return jsonify(error="Burn/mux requires a video file."), 400
        if AS.pick_engine(opts["engine"]) == "unavailable":
            return jsonify(error="No speech engine installed on the server. Install faster-whisper."), 503
        if not AS.has_ffmpeg():
            return jsonify(error="Install ffmpeg on the server before transcribing."), 503
    elif opts["burn"] or opts["mux"]:
        return jsonify(error="Demo captions cannot be burned or muxed into a real video."), 400

    if not slots.acquire(blocking=False):
        return jsonify(error="Server queue is full. Please try again later."), 429
    media_path = None
    try:
        job_id = uuid.uuid4().hex
        if not demo:
            media_path = UPLOAD_DIR / f"{job_id}{ext}"
            file.save(media_path)
            if media_path.stat().st_size == 0:
                media_path.unlink()
                slots.release()
                return jsonify(error="The uploaded file is empty."), 400
        _set_job(job_id, status="queued", log="Waiting for transcription...", progress=0,
                 media=str(media_path) if media_path else None)
        worker.submit(_run_job, job_id, media_path, opts)
    except Exception:
        slots.release()
        if media_path:
            media_path.unlink(missing_ok=True)
        raise
    return jsonify(job_id=job_id), 202


@app.get("/api/job/<job_id>")
def job_status(job_id: str):
    with lock:
        job = dict(jobs.get(job_id, {}))
    if not job:
        return jsonify(error="Job not found. The server may have restarted."), 404
    payload = {key: job.get(key) for key in ("status", "log", "progress")}
    if job["status"] == "done":
        result = job["result"]
        payload.update(cues=result["cues"], meta=result["meta"], files={
            kind: f"/download/{job_id}/{Path(path).name}"
            for kind, path in result["files"].items()
        })
        if job.get("media"):
            payload["media_url"] = f"/media/{job_id}"
    if job["status"] == "error":
        payload["error"] = job.get("error")
    return jsonify(payload)


@app.get("/media/<job_id>")
def media(job_id: str):
    with lock:
        path = jobs.get(job_id, {}).get("media")
    if not path or not Path(path).is_file():
        return jsonify(error="Media not found."), 404
    return send_file(path, conditional=True)


@app.get("/download/<job_id>/<filename>")
def download(job_id: str, filename: str):
    with lock:
        files = jobs.get(job_id, {}).get("result", {}).get("files", {})
        path = next((Path(p) for p in files.values() if Path(p).name == filename), None)
    if path is None or not path.is_file():
        return jsonify(error="File not found."), 404
    return send_file(path, as_attachment=True, download_name=path.name)


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5000, debug=False)
