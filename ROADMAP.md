# NLSound Roadmap

**English** · [Русский](ROADMAP.ru.md) · [Back to README](README.md)

This document tracks delivered milestones and upcoming engineering work for **NLSound v2.x**. Every item is anchored to the 5-module Kotlin codebase (`:app`, `:core:audio-engine`, `:core:dax-model`, `:core:smartpa-engine`, `:core:root-engine`) and our core principles: hardware truth, full transparency, reversible changes, and strict open-source privacy.

---

## Milestone Overview

```mermaid
flowchart LR
    M0["v2.0.0 ALPHA (Shipped)\nSetup Wizard · Telemetry\nACDB · SmartPA · Tinymix\nOverridify · Audio Truth"]
    M1["v2.0.x (In Progress)\nALPHA Stabilization\nExpanded SmartPA Coverage"]
    M2["v2.1 (Planned)\nDolby Sound Quality\nDashboard & Danger Guards"]
    M3["v2.2 (Planned)\nFull Audio Dumps\n& Voluntary Help Credits"]

    M0 --> M1 --> M2 --> M3
```

| Milestone | Status | Primary Goal |
| :--- | :--- | :--- |
| [**v2.0.0 ALPHA**](#v200-alpha--shipped-foundations) | Completed | First public alpha: Setup Wizard 2.0, privacy-first telemetry + Live JSON Preview, Audio Truth Engine (M1–M4), Qualcomm ACDB Tuner & SPF Inspector, SmartPA Tuners (TFA/Awinic/Cirrus), ALSA Tinymix Manager, Overridify Center, and unified recovery |
| [**v2.0.x**](#v20x--public-alpha-stabilization--hardware-expansion) | In Progress | Real-world device bug fixes from `@nlsound_support` Support Packs, ROM/HAL edge-case hardening, and broader SmartPA amplifier write support |
| [**v2.1**](#v21--dolby-atmos-dax3-sound-quality-dashboard--danger-guards) | Planned | Curated audible-impact Dolby Sound Quality Dashboard on `REMOTE` + two-step physical-risk warnings and persistent alert banner for Speaker Regulator / Distortion Protection |
| [**v2.2**](#v22--community-full-audio-dumps--voluntary-help-credits) | Planned | One-tap full device audio dump submission (`<= 45 MB`) to `@nlsound_support` via Cloudflare Worker + dynamic `contributors.json` in-app credits |

---

## v2.0.0 ALPHA — Shipped Foundations

Several major items from the original v2.1–v2.3 plan — along with full Qualcomm ACDB, SmartPA, and Audio Truth subsystems — were completed ahead of schedule and shipped in **v2.0.0 ALPHA**:

### Setup Wizard 2.0, Safety Gate & Privacy-First Telemetry
*Implemented in:* `OnboardingScreen.kt`, `OnboardingWizardSteps.kt`, `OnboardingWizardModel.kt`, `AptabaseTelemetryClient.kt`, `TelemetryCrashReporter.kt`, `TelemetrySanitizer.kt`, `TelemetryJsonPreviewSheet.kt`

- [x] **Mandatory Cold-Start Setup Wizard 2.0:** Two-phase onboarding with immediate language/theme selection during background hardware discovery, hardware summary, 6-step adaptive audio planner, and a non-bypassable typed risk disclaimer (`I understand` / `Понятно` / `我明白`). Re-launchable anytime from Settings.
- [x] **Tweak Inspector & Compliance Audit:** Per-tweak inspection (`TweakInspectorSheet.kt`) with unified file/property diffs, 1:1 ROM compliance status, and plain-language descriptions across EN / RU / ZH-CN.
- [x] **Dolby Property Governance:** Replaced standalone `DolbyPropsSection.kt` with an integrated **Dolby filter** and `DolbyPropSafetyEvaluator` safety gate inside **Overridify Center**.
- [x] **Privacy-First Opt-In Telemetry & Crash Reporting:** Lightweight stdlib HTTP client for Aptabase (zero Google / Firebase SDKs, disabled by default, R8-safe serialization, pre-reboot flush), Settings toggle, and interactive **Live JSON Preview** showing the exact sanitized payload before opting in.

### Hardware Mixer Manager (ALSA / tinymix)
*Implemented in:* `TinymixManagerScreen.kt`, `TinymixParser.kt`, `libalsa_pcm_probe.so`, `BaselineStore.kt`, `RealRootBackend.kt`

- [x] **Native ALSA ioctl Engine:** Superseded legacy `libtinymix_ext.so` with native `libalsa_pcm_probe.so` supporting multi-card enumeration, live `--ctl` readback, and `--set` writes (`INT`, `BOOL`, `ENUM`, `BYTES`, hex, and relative syntax).
- [x] **Full Material 3 Manager UI:** Search by name or `#id`, 8 filter chips, favorites, draggable scrollbar, write-once ALSA factory baseline rollback, automatic deferred module queue for locked live controls, and explicit **Pin to Boot** (`service.sh` + `mixer_paths.xml`) backed by Room 3 transaction history and System Profile JSON export/import.

### Beyond the Original Plan (Shipped in v2.0.0 ALPHA)
- [x] **Audio Truth Engine (Modules 1–4):** Hardware PCM Proof (`HW_REFINE` + USB descriptors), Active Config Graph (`audio_effects` Ground Truth), zero-hardcode VDEX Volume Steps Cap Probe + live linearity chart (`15..100`), HAL Binary Truth (PAL / Legacy / AIDL / MTK / Exynos), and zero-hardcode **Dolby SW DAP Sample Rate Guard**.
- [x] **Qualcomm ACDB Tuner & SPF Graph Inspector:** AudioReach (SPF) + Legacy QDSP6 support, 7 dedicated audio path tabs, 3rd/4th microphone channel scopes, Overridify Fluence template filtering, OEM profile cloning preserving screen rotation, 700+ graph SPF Inspector with Cross-Graph Clone, `libacdb_probe.so` verification, JSON Recipe Manager, and rate-limit-free GitHub CDN lookup.
- [x] **SmartPA Amplifier Tuner & Inspector (`:core:smartpa-engine`):** Full tuning for **NXP/Goodix TFA98xx** (`.cnt` CRC32 rebuilder + SpeakerBoost PEQ), **Awinic** (ACF / MULTIBIN / SKTune v1–v7 + post-effect DSP + VBAT/Temp monitor), and **Cirrus Logic CS35L / CS40L** (WMFW/WMDR + CSPL + 10-band PEQ + Linear-Phase FIR + 3-band MBDRC + PROTECT_LITE + L/R stereo toggle), plus hardware detection for TI TAS, SIPA, FourSemi, Maxim, and Qualcomm WSA.
- [x] **Overridify Center (`liboverridify_scan.so` v11.1):** Live-progress ARM64 ELF64/DEX/RC scanner with **Audio**, **All Properties**, and **Batch Check** tabs, report export, and full upstream attribution in `AboutScreen.kt`.
- [x] **4-Tier Mount Fallback, Room 3.2 & Startup Performance:** Unified `NOMOUNT_VFS` layout, `ro-mirror` stock capture, Clean Rebuild & Clean Wipe, privacy-filtered Level-9 Support Pack ZIP (`PropPrivacyFilter`), Warm Hardware Cache, always-max refresh rate (including dialogs/sheets), and strict locale isolation.

---

## v2.0.x — Public ALPHA Stabilization & Hardware Expansion

> **Why now:** With the first public ALPHA in community hands, real-world device telemetry and Support Pack archives from `@nlsound_support` will expose vendor-specific HAL, ACDB, and amplifier quirks that cannot be observed on a handful of test phones.

### Focus Areas
*Codebase touchpoints:* `:core:audio-engine`, `:core:smartpa-engine`, `:core:root-engine`, `AboutScreen.kt`

- **Device & ROM Compatibility Hardening:** Fix Android 12–16 vendor audio policy, AIDL/PAL HAL, mixer routing, and mount-environment edge cases reported via Support Pack archives.
- **Broader SmartPA Amplifier Tuning:** Extend full read/write DSP and container tuning beyond TFA98xx, Awinic, and Cirrus Logic to additional detected amplifier families (such as Texas Instruments TAS25xx/27xx, SIPA, FourSemi, Maxim, and Qualcomm WSA) prioritized by real community dumps.
- **Minor Consistency Polish:** Align remaining legacy links in `AboutScreen.kt` (`t.me/nlsound_updates`), refine Tinymix standalone preset sharing if requested, and resolve alpha UI edge cases.

**v2.0.x Checklist**
- [ ] Triage and resolve device-specific issues from `@nlsound_support` Support Packs and opt-in crash telemetry.
- [ ] Expand SmartPA write adapters for additional amplifier families based on real device dumps.
- [ ] Update in-app Telegram channel URL in `AboutScreen.kt` to `t.me/nlsound_updates` and polish reported alpha UX glitches.

---

## v2.1 — Dolby Atmos DAX3 Sound Quality Dashboard & Danger Guards

> **Why:** Surfaces high-impact DSP parameters currently tucked inside deeper tuner tabs while adding unmistakable physical-safety guardrails around speaker protection switches.

### 1. Curated Sound Quality Dashboard on Dolby Remote
*Codebase touchpoints:* `DolbyTuningContent.kt`, `DolbyQuickTogglesBento.kt`, `DynamicsSection.kt`, `ParameterRegistry.kt`

Add a curated **"Sound Quality Dashboard"** directly on the `REMOTE` tab featuring audibly impactful controls with plain-language guidance (*What it does*, *Audible effect*, *Safe tip*):
- **Peak Limiter Ceiling (`peak-value` / `dplp`, `1..256`)** — Surfaced from `DynamicsSection.kt` with clear guidance on dynamic headroom vs. clipping.
- **Volume Leveler & Modeler** — Quick toggle and strength control for balanced loudness without crushing dynamics.
- **Bass Enhancer & Virtual Bass** — Fast access to low-end weight and sub-harmonic extension.
- **Dialogue Enhancer & Sibilance Suppressor** — Vocal clarity and harshness taming.
- **Audio Optimizer & 77-bin QMF PEQ Shortcut** — One-tap jump into room/headphone curve calibration and AutoEQ import.

### 2. Two-Step Danger Warnings & Active Alert Banner
*Codebase touchpoints:* `RegulatorSection.kt`, `DaxTuneStateHolder.kt`, `DolbyTuningContent.kt`

- **Protected switches:**
  - `regulator-enable` (`aron` — Speaker Regulator)
  - `regulator-speaker-dist-enable` (`arde` — Speaker Distortion / Clipping Protection)
- **Two-step confirmation flow:** Attempting to disable either protection opens a dedicated danger modal explaining the physical risk (thermal voice-coil burnout, mechanical excursion clipping on micro-speakers at high volume) requiring explicit secondary confirmation.
- **Persistent warning banner:** Whenever either protection is disabled, pin a high-contrast warning banner at the top of the Dolby screen with a one-tap **"Restore Speaker Protection"** action.

**v2.1 Checklist**
- [ ] Design and integrate Sound Quality Dashboard cards on `DolbyTuningContent` (`REMOTE` tab) surfacing `peak-value` and core audible DSP controls.
- [ ] Add plain-language effect guidance across EN / RU / ZH-CN string catalogs.
- [ ] Implement two-step danger confirmation dialog when disabling `regulator-enable` or `regulator-speaker-dist-enable`.
- [ ] Add persistent active-risk banner with one-tap speaker protection restore on Dolby screens.

---

## v2.2 — Community Full Audio Dumps & "Voluntary Help" Credits

> **Why:** Expanding hardware-aware support across hundreds of OEM ROMs depends on real device audio files. Making full dump submission effortless, secure, and visibly credited turns community testing into a sustainable feedback loop.

### 1. Full Device Audio Dump Collector
*Codebase touchpoints:* `SupportPackBuilder.kt`, `DiagnosticsScreen.kt`

Add a dedicated **"Submit Full Audio Dump"** workflow (separate from the lightweight troubleshooting Support Pack):
- Collects essential vendor audio files and runtime metadata into a single structured ZIP:
  - Audio XMLs (`/vendor/etc/audio*`, `mixer_paths*.xml`, `audio_policy*.xml`, `audio_effects*.xml`, `sound_trigger*`, `dax-default.xml`)
  - ACDB & SmartPA firmware inventory (and bounded calibration files within size budget)
  - Full ALSA mixer dump (`libalsa_pcm_probe.so`) across detected sound cards
  - `hardware_profile.json`, `dolby_environment.txt`, and privacy-filtered `overridify_props.tsv`
- **Pre-Upload Inspection:** Displays exact file list and total archive size (capped at `<= 45 MB` for Telegram Bot API compatibility) before upload, with an optional contributor name / Telegram `@username` field.

### 2. Secure One-Tap Telegram Delivery (Cloudflare Worker Proxy)
```mermaid
sequenceDiagram
    actor User
    participant App as NLSound App (GPL-3.0)
    participant Worker as Cloudflare Worker Proxy
    participant TG as Telegram (@nlsound_support)

    User->>App: Inspect files + enter optional @handle + Tap Send
    App->>Worker: POST /dump (multipart ZIP <= 45 MB + device metadata)
    Note over Worker: Bot Token stored ONLY in Cloudflare Secrets.<br/>Validates ZIP header, size cap & rate limit.
    Worker->>TG: Telegram Bot API sendDocument + structured caption
    TG-->>Worker: 200 OK (message_id)
    Worker-->>App: 200 OK (submission receipt)
    App-->>User: Show "Thank you for contributing!" badge
```

- **Zero secrets in APK:** The Telegram Bot Token never enters the repository or compiled APK.
- **Resilient fallback:** If offline, Worker unavailable, or archive exceeds 45 MB, automatically save to `/sdcard/Download/NLSound/`, copy the formatted device caption to clipboard, and open Android Share Sheet / [`t.me/nlsound_support`](https://t.me/nlsound_support).

### 3. Dynamic "Voluntary Help" Credits
*Codebase touchpoints:* `AboutScreen.kt`, new `contributors.json` in repo

- Host a lightweight `contributors.json` in the GitHub repository fetched via rate-limit-free `raw.githubusercontent.com` (matching `GitHubAcdbFetcher.kt`) with local caching:
  ```json
  {
    "updated_at": "2026-12-31",
    "contributors": [
      {
        "name": "@example_user",
        "device": "Xiaomi 17 Ultra",
        "contribution": "Full Audio, ACDB & Dolby DAX3 Dump"
      }
    ]
  }
  ```
- Once a submitted dump in `@nlsound_support` is verified, adding the contributor to `contributors.json` immediately displays them under **"Voluntary Help"** (*Добровольная помощь*) in `AboutScreen` for all users — with no APK update required.

**v2.2 Checklist**
- [ ] Extend `SupportPackBuilder` with Full Device Audio Dump packager, size budget enforcement (`<= 45 MB`), and pre-upload file preview UI.
- [ ] Deploy and document Cloudflare Worker proxy (`/dump`) with secret Bot Token, ZIP validation, and rate limiting.
- [ ] Implement one-tap upload client + offline Share Sheet fallback to `@nlsound_support`.
- [ ] Add `contributors.json` fetcher/cache and dynamic **"Voluntary Help"** section in `AboutScreen.kt`.
