<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/banner-dark.svg" />
  <source media="(prefers-color-scheme: light)" srcset=".github/assets/banner-light.svg" />
  <img alt="NLSound — Hardware-Aware System Audio, ACDB, SmartPA & Dolby Atmos DAX3 Studio" src=".github/assets/banner-dark.svg" width="100%" />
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
  <a href="https://t.me/nlsound_updates">
    <img src="https://img.shields.io/badge/Updates-%40nlsound__updates-26A5E4?style=flat-square&logo=telegram&logoColor=white" alt="Telegram Updates" />
  </a>
  <a href="https://t.me/nlsound_support">
    <img src="https://img.shields.io/badge/Support-%40nlsound__support-00677D?style=flat-square&logo=telegram&logoColor=white" alt="Telegram Support" />
  </a>
</p>

<p>
  <a href="#why-nlsound">Why NLSound</a> ·
  <a href="#capabilities">Capabilities</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#privacy--safety">Privacy &amp; Safety</a> ·
  <a href="#installation">Installation</a> ·
  <a href="#building-from-source">Building</a> ·
  <a href="#community--credits">Community</a>
</p>

</div>

---

> [!NOTE]
> **NLSound v2.0 is currently in public ALPHA.** Core audio engines, tuners, and recovery mechanisms are active and tested, but regressions and device-specific edge cases may occur. Always review diffs before applying, test changes at low volume, and share a Support Pack ZIP in [`@nlsound_support`](https://t.me/nlsound_support) when reporting issues.

## Why NLSound?

**NLSound** replaces blind flashable audio ZIPs with a **hardware-aware Android audio engineering studio** for rooted devices — combining system audio patching, **Dolby Atmos DAX3** DSP tuning, **Qualcomm ACDB** calibration editing, **SmartPA** speaker amplifier tuning, direct **ALSA** mixer control, and **Audio Truth** live diagnostics in a single unified application.

Instead of overwriting vendor files with hardcoded templates, NLSound dynamically probes your actual audio codecs, SmartPA amplifiers, ALSA kernel controls, active XML/AIDL configs, Qualcomm ACDB containers, and vendor ELF64/DEX binaries — hiding unsupported tweaks, flagging what your ROM already satisfies, displaying exact unified diffs before writing anything, and verifying the real signal path afterward.

- **Zero hardcoding, hardware truth first:** Dynamic discovery across `/vendor`, `/odm`, `/system_ext`, kernel ALSA nodes, and native ARM64 probes (`liboverridify_scan.so`, `libalsa_pcm_probe.so`, `libacdb_probe.so`) separates real firmware capabilities from placebo properties.
- **One unified module, zero overlay conflicts:** System Audio tweaks, ACDB recipes, SmartPA patches, ALSA boot rules, and the integrated **DaxTune Dolby Atmos DAX3** studio all live inside one systemless module (`/data/adb/modules/nlsound_engine`) with a 4-tier mount fallback strategy and active conflict detection (`NLSound` legacy, standalone `zz_daxtune_overlay`, `AML`).
- **Inspectable before apply, reversible after:** Pre-apply unified diff review, cryptographic **SHA-256 Golden Stock** originals, Room 3 transactional history with per-action undo and point-in-time restore, **Bootloop Guard**, and **Integrity Guard** (tamper alerts & one-tap OTA rebase).
- **Safe defaults with explicit Expert boundaries:** Conservative gain caps and safety guards stay enabled by default; hardware-risk controls (uncapped RX/TX gain, Dolby Speaker Regulator, ACDB Zero Speaker, raw Dolby XML dumps) require explicit **Expert Mode** opt-in.

---

## Capabilities

### 1. System Audio Engine
| Area | What It Does |
| :--- | :--- |
| **Hardware-Bounded Gain & Volume** | RX/TX digital gain scaled to detected codec/amp limits (safe caps by default; full hardware range in Expert Mode), plus media volume steps (`15..100`) bounded by your ROM's real VDEX ceiling with a live step-linearity chart. |
| **PCM Resolution & Dolby Guard** | Global and per-route (Speakers, Wired Headphones, USB DAC) bit depth (`16`/`24`/`32`/`Float`) and sample rate (`44.1`–`384 kHz`), grounded in kernel `HW_REFINE` and USB descriptor ceilings, paired with a zero-hardcode **Dolby SW DAP Sample Rate Guard**. |
| **Dynamics & Hi-Fi HAL** | DRC/limiter bypass (protecting voice call, earpiece, camera, and mic paths), safe-volume & AAC DRC bypass, PAL/SmartPA battery throttling bypass, and upgrade-only HAL Hi-Fi, native `44.1 kHz`, offload, and software resampler tuning. |
| **Headphones, Bluetooth & USB** | 4 Hz HPF with frequency-response chart, analog headphone Hi-Fi power modes, Bluetooth A2DP optimization (AAC/SBC & absolute volume), USB-DAC microphone routing fix (with Quick Settings tile), and USB Altset handling. |
| **Effects & Clean Routing** | Android Spatializer toggle, surgical OEM effect trim (Dirac, MiSound, DTS, Waves, OReality) preserving Dolby Atmos, explicit Full Bypass mode, AAudio MMAP low-latency, Direct PCM, and hidden vendor flag unlocks. |
| **1:1 Compliance & Inspection** | Live per-tweak ROM compliance audit (*Applied*, *Staged*, *Already in Firmware*, *Unsupported*), Tweak Inspector with file/prop diffs, phased apply plan, Detailed Mode, and post-apply reboot prompt. |

### 2. Integrated Dolby Atmos DAX3 Studio *(powered by DaxTune)*
- **Live Preview & Flexible Persistence:** Real-time AudioEffect preview before saving lossless XML overlays (auto-save or manual save with pending diff count, live undo, auto-follow active output route, system profile sync, and automatic hiding when Dolby is absent from firmware).
- **Precision Equalization:** 20-band Graphic EQ (GEQ), **77-bin Hybrid QMF Complex EQ (PEQ)** (parametric filters, freehand curve drawing with smoothing, auto-preamp clipping guard, L/R delay & linking, Linear/Minimum phase, OEM-overlay mode, and **AutoEQ import/export**), Intelligent EQ (IEQ across DAX 3.2/3.3+), and Audio Optimizer.
- **Full DSP Suite:** Bass Enhancer, Bass Extraction, Virtual Bass (Delay/Harmonic/Hybrid modes), Multi-Band Bass DRC (MBDRC), Stage Radar Virtualizer & Surround Decoder, Dynamics & Volume Modeler (`peak-value` limiter), Dialogue Enhancer, Sibilance Suppressor, Reverb Suppression, Background Ducking, Smart Content Analysis (MI), Hearing Protection, and **Speaker Regulator** *(Expert Mode)*.
- **Profiles, Quick Controls & Presets:** Native profile tiles (+ hidden OEM profiles), customizable Quick DSP Toggles, global **Show Stock Curve** overlay, cross-device JSON preset import/export, Dolby stack health diagnostics with one-tap conflict repair, and a Quick Settings tile.

### 3. Qualcomm ACDB Tuner & SPF Graph Inspector
- **Dual-Generation Support:** Native support for both modern **AudioReach (SPF)** and **Legacy QDSP6** platforms via lossless Copy-on-Write recipes layered on top of untouched factory originals, plus rate-limit-free GitHub CDN calibration lookup.
- **7 Dedicated Audio Paths:** Separate tuning tabs for **Speakers**, **Headphones** (with automatic *Headphones · USB* alias detection), **Bluetooth**, **USB Audio**, **Microphone**, **Voice Calls**, and **Global** playback, with per-channel targeting including 3rd and 4th microphone channels.
- **Visual DSP Blocks:** Interactive MBDRC & SAL limiters, Parametric EQ (add/replace/flatten), gain & DSP volume-step curves, stereo balance, smooth volume/pause transitions, PBE/Bass Boost/Virtualizer/AudioSphere/Reverb, global DSP resampler presets, full **Speaker Protection** (HPF, excursion, thermal, power, clipping, DC, linearization), and Mic/Voice noise & echo cancellation with Overridify-verified dead Fluence template filtering.
- **Vendor Profile Cloning & Deep Inspector:** Clone OEM tuning profiles across scenarios while preserving screen-rotation channel maps, edit ACDB-embedded SmartPA DSP, explore **700+ graphs/subgraphs** in the **ACDB Graph Inspector** with typed parameter editing, Cross-Graph Clone with automatic sample-rate matching, container verification (`libacdb_probe.so`), and JSON Recipe Manager.

### 4. SmartPA Speaker Amplifier Tuner & Inspector
- **Broad Chip Recognition:** Detects **NXP/Goodix TFA98xx**, **Cirrus Logic CS35L / CS40L**, **Awinic AW88xx**, **Texas Instruments TAS25xx/27xx**, **SIPA**, **FourSemi**, **Maxim**, and **Qualcomm WSA** across I2C, SoundWire, and SPI buses with channel role mapping.
- **NXP / Goodix (TFA98xx):** `.cnt` container parser & lossless rebuilder with CRC32 recalculation, SpeakerBoost parametric EQ with live response chart, firmware profiles, chip selection, speaker protection, and live ALSA/driver controls.
- **Awinic:** ACF v1/v2, **MULTIBIN**, and **SKTune v1–v7** calibration support, interactive post-effect DSP (MBDRC, limiter, DRC, virtual bass, sub-bass, EQ, all-pass phase), and VBAT/temperature derating monitor tables.
- **Cirrus Logic (CS35L / CS40L):** WMFW/WMDR parsing & lossless patching, CSPL bytecode decoding, 10-band PEQ, **Linear-Phase FIR** tuner with interactive chart and Flatten action, **3-band MBDRC**, thermal & excursion **PROTECT_LITE**, and Left/Right split-mono stereo switching.
- **Telemetry & Inspector:** Live driver telemetry (`Re0`, `f0`, `Q`, coil temperature, peak excursion, `Vbat`) and full register/container **Amplifier Inspector**.

### 5. ALSA Tinymix Manager & Overridify Center
- **Hardware Mixer Manager (`libalsa_pcm_probe.so`):** Multi-card ALSA ioctl editor supporting `INT`, `BOOL`, `ENUM`, `BYTES`, and hex/relative syntax with search, 8 filter chips, favorites, factory baseline rollback, deferred module queue for locked live controls, and boot persistence.
- **Overridify Center (`liboverridify_scan.so`):** Native ARM64 ELF64/DEX/RC scanner with live progress bar separating real firmware properties from placebo keys across **Audio** (with dedicated *Dolby*, *HAL/DSP*, *Vendor*, *Bluetooth*, *Voice/Mic* filters), **All Properties**, and **Batch Check** (paste `key=value`, `getprop`, or `resetprop` lists for instant verification and one-tap staging), plus Dolby safety gating and report export.

### 6. Audio Truth Diagnostics, Setup Wizard 2.0 & UI
- **Audio Truth Engine (Modules 1–4):** Real-time 5-stage signal pipeline (plus Direct ALSA/USB bypass detection), automatic settings-vs-playback verification with resampling alerts, active AudioEffects, ALSA/USB streams, Bluetooth codec/rate/bit-depth, `tinymix` compliance gauge, Dolby `param.tee` capture, Hardware PCM Proof sheet, Active Config Graph sheet, Raw Dump viewer, hot Audio HAL restart, and Level-9 compressed **Support Pack ZIP** export with automatic privacy filtering.
- **Setup Wizard 2.0:** Cold-start guided onboarding with background hardware scanning, mandatory typed risk disclaimer, opt-in privacy-first telemetry with Live JSON Preview, and a 6-step adaptive audio planner.
- **Material Design 3 Expressive UI:** Adaptive phone/tablet navigation, customizable **Overview** screen with 6 live cards and acoustic wave header, **Theme Studio** (4 modes: *System*, *Light*, *Dark*, *OLED*; 6 palettes: *Midnight Coral*, *Dynamic Color*, *Warm Tube*, *Studio Monochrome*, *Emerald Matcha*, *Velvet Rose*), Predictive Back (*ColorOS* & *Material 3* styles), always-max refresh rate (including dialogs & sheets), Warm Hardware Cache startup optimization, and strict **English (`en`)**, **Russian (`ru`)**, and **Simplified Chinese (`zh-CN`)** locale isolation.

---

## Architecture

NLSound is structured as a 5-module Kotlin project (`:app`, `:core:audio-engine`, `:core:dax-model`, `:core:smartpa-engine`, `:core:root-engine`) communicating through a single UID-0 Binder root service powered by `libsu`.

```mermaid
flowchart LR
    UI["Compose UI (:app)\nOverview · Sound · Dolby · ACDB · SmartPA · Diagnostics · Backup"]
    AE["Audio Engine (:core:audio-engine)\nAudio Truth · Patchers · ACDB & SPF Graph"]
    DM["DAX Model (:core:dax-model)\nDAX3 Registry · 77-bin QMF · Lossless XML"]
    SP["SmartPA Engine (:core:smartpa-engine)\nTFA98xx · Awinic · Cirrus Logic"]
    RE["Root Engine (:core:root-engine)\nUID-0 Binder · 4-Tier Mount · Integrity & Rollback"]
    NAT["Native ARM64 Probes\nliboverridify_scan · libalsa_pcm_probe · libacdb_probe"]
    MOD["Unified Systemless Module\n/data/adb/modules/nlsound_engine"]
    SYS["Android Audio Stack\nAudioFlinger · PAL / AIDL HAL · ALSA · Dolby DAX3"]

    UI --> AE
    UI --> DM
    UI --> SP
    AE --> RE
    DM --> RE
    SP --> RE
    RE --> NAT
    RE --> MOD
    MOD --> SYS
    RE -. "SHA-256 Golden Stock\n& Room 3 Audit Log" .-> UI
```

**Unified filesystem contract:**
- Systemless module overlay: `/data/adb/modules/nlsound_engine`
- Persistent state & SHA-256 Golden Stock backups: `/data/adb/nlsound_state`

---

## Privacy & Safety

- **Zero mandatory telemetry:** Optional anonymous telemetry (Aptabase) and crash reporting are **disabled by default** with zero Google or Firebase SDKs. Before opting in (during Setup Wizard or in Settings), you can open the **Live JSON Preview** sheet to inspect and copy the exact sanitized payload your device sends.
- **Privacy-cleaned Support Packs:** `PropPrivacyFilter` automatically scrubs sensitive device identifiers before writing `overridify_props.tsv` into diagnostic ZIP exports.
- **Multi-layered recovery:** Automatic SHA-256 Golden Stock capture (including `ro-mirror` stock reads), Room 3 transaction audit log with per-change undo & restore points, **Integrity Guard** (boot checks, AML/conflict resolution, one-tap OTA rebase), **Bootloop Guard** watchdog, Clean Rebuild, Dolby-Only Reset, Full Stock Restore, and Full Clean Wipe.

---

## Requirements

| Requirement | Supported |
| :--- | :--- |
| **Android Version** | Android 12+ (`minSdk 31`, `targetSdk 36`) |
| **CPU Architecture** | `arm64-v8a` |
| **Root Manager** | Magisk, KernelSU, or APatch (mandatory UID-0 root access) |
| **Dolby Atmos Studio** | Optional — enabled automatically when a vendor Dolby DAX3 stack is detected |

---

## Installation

1. Download the latest signed APK from [GitHub Releases](https://github.com/Briclyaz/NLSound-app/releases) or our Telegram updates channel [`@nlsound_updates`](https://t.me/nlsound_updates).
2. Install the APK and grant **Superuser (Root)** permission on first launch.
3. Complete **Setup Wizard 2.0** and wait for the initial hardware scan and automatic **Golden Stock** backup.
4. *(Recommended)* If you previously installed legacy `NLSound`, standalone `DaxTune` (`zz_daxtune_overlay`), or `AML`, follow the **Integrity Guard** prompt to migrate cleanly onto the single `nlsound_engine` overlay.
5. Configure your settings, review the unified diff preview, apply, and reboot (or hot-restart the Audio HAL where supported).

> [!CAUTION]
> NLSound modifies system-level audio routing, mixer gains, ACDB/SmartPA calibrations, and Dolby DSP limits with root privileges. Always review diffs before applying, keep **Expert Mode** disabled unless you understand your speaker and amplifier limits, and verify changes at low volume first.

---

## Building from Source

Toolchain versions are pinned in [`gradle/libs.versions.toml`](gradle/libs.versions.toml) and verified in [`.github/actions/setup-android-build/action.yml`](.github/actions/setup-android-build/action.yml).

### Prerequisites
- **JDK 26** (Eclipse Temurin 26)
- **Android SDK** with platform `android-37.2` and `build-tools;38.0.0-rc2`

### Build & Test Commands
```bash
# Run unit tests across all 5 modules (matches CI verification)
./gradlew :core:dax-model:test :core:audio-engine:test :core:smartpa-engine:test :core:root-engine:testReleaseUnitTest :app:testReleaseUnitTest

# Build a debug APK
./gradlew :app:assembleDebug

# Build a fast release-like APK signed with the debug keystore (no R8 minification)
./gradlew :app:assembleReleaseFast

# Build a minified release APK (configure keystore.properties or SIGNING_* env vars for signing)
./gradlew :app:assembleRelease
```

---

## Roadmap

Detailed engineering plans and architecture notes live in **[`ROADMAP.md`](ROADMAP.md)** ([Русская версия](ROADMAP.ru.md)). Major milestones such as Setup Wizard 2.0, privacy-first opt-in telemetry with Live JSON Preview, ALSA Tinymix Manager, Qualcomm ACDB Tuner, SmartPA Tuners, and Overridify Center are already shipped in **v2.0.0 ALPHA**; upcoming work focuses on stabilizing the public alpha across devices, expanding amplifier & ROM coverage, and adding one-tap community audio dump submission.

---

## Community & Credits

### Community & Support
- **Updates & Releases:** [t.me/nlsound_updates](https://t.me/nlsound_updates)
- **Support & Bug Reports:** [t.me/nlsound_support](https://t.me/nlsound_support)
- **Issue Tracker:** [GitHub Issues](https://github.com/Briclyaz/NLSound-app/issues)

When reporting an audio issue, please attach the **Support Pack ZIP** generated via *Diagnostics -> Export Logs*.

### Credits & Attribution
NLSound builds upon the open-source Android root and audio community:

- **[DaxTune](https://github.com/pohorg43/daxtune)** by `pohorg43` (`GNU GPL-3.0`) — Co-developer attribution for the integrated Dolby Atmos DAX3 DSP studio, parameter registry, and 77-bin QMF Complex EQ engine.
- **[Overridify](https://github.com/pohorg43/Overridify)** by `pohorg43` (`GNU GPL-3.0`) — Native ARM64 ELF64/DEX/RC property scanner (`liboverridify_scan.so`).
- **[libsu](https://github.com/topjohnwu/libsu)** by `topjohnwu` (`Apache-2.0`) — Root shell and UID-0 Binder service framework.
- **[NLSound Legacy](https://github.com/briclyaz/nlsound)** — Original Magisk audio module lineage that evolved into NLSound v2.0.

---

## License

This project is licensed under the **GNU General Public License v3.0** — see [`LICENSE`](LICENSE) for full details.

NLSound is provided *"AS IS"*, without warranty of any kind. You are solely responsible for any modifications applied to your device.
