package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TinymixManagerRulesTest {

    @Test
    fun `customTinymixRules apply even when hardwareTinymixTweaks is off and respect cardId`() {
        val hw = DeviceHardwareProfile(
            activeAlsaCardId = "0",
            alsaControls = listOf(
                AlsaControlInfo(
                    id = 10,
                    name = "RX_HPH_PWR_MODE",
                    type = AlsaControlType.ENUM,
                    currentValue = "ULP",
                    enumOptions = listOf("ULP", "LOHIFI"),
                    fromKernelIoctl = true,
                ),
                AlsaControlInfo(
                    id = 11,
                    name = "ReadOnly Info",
                    type = AlsaControlType.INT,
                    currentValue = "1",
                    isWritable = false,
                    fromKernelIoctl = true,
                ),
            ),
        )
        val cfg = TweakConfig(
            hardwareTinymixTweaks = false,
            customTinymixRules = listOf(
                TinymixRule("RX_HPH_PWR_MODE", "LOHIFI", cardId = 0),
                TinymixRule("ReadOnly Info", "2", cardId = 0),
                TinymixRule("PCM Playback Volume", "50", cardId = 1),
            ),
        )
        val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(cfg, hw)
        assertEquals(2, rules.size)
        assertTrue(rules.contains(TinymixRule("RX_HPH_PWR_MODE", "LOHIFI", cardId = 0)))
        assertTrue(rules.contains(TinymixRule("PCM Playback Volume", "50", cardId = 1)))

        val sanitized = cfg.sanitizedForHardware(hw)
        assertEquals(2, sanitized.customTinymixRules.size)
    }

    @Test
    fun `customTinymixRules override auto-synthesized rules on same card`() {
        val hw = DeviceHardwareProfile(
            activeAlsaCardId = "0",
            alsaControls = listOf(
                AlsaControlInfo(
                    id = 10,
                    name = "RX_HPH_PWR_MODE",
                    type = AlsaControlType.ENUM,
                    currentValue = "ULP",
                    enumOptions = listOf("ULP", "LOHIFI"),
                    fromKernelIoctl = true,
                ),
            ),
        )
        val cfg = TweakConfig(
            hardwareTinymixTweaks = true,
            headphoneAnalogHifi = true,
            customTinymixRules = listOf(
                TinymixRule("RX_HPH_PWR_MODE", "ULP", cardId = 0),
            ),
        )
        val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(cfg, hw)
        assertEquals(listOf(TinymixRule("RX_HPH_PWR_MODE", "ULP", cardId = 0)), rules)
    }

    @Test
    fun `parseKernelCtlTsv and verify preserve hex BYTE values`() {
        val controls = TinymixParser.parseKernelCtlTsv(
            listOf("153\tBYTE\t4\t0x3\tIIR0 Band1\t00 0a ff 1b\t\t\t\t"),
        )
        assertEquals(1, controls.size)
        assertEquals(AlsaControlType.BYTE, controls[0].type)
        assertEquals("00 0a ff 1b", controls[0].currentValue)

        val report = TinymixParser.compareControls(
            cardId = "0",
            controls = controls,
            expectedRules = listOf(TinymixRule("IIR0 Band1", "0x00, 0x0A, 0xFF, 0x1B", cardId = 0)),
        )
        assertEquals(TinymixCheckStatus.OK, report.rows.single().status)
    }
}
