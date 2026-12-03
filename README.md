# Auto Subtitle · ژێرنووسی خۆکار

ئەپی **ئەندرۆید** بۆ گۆڕینی قسەکانی ڤیدیۆ/دەنگ بۆ ژێرنووس بە **هەمان زمانی قسەکان**، بێ وەرگێڕان. ڕووکارەکە بە کوردیی سۆرانییە.

**گرنگ:** ڕووکاری کوردی بە واتای دەنگ‌ناسینی کوردی نییە. مۆدێلە ئاساییەکانی Whisper کۆدەکانی `ckb` / `kmr` / `ku` پشتگیری ناکەن. خۆکار (Auto) ئەمە چارەسەر ناکات؛ ئەم وەشانە بەڵێنی ژێرنووسی سۆرانی نادات. بۆ ئەوە پێویستە مۆدێلێکی تایبەتی تێکەڵ و تاقی بکرێتەوە.

## Architecture

```text
Android: choose file → upload to your server → job progress
Server: ffmpeg → Whisper task=transcribe → timed captions → SRT / VTT / JSON
Android: preview + CC + tap-to-seek → save using the system file picker
```

This version is **not an offline/on-device recognizer**. The Android app needs a reachable server with Python, ffmpeg and a speech model. No API key or paid transcription account is required for these local Whisper engines. Recognition speed and accuracy depend on the server, model, language and recording. Captions require review; a YouTube-like workflow is not a guarantee of YouTube's accuracy.

### Features and repairs

- Streams Android document content with its real filename/extension; no `.bin` upload rejection or full-video copy on the UI thread.
- Connection/readiness check before upload, long-upload timeouts, actionable server errors.
- Explicit same-language transcription, automatic language detection or manual selection.
- Word timestamps enabled by default; long recordings processed in configurable chunks (default 600 seconds).
- Actual word boundaries used where available. Segment-only fallback uses approximate timing when splitting a long segment.
- Caption formatting: up to two 42-character lines; long holds split without losing the end of the timeline.
- Missing engine, unsupported language, silent audio, model failures and real captions are distinct states. **Never silently substitutes demo text for real speech.**
- Recycled caption lists for long films; results read from private files instead of oversized Android intent extras.
- Play/pause/seek, CC toggle, tap a caption to open at that time, lifecycle-safe caption updates.
- Save SRT/VTT/JSON or exported video to a user-selected folder using Android's document picker, not inaccessible private app storage.
- Reopen the app to resume checking an accepted job or reload the latest saved caption result.
- Optional burned MP4 or subtitle-track MKV (server-side ffmpeg).
- Limited queue (one recognition job running, up to three accepted total), validated options and JSON errors.

## 1. Start your server

Python 3.10+ recommended (tested with 3.11). Install ffmpeg separately:

```bash
# Ubuntu / Debian
sudo apt install ffmpeg python3-venv

python3 -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
python app.py
```

The server listens on `0.0.0.0:5000`. In the phone, enter your computer's LAN address, for example `http://192.168.1.20:5000` — **not** `localhost` or `0.0.0.0`. Phone and computer must be on the same network, and the firewall must permit port 5000.

The first use of each Whisper model downloads model weights (normally from Hugging Face). The server needs network access for that download, sufficient disk/RAM and the engine's dependencies. After weights are cached, that engine can run locally. Readiness checks confirm installed packages/ffmpeg, **not** that model weights are already downloaded or that a GPU works.

- `tiny` / `base`: faster, lower resource use; start with `base`.
- `small` / `medium`: generally more accurate, slower and more memory-hungry.
- `large` / `turbo`: need substantially more resources; test on your hardware.

The default engine is faster-whisper. Alternatively install `openai-whisper` (and its PyTorch dependencies); the server can auto-select it when faster-whisper is absent.

## 2. Build/install the Android app

See [mobile/README.md](mobile/README.md) for Android Studio, Gradle and signing details.

