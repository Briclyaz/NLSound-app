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
}
