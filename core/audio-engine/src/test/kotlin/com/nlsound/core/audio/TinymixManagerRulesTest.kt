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
}
