"""Small fail-closed signing policy. Private material is never printed or committed."""
import base64
import hashlib
import hmac
import os
from pathlib import Path
import re
import sys

# Public identifiers of the historical signing key exposed in repository history.
REVOKED_KEYSTORE_SHA256 = '07e0b2d8431d7d6f2d46fc0d50e545a8be73842616cf42d02d74b2df00c9e0c4'
REVOKED_CERT_SHA256 = 'ddd0afbe0235857b8d5aaa9095cbab5909ee10d36f9c83ba5ac8a64574d14317'


class SigningPolicyError(ValueError):
    pass


def decode_keystore(encoded):
    try:
        blob = base64.b64decode(''.join(encoded.split()), validate=True)
    except (ValueError, UnicodeError):
        raise SigningPolicyError('KS_KEYSTORE_B64 must be valid Base64; its value was not logged.') from None
    if not blob or len(blob) > 1024 * 1024:
        raise SigningPolicyError('KS_KEYSTORE_B64 must contain a nonempty keystore, at most 1 MiB.')
    if hashlib.sha256(blob).hexdigest() == REVOKED_KEYSTORE_SHA256:
        raise SigningPolicyError('Refusing the historical exposed keystore. Configure a new private owner key.')
    return blob


def verify_certificate(actual, pin_file, allow_first=False):
    actual = actual.strip().lower()
    if not re.fullmatch(r'[0-9a-f]{64}', actual):
        raise SigningPolicyError('Expected one SHA-256 signing certificate fingerprint.')
    if hmac.compare_digest(actual, REVOKED_CERT_SHA256):
        raise SigningPolicyError('Refusing the historical exposed signing certificate, even if its keystore was repacked.')
    pin = Path(pin_file)
    if pin.is_file():
        expected = pin.read_text().strip().lower()
        if not re.fullmatch(r'[0-9a-f]{64}', expected):
            raise SigningPolicyError('Invalid public certificate pin file.')
        if not hmac.compare_digest(actual, expected):
            raise SigningPolicyError('Signing certificate changed. Refusing an update-breaking APK; restore the original KS secrets.')
    elif not allow_first:
        raise SigningPolicyError('Public signing certificate pin missing; bootstrap must be explicitly authorized once.')
    return actual


def main():
    if sys.argv[1] == 'decode':
        blob = decode_keystore(os.environ.get('KS_KEYSTORE_B64', ''))
        fd = os.open(sys.argv[2], os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, 'wb') as out:
            out.write(blob)
    elif sys.argv[1] == 'verify':
        fingerprint = verify_certificate(Path(sys.argv[2]).read_text(), sys.argv[3],
                                         os.environ.get('ALLOW_FIRST_SIGNING') == 'true')
        Path(sys.argv[4]).write_text(fingerprint + '\n')
        print('::notice::RELEASE_CERT_SHA256=' + fingerprint)
    else:
        raise SigningPolicyError('Unknown signing policy command.')


if __name__ == '__main__':
    try:
        main()
    except SigningPolicyError as error:
        print('::error::' + str(error), file=sys.stderr)
        sys.exit(1)
    except (ValueError, OSError):
        # Do not let Base64/password/file contents appear in traceback/logs.
        print('::error::Signing policy failed: check the KS secret format, public certificate pin, and signing documentation.', file=sys.stderr)
        sys.exit(1)
