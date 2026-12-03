# Auto Subtitle 3.5 — Standalone Android

This version **does not require a server**. The app downloads the official multilingual
Whisper `base` (142 MiB, recommended) or `tiny` (75 MiB, faster) model once, then processes
your video/audio entirely on the phone with whisper.cpp. No API key, account or media
upload. After a verified model is installed, recognition, preview and export work offline.

## Phone requirements / usage

- Android **8.0+**, **64-bit ARM** phone (or x86_64 emulator).
- Free storage for the model plus temporary download and outputs. At least 220 MB free
  before preparing Base; several GB of RAM recommended. The app refuses inference when
  free RAM is critically low; try Tiny if Base is too heavy.
- Select Base/Tiny, tap Prepare or Generate, and consent to the one-time HTTPS download
  from Hugging Face. Wi-Fi recommended. Incomplete downloads resume on retry. Cancellation
  keeps the partial download; clearing app storage removes it and the models.
- If that host is unreachable, download the matching official `ggml-base.bin` or
  `ggml-tiny.bin` yourself and choose **Import .bin**. Import/download checks the pinned
  upstream checksum before marking a model ready. A different/fine-tuned model is not
  silently accepted.
- Choose a video or audio document, choose its **spoken** language (or Auto), then Generate.
  The source file is read in place; it is not copied wholesale or uploaded.
- Processing runs as a foreground service with a progress notification and Cancel action.
  Keep the phone charged for long films. CPU inference can be slower than real time,
  consume battery and warm the phone. Android/manufacturer power limits can interrupt it;
  use the new background/battery settings guide to allow unrestricted background use.
  Home/navigation does not cancel the service. After process death/Force stop, open the
  app and tap **Resume** to continue the last durable audio checkpoint, rather than
  restarting the whole film. The current unfinished window may need to run again.
- Tap a caption to preview the original local file at that time. Toggle CC or use normal
  media controls. Preview requires the source file and its document permission to remain
  available and a codec supported by Android.
- Save **SRT, VTT or JSON** through the system document picker into Downloads or another
  user-selected provider. No broad storage permission is requested.

The interface is Sorani, but the bundled stock Whisper models do **not** support Kurdish
speech (`ckb`, `kmr`, `ku`). English, Arabic, Persian, Turkish and other listed supported
languages can be transcribed in the original language. No translation or synthetic/demo
captions. Accuracy depends on language, noise and model; review the output.

## Reset and status-copy safety

Tap **Reset**, confirm, and the selected file, progress, generated private caption results,
play/download buttons and saved result pointers are cleared. Already exported files,
the original media, downloaded models and language/model preferences are retained. Stop
an active job with Cancel first; Reset is disabled while starting/processing. Result-read
and export callbacks from the old session are invalidated so they cannot repopulate it.

Live status and playback caption text are deliberately **not text-selectable** and use
`TextClassifier.NO_OP`. This avoids the Android smart-selection animation's null-Layout
path seen in the reported crash. Use **Copy status** to copy an immutable message snapshot
without selection handles. Reset hides that button as well. This workaround is tested on
Android 10/15 emulators; the original manufacturer's exact failure has not been reproduced
on the user's physical device.

## Implementation

Android MediaExtractor/MediaCodec decode the first audio track. Streaming mono resampling
to 16 kHz feeds bounded 20/30-second windows with a 1-second overlap to a single native CPU
worker. **Turbo is enabled by default for new jobs**: 20-second windows with 1-second
overlap, audio context sized to input duration with padding/alignment, no token alignment
and no repeated temperature fallback. This is an explicit speed/quality tradeoff requested
by the user; difficult dialogue can lose words or have more errors. It does not improve
Tiny's model capacity. Turn Turbo off for balanced 30-second windows, full context and
upstream temperature recovery; optional precise timing is available only in balanced mode.
Old checkpoints without a Turbo flag remain balanced. Resume preserves the saved profile,
so start a new job to change modes. Existing verified model files need no replacement.
Base + Turbo is recommended to try for speed/accuracy; Tiny + Turbo prioritizes speed.
Select a known spoken language explicitly. Segments are clamped onto the original timeline
and overlaps removed. Silence is not replaced with canned text. Caption JSON/SRT/VTT are saved in
private app storage; the latest result is restored on reopen. Process death is recorded as
an interruption. Each completed window is checkpointed atomically, including prior
cues and selected model/language/mode. Resume is explicit (never a hidden retry/upload).
New-job replacement asks for confirmation; Reset clears checkpoints too. Persistable
URI grants depend on the source provider; a revoked/deleted source must be selected again.

