<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/banner-dark.svg" />
  <source media="(prefers-color-scheme: light)" srcset=".github/assets/banner-light.svg" />
  <img alt="NLSound — Hardware-Aware System Audio & Dolby Atmos DAX3 Studio" src=".github/assets/banner-dark.svg" width="100%" />
</picture>

<br />
<br />

**English** · [Русский](README.ru.md)

<p>
  <a href="https://github.com/Briclyaz/NLSound-app/actions/workflows/verify-android.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/Briclyaz/NLSound-app/verify-android.yml?branch=main&style=flat-square&label=CI%20Build" alt="CI Build" />
  </a>
  <a href="https://github.com/Briclyaz/NLSound-app/releases">
    <img src="https://img.shields.io/github/v/release/Briclyaz/NLSound-app?include_prereleases&style=flat-square&color=FF6B35" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 12+" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-1C1C23?style=flat-square" alt="arm64-v8a" />
  <img src="https://img.shields.io/badge/Root-Magisk%20%7C%20KernelSU%20%7C%20APatch-5D528F?style=flat-square" alt="Root Managers" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="License GPL-3.0" />
  </a>
  <a href="https://t.me/nlsound_team">
    <img src="https://img.shields.io/badge/Telegram-%40nlsound__team-26A5E4?style=flat-square&logo=telegram&logoColor=white" alt="Telegram Channel" />
  </a>
  <a href="https://t.me/nlsound_support">
    <img src="https://img.shields.io/badge/Support-%40nlsound__support-00677D?style=flat-square&logo=telegram&logoColor=white" alt="Telegram Support" />
  </a>
</p>

<p>
  <a href="#why-nlsound">Why NLSound</a> ·
  <a href="#features">Features</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#installation">Installation</a> ·
  <a href="#building-from-source">Building</a> ·
  <a href="ROADMAP.md">Roadmap</a> ·
  <a href="#credits--attribution">Credits</a>
</p>

</div>

---

## Why NLSound?

**NLSound** replaces blind flashable audio ZIPs with a **hardware-aware System Audio & Dolby Atmos DAX3 Studio** for rooted Android devices.

Instead of blindly overwriting vendor files with hardcoded assumptions, NLSound scans your actual codecs, SmartPA amplifiers, ALSA `tinymix` controls, audio XMLs, ACDB calibration files, and vendor Dolby ELF64 binaries — gating unsupported tweaks, flagging what your ROM already satisfies, showing exact unified diffs before applying, and verifying live signal-path impact afterward.

- **Zero hardcoding, hardware truth first:** Dynamic discovery across `/vendor`, `/odm`, `/system_ext`, ALSA nodes, and native ARM64 ELF/DEX scanning (`Overridify`) separates active hooks from placebo properties.
- **One unified overlay, zero module wars:** System Audio patching and the full integrated **DaxTune Dolby Atmos DAX3** DSP studio live inside a single systemless module (`/data/adb/modules/nlsound_engine`) with active conflict detection for legacy `NLSound`, standalone `zz_daxtune_overlay`, and `AML`.
- **Inspectable before apply, reversible after:** Every change goes through a unified diff review, cryptographic **SHA-256 Golden Stock** snapshots, Room transaction audit history with undo/restore, **Bootloop Guard**, and **Integrity Guard** (tamper detection & OTA rebase).
- **Safe defaults, explicit Expert unlock:** Hardware-risk parameters (uncapped RX/TX gain, Dolby Speaker Regulator, raw dumps) stay safely bounded until you explicitly unlock **Expert Mode**.

---

## Features

### System Audio Engine
| Capability | Details |
| :--- | :--- |
| **Hardware-Bounded Gain** | RX/TX digital gain scaled to detected codec/amp limits (conservative caps by default; full hardware range behind Expert Mode). |
| **Signal Path & PCM** | Output bit depth & sample rate tuning, Direct PCM, AudioFlinger resampler quality, DRC/limiter bypass, and 4 Hz HPF. |
| **ALSA `tinymix` Tuning** | Bundled `libtinymix_ext.so` deployed to `$MODDIR/bin/tinymix_ext` with live apply, boot-time persistence, and verification. |
| **USB DAC & Bluetooth** | USB DAC microphone routing fix (with Quick Settings tile) and Bluetooth A2DP optimization. |
| **OEM Effects & ACDB** | Granular OEM effect trim vs full bypass (with explicit Dolby compatibility warnings), media volume steps, hidden vendor firmware flags, and rate-limit-free GitHub CDN ACDB calibration lookup. |
| **1:1 ROM Compliance Audit** | Per-tweak inspection showing which tweaks are already satisfied natively by your ROM vs actively patched. |

