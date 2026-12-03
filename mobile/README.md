# Auto Subtitle — Native Android

ڕووکاری ئەندرۆید بۆ دروستکردنی ژێرنووس بە هەمان زمانی ڤیدیۆ، بێ وەرگێڕان.

**This is a client/server app, not an offline speech model.** The Python/Whisper/ffmpeg backend runs on your PC/server; Android selects/uploads media, polls progress, previews captions and exports files. The interface is Kurdish Sorani, but stock Whisper **does not support Kurdish speech**. English, Arabic, Persian, Turkish and other supported languages are available.

## Download the built test APK

[Download autosubtitle-debug-apk](https://github.com/s1po0/Video-/actions/runs/47097305271/artifacts/15713127696)

The ZIP contains **app-debug.apk**, version 2.1 (Android 7.0+). Unzip and install that file. GitHub login/repository access may be required. Built from revision `b81eb34`; [Gradle build and Android lint succeeded](https://github.com/s1po0/Video-/actions/runs/47097305271). This is a development-signed test build, not an owner-signed production release, and has not yet been smoke-tested on a device. The Python speech server is still required.

## Build an installable test APK

Requirements: JDK 17, Android SDK (platform 34/build tools), network access to Google's Android and Maven repositories, and Gradle's distribution server on first build.

### Android Studio

1. Open the `mobile/` directory in Android Studio.
2. Let SDK installation and Gradle sync complete.
3. Build the **debug** APK or Run on an Android 7.0+ device/emulator.

### Terminal

```bash
cd mobile
# Set ANDROID_HOME to your SDK directory, or configure local.properties.
./gradlew assembleDebug lintDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on a test device, or:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`gradlew` is executable in Git. If your checkout lost that permission, run `chmod +x gradlew`.

### CI

The **Android APK** GitHub Actions workflow runs on mobile-related pushes to `main`/`arena/**`, pull requests and manual dispatch. It builds/lints debug and builds unsigned release, then uploads:

- `autosubtitle-debug-apk`: installable for testing.
- `autosubtitle-unsigned-release`: **not installable until signed by the owner**.
- `android-lint`: report.

It does not publish releases or distribute a publicly known signing key. Download artifacts only from a successful run of the revision you intend to test. A debug APK uses a development certificate; don't use it for production or assume it updates a previously signed release.

## Connect to the server

Follow the root [README](../README.md) to install/start Flask, faster-whisper and ffmpeg. On the phone:

1. Enter your server's full HTTP/HTTPS address. Use the PC's LAN IP when on the same Wi-Fi. For the Android emulator, `http://10.0.2.2:5000` reaches the host machine.
2. Tap the connection check. First recognition may still need to download model weights.
3. Choose video/audio; choose the **spoken** language or auto-detection, model and output format.
4. Generate. Keep the app open during upload. After the server accepts the job, processing is server-side; reopening the app resumes checking.
5. Tap a caption to open playback at that timestamp. Tap CC to toggle captions; normal playback controls are available.
6. Save SRT/VTT/JSON through the Android document picker. Choose Downloads, Drive or another document provider. No broad storage permission is required.

The selected server and the server attached to a job are stored separately: changing the input address does not silently redirect an existing result's downloads/playback.

## Private release signing

The old committed key is publicly exposed and must not be used. A new owner key won't normally update an APK signed with the old key; uninstall/reinstall may be necessary. Back up/export important data first.

```bash
# JDK keytool prompts for a new password locally; don't paste it into chat.
bash mobile/keystore/gen_keystore.sh
# Default key path: ~/.android/autosubtitle-release.keystore
cp mobile/signing.properties.example mobile/signing.properties
# Edit the ignored file locally with your absolute key path, alias and passwords.
bash mobile/build_apk.sh
```

Signed release: `mobile/app/build/outputs/apk/release/app-release.apk`.

Without `mobile/signing.properties`, `assembleRelease` produces an **unsigned** release. `assembleDebug` remains installable. Keep key/password backups private; never commit signing properties, `.p12`, `.jks`, `.keystore` or base64 copies. Removing a key from the latest commit does not remove it from Git history.

## Limitations and QA

- Full server requirements, privacy/retention and queue limitations are in the root README.
- No automatic background/resumable uploads, no offline on-phone recognition, no translation.
- Preview depends on the phone's codecs and a reachable original server. Use MP4/H.264/AAC for widest compatibility.
- Completed caption JSON is local, but playable media and downloadable outputs remain on the server.
- Device/emulator smoke tests are listed in [TESTING.md](../TESTING.md). Static Java/resource tests are not a successful APK build or device test.
