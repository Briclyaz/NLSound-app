# Upstream Overridify Native Scanner

`app/src/main/jniLibs/arm64-v8a/liboverridify_scan.so` is compiled directly from
[`Overridify`](https://github.com/pohorg43/Overridify) (`src/overridify-scan.c`, **GNU GPL-3.0**).

- **Scanner version:** `v11.1-NativeDEX-TSV` (Overridify `v1.9`)
- **Capabilities:** Multi-threaded ARM64 ELF64 disassembly + parallelized cross-SO export indexing + `APS2` packed GOT relocations + C++ `sysprop_cpp` stub resolution + Dalvik DEX/VDEX/JAR/APK bytecode analyzer + compiled default extraction (`DEFAULT_BOOL`, `DEFAULT_INT`, `DEFAULT_FLOAT`, `DEFAULT_STR`, `DYNAMIC_DEFAULT`, `DYNAMIC_SETTER`).
- **QoL CLI flags:** `--format legacy|tsv|tsv-ext|jsonl` (`--tsv`, `--tsv-ext`, `--jsonl`), `--dedup[=source|global|prop|none]`, `--keys-file <path|->`, `--regex`/`--icase`, `--threads <N>`, `--no-xso`, `--no-device-config`, `--elf-targets-file`, `--dex-targets-file`, `--auto`, `--progress`, `--stats`, `-h/--help`.
- **Build flags (NDK r29+, API 23, 16 KB page-aligned for Android 15/16):**
  ```bash
  aarch64-linux-android23-clang -O3 -Wall -Wextra -s -fPIE -pie \
    -Wl,-z,max-page-size=16384 src/overridify-scan.c -lz -o liboverridify_scan.so
  ```
- **NLSound unified TSV contract (`--progress --tsv --dedup --elf-targets-file <elf> --dex-targets-file <dex>`):**
  ```text
  KIND\tPROP_NAME\tVERDICT_TYPE\tDEFAULT_VAL\tSOURCE_FULL_PATH
  ```
  `KIND` is `ELF` or `DEX`. Internal `__DEX_TOKEN__:` lines are suppressed when `--tsv` is active. Both ELF and DEX phases execute in a single process with source-level deduplication.
- **Progress streaming (`--progress`):**
  Optional flag emitting throttled progress updates to `stderr` without affecting `stdout`:
  ```text
  PROG\t<PHASE>\t<DONE>\t<TOTAL>
  ```
  `PHASE` is `XSO`, `ELF`, or `DEX`.