Debug APK inference kernels are now explicitly optimized with `-O3` for **C and C++**.
The build checks actual CMake compile commands for both shipped ABIs (not AGP's
flag-stripped IDE tooling database); both Debug and RelWithDebInfo are covered.
A separate complete FP16 engine is packaged for ARM64. A baseline native probe reads
kernel HWCAP, requiring both scalar FPHP and SIMD ASIMDHP before loading it. Only the
selected engine is loaded; legacy ARM64 and x86_64 keep the portable engine. No dotprod,
SVE or i8mm requirement is introduced. Engine identity is shown with performance data.
The Copy performance button includes phone model, Android/ABI and last completed timing.
Measured RTF/approximate
ETA appears after completed windows; no ARM-phone speedup factor has been established.
Native ARM Linux CI compares the actual production JNI engines using 44 seconds of
repeated known speech, two threads, one warmup and median of three recognition trials.
FP16 balanced/Turbo: Tiny 3.482/1.800 seconds; Base 8.407/3.766 seconds. These exclude
model loading, Android decoding/export and are **not S23 Ultra or feature-film benchmarks**.
The app remains entirely local. Q5/I8MM experiments were not faster in this comparison
and are not packaged/defaulted merely because the phone supports them.
No promise of a feature film in seconds on a phone. For repository comparisons and
tradeoffs see [PERFORMANCE_RESEARCH.md](PERFORMANCE_RESEARCH.md).

Native source: whisper.cpp **v1.8.3**, commit
`2eeeba56e9edd762b4b38467bab96c2517163158`, archive SHA-256 pinned in CMake.
CPU-only, portable ARM64/x86_64 builds. Models are **not** bundled in the APK. The only
application HTTP client is the model downloader; playback uses the local document URI.
See THIRD_PARTY_NOTICES.md and WHISPER-LICENSE.

## Build

JDK 17, Android SDK 34, NDK 27.2.12479018, CMake 3.22.1, Gradle 8.2:

```bash
cd mobile
./gradlew assembleDebug lintDebug testDebugUnitTest
# app/build/outputs/apk/debug/app-debug.apk
```

First build requires network access to Gradle, Google/Maven and pinned GitHub native
source. The **Android APK** workflow builds/lints/unit-tests, uploads the installable debug
APK, and runs an emulator test with an actual Tiny model and known spoken recording.
The emulator is taken offline before recognition; no mocked engine in that test.
A configured workflow is not a successful test: check its actual run status.

For an owner-signed release, create a **private** key using
`bash mobile/keystore/gen_keystore.sh`, copy `mobile/signing.properties.example` to the
ignored `mobile/signing.properties`, fill it locally and run `bash mobile/build_apk.sh`.
Never use the old exposed development key from Git history. Debug APKs are for testing;
changing signing keys may require uninstalling an older installation (export data first).
Uninstalling clears cached models and private captions; models must then be downloaded/imported
again. Reset is different: it keeps the models.

## Limitations / privacy

- No speaker diarization, translation, editable caption timeline or burned-video export in
  the standalone Android UI. Its deliverables are sidecar SRT/VTT/JSON and local preview.
- Android codec/container support varies. MP4/H.264/AAC, MP3 and WAV are safest; unsupported
  audio produces an error, not a sample transcript. First audio track is selected.
- Fixed window boundaries and long-segment splits can still affect timing/words; test your
  recordings. Multilingual/quiet/noisy speech can produce recognition errors/hallucinations.
- Model source uses HTTPS and official upstream **legacy SHA-1** checksums. Source code
  uses a pinned SHA-256. Checksums are integrity checks, not a promise of recognition quality.
- Models, partial downloads, caption results and selected document permissions remain in
  private app storage until cleared/uninstalled. Exported files remain where you save them.
  Android cloud backup is disabled. No telemetry/analytics is implemented.
- Choosing a cloud document provider for input/export may itself use the network; the
  application never uploads media to a transcription server.