```bash
# JDK 17 and Android SDK 34 required
cd mobile
./gradlew assembleDebug
# Installable test APK:
# app/build/outputs/apk/debug/app-debug.apk
```

The **Android APK** workflow builds an installable debug APK and an unsigned release on pushes affecting the mobile project and on manual dispatch. Once the branch is pushed and a run succeeds, download `autosubtitle-debug-apk` from that run's artifacts. A configured workflow is not evidence that the APK has already built successfully.

### لە مۆبایل

1. ناونیشانی سێرڤەر بنووسە و «پشکنینی پەیوەندی» بکە.
2. ڤیدیۆ یان دەنگ هەڵبژێرە.
3. زمانی قسەکان هەڵبژێرە یان خۆکار بەکاربهێنە.
4. «دروستکردنی ژێرنووس» بکە؛ لە کاتی ناردنی فایل ئەپەکە کراوە بهێڵەوە.
5. دوای تەواوبوون، ژێرنووس ببینە و بە SRT/VTT پاشەکەوتی بکە.

The phone must remain connected for uploads/downloads and server playback. After the server accepts the upload, processing continues on the server if the app is backgrounded. Reopening resumes status checks. If upload is interrupted before a job ID is received, select/generate again; uploads are not resumable.

## Web/CLI (also available)

Open the server URL in a browser to use the companion web interface.

```bash
python auto_subtitle.py film.mp4 --language en --model base
python auto_subtitle.py film.mp4 --language ar --model small --format both
python auto_subtitle.py film.mp4 --burn
python auto_subtitle.py film.mp4 --mux
python auto_subtitle.py film.mp4 --chunk-seconds 600
# Explicit synthetic sample — NOT a transcription:
python auto_subtitle.py --demo --duration 20
```

Outputs go to `outputs/`. `--no-word-timestamps` disables word timing for CLI use. `--chunk-seconds 0` disables chunking. Burn always exports MP4/H.264/AAC; mux exports MKV with a selectable subtitle track. Browser/Android codec support varies: MP4 with H.264/AAC is the safest preview source. MP3/WAV/other audio can generate subtitle files but cannot use burn/mux.

To use captions on YouTube: YouTube Studio → Subtitles → choose language → Upload file → SRT/VTT.

## Tests and verification

```bash
pip install -r requirements-dev.txt
python -m pytest -q
```

Tests cover validation, no-demo-fallback, same-language engine calls (mocked), timed words, overlap cleanup, line limits, chunk offsets, all export formats, queue/error states, Android resource references/Java syntax, media byte ranges and real ffmpeg extraction/burn/mux when ffmpeg is installed.

**Recognition accuracy and the installable APK still require a real model and Android device/emulator.** See [TESTING.md](TESTING.md) for the device checklist. Unit tests using fake engine outputs do not establish speech recognition quality.

## Privacy, security and deployment limitations

- Videos are uploaded to the configured server. Use only a server you trust; prefer HTTPS. Plain HTTP is permitted for local LAN development and is not encrypted.
- This server has **no authentication/user isolation**, is single-process and uses in-memory job state. Do not expose it publicly as-is. Public hosting requires authentication/authorization, TLS, quotas, a persistent job queue and a retention policy.
- Server restart loses job status/routes, even though files remain on disk. The latest caption text remains in the Android app, but media playback/downloads depend on the original server job remaining available.
- Upload limit is 2 GB per request. Uploads/outputs are retained under `uploads/` and `outputs/` until the operator deletes them. Stop the server before removing old files; monitor disk space. There is no automatic retention cleanup in this version.
- Android persists selected document access, active job details and caption-result JSON in private app storage. Completed result files remain until app data is cleared. Cloud backup is disabled. Exported files remain in the folder selected by the user.
- The previously committed development signing key is public/compromised. It has been removed from this tree and is no longer used by builds, but remains in Git history. **Never use it for release signing.** Use a new private owner key; changing signing keys can require uninstalling the old app (which deletes its private data).
