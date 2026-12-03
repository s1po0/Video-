# Verification record — 2026-12-03

## Executed in the development sandbox

- `python -m pytest -q` with ffmpeg available in PATH: **54 passed**.
- Real ffmpeg integration: synthetic-video audio extraction, burned MP4, MKV subtitle mux, subtitle stream decoded back and checked.
- Python compilation: `app.py` and `auto_subtitle.py` passed.
- `node --check static/app.js`: passed.
- Java syntax parsing and Android XML/resource-reference checks: passed as part of pytest.
- `git diff --check`: passed.

## Android build verified on GitHub Actions

- Source revision: `b81eb341941d7fb1e1c5804c2cf5dde7f009edf1` on `arena/ff8c4d60-video`.
- [Successful Android run](https://github.com/s1po0/Video-/actions/runs/47097305271).
- Hosted Ubuntu 24.04, JDK 17, Android SDK 34.
- `assembleDebug lintDebug assembleRelease`: **passed** after fixing the persisted URI permission lint error.
- [Installable debug APK artifact](https://github.com/s1po0/Video-/actions/runs/47097305271/artifacts/15713127696): `autosubtitle-debug-apk`, ZIP containing `app-debug.apk` (approximately 5 MB compressed).
- Unsigned release artifact was also built; it is **not** the installable test APK.
- GitHub artifacts require repository access/login and are subject to the repository's artifact retention policy.

The build ran remotely because this sandbox lacks Java/Android SDK. Downloading the artifact into the sandbox was attempted, but the GitHub artifact storage redirect is blocked by the sandbox's outbound network restrictions. Use the GitHub artifact link above.

## Not yet verified

- No Android device/emulator smoke test has been performed. A successful build/lint is not a runtime or accuracy test.
- Speech-engine calls in tests are mocked. Model weights were not downloaded and no real spoken recording was transcribed. These tests verify pipeline behavior, not recognition accuracy.
- No claim is made of offline Android recognition or Kurdish speech support. See README and TESTING for prerequisites and remaining acceptance checks.
