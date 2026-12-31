package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPropCatalogAndTruthTest {

    @Test
    fun `skips dead placebo props when propTruth is complete`() {
        val truth = PropTruthReport(
            scannerVersion = "v10.3-NativeDEX-TSV",
            isComplete = true,
            entries = mapOf(
                "ro.vendor.audio.sfx.dirac" to PropTruthEntry(
                    key = "ro.vendor.audio.sfx.dirac",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "true",
                    hits = listOf(PropBinaryHit("/vendor/lib64/libdirac.so", "libdirac.so", PropHookSource.ELF_NATIVE, PropVerdictKind.DEFAULT_BOOL, "true")),
                ),
            ),
        )
        val hw = DeviceHardwareProfile(propTruth = truth)
        val res = SystemPropCatalog.resolve(TweakConfig(disableOemEffects = true), hw)

        // Only dirac is alive; waves/dts/misound/etc. are filtered out as SKIP_DEAD_PLACEBO
        assertEquals(setOf("ro.vendor.audio.sfx.dirac"), res.propsToApply.keys)
        val deadCount = res.decisions.count { it.status == PropResolutionStatus.SKIP_DEAD_PLACEBO }
        assertTrue(deadCount > 5)
    }

    @Test
    fun `skips prop when compiled ROM default already satisfies target`() {
        val truth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "audio.safemedia.csd.force" to PropTruthEntry(
                    key = "audio.safemedia.csd.force",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                    valueOrigin = PropValueOrigin.ROM_BINARY_DEFAULT,
                ),
                "audio.safemedia.bypass" to PropTruthEntry(
                    key = "audio.safemedia.bypass",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                    valueOrigin = PropValueOrigin.ROM_BINARY_DEFAULT,
                ),
            ),
        )
        val hw = DeviceHardwareProfile(propTruth = truth)
        val res = SystemPropCatalog.resolve(TweakConfig(bypassSafeVolumeAndAacDrc = true), hw)

        assertFalse(res.propsToApply.containsKey("audio.safemedia.csd.force"))
        assertEquals("true", res.propsToApply["audio.safemedia.bypass"])
        assertEquals(
            PropResolutionStatus.SKIP_ALREADY_DEFAULT,
            res.decisions.first { it.key == "audio.safemedia.csd.force" }.status,
        )
    }

    @Test
    fun `separates AAC DRC props into LIMITERS_DRC and includes audio safemedia force in SAFE_VOLUME_AAC_DRC`() {
        val hw = DeviceHardwareProfile()
        val safeProps = AudioPatchFunctions.synthesizeSystemProps(
            TweakConfig(bypassSafeVolumeAndAacDrc = true),
            hw,
        )
        assertEquals("true", safeProps["audio.safemedia.bypass"])
        assertEquals("false", safeProps["audio.safemedia.force"])
        assertEquals("false", safeProps["audio.safemedia.csd.force"])
        assertFalse(safeProps.containsKey("ro.aac_drc_effect_type"))
        assertFalse(safeProps.containsKey("aac_drc_heavy"))

        val drcProps = AudioPatchFunctions.synthesizeSystemProps(
            TweakConfig(disableLimitersAndDrc = true),
            hw,
        )
        assertEquals("-1", drcProps["ro.aac_drc_effect_type"])
        assertEquals("0", drcProps["aac_drc_heavy"])
        assertEquals("0", drcProps["aac_drc_cut"])
        assertEquals("0", drcProps["aac_drc_boost"])
        assertEquals("0", drcProps["aac_drc_enc_target_level"])
        assertEquals("-1", drcProps["aac_drc_reference_level"])
        assertFalse(drcProps.containsKey("audio.safemedia.bypass"))
    }

    @Test
    fun `applies prop when external module overrides satisfied compiled default`() {
        val truth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "audio.safemedia.csd.force" to PropTruthEntry(
                    key = "audio.safemedia.csd.force",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                    valueOrigin = PropValueOrigin.EXTERNAL_MODULE,
                    originDetail = "other_mod",
                ),
            ),
        )
        val hw = DeviceHardwareProfile(propTruth = truth)
        val res = SystemPropCatalog.resolve(
            config = TweakConfig(bypassSafeVolumeAndAacDrc = true),
            hw = hw,
            liveProps = mapOf("audio.safemedia.csd.force" to "true"),
        )
        assertEquals("false", res.propsToApply["audio.safemedia.csd.force"])
    }

    @Test
    fun `computeGroupSupport marks unsupported groups cleanly`() {
        val truth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.audio.spatializer_enabled" to PropTruthEntry(
                    key = "ro.audio.spatializer_enabled",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                ),
            ),
        )
        val hw = DeviceHardwareProfile(propTruth = truth)
        val support = SystemPropCatalog.computeGroupSupport(hw)
        assertTrue(support.getValue(PropTweakGroup.SPATIALIZER).isSupportedOnDevice)
        assertEquals(1, support.getValue(PropTweakGroup.SPATIALIZER).alreadySatisfiedCount)
        assertFalse(support.getValue(PropTweakGroup.OEM_DSP_BYPASS).isSupportedOnDevice)
    }

    @Test
    fun `auditor marks dead groups UNAVAILABLE and satisfied compiled defaults ALREADY_DONE`() {
        val truth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "audio.safemedia.bypass" to PropTruthEntry(
                    key = "audio.safemedia.bypass",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "true",
                ),
            ),
        )
        val hw = DeviceHardwareProfile(propTruth = truth)
        val audit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = hw,
                liveProps = emptyMap(),
            ),
        )

        assertEquals(
            TweakComplianceState.UNAVAILABLE,
            audit.getValue(TweakCheckId.BUILDPROP_RESAMPLER).state,
        )
        assertEquals(
            TweakComplianceState.UNAVAILABLE,
            audit.getValue(TweakCheckId.HIFI_DIRECT_PATH).state,
        )
        assertEquals(
            TweakComplianceState.ALREADY_DONE,
            audit.getValue(TweakCheckId.SAFE_VOLUME_AAC_DRC).state,
        )
    }

    @Test
    fun `effectiveCurrentValue follows strict Overridify Ground-Truth rules`() {
        val withLive = PropTruthEntry(
            key = "audio.safemedia.bypass",
            isAlive = true,
            primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
            compiledDefault = "false",
            liveValue = "true",
        )
        assertEquals("true", withLive.effectiveCurrentValue())

        val boolDefault = PropTruthEntry(
            key = "audio.safemedia.bypass",
            isAlive = true,
            primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
            compiledDefault = "false",
        )
        assertEquals("false", boolDefault.effectiveCurrentValue())

        val emptyStr = PropTruthEntry(
            key = "persist.bluetooth.disableabsvol",
            isAlive = true,
            primaryVerdict = PropVerdictKind.DEFAULT_STR,
            compiledDefault = "",
        )
        assertEquals("\"\"", emptyStr.effectiveCurrentValue())

        val dynamicDefault = PropTruthEntry(
            key = "audio.safemedia.csd.force",
            isAlive = true,
            primaryVerdict = PropVerdictKind.DYNAMIC_DEFAULT,
        )
        assertEquals(null, dynamicDefault.effectiveCurrentValue())

        val intDefault = PropTruthEntry(
            key = "ro.config.media_vol_steps",
            isAlive = true,
            primaryVerdict = PropVerdictKind.DEFAULT_INT,
            compiledDefault = "15",
        )
        assertEquals("15", intDefault.effectiveCurrentValue())
    }

    @Test
    fun `treats 0 and false and 1 and true as equivalent`() {
        val truth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "audio.safemedia.csd.force" to PropTruthEntry(
                    key = "audio.safemedia.csd.force",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DYNAMIC_DEFAULT,
                    liveValue = "0",
                    valueOrigin = PropValueOrigin.BUILD_PROP,
                ),
                "audio.safemedia.bypass" to PropTruthEntry(
                    key = "audio.safemedia.bypass",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DYNAMIC_DEFAULT,
                    liveValue = "1",
                    valueOrigin = PropValueOrigin.BUILD_PROP,
                ),
            ),
        )
        val hw = DeviceHardwareProfile(propTruth = truth)
        val res = SystemPropCatalog.resolve(TweakConfig(bypassSafeVolumeAndAacDrc = true), hw)
        assertFalse(res.propsToApply.containsKey("audio.safemedia.csd.force"))
        assertFalse(res.propsToApply.containsKey("audio.safemedia.bypass"))

        val audit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = hw,
                liveProps = mapOf("audio.safemedia.csd.force" to "0", "audio.safemedia.bypass" to "1"),
            ),
        )
        assertEquals(TweakComplianceState.ALREADY_DONE, audit.getValue(TweakCheckId.SAFE_VOLUME_AAC_DRC).state)
    }

    @Test
    fun `auditSpatializer uses propTruth instead of dead liveProps`() {
        val deadTruth = PropTruthReport(isComplete = true, entries = emptyMap())
        val deadAudit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = DeviceHardwareProfile(propTruth = deadTruth),
                liveProps = mapOf("ro.audio.spatializer_enabled" to "true"),
            ),
        )
        assertEquals(TweakComplianceState.UNAVAILABLE, deadAudit.getValue(TweakCheckId.DISABLE_SPATIALIZER).state)

        val defaultTrueTruth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.audio.spatializer_enabled" to PropTruthEntry(
                    key = "ro.audio.spatializer_enabled",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "true",
                ),
            ),
        )
        val recAudit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = DeviceHardwareProfile(propTruth = defaultTrueTruth),
                liveProps = emptyMap(),
            ),
        )
        assertEquals(TweakComplianceState.RECOMMENDED, recAudit.getValue(TweakCheckId.DISABLE_SPATIALIZER).state)

        val defaultFalseTruth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.audio.spatializer_enabled" to PropTruthEntry(
                    key = "ro.audio.spatializer_enabled",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                ),
            ),
        )
        val doneAudit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = DeviceHardwareProfile(propTruth = defaultFalseTruth),
                liveProps = emptyMap(),
            ),
        )
        assertEquals(TweakComplianceState.ALREADY_DONE, doneAudit.getValue(TweakCheckId.DISABLE_SPATIALIZER).state)
    }

    @Test
    fun `auditOemEffects uses propTruth for compiled defaults and ignores dead props`() {
        val deadTruth = PropTruthReport(isComplete = true, entries = emptyMap())
        val deadAudit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = DeviceHardwareProfile(propTruth = deadTruth),
                liveProps = mapOf("ro.vendor.audio.sfx.dirac" to "true"),
            ),
        )
        assertEquals(TweakComplianceState.UNAVAILABLE, deadAudit.getValue(TweakCheckId.DISABLE_OEM_EFFECTS).state)

        val aliveTruth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.vendor.audio.sfx.dirac" to PropTruthEntry(
                    key = "ro.vendor.audio.sfx.dirac",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "true",
                ),
            ),
        )
        val recAudit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = DeviceHardwareProfile(propTruth = aliveTruth),
                liveProps = emptyMap(),
            ),
        )
        assertEquals(TweakComplianceState.RECOMMENDED, recAudit.getValue(TweakCheckId.DISABLE_OEM_EFFECTS).state)
    }

    @Test
    fun `auditDisableAllEffects includes alive DISABLE_ALL_EFFECTS props`() {
        val cleanXml = listOf("<audio_effects_conf><effects/></audio_effects_conf>")
        val unsatTruth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.vendor.audio.dolby.dax.support" to PropTruthEntry(
                    key = "ro.vendor.audio.dolby.dax.support",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "true",
                ),
            ),
        )
        val partial = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = DeviceHardwareProfile(propTruth = unsatTruth),
                audioEffectsXmlSamples = cleanXml,
            ),
        )
        assertEquals(TweakComplianceState.PARTIAL, partial.getValue(TweakCheckId.DISABLE_ALL_EFFECTS).state)

        val satTruth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.vendor.audio.dolby.dax.support" to PropTruthEntry(
                    key = "ro.vendor.audio.dolby.dax.support",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                    compiledDefault = "false",
                ),
            ),
        )
        val done = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = DeviceHardwareProfile(propTruth = satTruth),
                audioEffectsXmlSamples = cleanXml,
            ),
        )
        assertEquals(TweakComplianceState.ALREADY_DONE, done.getValue(TweakCheckId.DISABLE_ALL_EFFECTS).state)
    }

    @Test
    fun `auditDrcAndLimiters gates MTK besloudness prop on propTruth`() {
        val mtkHwNoProp = DeviceHardwareProfile(
            socPlatform = "mt6989",
            isMtk = true,
            propTruth = PropTruthReport(isComplete = true, entries = emptyMap()),
        )
        val dead = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(hw = mtkHwNoProp),
        )
        assertEquals(TweakComplianceState.UNAVAILABLE, dead.getValue(TweakCheckId.DRC_LIMITERS).state)

        val mtkHwAliveZero = DeviceHardwareProfile(
            socPlatform = "mt6989",
            isMtk = true,
            propTruth = PropTruthReport(
                isComplete = true,
                entries = mapOf(
                    "persist.vendor.audiohal.besloudness_state" to PropTruthEntry(
                        key = "persist.vendor.audiohal.besloudness_state",
                        isAlive = true,
                        primaryVerdict = PropVerdictKind.DEFAULT_INT,
                        compiledDefault = "0",
                    ),
                ),
            ),
        )
        val done = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(hw = mtkHwAliveZero),
        )
        assertEquals(TweakComplianceState.ALREADY_DONE, done.getValue(TweakCheckId.DRC_LIMITERS).state)
    }

    @Test
    fun `resampler props only upgrade upward, include quality and halflength, and respect per-route sample rate`() {
        val entries = mapOf(
            "af.resampler.quality" to PropTruthEntry(
                key = "af.resampler.quality",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_INT,
                compiledDefault = "0",
            ),
            "ro.audio.resampler.psd.halflength" to PropTruthEntry(
                key = "ro.audio.resampler.psd.halflength",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_INT,
                compiledDefault = "32",
            ),
            "ro.audio.resampler.psd.stopband" to PropTruthEntry(
                key = "ro.audio.resampler.psd.stopband",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_INT,
                compiledDefault = "90",
            ),
            "ro.audio.resampler.psd.cutoff_percent" to PropTruthEntry(
                key = "ro.audio.resampler.psd.cutoff_percent",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_INT,
                compiledDefault = "100",
            ),
            "ro.audio.resampler.psd.enable_at_samplerate" to PropTruthEntry(
                key = "ro.audio.resampler.psd.enable_at_samplerate",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_INT,
                compiledDefault = "48000",
            ),
            "ro.audio.resampler.psd.tbwcheat" to PropTruthEntry(
                key = "ro.audio.resampler.psd.tbwcheat",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_INT,
                compiledDefault = "0",
            ),
            "ro.audio.flinger_standbytime_ms" to PropTruthEntry(
                key = "ro.audio.flinger_standbytime_ms",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_INT,
                compiledDefault = "3000",
            ),
            "vendor.audio.flac.sw.decoder.24bit" to PropTruthEntry(
                key = "vendor.audio.flac.sw.decoder.24bit",
                isAlive = true,
                primaryVerdict = PropVerdictKind.DEFAULT_BOOL,
                compiledDefault = "false",
            ),
        )
        val hw = DeviceHardwareProfile(propTruth = PropTruthReport(isComplete = true, entries = entries))

        // 1. Default AOSP values get upgraded (including quality=7, halflength=128, stopband=144 even at BIT_16,
        //    and cutoff=93 from per-route usbSampleRate=HZ_192000 while master sampleRate=STOCK).
        val upgradeRes = SystemPropCatalog.resolve(
            config = TweakConfig(
                buildPropEngineTweaks = true,
                bitDepth = BitDepthOption.BIT_16,
                sampleRate = SampleRateOption.STOCK,
                usbSampleRate = SampleRateOption.HZ_192000,
            ),
            hw = hw,
            liveProps = mapOf("ro.audio.flinger_standbytime_ms" to "2000"),
        )
        assertEquals("7", upgradeRes.propsToApply["af.resampler.quality"])
        assertEquals("128", upgradeRes.propsToApply["ro.audio.resampler.psd.halflength"])
        assertEquals("144", upgradeRes.propsToApply["ro.audio.resampler.psd.stopband"])
        assertEquals("93", upgradeRes.propsToApply["ro.audio.resampler.psd.cutoff_percent"])
        assertEquals("0", upgradeRes.propsToApply["ro.audio.resampler.psd.enable_at_samplerate"])
        assertEquals("3000", upgradeRes.propsToApply["ro.audio.flinger_standbytime_ms"])
        assertEquals("true", upgradeRes.propsToApply["vendor.audio.flac.sw.decoder.24bit"])
        // tbwcheat compiled default is already 0 -> skipped
        assertFalse(upgradeRes.propsToApply.containsKey("ro.audio.resampler.psd.tbwcheat"))
        assertTrue(upgradeRes.decisions.first { it.key == "af.resampler.quality" }.requiresReboot)

        // 2. Superior OEM values are NEVER downgraded.
        val noDowngradeRes = SystemPropCatalog.resolve(
            config = TweakConfig(
                buildPropEngineTweaks = true,
                bitDepth = BitDepthOption.BIT_16,
                sampleRate = SampleRateOption.HZ_48000,
            ),
            hw = hw,
            liveProps = mapOf(
                "af.resampler.quality" to "7",
                "ro.audio.resampler.psd.halflength" to "256",
                "ro.audio.resampler.psd.stopband" to "160",
                "ro.audio.resampler.psd.cutoff_percent" to "95",
                "ro.audio.resampler.psd.enable_at_samplerate" to "0",
                "ro.audio.resampler.psd.tbwcheat" to "0",
                "ro.audio.flinger_standbytime_ms" to "5000",
                "vendor.audio.flac.sw.decoder.24bit" to "true",
            ),
        )
        assertTrue("No superior OEM prop should be downgraded: ${noDowngradeRes.propsToApply}", noDowngradeRes.propsToApply.isEmpty())
    }
}
