# NLSound Roadmap

**English** · [Русский](ROADMAP.ru.md) · [Back to README](README.md)

This document defines the planned engineering milestones for **NLSound v2.x**. Every item is anchored to the current modular codebase (`:app`, `:core:audio-engine`, `:core:dax-model`, `:core:root-engine`) and our core product principles: hardware truth, full transparency, reversible changes, and strict open-source privacy.

---

## Milestone Overview

```mermaid
flowchart LR
    M1["v2.1\nSetup Wizard · Risk Gate\nPrivacy-First Telemetry"]
    M2["v2.2\nDolby Sound Quality\nDashboard & Danger Guards"]
    M3["v2.3\nExpert Tinymix Manager\n(libtinymix_ext)"]
    M4["v2.4\nFull Audio Dumps\n& Voluntary Help Credits"]

    M1 --> M2 --> M3 --> M4
```

| Milestone | Status | Primary Goal |
| :--- | :--- | :--- |
| [**v2.1**](#v21--cold-start-setup-wizard-safety-gate--privacy-first-telemetry) | Planned | First-run onboarding, interactive guide, typed risk acceptance, Expert Mode parity fix, and opt-in FOSS telemetry |
| [**v2.2**](#v22--dolby-atmos-dax3-sound-quality-dashboard--danger-guards) | Planned | Curated audible-impact Dolby dashboard + hard safety warnings for Speaker Regulator / Distortion Protection |
| [**v2.3**](#v23--expert-tinymix-manager) | Planned | Full manual ALSA mixer editor powered by bundled `libtinymix_ext.so` behind Expert Mode |
| [**v2.4**](#v24--community-full-audio-dumps--voluntary-help-credits) | Planned | One-tap full device audio dump submission to `@nlsound_support` via Cloudflare Worker + dynamic in-app contributor credits |

---

## v2.1 — Cold-Start Setup Wizard, Safety Gate & Privacy-First Telemetry

> **Why first:** Protects every new user from accidental hardware damage on day one, makes installer options immediately understandable, and begins gathering clean opt-in hardware statistics to guide Dolby and Tinymix priorities.

### 1. Mandatory Cold-Start Setup Wizard & Interactive Guide
*Codebase touchpoints:* `OnboardingScreen.kt`, `MainActivity.kt`, `AppPreferences.kt`, `TweakInspectorSheet.kt`, `SettingsScreen.kt`

Upgrade the existing skippable 4-step `OnboardingScreen` into a **non-bypassable one-time cold-start Setup Wizard** (re-launchable from Settings for reference without resetting consent):

1. **Language Selection** — Immediate in-app locale switch (`en` / `ru` / `zh-CN`) applied before any subsequent text is shown.
2. **Hardware Discovery Summary** — Live readout of detected SoC, codec, SmartPA amp, Dolby DAX3 stack, root manager, and audio config counts.
3. **Interactive Installer Guide** — Expandable, plain-language cards inside the wizard covering core sections:
   - *RX/TX Digital Gain* (what it does, safe bounds vs Expert Mode)
   - *Bit-Perfect / Direct PCM / Resampler*
   - *OEM Effects & Dolby Compatibility*
   - *ALSA Tinymix & ACDB Calibration*
   - *Golden Stock Backups & Bootloop Guard*
   - Plus contextual **`?` inspector triggers** (`TweakInspectorSheet.kt`) across the main tuning screens so users can revisit explanations at any time.
4. **Appearance** — Quick Theme Studio selection (`ThemeStudioCard`).
5. **Privacy & Voluntary Analytics (Opt-in)** — Transparent consent step (see below).
6. **Mandatory Risk & Liability Disclaimer Gate:**
   - Clear notice stating all root/audio modifications are performed strictly at the user's own risk and developers accept no liability for damaged speakers, amplifiers, or devices.
   - Requires **manual typed confirmation** (case-insensitive, trimmed):
     - English: `I understand`
     - Russian: `Понятно`
     - Simplified Chinese: `我明白`
   - **No Skip button**; hardware/gesture back cannot enter `MAIN` until confirmed. Persist versioned acceptance (`disclaimer_accepted_version`, `onboarding_completed`).

### 2. Expert Mode Boundary Fix
*Codebase touchpoints:* `DolbyDspTuner.kt`, `DolbyPropsSection.kt`

- Gate `TunerSection.PROPS` (AArch64 ELF64 Dolby property editor) behind `expertModeUnlocked` so behavior matches `settings_expert_desc` and enforces uniform hardware-risk protection.

### 3. Privacy-First Telemetry (No Google / Firebase SDKs)
*Codebase touchpoints:* new lightweight reporter using stdlib `java.net.HttpURLConnection` (matching `GitHubAcdbFetcher.kt`), `SettingsScreen.kt`, `OnboardingScreen.kt`

- **Why no Firebase SDK:** Keeps the app 100% compatible with GNU GPL-3.0, de-Googled custom ROMs / microG, and zero-bloat APK sizing, while eliminating proprietary tracker distrust in the root community.
- **Backend options:** Self-hosted / managed **Aptabase** (open-source, privacy-first REST API) or a shared **Cloudflare Worker + D1** endpoint (which also powers v2.4 dump delivery).
- **Strict Opt-In Policy:**
  - Two equal-weight choices in Setup Wizard (*Share Anonymous Hardware Stats* vs *Decline*). Zero network requests until explicitly enabled.
  - Toggleable at any time in *Settings → Privacy*.
  - Built-in **"Preview Telemetry JSON"** dialog so users can inspect the exact payload sent by their device.
- **Data Contract (Technical Only — Zero PII):**
  ```json
  {
    "schema": 1,
    "app_version": "2.1.0",
    "locale": "en",
    "android_sdk": 35,
    "root_manager": "KernelSU",
    "device": {
      "manufacturer": "OnePlus",
      "codename": "dodge",
      "soc": "SM8750",
      "codec": "wcd9395",
      "amp_vendor": "TAS2563",
      "dolby_dax_version": "3.8"
    },
    "enabled_categories": ["direct_pcm", "tinymix", "dolby_studio"],
    "health": {
      "bootloop_guard_triggered": false,
      "integrity_status": "CLEAN"
    }
  }
  ```
  *Never collected:* IMEI, serial numbers, Android ID/SSAID, IP addresses (not persisted), Google/Telegram accounts, MAC addresses, or personal files.

**v2.1 Checklist**
- [ ] Refactor `OnboardingScreen` into non-skippable cold-start wizard with versioned disclaimer gate (`I understand` / `Понятно` / `我明白`).
- [ ] Add interactive installer guide cards inside wizard + contextual `?` help coverage in `TweakInspectorSheet`.
- [ ] Gate `DolbyPropsSection` behind `expertModeUnlocked`.
- [ ] Implement opt-in `HttpURLConnection` telemetry client, Settings toggle, and live JSON payload preview sheet.

---

## v2.2 — Dolby Atmos DAX3 Sound Quality Dashboard & Danger Guards

> **Why:** Surfaces high-impact DSP parameters currently buried across deep sub-screens while adding unmistakable physical-safety guardrails around speaker protection controls.

### 1. Curated Sound Quality Dashboard on Dolby Remote
*Codebase touchpoints:* `DolbyTuningContent.kt`, `DolbyQuickTogglesBento.kt`, `DynamicsSection.kt`, `ParameterRegistry.kt`

Add a curated **"Sound Quality Dashboard"** directly on the `REMOTE` tab featuring real, audibly impactful controls with plain-language descriptions (*What it does*, *Audible effect*, *Safe tip*):
- **Peak Limiter Ceiling (`peak-value` / `dplp`, `1..256`)** — Surfaced from `DynamicsSection.kt` with clear guidance on dynamic headroom vs clipping.
- **Volume Leveler & Modeler** — Quick toggle + strength control for consistent loudness without crushing dynamics.
- **Bass Enhancer & Virtual Bass** — Fast access to low-end punch and sub-harmonic extension.
- **Dialogue Enhancer & Sibilance Suppressor** — Vocal clarity and harshness taming.
- **Audio Optimizer & 77-bin QMF PEQ Shortcut** — One-tap jump into room/headphone curve calibration and AutoEQ import.

### 2. Two-Step Danger Warnings & Active Alert Banner
*Codebase touchpoints:* `RegulatorSection.kt`, `DaxTuneStateHolder.kt`, `DolbyTuningContent.kt`

- **Protected toggles:**
  - `regulator-enable` (`aron` — Speaker Regulator)
  - `regulator-speaker-dist-enable` (`arde` — Speaker Distortion / Clipping Protection)
- **Two-step confirmation flow:** Attempting to disable either protection opens a dedicated danger modal explaining the concrete physical risk (thermal voice-coil burnout, mechanical excursion clipping on micro-speakers at high volume) requiring explicit secondary confirmation.
- **Persistent warning state:** Whenever either protection is disabled, render a persistent high-contrast warning banner at the top of the Dolby screen with a one-tap **"Restore Speaker Protection"** action.

**v2.2 Checklist**
- [ ] Design & integrate Sound Quality Dashboard cards on `DolbyTuningContent` (`REMOTE` tab) surfacing `peak-value` and core audible DSP controls.
- [ ] Add plain-language effect descriptions across EN/RU/ZH-CN string catalogs.
- [ ] Implement two-step danger confirmation dialog when disabling `regulator-enable` or `regulator-speaker-dist-enable`.
- [ ] Add persistent active-danger banner with one-tap protection restore on Dolby screens.

---

## v2.3 — Expert Tinymix Manager

> **Why:** Unlocks direct, full-device ALSA hardware control on top of our bundled `libtinymix_ext.so` — inspired by classic Tinymix Manager, rebuilt with modern Material 3 UI, live feedback, and NLSound's rollback safety net.

### 1. Strict Expert Mode Gate
*Codebase touchpoints:* `SettingsScreen.kt`, `SystemTuningContent.kt`, new `TinymixManagerScreen.kt`

- Accessible **only** when **Expert Mode** (`expert_mode == true`) is enabled in Settings.
- Reuses bundled `libtinymix_ext.so` deployed to `/data/adb/modules/nlsound_engine/bin/tinymix_ext` and existing `TinymixParser.kt` (`INT`, `BOOL`, `ENUM`, `BYTE`).

### 2. Full ALSA Control Explorer & Live Editor
*Codebase touchpoints:* `TinymixParser.kt`, `RealRootBackend.kt`, `NLSoundRootService.kt`

- **Multi-Card Selector:** Detect and switch ALSA sound cards (`-D <card>`).
- **Search & Filtering:** Instant search by control name/ID, filter chips by type (`INT`, `BOOL`, `ENUM`, `BYTE`), **Modified Only**, and **Favorites / Pinned**.
- **Type-Native Live Editors:**
  - `INT` — Bounded hardware-range slider + exact +/- numeric stepper (multi-channel aware).
  - `BOOL` — Native switch.
  - `ENUM` — Searchable bottom-sheet radio selector showing all valid kernel enum states.
  - `BYTE` — Validated hex/byte array editor.
- **Instant Live Apply:** Executes `tinymix_ext -D <card> set <id|name> <values...>` via UID-0 Binder service so users hear changes immediately.

### 3. Explicit Boot Persistence & Safety Center Integration
*Codebase touchpoints:* `UnifiedCompanionModuleManager.kt`, `TransactionExecutor.kt`, `RecoveryCenterScreen.kt`, `AuditDatabase.kt`

- **Explicit "Pin to Boot" (`service.sh`):** Live edits remain session-temporary until the user explicitly pins selected controls to persist across reboots via `nlsound_engine/service.sh` (kept cleanly decoupled from `mixer_paths` XML to prevent vendor HAL parse failures).
- **Stock Diff & Rollback:** Snapshot boot-time baseline values; show *Stock vs Live vs Pinned* diff; record persistent commits in the Room Audit Timeline; support one-tap **Reset to Boot Stock** and JSON preset import/export.

**v2.3 Checklist**
- [ ] Extend `RealRootBackend` / `TinymixParser` for full untruncated control enumeration across multiple `-D <card>` sound cards and single-control `set` commands.
- [ ] Build `TinymixManagerScreen` gated strictly behind `expert_mode` with search, filters, favorites, and type-native editors (`INT`/`BOOL`/`ENUM`/`BYTE`).
- [ ] Implement user-pinned custom `tinymix_ext` override storage serialized into `service.sh` without clobbering auto-synthesized rules.
- [ ] Integrate baseline diff, JSON preset export/import, Audit Timeline logging, and Safety Center reset.

---

## v2.4 — Community Full Audio Dumps & "Voluntary Help" Credits

> **Why:** Expanding NLSound's hardware-aware support across hundreds of OEM ROMs depends on real device audio configs. Making dump submission effortless, secure, and visibly credited turns community testing into a sustainable feedback loop.

### 1. Full Device Audio Dump Collector
*Codebase touchpoints:* `SupportPackBuilder.kt`, `DiagnosticsScreen.kt`

Add a dedicated **"Submit Full Audio Dump"** workflow (separate from the lightweight troubleshooting Support Pack):
- Collects essential vendor audio files & runtime metadata into a single structured ZIP:
  - Audio XMLs (`/vendor/etc/audio*`, `mixer_paths*.xml`, `audio_policy*.xml`, `audio_effects*.xml`, `sound_trigger*`, `dax-default.xml`)
  - ACDB file inventory (and bounded calibration files when within size budget)
  - Full `tinymix_ext` control dump across detected cards
  - `hardware_profile.json`, `dolby_environment.txt`, and filtered audio-related system properties
- **Pre-Upload Inspection:** Displays exact file list and total archive size (hard-capped at `<= 45 MB` for Telegram Bot API compatibility) before upload.
- Optional field for contributor display name / Telegram `@username` for in-app recognition.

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

- **Zero secrets in APK:** Telegram Bot Token never enters the repository or compiled APK.
- **Resilient fallback:** If offline, Worker unavailable, or archive exceeds 45 MB, automatically save to `/sdcard/Download/NLSound/`, copy the formatted device caption to clipboard, and open Android Share Sheet / [`t.me/nlsound_support`](https://t.me/nlsound_support).

### 3. Dynamic "Voluntary Help" Credits & Full Upstream Attribution
*Codebase touchpoints:* `AboutScreen.kt`, new `contributors.json` in repo

- Host a lightweight `contributors.json` in the GitHub repository fetched via rate-limit-free `raw.githubusercontent.com` (same pattern as `GitHubAcdbFetcher.kt`) with local caching:
  ```json
  {
    "updated_at": "2026-12-22",
    "contributors": [
      {
        "name": "@example_user",
        "device": "OnePlus 13 (dodge)",
        "contribution": "Full Audio & Dolby DAX3 Dump"
      }
    ]
  }
  ```
- Once a submitted dump in `@nlsound_support` is verified, adding the contributor to `contributors.json` immediately displays them under **"Voluntary Help"** (*Добровольная помощь*) in `AboutScreen` for all users — no APK update required.
- Also complete upstream attribution in `AboutScreen.kt` by explicitly crediting **Overridify** (`pohorg43/Overridify`, GPL-3.0) and **`libtinymix_ext`** alongside **DaxTune**.

**v2.4 Checklist**
- [ ] Extend `SupportPackBuilder` with Full Device Audio Dump packager, size budget enforcement (`<= 45 MB`), and file preview UI.
- [ ] Deploy & document Cloudflare Worker proxy (`/dump` + optional `/telemetry`) with secret Bot Token, ZIP validation, and rate limiting.
- [ ] Implement one-tap upload client + offline Share Sheet fallback to `@nlsound_support`.
- [ ] Add `contributors.json` fetcher/cache and **"Voluntary Help"** section + complete `Overridify`/`libtinymix_ext` credits in `AboutScreen`.
