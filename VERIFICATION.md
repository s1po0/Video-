# Verification record — 2026-12-03

## Standalone Android 3.0: build and real offline recognition passed

Source revision: `8bad02eea453f18f99f4910821415da28f0c52d6`, branch
`arena/ff8c4d60-video`.

[Successful build and device test](https://github.com/s1po0/Video-/actions/runs/47116140822)

### Build job

- Hosted Ubuntu 24.04, JDK 17, SDK 34, NDK 27.2.12479018, CMake 3.22.1.
- `assembleDebug lintDebug testDebugUnitTest assembleRelease assembleDebugAndroidTest`: **passed**.
- Native CPU libraries built for **arm64-v8a and x86_64**; minimum Android 8.0.
- Six Java unit tests cover resampling/windows, short audio, no duplicate tail window,
  timestamp rounding, Unicode formatting and overlap handling.
- [Installable debug APK](https://github.com/s1po0/Video-/actions/runs/47116140822/artifacts/15726232611):
  `autosubtitle-debug-apk`, ZIP containing `app-debug.apk`, approximately 7 MB compressed.
- The separate unsigned release is **not** the installable test APK.

### Real-model offline Android test

`device-smoke` job **passed** on an Android 10 x86_64 emulator:

- Downloaded the official real multilingual **Tiny** model and checked its pinned digest.
- Installed app/test APKs and disabled emulator Wi-Fi/mobile data before recognition.
- Imported/checksummed the model with the app's model manager.
- Decoded a known spoken JFK recording using Android's system audio decoder, streamed
  16 kHz PCM into native whisper.cpp and obtained actual English text containing the
  expected words `ask` and `country`.
- Verified chronological cue timing, wrote/read SRT/VTT/JSON and checked `uploaded=false`.
- Checked native cancellation. No mock recognizer was used in this test.
- [Device test report](https://github.com/s1po0/Video-/actions/runs/47116140822/artifacts/15726861722).

This establishes a real recognition/export path on that emulator with that recording
and model. It does **not** establish general accuracy, Base-model performance, ARM-phone
runtime performance, every Android codec, or foreground-service/UI lifecycle behavior
on physical phones. Follow TESTING.md for remaining manual acceptance.

## Companion/Python verification

- [Backend/static test workflow passed](https://github.com/s1po0/Video-/actions/runs/47116140881)
  with system ffmpeg.
- Current local sandbox run: **54 passed, 1 skipped** (ffmpeg integration skipped because
  no system ffmpeg is installed in this fresh sandbox).
- Python recognition tests use mocked server engines; they are distinct from the
  real-model Android test above.
- Java syntax/resource checks and `git diff --check`: passed.

## Distribution/environment notes

GitHub artifact downloads require repository access/login and expire under the repository's
retention policy. Downloading the APK into this sandbox was attempted, but the artifact
storage redirect is blocked by the outbound-network allowlist; use the GitHub link.
No model weights or APK binaries are committed to Git.

This is a development-signed test APK, not an owner-signed production release. A previous
APK may have another debug certificate: export important data before uninstall/reinstall.
The app is server-free, with one-time model preparation; stock models still do not support
Kurdish speech. No claim of universal recognition accuracy is made.
