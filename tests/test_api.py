import io
import threading
from pathlib import Path
from unittest.mock import Mock

import pytest

import app as server


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(server, "UPLOAD_DIR", tmp_path / "uploads")
    monkeypatch.setattr(server, "OUTPUT_DIR", tmp_path / "outputs")
    server.UPLOAD_DIR.mkdir()
    server.OUTPUT_DIR.mkdir()
    monkeypatch.setattr(server, "jobs", {})
    monkeypatch.setattr(server, "slots", threading.BoundedSemaphore(3))
    server.app.config.update(TESTING=True)
    with server.app.test_client() as client:
        yield client


def video(**kwargs):
    return {"video": (io.BytesIO(b"fake-video"), "film.mp4"), **kwargs}


def test_health_and_home(client, monkeypatch):
    monkeypatch.setattr(server.AS, "pick_engine", lambda _: "unavailable")
    response = client.get("/api/health")
    assert response.status_code == 200
    assert response.json["ready"] is False
    assert response.json["task"] == "transcribe"
    assert "ckb" not in response.json["languages"]
    assert client.get("/").status_code == 200
    assert client.get("/static/app.js").status_code == 200


@pytest.mark.parametrize("field,value", [("chunk_seconds", "oops"), ("chunk_seconds", "NaN"),
    ("duration", "inf"), ("model", "bad"), ("format", "bad"), ("engine", "demo"),
    ("language", "ckb"), ("language", "kmr"), ("language", "unknown")])
def test_invalid_options_are_json_400_before_saving(client, field, value):
    response = client.post("/api/process", data=video(**{field: value}))
    assert response.status_code == 400
    assert response.json["error"]
    assert list(server.UPLOAD_DIR.iterdir()) == []


def test_missing_file_and_android_bin_regression(client):
    assert client.post("/api/process").status_code == 400
    response = client.post("/api/process", data={"video": (io.BytesIO(b"video"), "upload.bin")})
    assert response.status_code == 400
    assert "Unsupported file" in response.json["error"]


def test_engine_absence_is_503_not_demo(client, monkeypatch):
    monkeypatch.setattr(server.AS, "pick_engine", lambda _: "unavailable")
    response = client.post("/api/process", data=video())
    assert response.status_code == 503
    assert server.jobs == {}
    assert not list(server.UPLOAD_DIR.iterdir())


def test_ffmpeg_required(client, monkeypatch):
    monkeypatch.setattr(server.AS, "pick_engine", lambda _: "faster-whisper")
    monkeypatch.setattr(server.AS, "has_ffmpeg", lambda: False)
    response = client.post("/api/process", data=video())
    assert response.status_code == 503
    assert "ffmpeg" in response.json["error"]


def test_real_upload_keeps_valid_extension(client, monkeypatch):
    monkeypatch.setattr(server.AS, "pick_engine", lambda _: "faster-whisper")
    monkeypatch.setattr(server.AS, "has_ffmpeg", lambda: True)
    submit = Mock()
    monkeypatch.setattr(server.worker, "submit", submit)
    response = client.post("/api/process", data=video())
    assert response.status_code == 202
    job_id = response.json["job_id"]
    assert server.jobs[job_id]["status"] == "queued"
    media = Path(server.jobs[job_id]["media"])
    assert media.suffix == ".mp4"
    assert media.read_bytes() == b"fake-video"
    assert submit.call_args.args[3]["demo"] is False
    assert submit.call_args.args[3]["language"] == "auto"


def test_empty_file_releases_queue_slot(client, monkeypatch):
    monkeypatch.setattr(server.AS, "pick_engine", lambda _: "faster-whisper")
    monkeypatch.setattr(server.AS, "has_ffmpeg", lambda: True)
    response = client.post("/api/process", data={"video": (io.BytesIO(), "empty.mp4")})
    assert response.status_code == 400
    assert not list(server.UPLOAD_DIR.iterdir())
    assert all(server.slots.acquire(blocking=False) for _ in range(3))


def test_busy_queue_returns_429(client):
    for _ in range(3):
        server.slots.acquire()
    assert client.post("/api/process", data={"demo": "true"}).status_code == 429


def test_audio_cannot_burn_video(client):
    response = client.post("/api/process", data={"video": (io.BytesIO(b"audio"), "audio.mp3"), "burn": "true"})
    assert response.status_code == 400


def test_job_pipeline_and_download(client, monkeypatch):
    # Execute the job synchronously to exercise the actual generator and routes.
    monkeypatch.setattr(server.worker, "submit", lambda fn, *args: fn(*args))
    response = client.post("/api/process", data={"demo": "true", "duration": "10"})
    assert response.status_code == 202
    job_id = response.json["job_id"]
    result = client.get(f"/api/job/{job_id}").json
    assert result["status"] == "done"
    assert result["meta"]["engine"] == "demo"
    assert "media_url" not in result
    for kind, url in result["files"].items():
        response = client.get(url)
        assert response.status_code == 200
        assert "attachment" in response.headers["Content-Disposition"]
        if kind == "vtt":
            assert response.data.startswith(b"WEBVTT")
    assert client.get(f"/download/{job_id}/unregistered.txt").status_code == 404
    assert client.get("/download/../app.py").status_code == 404


def test_job_errors_are_reported_and_release_capacity(client, monkeypatch):
    monkeypatch.setattr(server.worker, "submit", lambda fn, *args: fn(*args))
    monkeypatch.setattr(server.AS, "generate", Mock(side_effect=RuntimeError("Model unavailable")))
    response = client.post("/api/process", data={"demo": "true"})
    job_id = response.json["job_id"]
    result = client.get(f"/api/job/{job_id}").json
    assert result["status"] == "error"
    assert result["error"] == "Model unavailable"
    assert "files" not in result
    assert all(server.slots.acquire(blocking=False) for _ in range(3))


def test_unknown_resources_are_json(client):
    for path in ["/api/job/missing", "/media/missing", "/download/missing/file.srt"]:
        response = client.get(path)
        assert response.status_code == 404
        assert response.json["error"]


def test_oversized_upload_is_json(client):
    old = server.app.config["MAX_CONTENT_LENGTH"]
    server.app.config["MAX_CONTENT_LENGTH"] = 10
    try:
        response = client.post("/api/process", data=video())
        assert response.status_code == 413
        assert response.json["error"]
    finally:
        server.app.config["MAX_CONTENT_LENGTH"] = old


def test_progress_never_moves_backwards(client):
    server._set_job("test", progress=90)
    server._set_job("test", progress=85)
    assert server.jobs["test"]["progress"] == 90


def test_media_supports_android_range_requests(client, tmp_path):
    media = tmp_path / "film.mp4"
    media.write_bytes(b"0123456789")
    server._set_job("test", media=str(media))
    response = client.get("/media/test", headers={"Range": "bytes=2-5"})
    assert response.status_code == 206
    assert response.data == b"2345"


def test_no_speech_remains_empty_not_demo(client, monkeypatch):
    monkeypatch.setattr(server.AS, "pick_engine", lambda _: "faster-whisper")
    monkeypatch.setattr(server.AS, "has_ffmpeg", lambda: True)
    monkeypatch.setattr(server.AS, "transcribe_faster_whisper", lambda *a, **k: (
        [], {"engine": "faster-whisper", "model": "base", "language": "en"}))
    monkeypatch.setattr(server.worker, "submit", lambda fn, *args: fn(*args))
    response = client.post("/api/process", data=video())
    result = client.get("/api/job/" + response.json["job_id"]).json
    assert result["status"] == "done"
    assert result["cues"] == []
    assert result["meta"]["engine"] == "faster-whisper"
