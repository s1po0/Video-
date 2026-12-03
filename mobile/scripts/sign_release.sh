#!/usr/bin/env bash
# Secrets are passed only via the signing step environment, never command arguments.
set -euo pipefail
umask 077
: "${KS_PASSWORD:?KS_PASSWORD repository secret is required}"
: "${KS_KEYSTORE_B64:?KS_KEYSTORE_B64 repository secret is required}"
SCRIPT_DIR="$(cd -- "$(dirname -- "$0")" && pwd)"
INPUT="${1:?unsigned APK path required}"
OUTPUT="${2:?public output directory required}"
SDK="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
APKSIGNER="$SDK/build-tools/34.0.0/apksigner"
SIGNING_DIR="$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/autosubtitle-signing.XXXXXX")"
trap 'rm -rf -- "$SIGNING_DIR"' EXIT
python3 "$SCRIPT_DIR/release_signing.py" decode "$SIGNING_DIR/owner.keystore"
unset KS_KEYSTORE_B64
java "$SCRIPT_DIR/InspectSigningKey.java" "$SIGNING_DIR/owner.keystore" "$SIGNING_DIR/certificate.txt" "$SIGNING_DIR/type.txt"
mkdir -p "$OUTPUT"
python3 "$SCRIPT_DIR/release_signing.py" verify "$SIGNING_DIR/certificate.txt" "$SCRIPT_DIR/../signing-certificate.sha256" "$OUTPUT/certificate-sha256.txt"
"$APKSIGNER" sign --ks "$SIGNING_DIR/owner.keystore" --ks-type "$(cat "$SIGNING_DIR/type.txt")" \
    --ks-pass env:KS_PASSWORD --key-pass env:KS_PASSWORD --v4-signing-enabled false \
    --out "$OUTPUT/autosubtitle-release.apk" "$INPUT"
"$APKSIGNER" verify --verbose --print-certs "$OUTPUT/autosubtitle-release.apk" > "$OUTPUT/signing-report.txt"
python3 - "$OUTPUT" <<'PY'
import hashlib, pathlib, re, sys
out = pathlib.Path(sys.argv[1])
actual = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)$', (out / 'signing-report.txt').read_text(), re.M)
expected = (out / 'certificate-sha256.txt').read_text().strip()
if len(actual) != 1 or actual[0].lower() != expected:
    raise SystemExit('::error::Signed APK certificate does not match the validated owner key.')
(out / 'apk-sha256.txt').write_text(hashlib.sha256((out / 'autosubtitle-release.apk').read_bytes()).hexdigest() + '  autosubtitle-release.apk\n')
print('::notice::Owner-signed APK verified; no debug-key fallback was used.')
PY
