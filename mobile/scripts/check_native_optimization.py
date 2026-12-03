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
        args = entry.get('arguments') or shlex.split(entry['command'])
        accelerated = any('armv8-a+fp16' in a for a in args)
        variant = 'i8mm' if any('_i8mm.dir' in a for a in args) else 'fp16' if any('_fp16.dir' in a for a in args) else 'portable'
        modern = any('+dotprod+i8mm' in a for a in args)
        if source == 'cpu_probe.cpp' and any(a.startswith(('-march=', '-mcpu=')) for a in args):
            raise SystemExit('::error::Optional ISA flags leaked into baseline CPU probe')
        if source not in sources:
            continue
        abi = next((p for p in path.parts if p in ('arm64-v8a', 'x86_64')), 'unknown')
        if accelerated != (variant != 'portable' and abi == 'arm64-v8a') or modern != (variant == 'i8mm'):
            raise SystemExit(f'::error::Unsafe or missing ARM variant flags: {entry}')
        levels = [a for a in args if re.fullmatch(r'-O[0-3sgz]|-Ofast', a)]
        if not levels or levels[-1] != '-O3':
            raise SystemExit(f'::error::Unoptimized inference kernel: {path}: {source}: {levels}; entry={entry}')
        abi = next((p for p in path.parts if p in ('arm64-v8a', 'x86_64')), 'unknown')
        checked.add((config, abi, source, variant))
        print(f'::notice::OPTIMIZED_KERNEL {config} {abi} variant={variant} {source}: {levels}')
if not configs:
    raise SystemExit('::error::No actual native compile configurations found')
expected = {(config, abi, source, fp16) for config in configs for abi in ('arm64-v8a', 'x86_64')
            for source in sources for fp16 in (('portable', 'fp16', 'i8mm') if abi == 'arm64-v8a' else ('portable',))}
if not expected <= checked:
    raise SystemExit(f'::error::Missing native compile-command evidence: {expected - checked}; available databases: {databases}')
