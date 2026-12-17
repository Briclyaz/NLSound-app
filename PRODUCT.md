# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

- **Primary:** Rooted Android audio enthusiasts and modders upgrading from legacy Magisk audio ZIPs (legacy `NLSound`) or standalone `DaxTune` who want safe, hardware-aware system audio and Dolby Atmos DAX3 tuning in one unified app.

## Product Purpose

NLSound replaces blind flashable audio modules with a unified, hardware-aware Android audio tuning and Dolby Atmos DAX3 studio. It dynamically scans device audio hardware and configs, lets users inspect exact diffs before applying changes through a single systemless module, verifies live signal-path telemetry, and protects the device with cryptographic stock backups and automated recovery.

Success means users tune system audio and Dolby Atmos safely on their exact hardware, confirm real signal-path impact rather than guessing at placebo tweaks, and recover cleanly from third-party module conflicts, ROM OTA updates, or misconfigurations.

## Positioning

- **Zero-hardcoding, hardware-aware patching:** Dynamically scans codecs, SmartPA amps, ALSA `tinymix` controls, audio XMLs, ACDB binaries, and vendor Dolby ELF libraries—gating unsupported tweaks, flagging parameters already satisfied by the ROM, and separating active Dolby hooks from placebo properties.
- **Unified System Audio + Dolby Atmos DAX3 studio:** Combines system-level audio patching and the full integrated DaxTune DAX3 DSP studio (20-band GEQ, 77-bin QMF PEQ, Bass Enhancer, Virtual Bass, MBDRC, Dynamics, Stage Radar, Sibilance, Regulator, ELF Props) under one `nlsound_engine` overlay instead of clashing standalone modules.
- **Safety-first root workflow:** Live unified diff review, SHA-256 Golden Stock backups, Room transaction audit timeline with undo/restore, one-tap clean rebuild from stock, Bootloop Guard watchdog, and Integrity Guard (tamper detection, AML merge handling, and OTA rebase).
- **Live end-to-end verification:** Real-time AudioFlinger alignment, ALSA/USB stream, Bluetooth A2DP, `tinymix`, and Dolby `param.tee` diagnostics directly inside the app.

## Operating Context

- Runs natively on rooted Android 12+ (`minSdk 31`, `targetSdk 36`, `arm64-v8a`) devices using Magisk, KernelSU, or APatch via a single UID-0 Pure-Kotlin Binder root service, enforcing a mandatory root access gate.
- Used across compact phones and larger screens/tablets, plus system surfaces including Quick Settings tiles (USB DAC Mic fix, Dolby Atmos toggle) and boot-time Integrity Guard notifications.
- Interoperates with OEM audio stacks (Dolby DAX3/DMS HAL, vendor mixer/policy/effects XMLs, ACDB firmware) and detects competing root modules (legacy `NLSound`, standalone `zz_daxtune_overlay`, `aml`).
- Workflows include category-based System Audio tuning, importing/exporting JSON profiles, importing AutoEQ/EqualizerAPO filters, hot-restarting the Audio HAL, and sharing ZIP support packs in community support channels.

## Capabilities and Constraints

- **System Audio tuning:** Visual category hub with detail views covering hardware-bounded RX/TX digital gain (safe caps by default; full hardware range behind Expert Mode), media volume steps, output bit depth and sample rate, Direct PCM, DRC/limiter bypass, 4 Hz HPF, USB DAC microphone routing fix, Bluetooth A2DP optimization, AudioFlinger resampler quality, live ALSA `tinymix` tuning, hidden vendor firmware flags, granular OEM effect trim vs full bypass (with explicit Dolby compatibility warnings), ACDB calibration (rate-limit-free GitHub CDN lookup), and live 1:1 per-tweak ROM compliance audit.
- **Integrated Dolby Atmos DAX3 studio:** Real-time AudioEffect preview, 20-band GEQ, 77-bin Hybrid QMF Complex EQ (10-band PEQ, freehand draw, AutoEQ/EqualizerAPO import, phase/delay alignment), Optimizer, IEQ, Bass Enhancer, Virtual Bass, MBDRC, Dynamics, Stage Radar, Sibilance Suppressor, Speaker Regulator (Expert Mode), ELF-verified Dolby property scanner/editor, customizable Quick Toggles, lossless XML patching, systemless vs direct SQLite persistence, auto-follow audio route, system profile sync, and cross-device JSON presets.
- **Diagnostics & Recovery:** Live audio signal pipeline (bit-perfect vs resampling), AudioFlinger alignment checks, active AudioEffects, ALSA/USB streams, BT A2DP telemetry, `tinymix` verification, Dolby stack health and `param.tee` capture, raw dump viewer, and support-pack ZIP export. Safety Center covers SHA-256 Golden Stock and Dolby OEM Golden Stock backups, transaction audit timeline with unified diffs and undo/restore, one-tap clean rebuild & reapply, Integrity Guard repair/OTA rebase, Dolby-only reset, and Full Unified Stock Restore.
- **Technical & legal constraints:**
  - Single unified filesystem contract: `/data/adb/modules/nlsound_engine` and `/data/adb/nlsound_state`.
  - Native Android (`arm64-v8a`, `minSdk 31`, `targetSdk 36`, Java 26 / Gradle 9.10.0-milestone-2), `android:allowBackup="false"`.
  - Trilingual English (`en`), Russian (`ru`), and Simplified Chinese (`zh-CN`) localization with in-app per-app locale switching.
  - Licensed under GNU GPL-3.0 (`LICENSE`); preserve co-developer attribution for DaxTune (`pohorg43/daxtune`, GPL-3.0).
  - Preserve the Expert Mode safety boundary for hardware-risk controls (uncapped RX/TX gain, Dolby Speaker Regulator, raw XML dump, ELF prop editing).
