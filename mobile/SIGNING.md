# Persistent release signing (3.5.1 / versionCode 10)

## Install/update channel

Use **autosubtitle-signed-apk / autosubtitle-release.apk** from the Android APK
workflow. Do not alternate with `autosubtitle-debug-apk`: debug runners have
throwaway keys, so they are not an update channel.

The application ID stays `com.example.autosubtitle`. Future releases must use
this same private key and a strictly increasing `versionCode`. Back up the
keystore and password privately, outside Git. Losing the key can mean losing
the ability to update existing installations. Never regenerate a key per build.

An already installed debug APK generally has a different certificate. Export
important subtitles first: switching to the owner-signed channel can require
**one final uninstall**, which deletes app-private models/checkpoints/settings.
Subsequent owner-signed updates should preserve that data; do not uninstall for
normal updates. This does not recover an old debug private key.

## Repository secrets (not chat, source, artifacts, or logs)

Configure https://github.com/s1po0/Video-/settings/secrets/actions :

- `KS_KEYSTORE_B64`: Base64 of the owner's existing **private** JKS or PKCS12
  keystore; wrapped Base64 is accepted. Maximum decoded size 1 MiB.
- `KS_PASSWORD`: both the keystore password and the private-key password.

No alias secret is needed: the signing helper requires exactly one private-key
entry and detects its alias/type. If the store has several keys or a different
key password, prepare a private, single-entry copy with the same certificate
and matching store/key passwords locally. Do not replace the signing key itself.
Missing/invalid secrets stop signing; there is **no debug or generated-key fallback**.
The historical public development key is compromised and explicitly rejected
(by public keystore hash and certificate fingerprint, including repacked copies).

## Isolation and public certificate pin

Compilation, Gradle plugins, emulator/model tests, and ARM benchmarks run without
signing secrets. A separate job downloads the **same run's** unsigned release,
checks out only signing helpers and the public pin, and uses Android `apksigner`.
Only pushes/manual runs on `main` or the current authorized development branch
can sign; pull requests and other branches cannot. Treat write access to these
trusted branches/workflow as signing authority and protect it accordingly.
Passwords are environment inputs, not command-line literals. Temporary private
files have restrictive permissions and are removed by an exit trap; no private
files are uploaded. Jobs run on disposable hosted runners, not self-hosted hosts.

The certificate was bootstrapped from the owner-provided repository secrets in
successful run `47165040412` (not independently compared to a local owner backup).
It is now pinned to public SHA-256:

```text
734e8b30abe1a763c7634d22fc5fdde3028b711ca7bee4195a438d7dfbbf9541
```

For the first successful signing only, `ALLOW_FIRST_SIGNING: 'true'` authorizes
bootstrapping without a pin. The helper publishes only the **public** SHA-256
certificate fingerprint in a notice and `certificate-sha256.txt`. Verify that
fingerprint against the owner's keystore if independently available, save it in
`mobile/signing-certificate.sha256`, then set `ALLOW_FIRST_SIGNING: 'false'`.
After pinning, a changed secret/key fails closed instead of silently breaking
updates. Never change the pin simply to make an unexpected mismatch pass.

`apksigner verify --verbose --print-certs` must pass, and its sole signer must
match the pin. The APK artifact also contains the public signing report and APK
SHA-256 checksum. A separate API 35 release test installs, launches, grants a
permission, writes an app-specific file, then uses `adb install -r` and verifies
that the file and permission survive. This tests reinstall compatibility on an
emulator, not a future version upgrade or a physical Samsung phone.

## Local owner builds

`mobile/signing.properties.example` remains supported for private local builds.
Use the **same owner key**, never a newly generated replacement for updates.
The build job intentionally does not receive that file or any private key.
