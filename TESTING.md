# Verification and Android acceptance checklist

## Automated checks

```bash
python -m venv .venv
. .venv/bin/activate
pip install -r requirements-dev.txt
# Install ffmpeg on your system to include integration coverage.
python -m pytest -q
node --check static/app.js
cd mobile && ./gradlew assembleDebug lintDebug
```

The Python suite uses **mocked speech engines** to verify API parameters and caption handling. Its ffmpeg integration creates a synthetic video/tone (not a spoken recording), extracts PCM, burns captions and reads a muxed subtitle stream back. Java parsing/resource checks do not compile Android classes or verify Android behavior.

In the Arena development sandbox, ffmpeg integration can be exercised without changing production dependencies by installing `imageio-ffmpeg` into the development virtualenv and exposing its bundled executable as `ffmpeg` in PATH. Production still needs a normal ffmpeg installation.

## Required real-model test (not replaceable by sample/demo mode)

1. Install `requirements.txt` and ffmpeg on the server; allow model-weight downloads or pre-cache them.
2. Start `python app.py`; check `/api/health`. `ready=true` means engine package/ffmpeg detected, **not** model-weight availability.
3. Use a short recording with known spoken English, Arabic or another supported language. Record the exact reference transcript.
4. Upload from Android with auto language, model `base`, output `both`.
5. Verify the result contains the actual spoken words, not canned sample text. Confirm the same source language and no translation.
6. Inspect timing against audible words, pauses and the last seconds of the clip. Review/compare transcript errors; repeat with `small` if needed.
7. Repeat with silence/music-only audio. Empty captions or recognizer mistakes must not be replaced by demonstration text. Real recognizers can still hallucinate; review remains necessary.
8. Disable access to uncached model weights and verify a useful job error; no fake successful captions.
9. Send `language=ckb` and confirm rejection explaining unsupported stock Whisper, not mapping to Persian/Arabic.

## Android device/emulator acceptance

- [ ] `assembleDebug lintDebug` succeeds; APK installs on Android 7.0+ and a recent Android version.
- [ ] Start with an empty URL: Generate/check shows validation, not a crash.
- [ ] Invalid/unreachable server and non-JSON responses yield an actionable error and re-enable controls.
- [ ] Backend missing ffmpeg/engine is not marked ready and does not produce captions.
- [ ] Select MP4 from Downloads and from a document provider. Display/upload the real filename and valid extension, not `.bin`.
- [ ] Select an MP3/WAV. Generate SRT/VTT successfully; requesting burned/muxed audio is rejected clearly.
- [ ] Upload a large video: UI stays responsive and no full-file RAM allocation or duplicated temp video is needed.
- [ ] Use a recording longer than the chunk setting; confirm timestamps remain on the full-film timeline across chunk boundaries.
- [ ] Rotate while processing, background after upload acceptance, reopen/kill/relaunch after receiving a job ID; resume checking without duplicating the job.
- [ ] Disconnect during polling; Retry resumes the same job. Upload interruption before receiving a job ID requires a fresh upload.
- [ ] Tap a caption: playback begins at that timestamp, not the beginning. Play/pause/seek controls work.
- [ ] CC toggles; captions also update on paused seeks and after background/resume without multiplying timer callbacks.
- [ ] A long film uses recycled rows, not thousands of inflated views or oversized Binder extras.
- [ ] Save SRT/VTT/JSON with the system picker into Downloads; open the files from another app and check UTF-8/timestamps.
- [ ] Cancel the save dialog: no crash. Save again successfully.
- [ ] Optional burned MP4 displays hard captions; optional MKV contains a subtitle track.
- [ ] Change the input server after a result: existing result downloads/playback still use its original server.
- [ ] Restart server: unknown job gives a clear error (job state is intentionally in-memory in this version).
- [ ] Review Kurdish RTL interface, mixed-script captions and accessibility on a real screen.

## Distribution and privacy

- [ ] No private signing material or production credentials in the checkout/APK/logs.
- [ ] Release signed with a private owner key, not the old public development key.
- [ ] Users see that media is uploaded; HTTPS is used outside a trusted LAN.
- [ ] Authentication, persistent job state, storage quotas and automatic deletion are implemented before public multi-user deployment.
