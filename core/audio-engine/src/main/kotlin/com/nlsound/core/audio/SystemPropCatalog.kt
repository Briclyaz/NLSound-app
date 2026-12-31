package com.nlsound.core.audio

/**
 * Declarative, Ground-Truth-aware system property catalog replacing NLSound 1.0's blind
 * "dump everything into system.prop" approach.
 *
 * When [DeviceHardwareProfile.propTruth] is complete (verified via `liboverridify_scan.so`),
 * platform guards (`isQualcomm`, `isMtk`, `hasBtstackProps`) are ignored: each property must
 * prove it is actually read by an ELF binary, Dalvik DEX/VDEX, or init `.rc` trigger on THIS
 * device. Properties whose compiled ROM default already satisfies the desired value (and are
 * not overridden by an external source) are skipped cleanly as [PropResolutionStatus.SKIP_ALREADY_DEFAULT].
 *
 * When `propTruth` is unavailable or incomplete (e.g., pure-JVM unit tests without a device scan),
 * deterministic [PropResolutionStatus.FALLBACK_UNSCANNED] resolution uses the legacy guards.
 */
object SystemPropCatalog {

    fun isPropValueEquivalent(actual: String, desired: String): Boolean {
        val a = actual.trim().lowercase()
        val d = desired.trim().lowercase()
        if (a.isEmpty() || d.isEmpty()) return false
        if (a == d) return true
        if ((d == "false" || d == "0") && (a == "false" || a == "0")) return true
        if ((d == "true" || d == "1") && (a == "true" || a == "1")) return true
        return false
    }

    data class PropRuleCandidate(
        val key: String,
        val group: PropTweakGroup,
        val desiredValue: String,
        val requiresReboot: Boolean = defaultRequiresReboot(key),
        val legacyPlatformGuard: (DeviceHardwareProfile) -> Boolean = { true },
        val alreadySatisfiedPredicate: ((String) -> Boolean)? = null,
    ) {
        fun isSatisfiedBy(value: String): Boolean {
            val clean = value.trim()
            if (clean.isEmpty()) return false
            return alreadySatisfiedPredicate?.invoke(clean) ?: isPropValueEquivalent(clean, desiredValue)
        }
    }

    private fun defaultRequiresReboot(key: String): Boolean =
        key.startsWith("ro.") || key.startsWith("aaudio.") || key.startsWith("audio.") || key.startsWith("af.")

