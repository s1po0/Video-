"""Public signing policy tests: no private owner secrets are needed or read."""
import base64
import importlib.util
import os
from pathlib import Path
import subprocess
import sys
import pytest

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / 'mobile/scripts/release_signing.py'
spec = importlib.util.spec_from_file_location('release_signing', SCRIPT)
policy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(policy)


def test_decode_accepts_wrapped_base64_but_rejects_empty_invalid():
    assert policy.decode_keystore(' Zml4\ndHVyZQ== \n') == b'fixture'
    for value in ('', '***', 'not a base64 keystore!', '\u2603'):
        with pytest.raises(ValueError):
            policy.decode_keystore(value)


def test_decode_private_file_is_owner_only_and_cannot_overwrite(tmp_path):
    target = tmp_path / 'owner.keystore'
    env = dict(os.environ, KS_KEYSTORE_B64=base64.b64encode(b'fixture').decode())
    result = subprocess.run([sys.executable, str(SCRIPT), 'decode', str(target)], env=env, capture_output=True, text=True)
    assert result.returncode == 0
    assert target.read_bytes() == b'fixture'
    assert target.stat().st_mode & 0o777 == 0o600
    result = subprocess.run([sys.executable, str(SCRIPT), 'decode', str(target)], env=env, capture_output=True, text=True)
    assert result.returncode != 0
    assert target.read_bytes() == b'fixture'
    assert env['KS_KEYSTORE_B64'] not in result.stdout + result.stderr


def test_bootstrap_is_explicit_and_pin_is_stable(tmp_path):
    pin = tmp_path / 'cert.sha256'
    fingerprint = 'ab' * 32
    with pytest.raises(ValueError, match='missing'):
        policy.verify_certificate(fingerprint, pin)
    assert policy.verify_certificate(fingerprint, pin, True) == fingerprint
    pin.write_text(fingerprint + '\n')
    assert policy.verify_certificate(fingerprint.upper(), pin) == fingerprint
    with pytest.raises(ValueError, match='changed'):
        policy.verify_certificate('cd' * 32, pin, True)
    pin.write_text('malformed')
    with pytest.raises(ValueError, match='Invalid'):
        policy.verify_certificate(fingerprint, pin)


def test_exposed_historical_certificate_is_rejected_even_during_bootstrap(tmp_path):
    with pytest.raises(ValueError, match='historical exposed'):
        policy.verify_certificate(policy.REVOKED_CERT_SHA256, tmp_path / 'missing', True)
    with pytest.raises(ValueError):
        policy.verify_certificate('not-a-certificate', tmp_path / 'missing', True)


def test_workflow_keeps_signing_secrets_away_from_gradle_and_prs():
    workflow = (ROOT / '.github/workflows/build-apk.yml').read_text()
    build, signing = workflow.split('\n  sign-release:', 1)
    assert 'secrets.KS_' not in build
    assert "github.event_name != 'pull_request'" in signing
    assert 'secrets.KS_KEYSTORE_B64' in signing
    assert 'secrets.KS_PASSWORD' in signing
    assert 'needs: [build, device-smoke, arm-native-benchmark]' in signing
    assert 'persist-credentials: false' in signing
    assert './gradlew' not in signing
    helper = (ROOT / 'mobile/scripts/sign_release.sh').read_text()
    assert '--ks-pass env:KS_PASSWORD' in helper
    assert '--key-pass env:KS_PASSWORD' in helper
    assert 'trap ' in helper
    assert '-genkeypair' not in helper
    assert 'apksigner' in helper and 'verify --verbose --print-certs' in helper


@pytest.mark.parametrize('mode', ['success', 'changed-key', 'signer-failure'])
def test_signing_wrapper_cleanup_and_fail_closed_with_fake_tools(tmp_path, mode):
    # These are fake tool processes, NOT cryptographic signing tests. Real apksigner
    # and Java keystore parsing are exercised only by the trusted CI signing job.
    import shutil
    scripts = tmp_path / 'mobile/scripts'
    scripts.mkdir(parents=True)
    for name in ('sign_release.sh', 'release_signing.py', 'InspectSigningKey.java'):
        shutil.copy(ROOT / 'mobile/scripts' / name, scripts / name)
    (scripts.parent / 'signing-certificate.sha256').write_text(('cd' if mode == 'changed-key' else 'ab') * 32 + '\n')
    tools = tmp_path / 'tools'
    tools.mkdir()
    fake_java = tools / 'java'
    fake_java.write_text('#!/usr/bin/env python3\nimport pathlib, sys\n'
                         'pathlib.Path(sys.argv[3]).write_text("ab" * 32 + "\\n")\n'
                         'pathlib.Path(sys.argv[4]).write_text("PKCS12\\n")\n')
    fake_java.chmod(0o755)
    signer = tmp_path / 'sdk/build-tools/34.0.0/apksigner'
    signer.parent.mkdir(parents=True)
    signer.write_text('''#!/usr/bin/env python3
import os, pathlib, shutil, sys
if os.environ['FAKE_SIGNER_FAIL'] == 'true':
    sys.exit(1)
if sys.argv[1] == 'sign':
    shutil.copy(sys.argv[-1], sys.argv[sys.argv.index('--out') + 1])
else:
    print('Signer #1 certificate SHA-256 digest: ' + 'ab' * 32)
''')
    signer.chmod(0o755)
    private_temp = tmp_path / 'private'
    private_temp.mkdir()
    unsigned = tmp_path / 'unsigned.apk'
    unsigned.write_bytes(b'not-a-real-apk')
    output = tmp_path / 'signed'
    password = 'FAKE-PASSWORD-not-a-real-secret'
    env = dict(os.environ, PATH=str(tools) + os.pathsep + os.environ['PATH'],
               KS_KEYSTORE_B64=base64.b64encode(b'fake-test-keystore').decode(),
               KS_PASSWORD=password, RUNNER_TEMP=str(private_temp),
               ANDROID_HOME=str(tmp_path / 'sdk'), ALLOW_FIRST_SIGNING='false',
               FAKE_SIGNER_FAIL=str(mode == 'signer-failure').lower())
    result = subprocess.run(['bash', str(scripts / 'sign_release.sh'), str(unsigned), str(output)],
                            env=env, capture_output=True, text=True)
    assert (result.returncode == 0) == (mode == 'success')
    assert not list(private_temp.iterdir()), 'private temporary keystore must be cleaned on success AND failure'
    assert password not in result.stdout + result.stderr
    assert env['KS_KEYSTORE_B64'] not in result.stdout + result.stderr
    if mode == 'success':
        assert (output / 'autosubtitle-release.apk').is_file()
        assert (output / 'apk-sha256.txt').is_file()
    else:
        assert not (output / 'autosubtitle-release.apk').exists()


def test_owner_certificate_pin_is_committed_and_bootstrap_disabled():
    pin = ROOT / 'mobile/signing-certificate.sha256'
    fingerprint = pin.read_text().strip()
    assert policy.verify_certificate(fingerprint, pin) == fingerprint
    workflow = (ROOT / '.github/workflows/build-apk.yml').read_text()
    assert "ALLOW_FIRST_SIGNING: 'false'" in workflow
    assert "ALLOW_FIRST_SIGNING: 'true'" not in workflow
