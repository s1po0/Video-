import json
import math
import shutil
import subprocess
import types
import wave
from pathlib import Path
from unittest.mock import Mock

import pytest

import auto_subtitle as AS


def test_no_silent_demo_fallback(tmp_path, monkeypatch):
    media = tmp_path / "film.mp4"
    media.write_bytes(b"video")
    monkeypatch.setattr(AS, "pick_engine", lambda _: "unavailable")
    with pytest.raises(RuntimeError, match="No transcription engine"):
        AS.generate(media, tmp_path / "out")
    assert not list((tmp_path / "out").glob("*.srt"))


def test_demo_is_explicit_and_marked(tmp_path):
    result = AS.generate(output_dir=tmp_path, demo=True, duration=15)
    assert result["meta"]["engine"] == "demo"
    assert result["cues"]
    assert set(result["files"]) == {"srt", "vtt", "json"}
    assert json.loads(Path(result["files"]["json"]).read_text())["meta"]["engine"] == "demo"


@pytest.mark.parametrize("code", ["ckb", "kmr", "ku"])
def test_unsupported_kurdish_is_not_mapped_to_another_language(code):
    with pytest.raises(ValueError, match="does not support Kurdish"):
        AS.validate_language(code)
    assert code not in AS.LANGUAGES


@pytest.mark.parametrize("chunk", [-1, 1, 3601, float("nan"), float("inf")])
def test_invalid_chunk_rejected(chunk):
    with pytest.raises(ValueError):
        AS.validate_options("base", "en", "both", "auto", 60, chunk)


def test_timestamps_round_with_carry():
    assert AS.format_timestamp(3599.9996) == "01:00:00,000"
    assert AS.format_timestamp(-1) == "00:00:00,000"
    assert AS.format_timestamp(1.234, ".") == "00:00:01.234"


def test_long_cue_keeps_full_timeline():
    cues = AS.post_process([AS.Cue(0, 23, "A short sentence")])
    assert cues[0].start == 0
    assert cues[-1].end == pytest.approx(23)
    assert all(0 < c.end - c.start <= 7.001 for c in cues)
    assert all(a.end == pytest.approx(b.start) for a, b in zip(cues, cues[1:]))


@pytest.mark.parametrize("text", ["word " * 100, "x" * 230, "سڵاو " * 90])
def test_caption_line_limits(text):
    cues = AS.post_process([AS.Cue(0, 12, text)])
    assert cues
    for cue in cues:
        assert len(cue.text.splitlines()) <= 2
        assert all(len(line) <= 42 for line in cue.text.splitlines())
    assert "".join("".join(c.text.split()) for c in cues) == "".join(text.split())


def test_overlaps_and_invalid_times_removed():
    cues = AS.post_process([AS.Cue(0, 4, "first"), AS.Cue(0, 2, "second"),
                            AS.Cue(1, 3, "third"), AS.Cue(-1, 0, "bad"),
                            AS.Cue(math.nan, 2, "bad"), AS.Cue(3, 5, " ")])
    assert all(c.end > c.start >= 0 for c in cues)
    assert all(a.end <= b.start for a, b in zip(cues, cues[1:]))


def test_word_groups_do_not_bridge_silence():
    cues = AS.group_timed_words([AS.Cue(1, 1.3, "Hello"), AS.Cue(1.3, 1.7, "world"),
                                AS.Cue(5, 5.4, "Again")])
    assert [(c.start, c.end, c.text) for c in cues] == [(1, 1.7, "Hello world"), (5, 5.4, "Again")]
    processed = AS.post_process(cues)
    assert processed[0].end <= 2
    assert processed[-1].start == 5


def test_faster_whisper_transcribes_not_translates(tmp_path, monkeypatch):
    word = types.SimpleNamespace(start=1.2, end=1.8, word="hello")
    segment = types.SimpleNamespace(start=1, end=2, text="hello", words=[word])
    info = types.SimpleNamespace(language="en", language_probability=.99, duration=3)
    transcribe = Mock(return_value=(iter([segment]), info))
    fw = types.SimpleNamespace(WhisperModel=Mock(return_value=types.SimpleNamespace(transcribe=transcribe)))
    monkeypatch.setattr(AS, "_require", lambda *_: fw)
    cues, meta = AS.transcribe_faster_whisper(tmp_path / "audio.wav", "base", "en", chunk_seconds=0)
    assert transcribe.call_args.kwargs["task"] == "transcribe"
    assert transcribe.call_args.kwargs["language"] == "en"
    assert transcribe.call_args.kwargs["word_timestamps"] is True
    assert cues[0].start == 1.2
    assert meta["language"] == "en"