- **Domain terminology:** `nlsound_engine`, `DAX3`, `77-bin QMF`, `tinymix`, `ACDB`, `AudioFlinger`, `param.tee`, `AML` (Audio Modification Library), `Integrity Guard`, `Bootloop Guard`, `Expert Mode`, `Golden Stock`.
- **Open decisions:**
  - Distribution channels beyond GitHub and Telegram (e.g., F-Droid, Play Store) are not yet documented.
  - Additional locales beyond `en`, `ru`, and `zh-CN` are undecided.

## Brand Commitments

- **Name & identity:** `NLSound` (v2.0; companion module `nlsound_engine`).
- **Assets on hand:** Adaptive launcher icons (`app/src/main/res/drawable/ic_launcher_foreground.xml`, `ic_launcher_background.xml`, `ic_launcher_monochrome.xml`), Quick Settings tile icons (`ic_tile_dolby.xml`, `ic_tile_usb_mic.xml`), and custom monogram logo (`app/src/main/java/com/nlsound/app/ui/components/NLMonogramLogo.kt`).
- **Official links & credits:** GitHub (`https://github.com/Briclyaz/NLSound-app`), Telegram (`https://t.me/nlsound_team`), and DaxTune co-developer credit (`https://github.com/pohorg43/daxtune`, GNU GPL-3.0).
- **Voice:** Direct, technical, and safety-transparent—explains hardware limits, ROM compliance, and Dolby side effects plainly without marketing filler.

## Evidence on Hand

- Production Android codebase across `:app`, `:core:audio-engine`, `:core:dax-model`, and `:core:root-engine`, with unit tests in all four modules, Room schema (`app/schemas/com.nlsound.app.core.rollback.AuditDatabase/1.json`), and GitHub Actions Android build verification (`.github/workflows/verify-android.yml`).
- Complete EN/RU/ZH-CN string catalogs (`app/src/main/res/values/`, `values-ru/`, `values-zh-rCN/`) and GPL-3.0 license (`LICENSE`).
- **Do not fabricate:** User testimonials, device counts, audio benchmark claims, or external press/reviews—none exist in the repository.

## Product Principles

1. **Hardware truth over blind presets:** Scan live device nodes, configs, and vendor ELF binaries so unsupported or placebo tweaks never ship as active controls.
2. **Inspectable before apply, reversible after:** Show exact unified diffs, snapshot pristine OEM stock files with SHA-256, and keep undo/restore, clean rebuild, and OTA rebase one tap away.
3. **Verify the live signal path:** Pair tuning directly with real-time AudioFlinger, ALSA, and `param.tee` telemetry so users can prove what is active.
4. **One unified overlay, zero module wars:** Keep System Audio and Dolby Atmos DAX3 inside `nlsound_engine` with active conflict and Integrity Guard protection.
5. **Safe defaults, explicit expert unlock:** Enforce conservative limits by default and gate speaker/gain risks behind explicit Expert Mode opt-in.

## Accessibility & Inclusion

- **Confirmed in codebase:** RTL layout support (`android:supportsRtl="true"`), EN/RU/ZH-CN localization with in-app language switching, adaptive compact/expanded screen layouts, predictive back navigation, and toggleable haptics.
- **Open decision:** Formal accessibility targets (such as TalkBack `contentDescription` audit coverage or minimum contrast/touch-target standards) are not yet established.
