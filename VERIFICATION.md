# Verification record — 2026-12-03 — standalone Android 3.4

Verified application revision: `fcc8fefea589f150952687d957fce5e350289183`, branch
`arena/ff8c4d60-video`, versionName **3.4**, versionCode **8**.

[Successful build, ARM benchmark and both Android test jobs](https://github.com/s1po0/Video-/actions/runs/47149353138)

## Installable APK / build evidence

- [Debug APK ZIP](https://github.com/s1po0/Video-/actions/runs/47149353138/artifacts/15747029394):
  `autosubtitle-debug-apk`, containing `app-debug.apk`, 8,133,715 bytes compressed.
- Build job `144406252132`: **success**. `assembleDebug lintDebug testDebugUnitTest
  assembleRelease assembleDebugAndroidTest` passed. Eight JVM tests include two new CPU
  dispatch policy tests: absent/scalar-only/vector-only FP16 is rejected; both capabilities
  are required; explicit portable override cannot enable unsupported instructions.
- Actual CMake compile commands checked for both Debug/RelWithDebInfo and shipped ABIs:
  selected C/C++ engine kernels end in `-O3`; only isolated ARM FP16 targets receive
  `-march=armv8-a+fp16`; baseline CPU probe has no optional ISA flags.
- APK contents checked: probe and portable engine present in ARM64 and x86_64, independent
  FP16 engine present only in ARM64. Both ABIs retain portable compatibility, Android 8+.
- [Lint report](https://github.com/s1po0/Video-/actions/runs/47149353138/artifacts/15748574061).
  The separate unsigned release is not installable without private owner signing.

## Measured native ARM64 Linux comparison — not a phone benchmark

Job `144406252844`: **success**. Same production Java bridge and JNI sources, Linux ARM64
runner, official checksum-verified Tiny/Base, 11.000-second pinned JFK audio, language en,
two threads, one warmup and median of three measured trials. Each engine runs in a
separate JVM, using the production HWCAP dispatcher; fallback when FP16 is expected fails
the test. Both models/engines must recognize `ask` and `country` with valid ordered segments.

| Model | Portable median | FP16 median | Portable RTF | FP16 RTF |
|---|---:|---:|---:|---:|
| Tiny | 3.652 s | 1.055 s | 0.332 | 0.096 |
| Base | 8.409 s | 2.194 s | 0.764 | 0.199 |

Tiny: 3.46x portable/FP16; Base: 3.83x. In this comparison only, FP16 Base was faster than
portable Tiny. These are native recognition timings, excluding model loading, Android
media decoding/export and phone thermal limits. They **do not establish a speedup on the
user's phone, full-film latency or general recognition accuracy**. No Chinese/Japanese
WER/CER benchmark was run; those languages are supported but still need film evaluation.

[ARM logs/results](https://github.com/s1po0/Video-/actions/runs/47149353138/artifacts/15748032696).
Benchmark numbers also appear as notices in the job check, not only in external log storage.

## Real-model Android instrumentation

All **eight tests passed on each emulator**, networking disabled before tests:

- API29 AOSP x86_64, job `144409401270`: [report](https://github.com/s1po0/Video-/actions/runs/47149353138/artifacts/15747933779).
- API35 Google APIs x86_64, job `144409401475`: [report](https://github.com/s1po0/Video-/actions/runs/47149353138/artifacts/15749990234).

Coverage:
1. Real Tiny import/checksum, Android decoder/resampling, precise JNI speech recognition,
   known words, ordered cues, SRT/VTT/JSON, `uploaded=false`, native cancellation.
2. Segment-timed foreground-service recognition after going Home and destroying the
   Activity; partial checkpoint resume at 5 seconds preserving existing cues and decoding
   the remaining speech; completed checkpoint restoration/export.
3. Atomic checkpoint round-trip and reset deletion.
4. Actual Android decoder seek/trim to 5 seconds, not re-decoding the entire source.
5. Real Reset UI/confirmation, private results/pointers/selection cleared, model/source/
   user-export sentinels and language/model preferences preserved, Activity recreation.
6. Active-job reset disabled/rejected.
7. Repeated changing status/layout/long-clicks cannot trigger unsafe smart selection.
8. Copy status snapshots without selection and hides in idle/reset.

These exercise the portable dispatch path on Android and real FP16 recognition on Linux
ARM. They are **not** execution of the ARM64 Android DSO on a physical phone.

## Runtime changes and boundaries

- No server is used; no media upload or translation added. CPU feature probing is a small
  baseline native library. Only load the FP16 engine if kernel HWCAP reports **both**
  scalar FPHP and SIMD ASIMDHP; older hardware keeps the portable engine.
- Restored upstream temperature fallback in both timing profiles. v3.3 fast mode disabled
  it, which could worsen difficult film speech. Timing selection now controls token
  alignment, not whether quality recovery is attempted. Tiny's model limitations remain;
  Base is recommended for accuracy, but neither is claimed universally accurate.
- Engine identity, completed processing timing/RTF and a Copy performance/device report
  support phone-specific follow-up. Export-only restoration is not zero-RTF recognition.
- Existing foreground dataSync service, renewable bounded partial wake-lock, checkpoints,
  explicit Resume and battery-settings guide remain. Force stop/OEM killing/power loss/
  OS time limits cannot be defeated; reopen and Resume after interruption.
- No arbitrary hard process death mid-fsync, overnight screen-off/OEM survival, thermal
  or physical ARM phone acceptance test was performed. Source access must remain valid.
- The original manufacturer's smart-selection crash was not reproduced on that exact
  physical device. The selection-avoidance workaround and its regression tests remain.

## Companion/static checks and distribution

- [Backend/static workflow](https://github.com/s1po0/Video-/actions/runs/47149353139): **success**, same source revision.
- Local Python checks: **56 passed, 1 skipped** (system ffmpeg absent locally). Python
  server speech engines are mocked; these do not replace the real-model JNI tests.
- `git diff --check`: passed.

Artifacts require repository access/login and expire under retention policy. External
artifact storage cannot be followed from this sandbox; use the GitHub link. No model
weights or APKs are committed. This remains a development-signed test build. Try updating
first; if signatures differ, export important captions before uninstalling. Uninstalling
removes private captions/checkpoints/models; Reset preserves models/originals/user exports.

Previous v3.3: [run 47127616649](https://github.com/s1po0/Video-/actions/runs/47127616649),
source `6b1bd5967a92a3ff979d3b188dd9906e4f5618ca`.
See [research/tradeoffs](mobile/PERFORMANCE_RESEARCH.md) and [manual acceptance](TESTING.md).
