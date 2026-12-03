# Local caption speed and background work (2026-12-03)

## Repository review

Read upstream source/readmes through GitHub; these are design references, not verified Android benchmarks. No third-party application code was copied.

- [whisper.cpp Android example](https://github.com/ggml-org/whisper.cpp/tree/master/examples/whisper.android): recommends release builds and Tiny/Base. Its optional ARMv8.2 FP16 library needs feature-aware dispatch; unconditional architecture flags can crash older ARM64 devices. This patch retains the portable baseline rather than making an untested hardware requirement.
- [whisper.cpp benchmark](https://github.com/ggml-org/whisper.cpp/tree/master/examples/bench): encoder-only timing on generated input is not whole-film transcription time. Our existing pinned engine is `2eeeba56e9edd762b4b38467bab96c2517163158` (1.8.3); its full params expose token timing and temperature fallback costs.
- [Anti-Vocale](https://github.com/RisorseArtificiali/anti-vocale), especially `InferenceService.kt` and `docs/quality-matrix.md`: foreground work, explicit OEM battery guidance, incremental preservation, per-device calibration, VAD and multiple engines. Its service also uses `START_NOT_STICKY`; changing that constant alone is not a background fix. Desktop model results do not prove phone speed.
- [Scrib](https://github.com/23rd/Scrib): on-device and explicitly configured remote flavors, not silent uploads. Multiple engines require different models/language coverage.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx): Android support, VAD, multiple model families and platform-specific acceleration. Switching engines or enabling an NPU is not a portable toggle; supported languages, model files and providers must be validated.
- [whisper_android](https://github.com/vilassn/whisper_android): alternative TFLite implementation; no comparable measured end-to-end speed found during review.
- [faster-whisper](https://github.com/SYSTRAN/faster-whisper): GPU batching/int8 can be very fast on a server. README's 16-second result uses 13 minutes of audio, large-v2, RTX3070Ti and batch8; it is not a phone or feature-film result and excludes the user's upload cost.

## Implemented in v3.3

1. Explicit `-O3` for **C and C++ Debug inference code**. Previously Gradle specified only `cppFlags -O3`, leaving ggml's C kernels without an explicit `-O3` override. The first compile-command checks showed actual Debug C commands with no optimization flag, while RelWithDebInfo had optimized commands. Overriding the Debug cache variable was insufficient (NDK normal-variable shadowing). Target-level options now append `-O3` directly to ggml-base/ggml/ggml-cpu/whisper and the JNI wrapper, after toolchain flags, across configurations. Normal debug symbols/assertions are retained. CI inspects actual CMake commands for both configurations/ABIs, not just the flag-stripped AGP IDE database. Preserve symbols and portable ABI support; do not set unsafe global ARMv8.2 flags.
2. Default **Fast** decoding: segment timestamps remain enabled; token timestamps/word splitting and repeated temperature fallback are disabled. A visible precise-mode checkbox restores the prior timing/fallback behavior. Same-language transcription stays `translate=false`. The Java caption formatter still wraps lines and bounds cue duration. Fast mode can reduce recognition/timestamp quality on difficult audio; it is not claimed to be equally accurate.
3. Crash-safe `AtomicFile` checkpoint after each completed <=30s audio window, including silence. Stores the local URI, chosen model/mode/language, next overlapping audio timestamp, and generated cues. Explicit **Resume** reopens this checkpoint and seeks/trims to its audio timestamp. The last interrupted window may be redone. Fully processed checkpoints can finish exports without decoding again. Starting a new job asks before replacing a checkpoint; Reset removes it but preserves models/originals/exports. No automatic retry loops, no uploads, no extra full-film PCM copy.
4. Keep the existing foreground `dataSync` service and `stopWithTask=false`. Renew a bounded, non-reference-counted partial wake-lock lease during live work, instead of an unreplenished six-hour lease. Release on completion/cancel/destruction. Explain app battery settings/notification access; opening settings is user-driven and no battery-exemption permission is added.
5. Show measured local real-time factor and approximate ETA after completed windows; thermal throttling and noisy speech make ETA uncertain. In-memory progress remains frequent; journal fsync is throttled to 15 seconds during unchanged transcription stage. Audio checkpoints are independent and saved after **every** completed window.

## Deliberate boundaries

- No promise of a feature film in seconds on a mobile CPU. No phone speedup factor has been measured yet. Emulator timings are regression checks, not ARM-device benchmarks.
- Home/navigation/Activity destruction must not cancel the service. Force stop, power loss, Android task-manager Stop, OEM process killing and future OS foreground-service time limits cannot be defeated. Resume requires opening the app and tapping Resume after interruption. Persistable document grants are requested; if the provider revokes access, reselecting the original file is required.
- Checkpoints are private and durable, not streaming subtitle exports. They may contain recognized speech; Reset removes them. Cancellation preserves the last completed checkpoint for explicit resume.
- Do not add amplitude-based "speech VAD": quiet dialogue is not silence. Existing near-digital-silence filtering remains. A real VAD needs a verified model and multilingual recall/timestamp testing before adoption.
- Do not add an imaginary GPU server or silently upload media. A hosted GPU option needs an actual endpoint, operating budget, authentication, consent, retention policy and whole-pipeline measurements.

## Verification plan

Build/lint/JVM tests and real offline Tiny recognition on Android29/35; checkpoint serialization/reset and actual decoder seek tests; fast foreground-service recognition after going Home and destroying the Activity; completed-checkpoint restoration/export. Existing precise JNI recognition/export/cancel and selection/reset regression tests remain. These do not reproduce every OEM's screen-off/overnight behavior or simulate arbitrary hard process death mid-fsync. A physical ARM phone comparison (same audio/model/settings, cold/warm runs, wall time/RTF, temperature, quality) is still required before publishing speedup claims.

## Completed verification

[Run 47127616649](https://github.com/s1po0/Video-/actions/runs/47127616649), application
revision `6b1bd5967a92a3ff979d3b188dd9906e4f5618ca`: build/lint/six JVM tests,
actual target-level optimization checks for both native configurations/ABIs, and all eight
instrumentation tests on **both API29 and API35 passed**, offline with real Tiny speech
recognition. Includes going Home/Activity destruction and partial/completed checkpoint
continuation. This establishes those regression cases, not an ARM-phone speedup ratio or
survival after force stop. See `../VERIFICATION.md` for artifact links and exact limits.

## v3.4 follow-up: accelerate the kernels, not a smaller/less accurate model

The user clarified their source languages are English, Chinese and Japanese, not Kurdish,
and correctly noted that Base on the same unaccelerated path is slower than Tiny.

- Added a separately compiled ARM64 engine using `-march=armv8-a+fp16` for all its
  pinned CPU engine targets. The portable engine and tiny CPU probe remain baseline.
  Runtime selection reads kernel HWCAP and requires **both** FPHP and ASIMDHP. It does
  not guess capabilities from a phone name or globally raise the minimum ARM ISA.
- The two static target graphs are independent and only the selected complete JNI DSO
  is loaded. Target and upstream directory definitions are preserved. APK packaging and
  actual per-configuration compile commands are checked, including no FP16 in fallback.
- Restored upstream temperature fallback in **both** decoding profiles. v3.3's disabled
  fallback could worsen difficult film dialogue. The timing checkbox now changes token
  alignment only; Tiny's model-capacity limits are not claimed to disappear.
- Completion/copy reports include the selected engine, measured processing time/RTF
  and device identity. Export-only recovery is not reported as zero-RTF recognition.
- Revisited [SenseVoice](https://github.com/FunAudioLLM/SenseVoice): its released Small
  checkpoint covers all three requested languages (also Cantonese/Korean) with a
  non-autoregressive architecture. Its published comparisons are task/hardware-specific,
  not proof on this user's phone. It remains an alternative to evaluate, not a silently
  substituted engine: model/license, Android runtime, VAD and caption timestamps need
  their own validation. No new server, model upload or unverified speed claim was added.

### Measured ARM result

[Run 47149353138](https://github.com/s1po0/Video-/actions/runs/47149353138), source
`fcc8fefea589f150952687d957fce5e350289183`; native ARM64 Linux runner, same production
Java/JNI code and weights, 11.000-second JFK fixture, manual English, two threads,
one warmup followed by the median of three recognition trials, separate JVM per engine:

| Model | Portable CPU (s) | ARM FP16 (s) | Portable/FP16 |
|---|---:|---:|---:|
| Tiny | 3.652 | 1.055 | 3.46x |
| Base | 8.409 | 2.194 | 3.83x |

In this one controlled comparison, FP16 Base was faster than portable Tiny (2.194 vs
3.652 seconds). Both recognized the asserted spoken words with ordered segments. This
is **not a phone benchmark**, WER/CER study, full-film result, or proof of quality on
Chinese/Japanese. Timing excludes model loading, Android decoding/export and thermal
throttling. Tests do not establish an equivalent speedup on every supported phone.

Build/lint/eight JVM tests, both Android29/35 eight-test instrumentation suites, native
FP16/portable real-model benchmark, compiler ISA isolation and APK engine-presence checks
all passed. See `../VERIFICATION.md` for artifacts and remaining acceptance work.
