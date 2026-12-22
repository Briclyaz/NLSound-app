package com.nlsound.core.audio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Module4HalBinaryTruthTest {

    @Test
    fun `PAL resource manager patch injects zero dead keys, bumps max_nonTunnel_sessions only-up, and matches auditor 1to1`() {
        val palTruth = HalBinaryTruthReport(
            isComplete = true,
            architecture = HalArchitecture.PAL_ARSPF,
            scannedLibraries = listOf("libar-pal.so"),
            aliveKeys = setOf("hifi_filter", "native_audio_mode", "max_nonTunnel_sessions", "fractional_sr"),
            halSupportsPlaybackFloat = true,
            palReadsOdmEtc = true,
        )
        val xml = """
            <resource_manager_info>
                <config_params>
                    <param key="hifi_filter" value="false"/>
                    <param key="native_audio_mode" value="false"/>
                    <param key="max_nonTunnel_sessions" value="4"/>
                </config_params>
                <out-device>
                    <id>PAL_DEVICE_OUT_HANDSET</id>
                    <fractional_sr>0</fractional_sr>
                </out-device>
                <out-device>
                    <id>PAL_DEVICE_OUT_WIRED_HEADPHONE</id>
                    <fractional_sr>0</fractional_sr>
                </out-device>
                <upd_rx_handset>
                    <fractional_sr>0</fractional_sr>
                </upd_rx_handset>
            </resource_manager_info>
        """.trimIndent()

        val patched = AudioPatchFunctions.patchResourceManagerHifiAndOffload(
            xml = xml,
            config = TweakConfig(enableHalHifiAndOffload = true),
            halTruth = palTruth,
        )
        assertTrue(patched.contains("""param key="hifi_filter" value="true""""))
        assertTrue(patched.contains("""param key="native_audio_mode" value="true""""))
        assertTrue(patched.contains("""param key="max_nonTunnel_sessions" value="8""""))
        // Zero dead legacy keys injected
        assertFalse(patched.contains("native_audio_44.1k_support"))
        assertFalse(patched.contains("bit_perfect_supported"))
        assertFalse(patched.contains("usb_output_direct_pcm"))
        assertFalse(patched.contains("usb_offload_burst_mode"))
        assertFalse(patched.contains("true_32_bit"))
        assertFalse(patched.contains("dsp_bit_width"))
        // Safety boundaries preserved
        val handset = patched.substringAfter("PAL_DEVICE_OUT_HANDSET").substringBefore("</out-device>")
        val upd = patched.substringAfter("<upd_rx_handset>").substringBefore("</upd_rx_handset>")
        val hp = patched.substringAfter("PAL_DEVICE_OUT_WIRED_HEADPHONE").substringBefore("</out-device>")
        assertTrue(handset.contains("<fractional_sr>0</fractional_sr>"))
        assertTrue(upd.contains("<fractional_sr>0</fractional_sr>"))
        assertTrue(hp.contains("<fractional_sr>1</fractional_sr>"))

        // Only-up: never lowers 12 -> 8, never overwrites active "src" mode
        val alreadyHigh = """
            <config_params>
                <param key="native_audio_mode" value="src"/>
                <param key="max_nonTunnel_sessions" value="12"/>
            </config_params>
        """.trimIndent()
        val patchedHigh = AudioPatchFunctions.patchResourceManagerHifiAndOffload(
            xml = alreadyHigh,
            config = TweakConfig(enableHalHifiAndOffload = true),
            halTruth = palTruth,
        )
        assertTrue(patchedHigh.contains("""value="src""""))
        assertTrue(patchedHigh.contains("""value="12""""))

        // Auditor agrees 1:1 with PAL truth (ALREADY_DONE without legacy keys)
        val hw = DeviceHardwareProfile(
            inventory = AudioFileInventory(resourceManagers = listOf("/odm/etc/resourcemanager.xml")),
            capabilities = AudioCapabilities(halTruth = palTruth),
        )
        val audit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = hw,
                resourceManagerXmlSamples = listOf(patched),
            ),
        )
        assertEquals(TweakComplianceState.ALREADY_DONE, audit[TweakCheckId.HAL_HIFI_OFFLOAD]?.state)
    }

    @Test
    fun `Legacy Qualcomm HAL keeps audio_configs and direct_pcm while PAL skips dead ones`() {
        val legacyTruth = HalBinaryTruthReport(
            isComplete = true,
            architecture = HalArchitecture.LEGACY_TINYHAL,
            scannedLibraries = listOf("audio.primary.kona.so"),
            aliveKeys = setOf(
                "audio_configs.xml",
                "audio_io_policy.conf",
                "hifi_audio_enabled",
                "pcm_offload_enabled_24",
                "native_audio_44.1k_support",
            ),
        )
        val audioCfgXml = """
            <configs>
                <property name="hifi_audio_enabled" value="false"/>
                <property name="pcm_offload_enabled_24" value="false"/>
                <property name="dead_flag" value="false"/>
            </configs>
        """.trimIndent()

        val legacyHw = DeviceHardwareProfile(
            capabilities = AudioCapabilities(halTruth = legacyTruth),
            inventory = AudioFileInventory(
                audioConfigs = listOf("/vendor/etc/audio_configs.xml"),
                ioPolicies = listOf("/vendor/etc/audio_io_policy.conf"),
            ),
        )
        val patchedLegacy = AudioPatchFunctions.patchAudioConfigsHifi(audioCfgXml, legacyHw)
        assertTrue(patchedLegacy.contains(""""hifi_audio_enabled" value="true""""))
        assertTrue(patchedLegacy.contains(""""pcm_offload_enabled_24" value="true""""))
        assertTrue(legacyTruth.readsIoPolicyConf)

        // Modern PAL without audio_configs.xml / audio_io_policy.conf
        val palTruth = HalBinaryTruthReport(
            isComplete = true,
            architecture = HalArchitecture.PAL_ARSPF,
            scannedLibraries = listOf("libar-pal.so"),
            aliveKeys = setOf("hifi_filter"),
        )
        val palHw = DeviceHardwareProfile(
            capabilities = AudioCapabilities(halTruth = palTruth),
            inventory = AudioFileInventory(
                audioConfigs = listOf("/vendor/etc/audio_configs.xml"),
                ioPolicies = listOf("/vendor/etc/audio_io_policy.conf"),
            ),
        )
        assertEquals(audioCfgXml, AudioPatchFunctions.patchAudioConfigsHifi(audioCfgXml, palHw))
        val audit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = palHw,
                ioPolicyConfSamples = listOf("direct_pcm_24 {\n  flags AUDIO_OUTPUT_FLAG_DIRECT\n}"),
            ),
        )
        assertEquals(TweakComplianceState.UNAVAILABLE, audit[TweakCheckId.DIRECT_PCM_ROUTING]?.state)
    }

    @Test
    fun `unscanned halTruth fails open and preserves legacy behavior`() {
        val xml = """
            <resource_manager_info>
                <config_params>
                    <param key="hifi_filter" value="false"/>
                </config_params>
            </resource_manager_info>
        """.trimIndent()
        val patched = AudioPatchFunctions.patchResourceManagerHifiAndOffload(
            xml = xml,
            config = TweakConfig(enableHalHifiAndOffload = true),
            halTruth = HalBinaryTruthReport(isComplete = false),
        )
        assertTrue(patched.contains("native_audio_44.1k_support"))
        assertTrue(patched.contains("bit_perfect_supported"))
        assertTrue(patched.contains("hifi_filter\" value=\"true\""))
    }

    @Test
    fun `smart unlockVendorFeatures respects pcmTruth ceiling, Dolby presence, and FEATURE_AUDIO_PRO`() {
        val xml = """
            <extend_features>
                <app_feature name="support_samplerate_96000" value="false"/>
                <app_feature name="support_samplerate_192000" value="false"/>
                <app_feature name="support_samplerate_384000" value="false"/>
                <app_feature name="support_dolby" value="false"/>
                <app_feature name="support_24bit_record" value="false"/>
            </extend_features>
        """.trimIndent()

        val hwNoDolby192 = DeviceHardwareProfile(
            inventory = AudioFileInventory(deviceFeatures = listOf("/my_product/etc/oplus.xml")),
            capabilities = AudioCapabilities(
                pcmTruth = PcmTruthReport(
                    routes = mapOf(
                        PcmOutputRoute.WIRED to PcmRouteCapability(
                            route = PcmOutputRoute.WIRED,
                            maxSampleRate = SampleRateOption.HZ_192000,
                            maxBitDepth = BitDepthOption.BIT_24,
                            supportedBitDepths = listOf(BitDepthOption.STOCK, BitDepthOption.BIT_16, BitDepthOption.BIT_24),
                            supportedSampleRates = listOf(SampleRateOption.STOCK, SampleRateOption.HZ_48000, SampleRateOption.HZ_96000, SampleRateOption.HZ_192000),
                            confidence = PcmProofConfidence.KERNEL_BE_PROVEN,
                        ),
                    ),
                ),
                halTruth = HalBinaryTruthReport(
                    isComplete = true,
                    hasDolbyStack = false,
                    hasFeatureAudioPro = true,
                ),
            ),
        )
        val patched = AudioPatchFunctions.patchVendorDeviceFeatures(xml, hwNoDolby192)
        assertTrue(patched.contains("""name="support_samplerate_96000" value="true""""))
        assertTrue(patched.contains("""name="support_samplerate_192000" value="true""""))
        assertTrue(patched.contains("""name="support_samplerate_384000" value="false""""))
        assertTrue(patched.contains("""name="support_dolby" value="false""""))
        assertTrue(patched.contains("""name="support_24bit_record" value="true""""))

        val audit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = hwNoDolby192,
                deviceFeaturesXmlSamples = listOf(patched),
            ),
        )
        assertEquals(TweakComplianceState.ALREADY_DONE, audit[TweakCheckId.VENDOR_FEATURES]?.state)
        assertTrue(audit[TweakCheckId.VENDOR_FEATURES]?.evidence?.contains("audio.pro=on") == true)
    }

    @Test
    fun `sanitizedForHardware gates dead prop groups and directPcmRouting`() {
        val deadTruth = PropTruthReport(isComplete = true)
        val deadSupport = PropTweakGroup.entries.associateWith { g ->
            PropGroupSupportSummary(group = g, totalRules = 2, aliveCount = 0, deadCount = 2)
        }
        val hwDead = DeviceHardwareProfile(
            propTruth = deadTruth,
            inventory = AudioFileInventory(ioPolicies = listOf("/vendor/etc/audio_io_policy.conf")),
            capabilities = AudioCapabilities(
                propGroupSupport = deadSupport,
                halTruth = HalBinaryTruthReport(isComplete = true, aliveKeys = emptySet()),
            ),
        )
        val full = TweakConfig(
            bypassSafeVolumeAndAacDrc = true,
            buildPropEngineTweaks = true,
            aaudioMmapLowLatency = true,
            hifiDirectPathProps = true,
            bluetoothOptimization = true,
            directPcmRouting = true,
        )
        val sanitized = full.sanitizedForHardware(hwDead)
        assertFalse(sanitized.bypassSafeVolumeAndAacDrc)
        assertFalse(sanitized.buildPropEngineTweaks)
        assertFalse(sanitized.aaudioMmapLowLatency)
        assertFalse(sanitized.hifiDirectPathProps)
        assertFalse(sanitized.bluetoothOptimization)
        assertFalse(sanitized.directPcmRouting)

        // When propTruth is unscanned, flags remain preserved
        val hwUnscanned = DeviceHardwareProfile(
            inventory = AudioFileInventory(ioPolicies = listOf("/vendor/etc/audio_io_policy.conf")),
        )
        val unscanned = full.sanitizedForHardware(hwUnscanned)
        assertTrue(unscanned.aaudioMmapLowLatency)
        assertTrue(unscanned.bluetoothOptimization)
        assertTrue(unscanned.directPcmRouting)
    }

    @Test
    fun `HalBinaryTruthCatalog verifies live libar-pal when readable on device`() {
        val pal = File("/vendor/lib64/libar-pal.so")
        if (!pal.isFile || !pal.canRead()) return
        val hits = HalBinaryTruthCatalog.scanBytesForKeys(pal.readBytes())
        assertTrue("hifi_filter must exist in libar-pal.so", "hifi_filter" in hits)
        assertTrue("native_audio_mode must exist in libar-pal.so", "native_audio_mode" in hits)
        assertTrue("max_nonTunnel_sessions must exist in libar-pal.so", "max_nonTunnel_sessions" in hits)
        assertTrue("fractional_sr must exist in libar-pal.so", "fractional_sr" in hits)
        assertFalse("legacy key must not exist in libar-pal.so", "native_audio_44.1k_support" in hits)
        assertFalse("legacy key must not exist in libar-pal.so", "dsp_bit_width" in hits)
    }
}
