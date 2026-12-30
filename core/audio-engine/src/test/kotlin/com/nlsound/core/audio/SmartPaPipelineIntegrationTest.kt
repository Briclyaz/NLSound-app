package com.nlsound.core.audio

import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.recipe.AmpLiveControlOverride
import com.nlsound.core.smartpa.recipe.AmpPatchRecipe
import com.nlsound.core.smartpa.recipe.AmpSysfsOverride
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartPaPipelineIntegrationTest {

    @Test
    fun categorizerMatchesSmartPaFirmwaresAndRejectsUnrelatedBins() {
        val paths = listOf(
            "/odm/firmware/tfa98xx.cnt",
            "/odm/firmware/B-cs35l41-dsp1-spk-prot.bin",
            "/odm/firmware/cs35l41-dsp1-spk-prot.wmfw",
            "/vendor/firmware/aw882xx_acf.bin",
            "/vendor/etc/smartpa_param/AW_DSP.bin",
            "/mnt/vendor/persist/audio/tas25xx_calib.bin",
            "/vendor/etc/audio_param/SmartPa_AudioParam.xml",
            "/vendor/firmware/wlanmdsp.bin",
            "/vendor/firmware/modem.bin",
            "/vendor/firmware/venus.bin",
        )
        val inv = AudioPathCategorizer.categorize(paths)
        assertEquals(listOf("/odm/firmware/tfa98xx.cnt"), inv.tfaContainers)
        assertTrue(inv.smartPaFirmwares.contains("/odm/firmware/B-cs35l41-dsp1-spk-prot.bin"))
        assertTrue(inv.smartPaFirmwares.contains("/odm/firmware/cs35l41-dsp1-spk-prot.wmfw"))
        assertTrue(inv.smartPaFirmwares.contains("/vendor/firmware/aw882xx_acf.bin"))
        assertTrue(inv.smartPaFirmwares.contains("/vendor/etc/smartpa_param/AW_DSP.bin"))
        assertTrue(inv.smartPaFirmwares.contains("/mnt/vendor/persist/audio/tas25xx_calib.bin"))
        assertTrue(inv.smartPaFirmwares.contains("/vendor/etc/audio_param/SmartPa_AudioParam.xml"))
        assertFalse(inv.smartPaFirmwares.contains("/vendor/firmware/wlanmdsp.bin"))
        assertFalse(inv.smartPaFirmwares.contains("/vendor/firmware/modem.bin"))
        assertFalse(inv.smartPaFirmwares.contains("/vendor/firmware/venus.bin"))
        assertTrue(inv.hasSmartPaFirmwares)
    }

    @Test
    fun liveOnlySmartPaRecipeDoesNotRequireReboot() = runTest {
        val recipe = AmpPatchRecipe(
            family = AmpFamily.TFA98XX,
            name = "Live Gain",
            liveControls = listOf(AmpLiveControlOverride("TFA98XX ANA Volume", cardId = 0, value = "10")),
            sysfsOverrides = listOf(AmpSysfsOverride("/sys/class/smartpa/gain", "1")),
        )
        val baseConfig = TweakConfig()
        val nextConfig = baseConfig.copy(smartPaRecipe = recipe)
        assertEquals(1, nextConfig.activeCount)
        assertEquals(1, nextConfig.diffCountFrom(baseConfig))

        val hw = DeviceHardwareProfile(ampVendor = AmpVendor.TFA)
        val synthesizer = OverlaySynthesizer()
        val nextState = synthesizer.synthesize(
            rawConfig = nextConfig,
            hw = hw,
            readStockBytes = { null },
        )
        assertTrue(nextState.tinymixRules.any { it.control == "TFA98XX ANA Volume" && it.value == "10" })
        assertEquals("1", nextState.sysfsWrites["/sys/class/smartpa/gain"])

        val plan = PatchPlanner(synthesizer).buildPlan(
            hw = hw,
            previousConfig = baseConfig,
            targetConfig = nextConfig,
            baselineMeta = BaselineSnapshotMeta(),
            stockReader = { null },
        )
        assertFalse(plan.requiresReboot)
        assertTrue(plan.alsaChanges.any { it.control == "TFA98XX ANA Volume" && it.afterValue == "10" })
        assertTrue(plan.sysfsChanges.any { it.path == "/sys/class/smartpa/gain" && it.afterValue == "1" })
    }

    @Test
    fun cirrusDeclarativeWmdrAndLiveRecipeSynthesizesCleanly() = runTest {
        val wmdrPath = "/odm/firmware/B-cs35l41-dsp1-spk-prot.bin"
        val raw = ByteArray(16 + 20 + 8)
        "WMDR".toByteArray().copyInto(raw, 0)
        raw[4] = 16
        raw[11] = 1
        raw[15] = 4
        raw[18] = 0x05 // XM
        raw[20] = 0xCD.toByte()
        raw[32] = 8
        raw[39] = 0x01 // BE32 = 1

        val recipe = AmpPatchRecipe(
            family = AmpFamily.CIRRUS_CS35L,
            name = "Cirrus Test",
            binaryOps = listOf(
                com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                    id = "cirrus:$wmdrPath:@0:u32:0",
                    targetPath = wmdrPath,
                    family = AmpFamily.CIRRUS_CS35L,
                    kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_DSP_PARAM,
                    key = "@0:u32:0",
                    intValue = 2,
                ),
            ),
            liveControls = listOf(AmpLiveControlOverride("B AMP PCM Gain", cardId = 0, value = "19")),
        )
        val hw = DeviceHardwareProfile(ampVendor = AmpVendor.CIRRUS)
        val synthesizer = OverlaySynthesizer()
        val state = synthesizer.synthesize(
            rawConfig = TweakConfig(smartPaRecipe = recipe),
            hw = hw,
            readStockBytes = { p -> if (p == wmdrPath) raw else null },
        )
        val sf = state.files[wmdrPath]
        assertTrue("Expected synthesized WMDR file", sf != null)
        assertEquals(FilePatchAction.DECLARATIVE_SMARTPA, sf!!.action)
        assertEquals(2, sf.patchedBytes[39].toInt() and 0xFF)
        assertTrue(state.tinymixRules.any { it.control == "B AMP PCM Gain" && it.value == "19" })
    }
}
