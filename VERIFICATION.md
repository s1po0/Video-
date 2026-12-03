# Verification record — 2026-12-03

## Executed in the development sandbox

- `python -m pytest -q` with ffmpeg available in PATH: **54 passed**.
- Real ffmpeg integration: synthetic-video audio extraction, burned MP4, MKV subtitle mux, subtitle stream decoded back and checked.
- Python compilation: `app.py` and `auto_subtitle.py` passed.
- `node --check static/app.js`: passed.
- Java syntax parsing and Android XML/resource-reference checks: passed as part of pytest.
- `git diff --check`: passed.

## Blocked / not verified

- `mobile/gradlew assembleDebug --no-daemon` was attempted and failed before compilation: this sandbox has no Java installation/JAVA_HOME. An Android SDK is also not configured.
- **No APK was produced or device-tested in this session.** The Android APK workflow is configured to build/lint it in GitHub Actions after the changes are pushed, but that workflow has not run for these changes.
- Speech-engine calls in tests are mocked. Model weights were not downloaded and no real spoken recording was transcribed. These tests verify pipeline behavior, not recognition accuracy.
- No claim is made of offline Android recognition or Kurdish speech support. See README and TESTING for prerequisites and remaining acceptance checks.
