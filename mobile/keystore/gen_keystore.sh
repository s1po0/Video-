#!/usr/bin/env bash
# Generate a private owner key. keytool prompts locally; no default password.
set -euo pipefail
umask 077
OUT="${1:-$HOME/.android/autosubtitle-release.keystore}"
mkdir -p "$(dirname "$OUT")"
if [ -e "$OUT" ]; then
    echo "Refusing to overwrite an existing signing key: $OUT" >&2
    exit 1
fi
keytool -genkeypair -v -keystore "$OUT" -alias autosubtitle \
    -keyalg RSA -keysize 2048 -validity 10000 -storetype PKCS12 \
    -dname "CN=autosubtitle-release, O=AutoSubtitle, C=IQ"
echo "Private signing key created. Back it up securely; do not commit it."
