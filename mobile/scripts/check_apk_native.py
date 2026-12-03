"""Verify safe dispatch can actually find each engine in the shipped APK."""
import pathlib
import zipfile

apk = pathlib.Path('app/build/outputs/apk/debug/app-debug.apk')
with zipfile.ZipFile(apk) as archive:
    files = set(archive.namelist())
    required = {f'lib/{abi}/lib{lib}.so'
                for abi in ('arm64-v8a', 'x86_64')
                for lib in ('caption_cpu', 'caption_whisper')}
    required.add('lib/arm64-v8a/libcaption_whisper_fp16.so')
    required.add('lib/arm64-v8a/libcaption_whisper_i8mm.so')
    missing = required - files
    if missing:
        raise SystemExit(f'::error::Missing runtime CPU dispatch libraries: {missing}')
    if any('lib/x86_64/libcaption_whisper_' in f for f in files):
        raise SystemExit('::error::ARM-only engine packaged in x86_64 APK ABI')
    for file in sorted(required):
        print(f'::notice::APK_ENGINE_PRESENT {file}')
