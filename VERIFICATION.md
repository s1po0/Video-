# Persistent signing verification — 3.5.1 (versionCode 10)

Final verified source `4193252` (owner certificate pinned, bootstrap disabled),
same application ID and v3.5 caption engine.
[Run 47167044570](https://github.com/s1po0/Video-/actions/runs/47167044570):
**all six jobs passed**: build, ARM native benchmark, offline API29, offline API35,
owner signing, release reinstall/data-preservation smoke.

- [Stable signed APK ZIP](https://github.com/s1po0/Video-/actions/runs/47167044570/artifacts/15756911841):
  `autosubtitle-signed-apk`, `autosubtitle-release.apk`, 6,794,580 bytes compressed.
  Use this instead of the development debug APK for persistent updates.
- Signing job `144474088622` used `KS_KEYSTORE_B64` and `KS_PASSWORD`, inferred the
  single private-key entry/type, matched the committed pin, and passed actual
  Android `apksigner` verification. No replacement/debug key was generated.
  The historical exposed key is rejected.
- Public certificate SHA-256, unchanged across both successful signing runs:
  `734e8b30abe1a763c7634d22fc5fdde3028b711ca7bee4195a438d7dfbbf9541`.
  Initial bootstrap was source `4988b30`, [run 47165040412](https://github.com/s1po0/Video-/actions/runs/47165040412),
  signing job `144467729754`. This identity was trusted from the owner-configured
  secrets, not independently compared with a local owner backup. Pin changes must
  never silently authorize a new key.
- API35 release job `144474425013`: actual signed APK installed/launched, then
  reinstalled using `adb install -r`; an app-specific file and granted notification
  permission survived. [Evidence](https://github.com/s1po0/Video-/actions/runs/47167044570/artifacts/15757386150).
  This is same-version reinstall coverage, not a future-version or physical S23 test.
- API29 `144472176706` and API35 `144472176735`: real-model offline tests passed.
- Backend [run 47167044583](https://github.com/s1po0/Video-/actions/runs/47167044583): success.
- Local public-policy tests including fake-tool wrapper cleanup on success/failure,
  explicit pinned-certificate/bootstrap-disabled regression: **65 passed, 1 skipped**;
  `bash -n` and `git diff --check` passed. Fake-tool tests are not real signing tests.
- Old debug installations may still need a **one-time uninstall** to switch keys.
  Export important results before that; no claim of recovering their old private key.

The following record is the earlier v3.5 engine verification, not the new signing channel.

---

# Verification record — 2026-12-03 — standalone Android 3.5 Turbo

Verified app source: `a5a8c7381b4b4b37c01caa8229a496ab8be6e874`, branch
`arena/ff8c4d60-video`, versionName **3.5**, versionCode **9**.

[Successful build, ARM benchmark and both offline Android jobs](https://github.com/s1po0/Video-/actions/runs/47155935382)

## APK / build

- [Installable debug APK ZIP](https://github.com/s1po0/Video-/actions/runs/47155935382/artifacts/15751852659),
  `autosubtitle-debug-apk`, containing `app-debug.apk`, 8,134,122 bytes compressed.
- Build job `144429834502`: **success**. `assembleDebug lintDebug testDebugUnitTest
  assembleRelease assembleDebugAndroidTest` passed.
- **Nine JVM tests**, including CPU capability mask/portable override policy and a new
  44-second PCM test verifying 20-second Turbo bounds, 1-second overlap and unchanged
  original timestamps.
- Actual compiler commands verified: final `-O3` on C/C++ inference kernels for Debug
  and RelWithDebInfo, both ABIs. FP16 flags remain isolated to its ARM variant; bootstrap
  probe and portable engine have no optional FP16 ISA requirement.
- APK checked for probe + portable engine in ARM64/x86_64, FP16 engine in ARM64 only.
  The experimental I8MM engine and Q5 model options are **not** shipped.
- [Lint report](https://github.com/s1po0/Video-/actions/runs/47155935382/artifacts/15749494714).
  Separate unsigned release needs private owner signing before installation.

## Matched native ARM64 comparison — not a physical S23 Ultra test

Job `144429832995`: **success**. Same production Java/JNI, FP16 engine, verified official
Tiny/Base, **44.000 seconds of repeated pinned JFK speech**, language en, two threads,
one warmup and median of three measured trials. Each profile uses its real window policy:
balanced 30 seconds, Turbo 20 seconds, both with 1-second overlap. Expected spoken words
and valid ordered segments are asserted. No fake recognizer/captions.

| Model | Balanced median | Turbo median | Balanced RTF | Turbo RTF |
|---|---:|---:|---:|---:|
| Tiny | 3.482 s | 1.800 s | 0.079 | 0.041 |
| Base | 8.407 s | 3.766 s | 0.191 | 0.086 |

Observed balanced/Turbo: **1.93x Tiny**, **2.23x Base**, in this experiment only.
[ARM result/log artifact](https://github.com/s1po0/Video-/actions/runs/47155935382/artifacts/15751309865).
Numbers are also exposed as notices in the job check.

These times exclude model loading, Android decoding/export, film variability and phone
thermal limits. They are **not the user's S23 Ultra timings**, a feature-film completion
guarantee or a Chinese/Japanese accuracy study. Do not extrapolate old 11-second tests
into an asserted cumulative phone speedup. The app itself never uses this CI server;
recognition remains local on the phone.

## Real-model Android instrumentation

All **eight tests passed on each emulator**, with Wi-Fi/mobile data disabled first:

- API29 AOSP x86_64, job `144432733687`: [report](https://github.com/s1po0/Video-/actions/runs/47155935382/artifacts/15751996603).
- API35 Google APIs x86_64, job `144432733939`: [report](https://github.com/s1po0/Video-/actions/runs/47155935382/artifacts/15751951830).

Coverage retained/extended:
1. Actual Tiny import/checksum, Android decoder/resampling, precise JNI recognition of
   known speech, ordered cues, SRT/VTT/JSON, `uploaded=false`, native cancellation.
2. Default Turbo foreground-service recognition after going Home/Activity destruction;
   partial checkpoint continuation preserving cues, completed checkpoint restoration/export.
3. Atomic checkpoint round-trip/reset, now including Turbo and suppression of incompatible
   precise timing. Legacy checkpoints without a mode field default to balanced by source.
4. Actual Android decoder seek/trim to 5 seconds.
5. Reset UI/confirmation, private results/pointers/selection cleared, model/source/user-export
   sentinels and model/language preferences preserved, Activity recreation.
6. Active-job reset disabled/rejected.
7. Repeated changing status/layout/long-clicks avoid unsafe smart selection.
8. Explicit Copy status snapshot without selection and idle/reset hiding.

Android tests execute the portable engine; Linux ARM tests execute the real FP16 engine.
No physical ARM64 Android DSO/S23 Ultra/overnight thermal acceptance was performed.

## Shipped behavior and quality tradeoff

- Turbo is visible and enabled for new jobs as requested by the user, who accepted a
  speed/accuracy tradeoff. It uses 20-second windows, duration-matched context with a
  padding margin/alignment, no token alignment and no repeated temperature fallback.
- Turbo may omit/misrecognize more words or worsen timing on difficult film dialogue;
  the loss is **not guaranteed small**. Turn it off for balanced full-context decoding,
  recovery fallback and optional precise timing. Base + Turbo is recommended to try;
  Tiny's smaller model capacity remains a limitation.
- Context changes do not speed up the actual audio clock or shorten source timestamps.
  The streaming/window/collector path retains original media timing and bounded memory.
- Checkpoints persist the profile; old jobs remain balanced and Resume keeps their settings.
  Start a new job to change a previous job to Turbo. Existing model files are retained.
- CPU FP16 selection uses kernel HWCAP (both scalar FPHP and SIMD ASIMDHP), never just the
  phone marketing name. No overclocking, thermal-guard bypass, server or media upload.
- Existing foreground service/wake-lock/checkpoints/manual Resume/battery guide remain.
  Force stop, OEM killing, power loss and OS time limits cannot be defeated. Source URI
  access must remain valid. Arbitrary hard process death mid-fsync was not simulated.
- The exact physical-device smart-selection crash was not reproduced; its display-only
  workaround and regression tests remain, not a universal crash guarantee.

## Other checks / rejected experiments / distribution

- [Backend/static workflow](https://github.com/s1po0/Video-/actions/runs/47155935415): **success**.
- Local checks: **56 passed, 1 skipped** (system ffmpeg absent). Python server speech
  engines are mocked; those tests do not replace real-model JNI checks.
- `git diff --check`: passed.
- Q5 and optional I8MM were measured but not faster in these experiments, so rejected for
  this release. Details and exact experimental runs in [research](mobile/PERFORMANCE_RESEARCH.md).

GitHub artifacts require access/login and expire under retention policy. External artifact
storage is not accessible from this sandbox; use the GitHub link. APKs/models are not
committed. This is a development-signed build. Try updating first; if signatures differ,
export important captions before uninstalling. Uninstall clears private models/checkpoints/
results; Reset instead preserves models, original media and user exports.

Previous v3.4: [run 47149353138](https://github.com/s1po0/Video-/actions/runs/47149353138),
source `fcc8fefea589f150952687d957fce5e350289183`. Physical acceptance: [TESTING.md](TESTING.md).