### Integrated Dolby Atmos DAX3 Studio
- **Real-Time AudioEffect Preview:** Hear DSP changes live before persisting lossless XML patches (`systemless` overlay or direct SQLite persistence, auto-follow audio route, system profile sync).
- **Precision Equalization:** 20-band Graphic EQ, **77-bin Hybrid QMF Complex EQ** (10-band parametric EQ, freehand curve drawing, AutoEQ / EqualizerAPO filter import, phase & delay alignment), Intelligent EQ (IEQ), and Audio Optimizer.
- **Full DSP Suite:** Bass Enhancer, Virtual Bass, Multi-Band DRC (MBDRC), Dynamics & Volume Modeler (`peak-value` limiter ceiling), Stage Radar, Sibilance Suppressor, and **Speaker Regulator** *(Expert Mode)*.
- **ELF64-Verified Dolby Props:** Native AArch64 ELF/DEX scanner separates verified active Dolby properties from inactive/placebo props.
- **Presets & Quick Controls:** Cross-device JSON profile import/export, customizable Quick Toggles Bento, and Quick Settings tiles.

### Live Diagnostics & Safety Center
- **End-to-End Signal Telemetry:** Real-time AudioFlinger alignment checks (bit-perfect vs resampling), active AudioEffects, ALSA/USB stream telemetry, Bluetooth A2DP state, `tinymix` verification gauge, and Dolby `param.tee` capture.
- **Support Pack Export:** One-tap ZIP report (`hardware_profile.json`, `audio_flinger.txt`, `audio_policy.txt`, `tinymix_contents.txt`, `dolby_environment.txt`, filtered `dmesg`/`logcat`, and module scripts) exported via Android Share Sheet and saved to `/sdcard/Download/NLSound/`.
- **Cryptographic Recovery:** SHA-256 **Golden Stock** & Dolby OEM Stock backups, Room transaction audit timeline with unified diffs and one-tap undo, Clean Rebuild & Reapply, **Bootloop Guard** watchdog, **Integrity Guard** (tamper / AML / OTA rebase), Dolby-only reset, and Full Unified Stock Restore.

### Interface & Experience
- Native **Jetpack Compose** & **Material 3 Expressive** UI with adaptive phone/tablet layouts, Theme Studio (Midnight Coral, Warm Tube, Studio Monochrome, Dynamic Color), predictive back navigation, and toggleable haptics.
- Trilingual localization with in-app per-app language switching: **English (`en`)**, **Russian (`ru`)**, and **Simplified Chinese (`zh-CN`)**.

---

## Architecture

NLSound uses a strict modular Kotlin architecture (`:app`, `:core:audio-engine`, `:core:dax-model`, `:core:root-engine`) operating through a single UID-0 Pure-Kotlin Binder root service powered by `libsu`.

```mermaid
flowchart LR
    UI["Compose UI (:app)\nSystem Audio · Dolby DAX3 · Diagnostics · Safety"]
    AE["Audio Engine (:core:audio-engine)\nHardware Scan · XML/Tinymix Patching · Diff"]
    DM["DAX Model (:core:dax-model)\nDAX3 Registry · 77-bin QMF · Safety Tiers"]
    RE["Root Engine (:core:root-engine)\nUID-0 Binder Service · Integrity & Rollback"]
    OV["Overridify Native Scanner\nliboverridify_scan.so (ELF64 / DEX)"]
    MOD["Unified Systemless Module\n/data/adb/modules/nlsound_engine"]
    SYS["Android Audio Stack\nAudioFlinger · ALSA tinymix_ext · Dolby DAX3 HAL"]

    UI --> AE
    UI --> DM
    AE --> RE
    DM --> RE
    RE --> OV
    RE --> MOD
    MOD --> SYS
    RE -. "SHA-256 Golden Stock\n& Room Audit Log" .-> UI
```

**Unified filesystem contract:**
- Systemless module overlay: `/data/adb/modules/nlsound_engine`
- Persistent state & Golden Stock backups: `/data/adb/nlsound_state`

---

## Requirements

| Requirement | Supported |
| :--- | :--- |
| **Android Version** | Android 12+ (`minSdk 31`, `targetSdk 36`) |
| **CPU Architecture** | `arm64-v8a` |
| **Root Manager** | Magisk, KernelSU, or APatch (mandatory UID-0 root access) |
| **Dolby Atmos Studio** | Optional — automatically enabled when a vendor Dolby DAX3 stack is detected |

---

## Installation

