"""Check actual Debug compile commands, not just Gradle/CMake source declarations."""
import json
import pathlib
import re
import shlex

root = pathlib.Path('app/.cxx')
databases = list(root.rglob('compile_commands.json'))
print('::notice::Native compile databases: ' + str([str(p) for p in databases]))
checked = set()
configs = set()
sources = {'ggml.c', 'ggml-quants.c', 'ggml-cpu.c', 'ggml-cpu.cpp', 'vec.cpp', 'whisper.cpp'}
for path in databases:
    # AGP's tools/debug database is an IDE-only view with optimization flags removed.
    # Check the real CMake configuration, which may be RelWithDebInfo for this APK.
    if 'tools' in path.parts or not any(p in ('Debug', 'RelWithDebInfo') for p in path.parts):
        continue
    config = next(p for p in path.parts if p in ('Debug', 'RelWithDebInfo'))
    configs.add(config)
    for entry in json.loads(path.read_text()):
        source = pathlib.Path(entry['file']).name
        if source not in sources:
            continue
        args = entry.get('arguments') or shlex.split(entry['command'])
        levels = [a for a in args if re.fullmatch(r'-O[0-3sgz]|-Ofast', a)]
        if not levels or levels[-1] != '-O3':
            raise SystemExit(f'::error::Unoptimized inference kernel: {path}: {source}: {levels}; entry={entry}')
        abi = next((p for p in path.parts if p in ('arm64-v8a', 'x86_64')), 'unknown')
        checked.add((config, abi, source))
        print(f'::notice::OPTIMIZED_KERNEL {config} {abi} {source}: {levels}')
if not configs:
    raise SystemExit('::error::No actual native compile configurations found')
expected = {(config, abi, source) for config in configs for abi in ('arm64-v8a', 'x86_64')
            for source in sources}
if not expected <= checked:
    raise SystemExit(f'::error::Missing native compile-command evidence: {expected - checked}; available databases: {databases}')
