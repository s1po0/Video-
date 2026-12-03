# Verification record — 2026-12-03 — standalone Android 3.2

Source revision: `7d4a4aa2cf46b36738df760b6664879ffff96968`, branch
`arena/ff8c4d60-video`.

[Successful APK build and both device-test jobs](https://github.com/s1po0/Video-/actions/runs/47119996179)

## APK / build

- `assembleDebug lintDebug testDebugUnitTest assembleRelease assembleDebugAndroidTest`: **passed**.
- Six JVM unit tests passed. Native CPU libraries built for ARM64 and x86_64; Android 8+.
- [Installable debug APK ZIP](https://github.com/s1po0/Video-/actions/runs/47119996179/artifacts/15731815428):
  `autosubtitle-debug-apk`, containing `app-debug.apk`, approximately 7 MB compressed.
- The separate unsigned release is not installable until privately signed.

## Instrumentation: Android 10 and Android 15

Both API **29** (AOSP x86_64) and API **35** (Google APIs x86_64) jobs **passed** the full
five-test suite, with emulator networking disabled before running tests:

1. Real multilingual Tiny model, official checksum, Android audio decoder, streaming
   resampling, native whisper.cpp recognition of known spoken JFK audio, expected words,
   ordered cues, SRT/VTT/JSON output and native cancellation. No mock recognizer.
2. Actual Reset button and confirmation: remove captions/selection/progress/exports UI,
   clear saved session references/private results, retain model/original/export sentinels,
   preserve language/model preferences, verify empty state after Activity recreation,
   white button text and one completion message.
3. Active-job reset is disabled and rejected by the data-layer guard.
4. Repeated live-text changes, layout requests and long-click attempts cannot start
   selection; status is non-selectable, non-long-clickable and uses `TextClassifier.NO_OP`,
   including after Activity recreation.
5. The explicit Copy status button copies a snapshot without selection, and hides in
   the reset/idle state.

Reports:
- [API 29](https://github.com/s1po0/Video-/actions/runs/47119996179/artifacts/15730721400)
- [API 35](https://github.com/s1po0/Video-/actions/runs/47119996179/artifacts/15730261218)

The user's exact manufacturer-specific `SelectionActionModeHelper` null-Layout crash was
not reproduced on their physical device. The workaround removes the selectable live-text
feature that enters that asynchronous framework path; tests verify the guard and safe
copy alternative. It does not swallow uncaught exceptions or claim all Android crashes
are fixed. Foreground-service lifecycle, heat, speed and general recognition accuracy on
physical ARM phones still require manual acceptance.

## Companion/static tests

- [Backend/static workflow passed](https://github.com/s1po0/Video-/actions/runs/47119996148)
  with system ffmpeg.
- Local sandbox: **56 passed, 1 skipped**, with the ffmpeg integration skipped because
  no system ffmpeg is installed here. Java syntax/resources, reset and selection-safety
  source contracts are included; server speech engines are mocked in Python tests.
- `git diff --check`: passed.

## Distribution limitations

Artifacts require GitHub repository access/login and expire under retention settings.
The sandbox cannot follow GitHub's external artifact-storage redirect; the actual APK
is available at the GitHub link, not attached locally. No weights/APKs are committed.

This is a development-signed test build. A different old debug certificate can require
uninstall/reinstall: export important captions first; uninstalling also removes cached
models, which must be re-downloaded/imported. Reset itself retains models and original
and exported files. Stock models still do not support Kurdish speech.