1. Download the latest signed APK from [GitHub Releases](https://github.com/Briclyaz/NLSound-app/releases) or our Telegram channel [@nlsound_team](https://t.me/nlsound_team).
2. Install the APK and grant **Superuser (Root)** permission on launch.
3. Let NLSound complete its initial hardware scan and automatic **Golden Stock** backup.
4. *(Recommended)* If you previously used legacy `NLSound`, standalone `DaxTune` (`zz_daxtune_overlay`), or `AML`, follow the in-app **Integrity Guard** prompt to migrate cleanly into the single `nlsound_engine` overlay.
5. Configure your tweaks, inspect the unified diff preview, apply, and reboot (or hot-restart the Audio HAL where supported).

> [!CAUTION]
> NLSound modifies system-level audio routing, mixer gains, and Dolby DSP limits with root privileges. Always review diffs before applying, keep **Expert Mode** disabled unless you understand your speaker/amplifier hardware limits, and verify changes at low volume first.

---

## Building from Source

The project targets a cutting-edge Android/Kotlin toolchain configured in [`gradle/libs.versions.toml`](gradle/libs.versions.toml) and verified in [`.github/actions/setup-android-build/action.yml`](.github/actions/setup-android-build/action.yml).

### Prerequisites
- **JDK 26** (Eclipse Temurin 26)
- **Android SDK** with platform `android-37.2` and `build-tools;38.0.0-rc1`

### Build & Test Commands
```bash
# Run unit tests across all modules (:app, :core:audio-engine, :core:dax-model, :core:root-engine)
./gradlew test testDebugUnitTest

# Build a debug APK
./gradlew :app:assembleDebug

# Build a fast release-like APK signed with the debug keystore (no R8 minification)
./gradlew :app:assembleReleaseFast

# Build a minified release APK (configure keystore.properties or SIGNING_* env vars for signing)
./gradlew :app:assembleRelease
```

---

## Roadmap

We maintain a detailed engineering roadmap covering upcoming milestones, technical architecture, and privacy guarantees in **[`ROADMAP.md`](ROADMAP.md)** ([Русская версия](ROADMAP.ru.md)).

| Milestone | Focus | Highlights |
| :--- | :--- | :--- |
| **v2.1** | Onboarding, Safety & Transparency | Mandatory cold-start Setup Wizard, interactive installer guide, typed risk disclaimer (`I understand` / `Понятно` / `我明白`), Expert-gating `DolbyPropsSection`, and strict opt-in privacy-first telemetry with live JSON preview (zero Google/Firebase SDKs). |
| **v2.2** | Dolby Sound Quality Dashboard & Guards | Curated high-impact Dolby dashboard on the Remote screen (`peak-value`, Leveler, Bass/Virtual Bass, Dialogue/Sibilance, Optimizer/PEQ) + two-step hardware-damage warnings & persistent alert banner when disabling Speaker Regulator or Speaker Distortion/Clipping Protection. |
| **v2.3** | Expert Tinymix Manager | Full manual ALSA editor powered by bundled `libtinymix_ext.so` behind Expert Mode: multi-card (`-D`), search/type filters, `INT`/`BOOL`/`ENUM`/`BYTE` live editors, explicit persistence to `service.sh`, stock diff, and Safety Center rollback. |
| **v2.4** | Community Audio Dumps & Voluntary Help | Full Device Audio Dump ZIP collector with one-tap secure upload via Cloudflare Worker proxy to [`@nlsound_support`](https://t.me/nlsound_support) + dynamic GitHub-hosted `contributors.json` powering the in-app **Voluntary Help** credits section. |

---

## Community & Support

- **Releases & Announcements:** [t.me/nlsound_team](https://t.me/nlsound_team)
- **Support & Device Dumps:** [t.me/nlsound_support](https://t.me/nlsound_support)
- **Bug Reports & Feature Tracking:** [GitHub Issues](https://github.com/Briclyaz/NLSound-app/issues)

When reporting an audio issue, please attach the **Support Pack ZIP** generated from *Diagnostics → Export Support Pack*.

---

## Credits & Attribution

NLSound stands on the shoulders of the open-source Android root and audio community:

- **[DaxTune](https://github.com/pohorg43/daxtune)** by `pohorg43` (`GNU GPL-3.0`) — Co-developer attribution for the integrated Dolby Atmos DAX3 DSP studio, parameter registry, and 77-bin QMF Complex EQ engine.
- **[Overridify](https://github.com/pohorg43/Overridify)** by `pohorg43` (`GNU GPL-3.0`) — Native ARM64 ELF64/DEX property scanner (`liboverridify_scan.so`).
- **[libsu](https://github.com/topjohnwu/libsu)** by `topjohnwu` (`Apache-2.0`) — Root shell and UID-0 Binder service framework.
- **[NLSound Legacy](https://github.com/briclyaz/nlsound)** — Original Magisk audio module lineage that evolved into NLSound v2.0.
- **TinyALSA / `libtinymix_ext`** — Extended native ALSA mixer utility bundled for deterministic hardware control inspection and tuning.

---

## License

This project is licensed under the **GNU General Public License v3.0** — see the [`LICENSE`](LICENSE) file for full details.

NLSound is provided *"AS IS"*, without warranty of any kind. You are solely responsible for any modifications applied to your device.
