# Verification record — 2026-12-03 — standalone Android 3.3

Verified application revision: `6b1bd5967a92a3ff979d3b188dd9906e4f5618ca`, branch
`arena/ff8c4d60-video`, versionName **3.3**, versionCode **7**.

[Successful APK build and both device-test jobs](https://github.com/s1po0/Video-/actions/runs/47127616649)

## APK / native optimization

- `assembleDebug lintDebug testDebugUnitTest assembleRelease assembleDebugAndroidTest`: **passed**.
- Six JVM unit tests; native CPU libraries for ARM64 and x86_64, Android 8+.
- `check_native_optimization.py`: **passed**, inspecting actual CMake compile databases,
  not AGP's flag-stripped IDE tooling view. Last optimization flag is `-O3` for `ggml.c`,
  `ggml-quants.c`, `ggml-cpu.c`, `ggml-cpu.cpp`, `vec.cpp` and `whisper.cpp`, in both
  Debug and RelWithDebInfo for both shipped ABIs. Compiler notices are in the build check.
- Development checks caught actual Debug C commands without an optimization flag.
  CMake cache-only overrides were insufficient; final target-level compile options fix
  that. This is verified compiler configuration, **not a measured ARM-phone speedup**.
- [Installable debug APK ZIP](https://github.com/s1po0/Video-/actions/runs/47127616649/artifacts/15732687228):
  `autosubtitle-debug-apk`, containing `app-debug.apk`, 7,441,645 bytes compressed.
- Separate unsigned release needs private owner signing; it is not the installable APK.

## Instrumentation: Android 10 and Android 15

Both API **29** (AOSP x86_64) and API **35** (Google APIs x86_64) passed the full
**eight-test suite**, with emulator Wi-Fi/mobile data disabled before tests:

1. Real multilingual Tiny model/checksum, Android decoder, resampling, precise native
   Whisper recognition of JFK speech (`ask`, `country`), ordered cues, SRT/VTT/JSON,
   `uploaded=false`, native cancellation.
2. Actual fast-mode foreground-service recognition after going Home and destroying the
   Activity; expected spoken words and successful local export. Then resume a partial
   checkpoint at 5 seconds, preserve prior cues and recognize the remaining speech.
   Also restore a completed checkpoint and finish export without re-decoding audio.
3. Atomic checkpoint round-trip of URI/model/language/mode/timing/cues/completed state;
   app Reset deletes the checkpoint.
4. Android audio decoder seek/trim to 5 seconds, with correct first timestamp and
   remaining audio duration (not a restarted full recording).
5. Real Reset UI/confirmation: clear captions/selection/progress/exports UI/private
   results, retain model/original/export sentinels and model/language preferences,
   empty state after Activity recreation, readable buttons and one completion message.
6. Active-job reset disabled and rejected by the data-layer guard.
7. Stress changing display-only status text/layout/long-clicks: no selectable text,
   `TextClassifier.NO_OP`, including after Activity recreation.
8. Explicit Copy status copies a snapshot without selection and hides in idle/reset.

Reports:
- [API 29](https://github.com/s1po0/Video-/actions/runs/47127616649/artifacts/15733647391), job `144330544823`: success.
- [API 35](https://github.com/s1po0/Video-/actions/runs/47127616649/artifacts/15734152284), job `144330544576`: success.
- Build/optimization/lint/JVM job `144328243274`: success.

## What these tests do not prove

- No physical ARM phone speed benchmark, universal accuracy result, overnight thermal
  test or OEM screen-off/process-kill guarantee. The tests use one known recording/model.
- Going Home/Activity destruction is tested; arbitrary hard process death mid-fsync is
  **not**. Checkpoint recovery tests construct durable partial/completed snapshots and
  exercise the real service/decoder/export path. Source-document provider permissions
  and unchanged original media are still required.
- The service remains foreground `dataSync`, `stopWithTask=false`, `START_NOT_STICKY`.
  A bounded partial wake-lock lease is renewed during work; the UI opens user-driven
  battery settings guidance. Force stop, OS/OEM killing, power loss and OS foreground
  time limits cannot be defeated. Reopen and tap **Resume** after interruption; this is
  not a claim of automatic continuation while force-stopped.
- Fast mode disables token timing and repeated temperature fallback; its timing and
  recognition quality can be lower than precise mode on difficult audio. Both modes
  remain same-language transcription, never translation.
- No feature-film-in-seconds promise on a phone. See
  [repository research and implementation tradeoffs](mobile/PERFORMANCE_RESEARCH.md).
- The original manufacturer's smart-selection null-Layout crash was not reproduced on
  their exact physical device. The v3.2 workaround remains and its guards are retested;
  it is not a promise that every Android crash is fixed.

## Companion/static tests

- [Backend/static workflow](https://github.com/s1po0/Video-/actions/runs/47127616521): **success**, same source revision, with ffmpeg.
- Local sandbox: **56 passed, 1 skipped** (ffmpeg integration skipped because system
  ffmpeg is absent). Java syntax/resources and existing safety contracts included;
  Python server speech engines are mocked, not on-device tests.
- Native-checker synthetic checks: accept optimized commands, reject a trailing `-O0`.
- `git diff --check`: passed.

## Distribution / previous release

Artifacts require GitHub repository access/login and expire under retention settings.
The sandbox cannot follow GitHub's external artifact-storage redirect; the APK is at the
GitHub link rather than attached locally. No APKs/models are committed.

Development signing certificates can differ between CI builds. Try updating first. If
Android rejects a signature mismatch, export important captions before uninstall/reinstall;
uninstalling removes private captions/checkpoints/models. Reset instead preserves models,
original media and already exported files. Stock Whisper still does not support Kurdish.

Previous v3.2 verification: [run 47119996179](https://github.com/s1po0/Video-/actions/runs/47119996179),
source `7d4a4aa2cf46b36738df760b6664879ffff96968`, five instrumentation tests per emulator.
