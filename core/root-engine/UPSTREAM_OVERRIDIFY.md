# Upstream Overridify Native Scanner

`app/src/main/jniLibs/arm64-v8a/liboverridify_scan.so` is compiled directly from
[`Overridify`](https://github.com/pohorg43/Overridify) (`src/overridify-scan.c`, **GNU GPL-3.0**).

- **Scanner version:** `v10.4-NativeDEX-TSV`
- **Capabilities:** Multi-threaded ARM64 ELF64 disassembly + parallelized cross-SO export indexing + Dalvik DEX/VDEX/JAR/APK bytecode analyzer + compiled default extraction (`DEFAULT_BOOL`, `DEFAULT_INT`, `DEFAULT_STR`, `DYNAMIC_DEFAULT`, `DYNAMIC_SETTER`).
- **Build flags (NDK r29+, API 31, 16 KB page-aligned for Android 15/16):**
  ```bash
  aarch64-linux-android31-clang -O3 -Wall -s -fPIE -pie \
    -Wl,-z,max-page-size=16384 src/overridify-scan.c -lz -o liboverridify_scan.so
  ```
- **NLSound TSV contract (`--tsv --targets-file <path>`):**
  ```text
  KIND\tPROP_NAME\tVERDICT_TYPE\tDEFAULT_VAL\tSOURCE_FULL_PATH
  ```
  `KIND` is `ELF` or `DEX`. Internal `__DEX_TOKEN__:` lines are suppressed when `--tsv` is active.
- **Progress streaming (`--progress`):**
  Optional flag emitting throttled progress updates to `stderr` without affecting `stdout`:
  ```text
  PROG\t<PHASE>\t<DONE>\t<TOTAL>
  ```
  `PHASE` is `XSO`, `ELF`, or `DEX`.
