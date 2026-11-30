#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Auto Subtitle — Web UI (Flask)
================================

وێب ئاپ بۆ دروستکردنی سەبەتایتی خۆکار بە شێوازی YouTube
Upload a video, get YouTube-style auto captions, preview them live,
download SRT/VTT, or burn/mux them into the video.

Run:  python app.py            ->  http://127.0.0.1:5000
"""

from __future__ import annotations

import threading
import uuid
from pathlib import Path

from flask import Flask, jsonify, render_template, request, send_file

import auto_subtitle as AS

BASE = Path(__file__).parent
UPLOAD_DIR = BASE / "uploads"
OUTPUT_DIR = BASE / "outputs"
UPLOAD_DIR.mkdir(exist_ok=True)
OUTPUT_DIR.mkdir(exist_ok=True)

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 2 * 1024 * 1024 * 1024  # 2 GB uploads

jobs: dict[str, dict] = {}
lock = threading.Lock()


def _set_job(job_id: str, **fields):
    with lock:
        jobs.setdefault(job_id, {}).update(fields)


def _run_job(job_id: str, media_path: Path, opts: dict):
    _set_job(job_id, status="processing", log="Starting...", progress=0)
    try:
        def progress(msg, pct=None):
            fields = {"log": msg}
            if pct is not None:
                fields["progress"] = int(pct)
            _set_job(job_id, **fields)

        result = AS.generate(
            media=media_path,
            output_dir=OUTPUT_DIR / job_id,
            model=opts["model"],
            language=opts["language"],
            fmt=opts["format"],
            demo=opts["demo"],
            duration=opts["duration"],
            engine=opts["engine"],
            burn=opts["burn"],
            mux=opts["mux"],
            chunk_seconds=opts["chunk_seconds"],
            progress=progress,
        )
        _set_job(job_id, status="done", log="Done!", progress=100, result=result)
    except Exception as exc:  # noqa: BLE001
        _set_job(job_id, status="error", log=f"Error: {exc}", error=str(exc))


@app.route("/")
def index():
    return render_template(
        "index.html",
        languages=AS.LANGUAGES,
        models=AS.MODELS,
        has_ffmpeg=AS.has_ffmpeg(),
        engine=AS.pick_engine("auto"),
    )


@app.route("/api/process", methods=["POST"])
def process():
    demo = request.form.get("demo", "false").lower() == "true"
    file = request.files.get("video")
    media_path = None

    if not demo:
        if file is None or not file.filename:
            return jsonify({"error": "No video file uploaded."}), 400
        ext = Path(file.filename).suffix.lower()
        if ext not in AS.SUPPORTED_MEDIA:
            return jsonify({"error": f"Unsupported file type: {ext}"}), 400
        media_path = UPLOAD_DIR / f"{uuid.uuid4().hex}{ext}"
        file.save(media_path)

    job_id = uuid.uuid4().hex[:12]
    opts = {
        "model": request.form.get("model", "base"),
        "language": request.form.get("language", "auto"),
        "format": request.form.get("format", "both"),
        "demo": demo,
        "duration": float(request.form.get("duration", 60) or 60),
        "engine": request.form.get("engine", "auto"),
        "burn": request.form.get("burn", "false").lower() == "true",
        "mux": request.form.get("mux", "false").lower() == "true",
        "chunk_seconds": float(request.form.get("chunk_seconds", 600) or 0),
    }
    _set_job(job_id, status="queued", log="Queued...", progress=0,
             media=str(media_path) if media_path else None)
    threading.Thread(target=_run_job, args=(job_id, media_path, opts), daemon=True).start()
    return jsonify({"job_id": job_id})


@app.route("/api/job/<job_id>")
def job_status(job_id: str):
    with lock:
        job = jobs.get(job_id)
    if not job:
        return jsonify({"error": "Job not found."}), 404
    payload = {
        "status": job.get("status"),
        "log": job.get("log"),
        "progress": job.get("progress", 0),
    }
    if job.get("status") == "done":
        result = job["result"]
        payload["cues"] = result["cues"]
        payload["meta"] = result["meta"]
        payload["files"] = {
            kind: f"/download/{job_id}/{Path(p).name}"
            for kind, p in result["files"].items()
        }
        if job.get("media"):
            payload["media_url"] = f"/media/{job_id}"
    if job.get("status") == "error":
        payload["error"] = job.get("error")
    return jsonify(payload)


@app.route("/media/<job_id>")
def media(job_id: str):
    with lock:
        path = jobs.get(job_id, {}).get("media")
    if not path or not Path(path).exists():
        return jsonify({"error": "Media not found."}), 404
    return send_file(path, conditional=True)


@app.route("/download/<job_id>/<filename>")
def download(job_id: str, filename: str):
    path = OUTPUT_DIR / job_id / Path(filename).name  # sanitize
    if not path.exists():
        return jsonify({"error": "File not found."}), 404
    return send_file(path, as_attachment=True, download_name=path.name)


if __name__ == "__main__":
    print("Auto Subtitle Web UI -> http://127.0.0.1:5000")
    app.run(host="0.0.0.0", port=5000, debug=False)