def test_openai_whisper_transcribes_not_translates(tmp_path, monkeypatch):
    transcribe = Mock(return_value={"segments": [{"start": 0, "end": 1, "text": "مرحبا"}], "language": "ar"})
    module = types.SimpleNamespace(load_model=Mock(return_value=types.SimpleNamespace(transcribe=transcribe)))
    monkeypatch.setattr(AS, "_require", lambda *_: module)
    cues, _ = AS.transcribe_openai_whisper(tmp_path / "audio.wav", "base", "ar", chunk_seconds=0)
    assert transcribe.call_args.kwargs["task"] == "transcribe"
    assert transcribe.call_args.kwargs["language"] == "ar"
    assert cues[0].text == "مرحبا"


def test_chunk_offsets(tmp_path, monkeypatch):
    monkeypatch.setattr(AS, "extract_audio", lambda media, out: out)
    monkeypatch.setattr(AS, "_wav_duration", lambda _: 25)
    monkeypatch.setattr(AS, "_split_audio", lambda *_: [(tmp_path / "a.wav", 0), (tmp_path / "b.wav", 10)])
    cues, meta = AS._transcribe_chunked(tmp_path / "film.mp4", lambda _: ([AS.Cue(1, 2, "hi")], {}), 10)
    assert [c.start for c in cues] == [1, 11]
    assert meta["duration"] == 25
    assert meta["chunks"] == 2


@pytest.mark.parametrize("fmt", ["srt", "vtt", "json", "both"])
def test_burn_and_mux_always_receive_srt(tmp_path, monkeypatch, fmt):
    media = tmp_path / "film.mp4"
    media.write_bytes(b"video")
    monkeypatch.setattr(AS, "pick_engine", lambda _: "faster-whisper")
    monkeypatch.setattr(AS, "transcribe_faster_whisper", lambda *a, **k: ([AS.Cue(0, 2, "hello")], {}))
    received = []
    def export(video, srt, out):
        assert srt.is_file()
        assert srt.suffix == ".srt"
        received.append(out.suffix)
    monkeypatch.setattr(AS, "burn_subtitles", export)
    monkeypatch.setattr(AS, "mux_subtitles", export)
    AS.generate(media, tmp_path / "out", fmt=fmt, burn=True, mux=True)
    assert received == [".mp4", ".mkv"]


@pytest.mark.skipif(not shutil.which("ffmpeg"), reason="ffmpeg is a system dependency")
def test_real_ffmpeg_extraction_burn_and_mux(tmp_path):
    media = tmp_path / "test.mp4"
    subprocess.run(["ffmpeg", "-y", "-f", "lavfi", "-i", "color=c=black:s=160x90:d=2",
                    "-f", "lavfi", "-i", "sine=frequency=440:duration=2", "-shortest",
                    "-c:v", "libx264", "-c:a", "aac", str(media)], check=True, capture_output=True)
    wav = AS.extract_audio(media, tmp_path / "audio.wav")
    with wave.open(str(wav)) as audio:
        assert audio.getnchannels() == 1
        assert audio.getframerate() == 16000
    srt = AS.write_srt([AS.Cue(0, 1.5, "Hello world")], tmp_path / "test.srt")
    assert AS.burn_subtitles(media, srt, tmp_path / "burned.mp4").stat().st_size > 0
    assert AS.mux_subtitles(media, srt, tmp_path / "subtitled.mkv").stat().st_size > 0
    # Decode the muxed subtitle stream to verify that -map really included it.
    text = subprocess.run(["ffmpeg", "-i", str(tmp_path / "subtitled.mkv"), "-map", "0:s:0",
                           "-f", "srt", "-"], check=True, capture_output=True, text=True).stdout
    assert "Hello world" in text


def test_word_join_preserves_punctuation_and_cjk():
    assert AS.join_spoken_words("Hello", ",") == "Hello,"
    assert AS.join_spoken_words("Hello,", " world") == "Hello, world"
    assert AS.join_spoken_words("你好", "世界") == "你好世界"
