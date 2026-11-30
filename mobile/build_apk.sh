#!/usr/bin/env bash
#
# Build and SIGN the release APK with YOUR key.
#
# Your keystore and passwords are read from mobile/signing.properties (gitignored)
# and stay on your machine. They are never committed to GitHub.
#
# Usage:
#   1) cp mobile/signing.properties.example mobile/signing.properties
#   2) edit mobile/signing.properties with your keystore path + passwords
#   3) bash mobile/build_apk.sh
#
set -euo pipefail

cd "$(dirname "$0")"

if [ ! -f signing.properties ]; then
    echo "ERROR: mobile/signing.properties not found."
    echo "Copy mobile/signing.properties.example to mobile/signing.properties"
    echo "and fill in your own keystore details."
    exit 1
fi

echo ">> Building + signing release APK (using signing.properties)..."
./gradlew assembleRelease --no-daemon

APK="app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$APK" ]; then
    echo "ERROR: APK not found at $APK"
    exit 1
fi

echo ">> Signed APK ready: $APK"
echo ">> Size: $(du -h "$APK" | cut -f1)"
echo ">> Copy it to your phone and install."