    private val staticRules: List<PropRuleCandidate> = listOf(
        // LIMITERS_DRC (MTK BesLoudness + Android AAC decoder DRC; Dolby-safe)
        PropRuleCandidate("persist.vendor.audiohal.besloudness_state", PropTweakGroup.LIMITERS_DRC, "0", legacyPlatformGuard = { it.isMtk }),
        PropRuleCandidate("ro.aac_drc_effect_type", PropTweakGroup.LIMITERS_DRC, "-1"),
        PropRuleCandidate("aac_drc_heavy", PropTweakGroup.LIMITERS_DRC, "0"),
        PropRuleCandidate("aac_drc_cut", PropTweakGroup.LIMITERS_DRC, "0"),
        PropRuleCandidate("aac_drc_boost", PropTweakGroup.LIMITERS_DRC, "0"),
        PropRuleCandidate("aac_drc_enc_target_level", PropTweakGroup.LIMITERS_DRC, "0"),
        PropRuleCandidate("aac_drc_reference_level", PropTweakGroup.LIMITERS_DRC, "-1"),

        // SAFE_VOLUME_AAC_DRC (Safe headphone volume bypass only; 100% Dolby-safe)
        PropRuleCandidate("audio.safemedia.bypass", PropTweakGroup.SAFE_VOLUME_AAC_DRC, "true"),
        PropRuleCandidate("audio.safemedia.force", PropTweakGroup.SAFE_VOLUME_AAC_DRC, "false"),
        PropRuleCandidate("audio.safemedia.csd.force", PropTweakGroup.SAFE_VOLUME_AAC_DRC, "false"),

        // RESAMPLER_ENGINE (static subset; cutoff_percent depends on active output sample rate).
        // Verified against AOSP AudioResampler.cpp / AudioResamplerDyn.cpp (libaudioprocessing.so):
        // - af.resampler.quality: 0..7 (default 6 = DYN_MED, >=8 resets to 0; 7 = DYN_HIGH with 131 MHz CPU guard)
        // - halflength: default 32 (multiple of 4 for NEON); 128 matches 144 dB stopband + 90-93% cutoff (~7.4% TBW)
        // - stopband: default 90 dB; 144 dB matches float32 mixer precision (24-bit mantissa = 144.5 dB), upgrade-only
        // - enable_at_samplerate: default 48000 (<0 disables PSD, 0 enables PSD at all sample rates)
        // - tbwcheat: default 0 (non-zero overrides cutoff_percent and allows aliasing past Nyquist)
        PropRuleCandidate("af.resampler.quality", PropTweakGroup.RESAMPLER_ENGINE, "7", alreadySatisfiedPredicate = { it.toIntOrNull() == 7 }),
        PropRuleCandidate("ro.audio.resampler.psd.enable_at_samplerate", PropTweakGroup.RESAMPLER_ENGINE, "0", alreadySatisfiedPredicate = { it.toIntOrNull() == 0 }),
        PropRuleCandidate("ro.audio.resampler.psd.halflength", PropTweakGroup.RESAMPLER_ENGINE, "128", alreadySatisfiedPredicate = { (it.toIntOrNull() ?: 0) >= 128 }),
        PropRuleCandidate("ro.audio.resampler.psd.stopband", PropTweakGroup.RESAMPLER_ENGINE, "144", alreadySatisfiedPredicate = { (it.toIntOrNull() ?: 0) >= 144 }),
        PropRuleCandidate("ro.audio.resampler.psd.tbwcheat", PropTweakGroup.RESAMPLER_ENGINE, "0", alreadySatisfiedPredicate = { it.toIntOrNull() == 0 }),
        PropRuleCandidate("ro.audio.flinger_standbytime_ms", PropTweakGroup.RESAMPLER_ENGINE, "3000", alreadySatisfiedPredicate = { (it.toIntOrNull() ?: 0) >= 3000 }),
        PropRuleCandidate("media.stagefright.audio.cbk", PropTweakGroup.RESAMPLER_ENGINE, "true"),
        PropRuleCandidate("vendor.audio.feature.extn_formats.enable", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.audio.feature.extn_flac_decoder.enable", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.audio.feature.extn_resampler.enable", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.qc2audio.per_frame.flac.dec.enabled", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.audio.flac.sw.decoder.24bit", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.audio.use.sw.alac.decoder", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.audio.use.sw.ape.decoder", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.audio.usb.disable.sidetone", PropTweakGroup.RESAMPLER_ENGINE, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("ro.vendor.mtk_hifiaudio_support", PropTweakGroup.RESAMPLER_ENGINE, "1", legacyPlatformGuard = { it.isMtk }),
        PropRuleCandidate("ro.vendor.mtk_audio_alac_support", PropTweakGroup.RESAMPLER_ENGINE, "1", legacyPlatformGuard = { it.isMtk }),
        PropRuleCandidate("ro.vendor.mtk_audio_ape_support", PropTweakGroup.RESAMPLER_ENGINE, "1", legacyPlatformGuard = { it.isMtk }),
        PropRuleCandidate("ro.vendor.mtk_audio_flac_support", PropTweakGroup.RESAMPLER_ENGINE, "1", legacyPlatformGuard = { it.isMtk }),

        // AAUDIO_MMAP
        PropRuleCandidate("aaudio.mmap_policy", PropTweakGroup.AAUDIO_MMAP, "2", alreadySatisfiedPredicate = { (it.toIntOrNull() ?: -1) >= 2 }),
        PropRuleCandidate("aaudio.mmap_exclusive_policy", PropTweakGroup.AAUDIO_MMAP, "2", alreadySatisfiedPredicate = { (it.toIntOrNull() ?: -1) >= 2 }),
        PropRuleCandidate("aaudio.hw_burst_min_usec", PropTweakGroup.AAUDIO_MMAP, "4000", alreadySatisfiedPredicate = { (it.toIntOrNull() ?: -1) in 1..4000 }),
        PropRuleCandidate("aaudio.mixer_bursts", PropTweakGroup.AAUDIO_MMAP, "2", alreadySatisfiedPredicate = { (it.toIntOrNull() ?: -1) in 1..2 }),
        PropRuleCandidate("audio.sys.routing.latency", PropTweakGroup.AAUDIO_MMAP, "0", alreadySatisfiedPredicate = { it.toIntOrNull() == 0 }),
        PropRuleCandidate("vendor.audio.adm.buffering.ms", PropTweakGroup.AAUDIO_MMAP, "2", legacyPlatformGuard = { it.isQualcomm }, alreadySatisfiedPredicate = { (it.toIntOrNull() ?: -1) in 1..2 }),

        // HIFI_DIRECT_PATH
        PropRuleCandidate("persist.audio.hifi.int_codec", PropTweakGroup.HIFI_DIRECT_PATH, "true"),
        PropRuleCandidate("persist.vendor.audio.hifi.int_codec", PropTweakGroup.HIFI_DIRECT_PATH, "true"),
        PropRuleCandidate("vendor.audio.feature.hifi_audio.enable", PropTweakGroup.HIFI_DIRECT_PATH, "true"),
        PropRuleCandidate("vendor.audio.tunnel.encode", PropTweakGroup.HIFI_DIRECT_PATH, "false"),
        PropRuleCandidate("vendor.audio.playback.dsp.pathdelay", PropTweakGroup.HIFI_DIRECT_PATH, "false"),

        // BLUETOOTH
        PropRuleCandidate("persist.bluetooth.disableabsvol", PropTweakGroup.BLUETOOTH, "true"),
        PropRuleCandidate("persist.bluetooth.a2dp_aac.vbr_supported", PropTweakGroup.BLUETOOTH, "true"),
        PropRuleCandidate("persist.bluetooth.sbc_hd_higher_bitrate", PropTweakGroup.BLUETOOTH, "1"),
        PropRuleCandidate("persist.vendor.qcom.bluetooth.aac_vbr_ctl.enabled", PropTweakGroup.BLUETOOTH, "true", legacyPlatformGuard = { it.isQualcomm }),
        PropRuleCandidate("vendor.btstack.absolute_volume", PropTweakGroup.BLUETOOTH, "false", legacyPlatformGuard = { it.hasBtstackProps }),
        PropRuleCandidate("persist.vendor.btstack.absolute_volume", PropTweakGroup.BLUETOOTH, "false", legacyPlatformGuard = { it.hasBtstackProps }),
        PropRuleCandidate("persist.vendor.btstack.absvolfeature", PropTweakGroup.BLUETOOTH, "false", legacyPlatformGuard = { it.hasBtstackProps }),

        // SPATIALIZER
        PropRuleCandidate("ro.audio.spatializer_enabled", PropTweakGroup.SPATIALIZER, "false"),
        PropRuleCandidate("ro.audio.spatializer_binaural_enabled", PropTweakGroup.SPATIALIZER, "false"),
        PropRuleCandidate("ro.audio.spatializer_transaural_enabled", PropTweakGroup.SPATIALIZER, "false"),
        PropRuleCandidate("persist.vendor.audio.spatializer.enabled", PropTweakGroup.SPATIALIZER, "false"),

        // OEM_DSP_BYPASS (Dolby-safe rival OEM DSPs)
        PropRuleCandidate("ro.vendor.audio.sfx.dirac", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("persist.vendor.audio.dirac.enable", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("vendor.audio.dirac.enable", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("ro.vendor.audio.sfx.harmankardon", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("ro.vendor.audio.misound.bluetooth.enable", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("persist.vendor.audio.misoundasc", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("ro.vendor.audio.sfx.audiovisual", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("ro.vendor.audio.sfx.oreality", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("persist.vendor.audio.oreality.enable", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("ro.vendor.audio.dts.sfx", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("vendor.audio.dts.sfx", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("persist.audio.dts_effects", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("ro.vendor.audio.sfx.waves", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("persist.vendor.audio.waves.enable", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("ro.vendor.audio.sfx.holosound", PropTweakGroup.OEM_DSP_BYPASS, "false"),
        PropRuleCandidate("persist.vendor.audio.holosound.enable", PropTweakGroup.OEM_DSP_BYPASS, "false"),

        // DISABLE_ALL_EFFECTS (explicitly disables Dolby Atmos too)
        PropRuleCandidate("ro.audio.spatializer.headtracking_enabled", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("persist.vendor.audio.spatializer.speaker_enabled", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("vendor.audio.hph_mbdrc.enabled", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("vendor.audio.vol_based_mbdrc.enabled", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("vendor.audio.feature.matrix.limiter.enable", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("persist.vendor.audio.playback.mch.downsample", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("vendor.audio.playback.mch.downsample", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("ro.vendor.audio.dolby.dax.support", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("ro.vendor.dolby.dax.version", PropTweakGroup.DISABLE_ALL_EFFECTS, "none"),
        PropRuleCandidate("ro.vendor.audio.dolby.surround.enable", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("ro.vendor.audio.nosupport_bt_dolby", PropTweakGroup.DISABLE_ALL_EFFECTS, "true"),
        PropRuleCandidate("vendor.audio.dolby.ds2.enabled", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("persist.vendor.audio.dolby.disable", PropTweakGroup.DISABLE_ALL_EFFECTS, "true"),
        PropRuleCandidate("ro.dirac.acs.controller", PropTweakGroup.DISABLE_ALL_EFFECTS, "none"),
        PropRuleCandidate("persist.dirac.acs.ignore", PropTweakGroup.DISABLE_ALL_EFFECTS, "true"),
        PropRuleCandidate("vendor.audio.use.dts_eagle", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("audio.safx.pbe.enabled", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
        PropRuleCandidate("audio.pp.asphere.enabled", PropTweakGroup.DISABLE_ALL_EFFECTS, "false"),
    )

    private val keyToGroupMap: Map<String, PropTweakGroup> by lazy {
        buildMap {
            put("ro.config.media_vol_steps", PropTweakGroup.VOLUME_STEPS)
            for (bw in listOf(16, 24, 32)) {
                put("persist.audio.format.${bw}bit", PropTweakGroup.BIT_DEPTH)
                put("persist.vendor.audio.format.${bw}bit", PropTweakGroup.BIT_DEPTH)
            }
            put("ro.audio.resampler.psd.cutoff_percent", PropTweakGroup.RESAMPLER_ENGINE)
            for (r in staticRules) {
                put(r.key, r.group)
            }
        }
    }

    fun allCandidateKeys(): Set<String> = keyToGroupMap.keys

    fun groupForKey(key: String): PropTweakGroup? = keyToGroupMap[key]

    fun candidatesForConfig(config: TweakConfig, hw: DeviceHardwareProfile): List<PropRuleCandidate> {
        val out = mutableListOf<PropRuleCandidate>()

        if (!hw.isVolumeStepsProtected) {
            config.volumeSteps?.let { steps ->
                out += PropRuleCandidate("ro.config.media_vol_steps", PropTweakGroup.VOLUME_STEPS, steps.toString())
            }
        }

        config.bitDepth.bitWidth?.let { bw ->
            out += PropRuleCandidate("persist.audio.format.${bw}bit", PropTweakGroup.BIT_DEPTH, "true")
            out += PropRuleCandidate("persist.vendor.audio.format.${bw}bit", PropTweakGroup.BIT_DEPTH, "true")
        }

        if (config.disableLimitersAndDrc) {
            out += staticRules.filter { it.group == PropTweakGroup.LIMITERS_DRC }
        }
        if (config.bypassSafeVolumeAndAacDrc) {
            out += staticRules.filter { it.group == PropTweakGroup.SAFE_VOLUME_AAC_DRC }
        }
        if (config.buildPropEngineTweaks) {
            val effectiveCutoffOption = listOfNotNull(
                config.sampleRate,
                config.wiredSampleRate,
                config.speakerSampleRate,
                config.usbSampleRate,
            ).maxByOrNull { it.hz ?: 0 } ?: config.sampleRate
            val cutoffInt = effectiveCutoffOption.cutoffPercent.toIntOrNull() ?: 90
            out += PropRuleCandidate(
                key = "ro.audio.resampler.psd.cutoff_percent",
                group = PropTweakGroup.RESAMPLER_ENGINE,
                desiredValue = cutoffInt.toString(),
                // Stock AOSP default is 100 (no transition margin); respect OEM PSD tuning already in [target..98].
                alreadySatisfiedPredicate = { val v = it.toIntOrNull(); v != null && v in cutoffInt..98 },
            )
            out += staticRules.filter { it.group == PropTweakGroup.RESAMPLER_ENGINE }
        }
        if (config.aaudioMmapLowLatency) {
            out += staticRules.filter { it.group == PropTweakGroup.AAUDIO_MMAP }
        }
        if (config.hifiDirectPathProps) {
            out += staticRules.filter { it.group == PropTweakGroup.HIFI_DIRECT_PATH }
        }
        if (config.bluetoothOptimization) {
            out += staticRules.filter { it.group == PropTweakGroup.BLUETOOTH }
        }
        if (config.effectiveDisableSpatializer) {
            out += staticRules.filter { it.group == PropTweakGroup.SPATIALIZER }
        }
        if (config.effectiveDisableOemEffects) {
            out += staticRules.filter { it.group == PropTweakGroup.OEM_DSP_BYPASS }
        }
        if (config.isDisableAllEffects) {
            out += staticRules.filter { it.group == PropTweakGroup.DISABLE_ALL_EFFECTS }
        }

        return out
    }

    fun resolve(
        config: TweakConfig,
        hw: DeviceHardwareProfile,
        liveProps: Map<String, String> = emptyMap(),
    ): PropResolutionResult {
        val truth = hw.propTruth
        val useTruth = truth != null && truth.isComplete
        val propsToApply = LinkedHashMap<String, String>()
        val decisions = mutableListOf<PropDecisionRecord>()

        for (rule in candidatesForConfig(config, hw)) {
            val truthEntry = if (useTruth) truth.lookup(rule.key) else null
            val liveVal = liveProps[rule.key]?.trim()?.takeIf { it.isNotEmpty() }
                ?: truthEntry?.liveValue?.trim()?.takeIf { it.isNotEmpty() }

            if (!useTruth) {
                if (!rule.legacyPlatformGuard(hw)) continue
                propsToApply[rule.key] = rule.desiredValue
                decisions += PropDecisionRecord(
                    key = rule.key,
                    group = rule.group,
                    desiredValue = rule.desiredValue,
                    currentValue = liveVal,
                    status = PropResolutionStatus.FALLBACK_UNSCANNED,
                    requiresReboot = rule.requiresReboot,
                )
                continue
            }

            val entry = truthEntry
            if (entry == null || !entry.isAlive) {
                decisions += PropDecisionRecord(
                    key = rule.key,
                    group = rule.group,
                    desiredValue = rule.desiredValue,
                    currentValue = liveVal,
                    status = PropResolutionStatus.SKIP_DEAD_PLACEBO,
                    requiresReboot = rule.requiresReboot,
                )
                continue
            }

            val effDefault = if (liveVal == null) entry.effectiveCurrentValue() else entry.compiledDefault
            val hasConcreteDefault = entry.primaryVerdict == PropVerdictKind.DEFAULT_BOOL ||
                entry.primaryVerdict == PropVerdictKind.DEFAULT_INT ||
                entry.primaryVerdict == PropVerdictKind.DEFAULT_FLOAT ||
                entry.primaryVerdict == PropVerdictKind.DEFAULT_STR
            val defaultSatisfies = hasConcreteDefault && effDefault != null && rule.isSatisfiedBy(effDefault)
            val liveSatisfies = liveVal == null || rule.isSatisfiedBy(liveVal)
            val liveSatisfiesSystem = liveVal != null && rule.isSatisfiedBy(liveVal) && entry.valueOrigin != PropValueOrigin.NLSOUND_MODULE
            val overriddenByExternal = entry.valueOrigin == PropValueOrigin.EXTERNAL_MODULE && liveVal != null && !rule.isSatisfiedBy(liveVal)

            if ((defaultSatisfies && liveSatisfies && !overriddenByExternal) || liveSatisfiesSystem) {
                decisions += PropDecisionRecord(
                    key = rule.key,
                    group = rule.group,
                    desiredValue = rule.desiredValue,
                    currentValue = liveVal ?: effDefault,
                    compiledDefault = entry.compiledDefault,
                    status = PropResolutionStatus.SKIP_ALREADY_DEFAULT,
                    hits = entry.hits,
                    valueOrigin = entry.valueOrigin,
                    originDetail = entry.originDetail,
                    requiresReboot = rule.requiresReboot,
                )
            } else {
                propsToApply[rule.key] = rule.desiredValue
                decisions += PropDecisionRecord(
                    key = rule.key,
                    group = rule.group,
                    desiredValue = rule.desiredValue,
                    currentValue = liveVal ?: effDefault,
                    compiledDefault = entry.compiledDefault,
                    status = PropResolutionStatus.APPLY,
                    hits = entry.hits,
                    valueOrigin = entry.valueOrigin,
                    originDetail = entry.originDetail,
                    requiresReboot = rule.requiresReboot,
                )
            }
        }

        for ((rawKey, rawVal) in config.customSystemProps) {
            val key = rawKey.trim()
            val desired = rawVal.trim()
            if (!OverridifyAudioClassifier.isValidPropertyKey(key)) continue
            decisions.removeAll { it.key == key }
            propsToApply[key] = desired
            val truthEntry = if (useTruth) truth.lookup(key) else null
            val liveVal = liveProps[key]?.trim()?.takeIf { it.isNotEmpty() }
                ?: truthEntry?.liveValue?.trim()?.takeIf { it.isNotEmpty() }
            decisions += PropDecisionRecord(
                key = key,
                group = PropTweakGroup.CUSTOM_OVERRIDES,
                desiredValue = desired,
                currentValue = liveVal ?: truthEntry?.effectiveCurrentValue(),
                compiledDefault = truthEntry?.compiledDefault,
                status = PropResolutionStatus.APPLY,
                hits = truthEntry?.hits.orEmpty(),
                valueOrigin = truthEntry?.valueOrigin ?: PropValueOrigin.UNKNOWN,
                originDetail = truthEntry?.originDetail.orEmpty(),
                requiresReboot = key.startsWith("ro.") ||
                    key.startsWith("aaudio.") ||
                    key.startsWith("audio.") ||
                    key.startsWith("af."),
            )
        }

        return PropResolutionResult(propsToApply = propsToApply, decisions = decisions)
    }

    fun computeGroupSupport(
        hw: DeviceHardwareProfile,
        liveProps: Map<String, String> = emptyMap(),
    ): Map<PropTweakGroup, PropGroupSupportSummary> {
        val probeConfig = TweakConfig(
            volumeSteps = 30,
            bitDepth = BitDepthOption.BIT_24,
            disableLimitersAndDrc = true,
            bypassSafeVolumeAndAacDrc = true,
            buildPropEngineTweaks = true,
            aaudioMmapLowLatency = true,
            hifiDirectPathProps = true,
            bluetoothOptimization = true,
            effectsPolicy = EffectsPolicyOption.DISABLE_ALL,
        )
        val result = resolve(probeConfig, hw, liveProps)
        val grouped = result.decisions.groupBy { it.group }
        return PropTweakGroup.entries.associateWith { group ->
            val items = grouped[group].orEmpty()
            val alive = items.count { it.status != PropResolutionStatus.SKIP_DEAD_PLACEBO }
            val dead = items.count { it.status == PropResolutionStatus.SKIP_DEAD_PLACEBO }
            val alreadySat = items.count { it.status == PropResolutionStatus.SKIP_ALREADY_DEFAULT }
            val actionable = items.count { it.status == PropResolutionStatus.APPLY || it.status == PropResolutionStatus.FALLBACK_UNSCANNED }
            PropGroupSupportSummary(
                group = group,
                totalRules = items.size,
                aliveCount = alive,
                deadCount = dead,
                alreadySatisfiedCount = alreadySat,
                actionableCount = actionable,
            )
        }
    }
}
