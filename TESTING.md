# Verification and acceptance — standalone Android 3.5

## Automated checks

```bash
python -m venv .venv
. .venv/bin/activate
pip install -r requirements-dev.txt
python -m pytest -q
# Install system ffmpeg to include companion-backend integration tests.
cd mobile
./gradlew assembleDebug lintDebug testDebugUnitTest assembleDebugAndroidTest
```

Python tests check the optional server and SDK-independent Java syntax/resources/source
contracts. They mock server speech engines and are **not** on-device recognition tests.
JVM tests cover streaming resampling, bounded overlapping windows, timestamp carry,
Unicode line wrapping and overlap de-duplication. Lint and compilation are separate checks.

## Real-model Android instrumentation test

`LocalRecognitionTest` is intentionally not a mock. The Android APK workflow:

1. Builds the native JNI library for ARM64 and x86_64 from pinned whisper.cpp source.
2. Includes the pinned upstream JFK recording in the **test APK only**.
3. Downloads the actual multilingual Tiny model and verifies the official checksum.
4. Boots an Android 10 x86_64 emulator, installs app/test APKs and stages the model.
5. Turns off emulator Wi-Fi and mobile data **before** recognition.
6. Imports/verifies the model through `ModelFiles`, decodes the real recording using
   Android MediaExtractor/MediaCodec, resamples/windows it and calls native Whisper.
7. Asserts the actual recognized English contains `ask` and `country`, verifies cue
   ordering, writes SRT/VTT/JSON, reads them back and checks `uploaded=false`.
8. Verifies the native cancellation path. The instrumentation report must say `OK`;
   the `adb` process exit code alone is not treated as proof of test success.

The same suite now runs on Android 10 (API 29) and Android 15 (API 35). Additional
instrumentation tests click the real Reset/confirmation UI, verify empty state after
Activity recreation, preserve model/original/export sentinels, reject reset during an
active job, check readable button text and non-duplicated completion messages, stress
changing display-only status text, and copy a status snapshot without text selection.

This tests one known recording/model on those emulator configurations, **not** general accuracy,
ARM-phone performance, OEM overnight/screen-off policies, or all Android codec implementations.

The v3.3 suite additionally verifies actual native Debug compile commands include `-O3`
for C and C++ kernels on both ABIs; atomic checkpoint round-trip/reset; the Android audio
decoder seeking/trimming to 5 seconds; real fast-mode Tiny recognition after going Home
and destroying the Activity; partial-checkpoint continuation preserving previous cues;
and completed-checkpoint export. These are targeted lifecycle/recovery tests, not an
arbitrary process-kill/OEM survival guarantee. See `mobile/PERFORMANCE_RESEARCH.md`.
The v3.4 native ARM64 Linux job builds the same JNI code for portable and FP16 engines,
uses the production kernel-capability dispatcher in separate JVMs, verifies actual
Tiny/Base speech recognition and benchmarks identical audio/threads/warmup/trials. Two
additional JVM tests reject scalar-only/vector-only/absent FP16 masks and verify the
portable override. APK checks require the probe and portable engines in both ABIs and
the FP16 engine in ARM64 only. Compile-command checks reject ISA leakage into fallback.
These complement Android emulator tests, not physical ARM-phone acceptance.

A configured test is not a passing test: see VERIFICATION.md for completed run results.

The v3.5 suite also checks 20-second Turbo window bounds, overlap and original timeline;
checkpoint profile round-trip; and real service
recognition in the default Turbo profile. Legacy checkpoints default to balanced by
implementation. ARM benchmarks compare balanced/Turbo with
identical 44-second repeated audio and three measured trials. Assertions verify known
words/ordered segments, **not** a multilingual WER/CER or film-quality guarantee.

## Required manual phone acceptance

- [ ] Install on an actual ARM64 Android 8+ phone, and a recent Android version.
- [ ] If an earlier debug APK has a different signing certificate, export important
      data, uninstall it, then install this build. Do not confuse signature mismatch
      with recognition failure.
- [ ] Prepare Base/Tiny only after the download-size/mobile-data confirmation.
- [ ] Interrupt a download, retry and check resumption; cancel promptly. Corrupt or
      wrong-model imports fail integrity checking and never get marked ready.
- [ ] Test manual `.bin` import when the model host is unavailable.
- [ ] Enable airplane mode after a verified model is installed; generate, preview
      and export captions without any server/account/Internet connection.
- [ ] Choose MP4/AAC, MP3 and WAV documents from Downloads and a document provider.
      Unsupported containers/codecs or missing audio produce an error, not sample text.
- [ ] Test English/Arabic/Persian/Turkish with a reference transcript. Confirm same
      language and no translation. Evaluate actual word errors and timings, including
      every 29-second window boundary. Try Base versus Tiny.
- [ ] Silence/music/noisy/quiet speech is never replaced by demonstration captions.
      Review actual model hallucinations/errors; no universal accuracy guarantee.
- [ ] On the user's S23 Ultra, compare the same actual English/Chinese/Japanese film
      in balanced and Turbo, including full-film heat/battery, caption errors and RTF.
      Toggle Turbo off for accuracy; restart a job to change the saved profile.
- [ ] Verify `ARM NEON FP16` appears on a capable phone and `portable CPU` on legacy
      devices. Copy performance information and compare the same video/model/language
      across versions, including quality on English/Chinese/Japanese film dialogue.
- [ ] A long recording stays responsive with bounded audio memory and recycled rows;
      measure speed, RAM, heat and battery. Stop if the phone becomes too hot.
- [ ] Notification/progress and Cancel work while backgrounded. Rotate, resume, lock
      screen and deny notification permission on Android 13+; no crash or duplicate job.
- [ ] Kill/restart the app mid-job: it reports interruption, not a fake completion or
      silent automatic restart. Tap Resume to retain prior completed windows; only the
      interrupted window may run again. Confirm Reset clears the checkpoint, while a
      new Generate asks before replacing it. Test revoked document access errors.
- [ ] Completed captions reload on reopening. Tap-to-seek, play/pause, CC and paused
      seeks work on the original local file. Revoked/deleted-source access fails clearly.
- [ ] Save SRT/VTT/JSON with the document picker, cancel/save again, and open exported
      UTF-8/timestamped files in another app.
- [ ] Confirm no source-media HTTP requests, analytics or server configuration. A cloud
      document provider may itself use the network, independently of this app.
- [ ] Review Kurdish RTL UI, mixed-script captions and accessibility at large font sizes.

## Before production distribution

Use a private owner release-signing key, not a random debug certificate or the previously
exposed historical key. Review thermal/performance behavior on representative phones,
Android version/foreground-service limits, model-host availability, storage management,
privacy disclosures and model accuracy. See mobile/README.md for current limitations.


## Persistent release signing (3.5.1)

Run `.venv/bin/python -m pytest tests/test_release_signing.py -q` for public-policy
tests: strict Base64, owner-only temporary file/no overwrite, explicit bootstrap,
pinned-certificate mismatch, revoked historical certificate, and isolated workflow.
The Android workflow must also pass `sign-release` and `release-update-smoke`.
Check `autosubtitle-signed-apk` public certificate/checksum/report and
`release-update-verification` for data-preserving `adb install -r` evidence.
Never put private keystores/passwords into test fixtures. See mobile/SIGNING.md.
