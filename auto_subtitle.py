#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Auto Subtitle Generator
=======================

دروستکەری سەبەتایتی خۆکار بە شێوازی YouTube Auto Captions
Generate YouTube-style auto captions for any video/audio file.

How it works (like YouTube):
    1. Extract audio from the video (ffmpeg)
    2. Speech-to-text with Whisper (supported languages only; no translation)
    3. Format captions YouTube-style (max 2 lines, 42 chars/line, 1-7s per cue)
    4. Export SRT / VTT / JSON, optionally burn or mux into the video

Usage:
    python auto_subtitle.py video.mp4
    python auto_subtitle.py video.mp4 --language en --model small
    python auto_subtitle.py video.mp4 --format vtt --burn
    python auto_subtitle.py --demo --duration 60        # test without AI model
"""

from __future__ import annotations

import argparse
import json
import importlib.util
import textwrap
import math
import re
import shutil
import subprocess
import sys
import tempfile
import wave
from dataclasses import dataclass
from pathlib import Path

# ---------------------------------------------------------------------------
# Constants
# ---------------------------------------------------------------------------

MODELS = ["tiny", "base", "small", "medium", "large", "turbo"]

# Languages supported by the bundled, standard Whisper models.
# Kurdish codes ckb/kmr/ku are NOT supported by these models.
LANGUAGES = {
    "auto": "Auto-detect (خۆکار)",
    "ar": "Arabic (العربية)",
    "en": "English",
    "tr": "Turkish (Türkçe)",
    "fa": "Persian (فارسی)",
    "de": "German (Deutsch)",
    "fr": "French (Français)",
    "es": "Spanish (Español)",
    "it": "Italian (Italiano)",
    "pt": "Portuguese (Português)",
    "ru": "Russian (Русский)",
    "nl": "Dutch (Nederlands)",
    "pl": "Polish (Polski)",
    "uk": "Ukrainian (Українська)",
    "hi": "Hindi (हिन्दी)",
    "zh": "Chinese (中文)",
    "ja": "Japanese (日本語)",
    "ko": "Korean (한국어)",
    "id": "Indonesian (Bahasa Indonesia)",
    "vi": "Vietnamese (Tiếng Việt)",
    "th": "Thai (ไทย)",
    "sv": "Swedish (Svenska)",
    "da": "Danish (Dansk)",
    "fi": "Finnish (Suomi)",
    "no": "Norwegian (Norsk)",
    "el": "Greek (Ελληνικά)",
    "cs": "Czech (Čeština)",
    "ro": "Romanian (Română)",
    "hu": "Hungarian (Magyar)",
    "he": "Hebrew (עברית)",
    "ur": "Urdu (اردو)",
    "bn": "Bengali (বাংলা)",
    "ta": "Tamil (தமிழ்)",
    "te": "Telugu (తెలుగు)",
    "ml": "Malayalam (മലയാളം)",
    "ms": "Malay (Bahasa Melayu)",
    "tl": "Tagalog (Tagalog)",
    "sw": "Swahili (Kiswahili)",
    "yo": "Yoruba (Yorùbá)",
    "ha": "Hausa (Hausa)",
    "am": "Amharic (አማርኛ)",
    "so": "Somali (Soomaali)",
    "ps": "Pashto (پښتو)",
}

# YouTube caption style rules
MAX_CHARS_PER_LINE = 42
MAX_LINES = 2
MAX_CUE_CHARS = MAX_CHARS_PER_LINE * MAX_LINES   # 84
MIN_CUE_DURATION = 1.0    # seconds
MAX_CUE_DURATION = 7.0    # seconds

SUPPORTED_VIDEO = {".mp4", ".mkv", ".mov", ".webm", ".avi", ".m4v", ".3gp", ".3g2", ".mpeg", ".mpg", ".mts", ".m2ts"}
SUPPORTED_AUDIO = {".mp3", ".wav", ".m4a", ".ogg", ".flac", ".aac", ".opus", ".wma", ".aiff", ".aif"}
SUPPORTED_MEDIA = SUPPORTED_VIDEO | SUPPORTED_AUDIO

# Sample lines used by --demo mode (no AI model needed)
DEMO_LINES_CKB = [
    "بەخێربێیت بۆ بەرنامەی دروستکەری سەبەتایتی خۆکار",
    "ئەم بەرنامەیە دەنگی ڤیدیۆکەت دەگۆڕێت بۆ دەق",
    "پاشان دەقەکە دەکاتە سەبەتایت بە شێوازی یوتیوب",
    "ئەم دەقانە تەنها نموونەن، لە دەنگی ڤیدیۆ وەرنەگیراون",
    "دەتوانیت زمان و قەبارەی مۆدێلەکە هەڵبژێریت",
    "دوای دروستکردن، فایلەکانی SRT و VTT دادەگریت",
    "یان سەبەتایتەکان بخەیتە ناو ڤیدیۆکەوە",
    "ئەمە تەنها نەخشەیەکە بۆ تاقیکردنەوەی بەرنامەکە",
    "بۆ بەکارهێنانی ڕاستەقینە، مۆدێلی Whisper دابەزێنە",
    "سەبەتایتەکان یارمەتی بینەران دەدەن بۆ تێگەیشتن",
    "هەروەها بۆ گەڕانی باشتر لە یوتیوب گرنگن",
    "سوپاس بۆ بەکارهێنانی ئەم بەرنامەیە",
]

DEMO_LINES_EN = [
    "Welcome to the Auto Subtitle Generator",
    "This program turns your video audio into text",
    "Then formats it as YouTube-style captions",
    "These are sample captions, not a transcription of your video",
    "You can choose the language and the model size",
    "After generating, you download the SRT and VTT files",
    "Or burn the captions directly into the video",
    "This is only a demo to test the program",
    "For real use, install the Whisper model",
    "Captions help viewers understand your video",
    "They also improve search on YouTube",
    "Thanks for using this program",
]


# ---------------------------------------------------------------------------
# Data model
# ---------------------------------------------------------------------------

@dataclass
class Cue:
    start: float
    end: float
    text: str

    def to_dict(self) -> dict:
        return {"start": round(self.start, 3), "end": round(self.end, 3), "text": self.text}


# ---------------------------------------------------------------------------
# Timestamp + text helpers
# ---------------------------------------------------------------------------

def format_timestamp(seconds: float, sep: str = ",") -> str:
    """Format seconds as HH:MM:SS,mmm (SRT) or HH:MM:SS.mmm (VTT)."""
    seconds = max(0.0, float(seconds))
    total_ms = int(round(seconds * 1000))
    ms = total_ms % 1000
    total_s = total_ms // 1000
    h, rem = divmod(total_s, 3600)
    m, s = divmod(rem, 60)
    return f"{h:02d}:{m:02d}:{s:02d}{sep}{ms:03d}"


def clean_text(text: str) -> str:
    """Normalize whitespace and strip surrounding quotes/brackets noise."""
    text = " ".join(str(text).split())
    return text.strip()


def wrap_text(text: str, max_chars: int = MAX_CHARS_PER_LINE) -> str:
    """Wrap text into lines of at most max_chars (word boundaries)."""
    return "\n".join(textwrap.wrap(
        clean_text(text), width=max_chars, break_long_words=True,
        break_on_hyphens=False,
    ))


# ---------------------------------------------------------------------------
# Caption post-processing (YouTube style)
# ---------------------------------------------------------------------------

def _split_long_cue(cue: Cue) -> list[Cue]:
    """Split a cue that is too long / too wide into smaller cues."""
    lines = wrap_text(cue.text).splitlines()
    chunks = ["\n".join(lines[i:i + MAX_LINES])
              for i in range(0, len(lines), MAX_LINES)]
    total_chars = sum(len(c) for c in chunks) or 1
    out, t = [], cue.start
    duration = cue.end - cue.start
    for i, chunk in enumerate(chunks):
        end = cue.end if i == len(chunks) - 1 else t + duration * len(chunk) / total_chars
        # Keep all of a long segment visible; don't truncate its final seconds.
        count = max(1, math.ceil((end - t) / MAX_CUE_DURATION))
        span = (end - t) / count
        for j in range(count):
            out.append(Cue(t + j * span, t + (j + 1) * span, chunk))
        t = end
    return out


def post_process(cues: list[Cue]) -> list[Cue]:
    """Full YouTube-style cleanup pipeline."""
    # 1. Clean + drop empties, sort by start
    cleaned = [Cue(c.start, c.end, clean_text(c.text)) for c in cues]
    cleaned = [c for c in cleaned if c.text and math.isfinite(c.start)
               and math.isfinite(c.end) and c.start >= 0 and c.end > c.start]
    cleaned.sort(key=lambda c: c.start)

    # 2. Fix overlaps (end cannot pass next start)
    for i in range(len(cleaned) - 1):
        if cleaned[i].end > cleaned[i + 1].start:
            cleaned[i].end = cleaned[i + 1].start

    cleaned = [c for c in cleaned if c.end > c.start]

    # 3. Merge very short cues into the next one when it fits
    merged: list[Cue] = []
    i = 0
    while i < len(cleaned):
        cue = cleaned[i]
        if (
            i + 1 < len(cleaned)
            and (cue.end - cue.start) < MIN_CUE_DURATION
            and len(cue.text) + 1 + len(cleaned[i + 1].text) <= MAX_CUE_CHARS
            and (cleaned[i + 1].end - cue.start) <= MAX_CUE_DURATION
            and cleaned[i + 1].start - cue.end <= 0.25
        ):
            nxt = cleaned[i + 1]
            merged.append(Cue(cue.start, nxt.end, f"{cue.text} {nxt.text}"))
            i += 2
        else:
            merged.append(cue)
            i += 1

    # 4. Split long cues
    split: list[Cue] = []
    for cue in merged:
        split.extend(_split_long_cue(cue))

    # 5. Enforce min/max duration without creating overlaps
    for i, cue in enumerate(split):
        limit = split[i + 1].start if i + 1 < len(split) else cue.end
        if cue.end - cue.start < MIN_CUE_DURATION:
            cue.end = min(cue.start + MIN_CUE_DURATION, limit)
        if cue.end - cue.start > MAX_CUE_DURATION:
            cue.end = cue.start + MAX_CUE_DURATION

    # 6. Final pass: wrap lines + drop anything still invalid
    final = []
    for cue in split:
        if cue.end <= cue.start:
            continue
        final.append(Cue(cue.start, cue.end, wrap_text(cue.text)))
    return final


# ---------------------------------------------------------------------------
# Writers (SRT / VTT / JSON)
# ---------------------------------------------------------------------------

def write_srt(cues: list[Cue], path: Path) -> Path:
    lines = []
    for idx, cue in enumerate(cues, start=1):
        lines.append(str(idx))
        lines.append(f"{format_timestamp(cue.start)} --> {format_timestamp(cue.end)}")
        lines.append(cue.text)
        lines.append("")
    path.write_text("\n".join(lines), encoding="utf-8")
    return path


def write_vtt(cues: list[Cue], path: Path) -> Path:
    lines = ["WEBVTT", ""]
    for cue in cues:
        lines.append(f"{format_timestamp(cue.start, '.')} --> {format_timestamp(cue.end, '.')}")
        lines.append(cue.text)
        lines.append("")
    path.write_text("\n".join(lines), encoding="utf-8")
    return path


def write_json(cues: list[Cue], path: Path, meta: dict | None = None) -> Path:
    payload = {"cues": [c.to_dict() for c in cues], "meta": meta or {}}
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    return path


# ---------------------------------------------------------------------------
# Transcription engines
# ---------------------------------------------------------------------------

def _require(module: str, pip_name: str):
    try:
        return __import__(module)
    except ImportError as exc:
        raise RuntimeError(
            f"Engine '{pip_name}' is not installed. Install it with:\n"
            f"    pip install {pip_name}\n"
            f"Or run with --demo to test the program without an AI model."
        ) from exc


# ---------------------------------------------------------------------------
# Chunked transcription (long videos)
# ---------------------------------------------------------------------------

def _wav_duration(path: Path) -> float:
    """Duration in seconds of a WAV file (stdlib only)."""
    with wave.open(str(path), "rb") as wf:
        frames = wf.getnframes()
        rate = wf.getframerate()
    return frames / float(rate) if rate else 0.0


def _split_audio(wav: Path, chunk_seconds: float, tmpdir: Path) -> list[tuple[Path, float]]:
    """Split a WAV into chunks. Returns [(chunk_path, start_offset), ...]."""
    duration = _wav_duration(wav)
    n = max(1, math.ceil(duration / chunk_seconds))
    chunks = []
    for i in range(n):
        start = i * chunk_seconds
        out = tmpdir / f"chunk_{i:05d}.wav"
        cmd = [
            "ffmpeg", "-y", "-ss", f"{start:.3f}", "-t", f"{chunk_seconds:.3f}",
            "-i", str(wav), "-c:a", "pcm_s16le", str(out),
        ]
        subprocess.run(cmd, check=True, capture_output=True, text=True)
        chunks.append((out, start))
    return chunks


def _transcribe_chunked(media: Path, transcribe_one, chunk_seconds: float,
                        progress=None) -> tuple[list[Cue], dict]:
    """
    Transcribe arbitrarily long media: split the audio into chunks, transcribe
    each chunk, then offset timestamps back onto the full timeline.

    `transcribe_one(path) -> (cues, meta)` transcribes a single audio file.
    `progress(message, percent)` is an optional status callback.
    """
    def log(msg, pct=None):
        if progress:
            progress(msg, pct)

    with tempfile.TemporaryDirectory() as td:
        tmp = Path(td)
        wav = extract_audio(media, tmp / "audio.wav")
        duration = _wav_duration(wav)
        chunks = _split_audio(wav, chunk_seconds, tmp)
        n = len(chunks)
        log(f"Long video: {duration / 60:.1f} min -> {n} chunks of {chunk_seconds / 60:.0f} min", 0)
        all_cues: list[Cue] = []
        last_meta: dict = {}
        for i, (chunk_path, offset) in enumerate(chunks):
            log(f"Transcribing chunk {i + 1}/{n} ({(i + 1) / n * 100:.0f}%)", (i / n) * 100)
            cues, last_meta = transcribe_one(chunk_path)
            all_cues.extend(Cue(c.start + offset, c.end + offset, c.text) for c in cues)
        log(f"Transcription complete: {n} chunks", 100)
    last_meta["duration"] = round(duration, 3)
    last_meta["chunks"] = n
    last_meta["chunk_seconds"] = chunk_seconds
    return all_cues, last_meta


def join_spoken_words(left: str, right: str) -> str:
    """Keep punctuation/CJK word tokens natural instead of adding arbitrary spaces."""
    text = clean_text(right)
    if not left:
        return text
    cjk = r"[\u3040-\u30ff\u3400-\u9fff]"
    if text and (text[0] in ",.!?;:،؛؟…" or
                 (not right[:1].isspace() and
                  (re.match(cjk, text) or re.search(cjk + r"$", left)))):
        return left + text
    return left + " " + text


def group_timed_words(words: list[Cue]) -> list[Cue]:
    """Group actual word timestamps without interpolating speech across silence."""
    groups: list[Cue] = []
    current = None
    for word in words:
        if not word.text.strip() or word.end <= word.start:
            continue
        text = clean_text(word.text)
        combined = join_spoken_words(current.text, word.text) if current else text
        if current and (word.start - current.end > 0.7
                        or word.end - current.start > 5.0
                        or len(wrap_text(combined).splitlines()) > MAX_LINES):
            groups.append(current)
            current = None
        if current is None:
            current = Cue(word.start, word.end, text)
        else:
            current = Cue(current.start, word.end, combined)
    if current:
        groups.append(current)
    return groups


def transcribe_faster_whisper(media: Path, model_size: str, language: str,
                              device: str = "auto", compute_type: str = "default",
                              word_timestamps: bool = True,
                              chunk_seconds: float = 600.0,
                              progress=None) -> tuple[list[Cue], dict]:
    validate_language(language)
    fw = _require("faster_whisper", "faster-whisper")
    model = fw.WhisperModel(model_size, device=device, compute_type=compute_type)

    def transcribe_one(path: Path):
        kwargs: dict = {"word_timestamps": word_timestamps, "vad_filter": True,
                        "task": "transcribe"}
        if language != "auto":
            kwargs["language"] = language
        segments, info = model.transcribe(str(path), **kwargs)
        cues = []
        for seg in segments:
            if word_timestamps and seg.words:
                cues.extend(group_timed_words([Cue(w.start, w.end, w.word) for w in seg.words]))
            else:
                cues.append(Cue(seg.start, seg.end, seg.text.strip()))
        meta = {
            "engine": "faster-whisper",
            "model": model_size,
            "language": info.language,
            "language_probability": round(float(info.language_probability), 4),
            "duration": round(float(info.duration), 3),
        }
        return cues, meta

    if chunk_seconds and chunk_seconds > 0:
        if has_ffmpeg():
            return _transcribe_chunked(media, transcribe_one, chunk_seconds, progress)
        if progress:
            progress("ffmpeg not found (transcribing whole file (no chunking))", None)
    return transcribe_one(media)


def transcribe_openai_whisper(media: Path, model_size: str, language: str,
                              word_timestamps: bool = True,
                              chunk_seconds: float = 600.0,
                              progress=None) -> tuple[list[Cue], dict]:
    validate_language(language)
    whisper = _require("whisper", "openai-whisper")
    model = whisper.load_model(model_size)

    def transcribe_one(path: Path):
        kwargs: dict = {"task": "transcribe"}
        if language != "auto":
            kwargs["language"] = language
        if word_timestamps:
            kwargs["word_timestamps"] = True
        result = model.transcribe(str(path), **kwargs)
        cues = []
        for seg in result["segments"]:
            if word_timestamps and seg.get("words"):
                cues.extend(group_timed_words([Cue(w["start"], w["end"], w["word"]) for w in seg["words"]]))
            else:
                cues.append(Cue(seg["start"], seg["end"], seg["text"].strip()))
        meta = {
            "engine": "openai-whisper",
            "model": model_size,
            "language": result.get("language"),
            "duration": round(float(result.get("duration", 0.0)), 3),
        }
        return cues, meta

    if chunk_seconds and chunk_seconds > 0:
        if has_ffmpeg():
            return _transcribe_chunked(media, transcribe_one, chunk_seconds, progress)
        if progress:
            progress("ffmpeg not found (transcribing whole file (no chunking))", None)
    return transcribe_one(media)


def demo_cues(duration: float = 60.0, language: str = "ckb") -> tuple[list[Cue], dict]:
    """Generate sample captions so the full pipeline can be tested offline."""
    lines = DEMO_LINES_CKB if language in ("ckb", "kmr", "ku", "auto") else DEMO_LINES_EN
    duration = max(10.0, float(duration))
    per_cue = duration / len(lines)
    cues = []
    for i, line in enumerate(lines):
        start = i * per_cue
        cues.append(Cue(start=start, end=start + per_cue * 0.92, text=line))
    meta = {"engine": "demo", "model": "none", "language": language, "duration": duration}
    return cues, meta


def validate_language(language: str):
    if language in ("ckb", "kmr", "ku"):
        raise ValueError("Standard Whisper does not support Kurdish (ckb/kmr/ku). "
                         "A separately integrated Kurdish speech model is required.")
    if language not in LANGUAGES:
        raise ValueError(f"Unsupported language: {language}")


def validate_options(model, language, fmt, engine, duration, chunk_seconds, demo=False):
    if model not in MODELS:
        raise ValueError("Unsupported model.")
    if not demo:
        validate_language(language)
    if fmt not in ("srt", "vtt", "json", "both"):
        raise ValueError("Unsupported subtitle format.")
    if engine not in ("auto", "faster-whisper", "openai-whisper"):
        raise ValueError("Unsupported transcription engine.")
    if not math.isfinite(duration) or not 10 <= duration <= 3600:
        raise ValueError("Demo duration must be between 10 and 3600 seconds.")
    if not math.isfinite(chunk_seconds) or not (chunk_seconds == 0 or 10 <= chunk_seconds <= 3600):
        raise ValueError("Chunk size must be 0 or between 10 and 3600 seconds.")


def pick_engine(preferred: str):
    """Check installed packages without importing heavy ML libraries into the UI."""
    choices = (("faster-whisper", "faster_whisper"), ("openai-whisper", "whisper"))
    for name, module in choices:
        if preferred in ("auto", name) and importlib.util.find_spec(module) is not None:
            return name
    return "unavailable"


# ---------------------------------------------------------------------------
# ffmpeg helpers (audio extraction, burn, mux)
# ---------------------------------------------------------------------------

def has_ffmpeg() -> bool:
    return shutil.which("ffmpeg") is not None


def extract_audio(media: Path, out_wav: Path) -> Path:
    if not has_ffmpeg():
        raise RuntimeError("ffmpeg is required for audio extraction but was not found in PATH.")
    cmd = [
        "ffmpeg", "-y", "-i", str(media),
        "-vn", "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", str(out_wav),
    ]
    subprocess.run(cmd, check=True, capture_output=True, text=True)
    return out_wav


def burn_subtitles(video: Path, srt: Path, out: Path) -> Path:
    if not has_ffmpeg():
        raise RuntimeError("ffmpeg is required to burn subtitles but was not found in PATH.")
    escaped = str(srt).replace("\\", "\\\\").replace("'", "\\'").replace(":", "\\:")
    cmd = [
        "ffmpeg", "-y", "-i", str(video),
        "-map", "0:v:0", "-map", "0:a?", "-sn",
        "-vf", f"subtitles='{escaped}'",
        "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac",
        "-movflags", "+faststart", str(out),
    ]
    subprocess.run(cmd, check=True, capture_output=True, text=True)
    return out


def mux_subtitles(video: Path, srt: Path, out: Path) -> Path:
    if not has_ffmpeg():
        raise RuntimeError("ffmpeg is required to mux subtitles but was not found in PATH.")
    codec = "mov_text" if out.suffix.lower() == ".mp4" else "srt"
    cmd = [
        "ffmpeg", "-y", "-i", str(video), "-i", str(srt),
        "-map", "0:v:0", "-map", "0:a?", "-map", "1:0",
        "-c", "copy", "-c:s", codec, "-metadata:s:s:0", "language=und",
        str(out),
    ]
    subprocess.run(cmd, check=True, capture_output=True, text=True)
    return out


# ---------------------------------------------------------------------------
# Main pipeline
# ---------------------------------------------------------------------------

def generate(media: Path | None = None, output_dir: Path | None = None,
             model: str = "base", language: str = "auto", fmt: str = "both",
             demo: bool = False, duration: float = 60.0, engine: str = "auto",
             device: str = "auto", compute_type: str = "default",
            word_timestamps: bool = True, burn: bool = False,
            mux: bool = False, overwrite: bool = False,
            chunk_seconds: float = 600.0,
            progress=None) -> dict:
    """
    Run the full pipeline and return a dict with output paths + cues.
    `progress` is an optional callable(message, percent=None) for status
    updates. Long videos are transcribed in chunks of `chunk_seconds`.
    """
    def log(msg, pct=None):
        if progress:
            progress(msg, pct)
        else:
            print(msg)

    validate_options(model, language, fmt, engine, duration, chunk_seconds, demo)
    if demo and (burn or mux):
        raise ValueError("Demo captions cannot be burned or muxed into a real video.")
    output_dir = Path(output_dir or "outputs")
    output_dir.mkdir(parents=True, exist_ok=True)

    if demo:
        log("Demo mode: generating sample captions (no AI model)...", 5)
        cues, meta = demo_cues(duration=duration, language=language)
        stem = media.stem if media else "demo"
    else:
        if media is None or not Path(media).exists():
            raise FileNotFoundError(f"Media file not found: {media}")
        media = Path(media)
        if media.suffix.lower() not in SUPPORTED_MEDIA:
            raise ValueError(f"Unsupported file type: {media.suffix}. "
                             f"Supported: {sorted(SUPPORTED_MEDIA)}")
        if (burn or mux) and media.suffix.lower() not in SUPPORTED_VIDEO:
            raise ValueError("Burn/mux requires a video file.")
        stem = media.stem

        chosen = pick_engine(engine)
        if chosen == "unavailable":
            raise RuntimeError("No transcription engine installed. Install faster-whisper. "
                               "Sample captions are only available with explicit --demo.")
        elif chosen == "faster-whisper":
            log(f"Transcribing with faster-whisper ({model})...")
            cues, meta = transcribe_faster_whisper(
                media, model, language, device, compute_type, word_timestamps,
                chunk_seconds=chunk_seconds, progress=log)
        else:
            log(f"Transcribing with openai-whisper ({model})...")
            cues, meta = transcribe_openai_whisper(
                media, model, language, word_timestamps,
                chunk_seconds=chunk_seconds, progress=log)

    log(f"Formatting {len(cues)} captions (YouTube style)...", 95)
    cues = post_process(cues)

    outputs: dict = {"cues": [c.to_dict() for c in cues], "meta": meta, "files": {}}
    fmt = fmt.lower()
    if fmt in ("srt", "both"):
        p = write_srt(cues, output_dir / f"{stem}.srt")
        outputs["files"]["srt"] = str(p)
        log(f"SRT  -> {p}")
    if fmt in ("vtt", "both"):
        p = write_vtt(cues, output_dir / f"{stem}.vtt")
        outputs["files"]["vtt"] = str(p)
        log(f"VTT  -> {p}")
    if fmt in ("json", "both"):
        p = write_json(cues, output_dir / f"{stem}.json", meta)
        outputs["files"]["json"] = str(p)
        log(f"JSON -> {p}")

    if (burn or mux) and media is not None and not demo:
        srt_path = Path(outputs["files"]["srt"]) if "srt" in outputs["files"] else None
        if srt_path is None:
            srt_path = write_srt(cues, output_dir / f"{stem}.srt")
            outputs["files"]["srt"] = str(srt_path)
        if burn:
            out = output_dir / f"{stem}_burned.mp4"
            log(f"Burning captions into video -> {out}")
            burn_subtitles(media, srt_path, out)
            outputs["files"]["burned_video"] = str(out)
        if mux:
            out = output_dir / f"{stem}_subtitled.mkv"
            log(f"Muxing subtitle track -> {out}")
            mux_subtitles(media, srt_path, out)
            outputs["files"]["subtitled_video"] = str(out)

    outputs["output_dir"] = str(output_dir)
    outputs["stem"] = stem
    return outputs


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(
        description="Auto Subtitle Generator (YouTube-style captions from video/audio)",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    p.add_argument("input", nargs="?", help="Video/audio file (omit with --demo)")
    p.add_argument("-o", "--output-dir", default="outputs", help="Output directory")
    p.add_argument("-m", "--model", default="base", choices=MODELS,
                   help="Whisper model size (bigger = more accurate, slower)")
    p.add_argument("-l", "--language", default="auto",
                   help="Language code (e.g. en, ar, fa) or 'auto' to detect")
    p.add_argument("-f", "--format", default="both",
                   choices=["srt", "vtt", "json", "both"], help="Subtitle format")
    p.add_argument("--engine", default="auto",
                   choices=["auto", "faster-whisper", "openai-whisper"],
                   help="Transcription engine")
    p.add_argument("--device", default="auto", help="Device: auto/cpu/cuda")
    p.add_argument("--compute-type", default="default",
                   help="Compute type for faster-whisper (default/int8/float16...)")
    p.add_argument("--word-timestamps", action=argparse.BooleanOptionalAction, default=True,
                   help="Use word-level timestamps (slower, more precise)")
    p.add_argument("--chunk-seconds", type=float, default=600.0,
                   help="Split long videos into chunks of N seconds for transcription "
                        "(0 = no chunking). Default 600 = 10 min chunks.")
    p.add_argument("--burn", action="store_true",
                   help="Burn captions into a copy of the video (ffmpeg)")
    p.add_argument("--mux", action="store_true",
                   help="Mux captions as a soft subtitle track (ffmpeg)")
    p.add_argument("--demo", action="store_true",
                   help="Demo mode: sample captions, no AI model needed")
    p.add_argument("--duration", type=float, default=60.0,
                   help="Demo video length in seconds")
    p.add_argument("--overwrite", action="store_true", help="Overwrite existing outputs")
    return p


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    media = Path(args.input) if args.input else None
    try:
        result = generate(
            media=media, output_dir=Path(args.output_dir), model=args.model,
            language=args.language, fmt=args.format, demo=args.demo,
            duration=args.duration, engine=args.engine, device=args.device,
            compute_type=args.compute_type, word_timestamps=args.word_timestamps,
            burn=args.burn, mux=args.mux, overwrite=args.overwrite,
            chunk_seconds=args.chunk_seconds,
        )
    except Exception as exc:  # noqa: BLE001 - CLI should show a clean error
        print(f"Error: {exc}", file=sys.stderr)
        return 1
    print(f"\nDone! {len(result['cues'])} captions generated.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
