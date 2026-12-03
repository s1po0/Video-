"""Check actual Debug compile commands, not just Gradle/CMake source declarations."""
import json
import pathlib
import re
import shlex

root = pathlib.Path('app/.cxx/Debug')
checked = set()
for path in root.rglob('compile_commands.json'):
    for entry in json.loads(path.read_text()):
        source = pathlib.Path(entry['file']).name
        if source not in {'ggml.c', 'ggml-quants.c', 'whisper.cpp'}:
            continue
        args = entry.get('arguments') or shlex.split(entry['command'])
        levels = [a for a in args if re.fullmatch(r'-O[0-3sgz]|-Ofast', a)]
        if not levels or levels[-1] != '-O3':
            raise SystemExit(f'Unoptimized inference kernel: {path}: {source}: {levels}')
        abi = next((p for p in path.parts if p in ('arm64-v8a', 'x86_64')), 'unknown')
        checked.add((abi, source))
        print(f'OPTIMIZED_DEBUG_KERNEL {abi} {source}: {levels}')
expected = {(abi, source) for abi in ('arm64-v8a', 'x86_64')
            for source in ('ggml.c', 'ggml-quants.c', 'whisper.cpp')}
if not expected <= checked:
    raise SystemExit(f'Missing native compile-command evidence: {expected - checked}')
