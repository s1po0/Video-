#!/usr/bin/env python3
"""Generate an Android release-signing PKCS12 keystore (no Java needed).

Produces a standard PKCS12 keystore that Java/Gradle can load for signing.
Password is passed on the command line, never hardcoded.

Usage:
    python3 mobile/keystore/gen_keystore_py.py <password> [alias] [out_file]

Example:
    python3 mobile/keystore/gen_keystore_py.py "my-secret" autosubtitle mobile/keystore/mykeystore.p12
"""
import base64
import os
from pathlib import Path
import sys
from datetime import datetime, timedelta, timezone

from cryptography import x509
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import (
    BestAvailableEncryption,
    pkcs12,
)
from cryptography.x509.oid import NameOID


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    password = sys.argv[1]
    alias = sys.argv[2] if len(sys.argv) > 2 else "autosubtitle"
    out_file = sys.argv[3] if len(sys.argv) > 3 else "mobile/keystore/mykeystore.p12"

    # Fail closed: never overwrite a key or leave signing material world-readable.
    os.umask(0o077)
    Path(out_file).parent.mkdir(parents=True, exist_ok=True)
    if Path(out_file).exists() or Path(out_file).with_suffix(".b64").exists():
        raise SystemExit("Refusing to overwrite an existing signing key or backup.")
    if len(password) < 12:
        raise SystemExit("Use a unique password of at least 12 characters.")

    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)

    name = x509.Name([
        x509.NameAttribute(NameOID.COUNTRY_NAME, "IQ"),
        x509.NameAttribute(NameOID.ORGANIZATION_NAME, "AutoSubtitle"),
        x509.NameAttribute(NameOID.COMMON_NAME, "autosubtitle-release"),
    ])
    now = datetime.now(timezone.utc)
    cert = (
        x509.CertificateBuilder()
        .subject_name(name)
        .issuer_name(name)
        .public_key(key.public_key())
        .serial_number(x509.random_serial_number())
        .not_valid_before(now - timedelta(days=1))
        .not_valid_after(now + timedelta(days=36500))
        .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
        .sign(key, hashes.SHA256())
    )

    p12 = pkcs12.serialize_key_and_certificates(
        alias.encode(),
        key,
        cert,
        None,
        BestAvailableEncryption(password.encode()),
    )

    with open(out_file, "wb") as f:
        f.write(p12)

    b64 = base64.b64encode(p12).decode()
    b64_file = out_file.rsplit(".", 1)[0] + ".b64"
    with open(b64_file, "w") as f:
        f.write(b64)

    print("=== KEYSTORE GENERATED ===")
    print(f"file      : {out_file}")
    print(f"size      : {len(p12)} bytes")
    print(f"alias     : {alias}")
    print(f"password  : (from argument)")
    print(f"base64    : {b64_file}  ({len(b64)} chars)")


if __name__ == "__main__":
    main()
