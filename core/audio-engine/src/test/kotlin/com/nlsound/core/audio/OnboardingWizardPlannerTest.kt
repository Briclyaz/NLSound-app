package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingWizardPlannerTest {

    @Test
    fun `disclaimer phrase matching is case-insensitive and whitespace-normalized across locales`() {
        assertTrue(OnboardingWizardPlanner.isDisclaimerPhraseValid("понятно", "Понятно"))
        assertTrue(OnboardingWizardPlanner.isDisclaimerPhraseValid("  ПОНЯТНО  ", "Понятно"))
        assertTrue(OnboardingWizardPlanner.isDisclaimerPhraseValid("  i   UNDERSTAND ", "I understand"))
        assertTrue(OnboardingWizardPlanner.isDisclaimerPhraseValid(" 我明白 ", "我明白"))
        assertFalse(OnboardingWizardPlanner.isDisclaimerPhraseValid("понял", "Понятно"))
        assertFalse(OnboardingWizardPlanner.isDisclaimerPhraseValid("", "I understand"))
    }

    @Test
    fun `planner hides unsupported and ALREADY_DONE tweaks into skipped list and protects Dolby`() {
        val hw = DeviceHardwareProfile(
            capabilities = AudioCapabilities(
                hasRxVolumeControl = true,
                hasMicVolumeControl = false,
                hasHpfSupport = false,
                hasAnalogHifiSupport = true,
                volumeTruth = VolumeTruthReport(
                    liveStreamMusicMaxSteps = 15,
                    romMaxStepsCap = 25,
                    stepsStatus = VolumeStepsSupportStatus.SUPPORTED,
                ),
                compliance = mapOf(
                    TweakCheckId.DRC_LIMITERS to TweakComplianceItem(
                        id = TweakCheckId.DRC_LIMITERS,
                        state = TweakComplianceState.ALREADY_DONE,
                        evidence = "speaker_drc already false",
                    ),
                    TweakCheckId.HAL_HIFI_OFFLOAD to TweakComplianceItem(
                        id = TweakCheckId.HAL_HIFI_OFFLOAD,
                        state = TweakComplianceState.RECOMMENDED,
                    ),
                    TweakCheckId.BLUETOOTH_OPTIMIZATION to TweakComplianceItem(
                        id = TweakCheckId.BLUETOOTH_OPTIMIZATION,
                        state = TweakComplianceState.UNAVAILABLE,
                    ),
                ),
                propGroupSupport = mapOf(
                    PropTweakGroup.RESAMPLER_ENGINE to PropGroupSupportSummary(
                        group = PropTweakGroup.RESAMPLER_ENGINE,
                        totalRules = 4,
                        aliveCount = 2,
                        deadCount = 2,
                    ),
                    PropTweakGroup.BLUETOOTH to PropGroupSupportSummary(
                        group = PropTweakGroup.BLUETOOTH,
                        totalRules = 6,
                        aliveCount = 0,
                        deadCount = 6,
                    ),
                ),
            ),
        )

        val plan = OnboardingWizardPlanner.analyze(hw = hw, isDolbyDetected = true)

        assertTrue(WizardAudioStepId.VOLUME in plan.visibleSteps)
        assertTrue(WizardItemId.RX_GAIN in plan.visibleItemsByStep[WizardAudioStepId.VOLUME].orEmpty())
        assertFalse(WizardItemId.MIC_GAIN in plan.visibleItemsByStep[WizardAudioStepId.VOLUME].orEmpty())

        assertTrue(
            plan.skippedItems.any {
                it.itemId == WizardItemId.DRC_LIMITERS && it.reason == WizardSkipReason.ALREADY_ACTIVE_IN_ROM
            },
        )
        assertTrue(
            plan.skippedItems.any {
                it.itemId == WizardItemId.AAUDIO_MMAP && it.reason == WizardSkipReason.PROTECTED_FOR_DOLBY
            },
        )
        assertTrue(
            plan.skippedItems.any {
                it.itemId == WizardItemId.HIFI_DIRECT_PATH && it.reason == WizardSkipReason.PROTECTED_FOR_DOLBY
            },
        )
        assertTrue(
            plan.skippedItems.any {
                it.itemId == WizardItemId.BLUETOOTH_OPTIMIZATION && it.reason == WizardSkipReason.UNSUPPORTED_BY_HARDWARE
            },
        )

        // Smart Hi-Fi respects ROM volume step cap (25), ALREADY_DONE DRC, dead BT group, and Dolby protection
        assertEquals(25, plan.smartHifiConfig.volumeSteps)
        assertFalse(plan.smartHifiConfig.disableLimitersAndDrc)
        assertTrue(plan.smartHifiConfig.enableHalHifiAndOffload)
        assertTrue(plan.smartHifiConfig.buildPropEngineTweaks)
        assertFalse(plan.smartHifiConfig.bluetoothOptimization)
        assertFalse(plan.smartHifiConfig.aaudioMmapLowLatency)
        assertFalse(plan.smartHifiConfig.hifiDirectPathProps)
    }

    @Test
    fun `applyEffectsScheme CLEAN_WITH_DOLBY automatically clears Dolby-conflicting DSP bypass flags`() {
        val initial = TweakConfig(
            aaudioMmapLowLatency = true,
            hifiDirectPathProps = true,
        )
        val cleaned = OnboardingWizardPlanner.applyEffectsScheme(
            config = initial,
            scheme = WizardEffectsScheme.CLEAN_WITH_DOLBY,
            isDolbyDetected = true,
        )
        assertTrue(cleaned.disableSpatializer)
        assertTrue(cleaned.disableOemEffects)
        assertEquals(EffectsPolicyOption.STOCK, cleaned.effectsPolicy)
        assertFalse(cleaned.aaudioMmapLowLatency)
        assertFalse(cleaned.hifiDirectPathProps)

        val changed = OnboardingWizardPlanner.summarizeChangedItems(TweakConfig(), cleaned)
        assertEquals(listOf(WizardItemId.EFFECTS_SCHEME), changed)
    }

    @Test
    fun `acdb step is hidden when device has no legacy acdb and no remote github archive`() {
        val hwNoAcdb = DeviceHardwareProfile(
            inventory = AudioFileInventory(
                acdbFiles = listOf("/vendor/etc/acdbdata/ar_spf/workspaceFile.qwsp"),
            ),
            capabilities = AudioCapabilities(
                supportsPrePatchedAcdb = false,
            ),
        )
        val plan = OnboardingWizardPlanner.analyze(hw = hwNoAcdb, isDolbyDetected = false)
        assertFalse(WizardItemId.ACDB_MODE in plan.visibleItemsByStep[WizardAudioStepId.HARDWARE_ALSA].orEmpty())
        assertTrue(
            plan.skippedItems.any {
                it.itemId == WizardItemId.ACDB_MODE && it.reason == WizardSkipReason.UNSUPPORTED_BY_HARDWARE
            },
        )
    }
}
