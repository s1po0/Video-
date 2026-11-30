#!/bin/sh
# Generate a PKCS12 release keystore for signing the APK.
# WARNING: keep this keystore + password safe. If you lose them, you cannot
# update the APK on phones that already have it installed (Android requires
# the same signing key for updates).

set -e
cd "$(dirname "$0")"

KS_PASS="${KS_PASS:-autosub}"
KEY_ALIAS="${KEY_ALIAS:-autosubtitle}"

openssl req -x509 -newkey rsa:2048 \
    -keyout key.pem -out cert.pem \
    -days 3650 -nodes \
    -subj "/C=IQ/O=AutoSubtitle/CN=autosubtitle-release" 2>/dev/null

openssl pkcs12 -export \
    -out keystore.p12 \
    -inkey key.pem -in cert.pem \
    -name "$KEY_ALIAS" -passout pass:"$KS_PASS"

rm -f key.pem cert.pem
sha256sum keystore.p12 > keystore.p12.sha256

echo "Keystore created: keystore.p12 (password: $KS_PASS, alias: $KEY_ALIAS)"
