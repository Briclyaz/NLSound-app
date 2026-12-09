package com.nlsound.core.audio

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPatcherAndPlannerTest {

    @Test
    fun `xml balance validator catches broken tags and passes valid XML`() {
        val valid = """
            <?xml version="1.0" encoding="utf-8"?>
            <mixer>
                <!-- comment with <fake> tag -->
                <ctl name="RX0 Digital Volume" value="84" />
                <path name="speaker">
                    <ctl name="Softclip0 Enable" value="0" />
                </path>
            </mixer>
        """.trimIndent()
        assertTrue(XmlBalanceValidator.validate(valid).isValid)

        val broken = """<mixer><path name="speaker"></mixer>"""
        val res = XmlBalanceValidator.validate(broken)
        assertFalse(res.isValid)
        assertTrue(res.errorMessage != null)
    }

    @Test
    fun `tfa container patcher updates magic header CRC32 and target byte`() {
        val bytes = ByteArray(24)
        bytes[0] = 'P'.code.toByte()
        bytes[1] = 'M'.code.toByte()
        bytes[2] = '3'.code.toByte()
        bytes[14] = 0x07
        bytes[15] = 0x00
        bytes[16] = 0x63
        bytes[17] = 0x5F

        val result = TfaCntPatcher.patch(bytes, anaVolume = 10)
        assertTrue(result.modified)
        assertEquals(1, result.replacements)
        assertEquals(10.toByte(), result.patchedBytes[14])
        assertTrue(!result.newCrc32Hex.isNullOrBlank())
    }

    @Test
    fun `audio path categorizer routes config files purely by path patterns`() {
        val inv = AudioPathCategorizer.categorize(
            paths = listOf(
                "/vendor/etc/mixer_paths_waipio.xml",
                "/vendor/etc/audio/audio_policy_configuration.xml",
                "/vendor/etc/audio_policy_volumes.xml",
                "/vendor/etc/resourcemanager_kalama.xml",
                "/vendor/etc/audio_effects.xml",
                "/vendor/etc/acdbdata/Headset_cal.acdb",
                "/vendor/firmware/tfa98xx.cnt",
            ),
            substreamsSysfs = listOf("/sys/module/snd_soc_wcd/parameters/substreams"),
            highPerfSysfs = listOf("/sys/module/snd_soc_wcd/parameters/high_perf_mode"),
        )

        assertEquals(1, inv.mixerPaths.size)
        assertEquals(1, inv.audioPolicies.size)
        assertEquals(1, inv.volumeTables.size)
        assertEquals(1, inv.resourceManagers.size)
        assertEquals(1, inv.audioEffectsXml.size)
        assertEquals(1, inv.acdbFiles.size)
        assertEquals(1, inv.tfaContainers.size)
        assertEquals(7, inv.totalDiscoveredFiles)
    }

    @Test
    fun `audio path categorizer strictly excludes etc permissions XMLs to prevent Pixel bootloops`() {
        val forbidden = listOf(
            "/system/etc/permissions/platform.xml",
            "/system/etc/permissions/handheld_core_hardware.xml",
            "/system/etc/permissions/privapp-permissions-platform.xml",
            "/vendor/etc/permissions/android.hardware.audio.pro.xml",
            "/vendor/etc/permissions/handheld_core_hardware.xml",
        )
        for (path in forbidden) {
            val name = path.substringAfterLast('/').lowercase()
            assertFalse("Must exclude $path", AudioPathCategorizer.isAudioCandidateName(name, path.lowercase()))
        }
        val inv = AudioPathCategorizer.categorize(paths = forbidden)
        assertEquals(0, inv.totalDiscoveredFiles)
        assertFalse(inv.hasVendorFeatures)
    }

    @Test
    fun `overlay synthesizer and patch planner produce deterministic diffs and props`() = runTest {
        val mixerStock = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="RX0 HPF cut off" value="CF_NEG_3DB_75HZ" />
                <ctl name="Softclip0 Enable" value="1" />
            </mixer>
        """.trimIndent()
        val volumeStock = """
            <volumes>
                <reference name="DEFAULT_DEVICE_CATEGORY_HEADSET_VOLUME_CURVE">
                    <point>1,-5000</point>
                    <point>33,-3000</point>
                    <point>66,-1200</point>
                    <point>100,0</point>
                </reference>
            </volumes>
        """.trimIndent()
        val policyStock = """
            <audioPolicyConfiguration>
                <mixPort name="primary output" role="source">
                    <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000" />
                </mixPort>
            </audioPolicyConfiguration>
        """.trimIndent()

        val stockFiles = mapOf(
            "/vendor/etc/mixer_paths.xml" to mixerStock.toByteArray(),
            "/vendor/etc/audio_policy_volumes.xml" to volumeStock.toByteArray(),
            "/vendor/etc/audio_policy_configuration.xml" to policyStock.toByteArray(),
        )
        val alsa = listOf(
            AlsaControlInfo(0, "RX_RX0 Digital Volume", AlsaControlType.INT, "84", minInt = 0, maxInt = 124),
            AlsaControlInfo(1, "RX0 HPF cut off", AlsaControlType.ENUM, "CF_NEG_3DB_75HZ", enumOptions = listOf("CF_NEG_3DB_4HZ", "CF_NEG_3DB_75HZ")),
            AlsaControlInfo(2, "Softclip0 Enable", AlsaControlType.BOOL, "1"),
        )
        val caps = AudioCapabilityExtractor.extract(
            alsaControls = alsa,
            mixerXmlSamples = listOf(mixerStock),
            volumeTableXmlSamples = listOf(volumeStock),
            audioPolicyXmlSamples = listOf(policyStock),
            resourceManagerXmlSamples = emptyList(),
            currentMediaVolStepsProp = 15,
            installedEffectPackages = emptyList(),
        )
        val hw = DeviceHardwareProfile(
            model = "UnitTestPhone",
            deviceCodename = "utp",
            androidRelease = "15",
            capabilities = caps,
            alsaControls = alsa,
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths.xml"),
                volumeTables = listOf("/vendor/etc/audio_policy_volumes.xml"),
                audioPolicies = listOf("/vendor/etc/audio_policy_configuration.xml"),
            ),
        )

        val planner = PatchPlanner()
        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = TweakConfig(
                volumeSteps = 30,
                mediaVolumeGain = 92,
                bitDepth = BitDepthOption.BIT_24,
                sampleRate = SampleRateOption.HZ_96000,
                headphoneHpf4Hz = true,
                hardwareTinymixTweaks = true,
                buildPropEngineTweaks = true,
            ),
            baselineMeta = BaselineSnapshotMeta(),
            expertMode = false,
            stockReader = { stockFiles[it] },
        )

        assertFalse(plan.isEmpty)
        assertTrue(plan.fileChanges.any { it.originalPath == "/vendor/etc/mixer_paths.xml" && it.xmlValidated })
        assertTrue(plan.fileChanges.any { it.originalPath == "/vendor/etc/audio_policy_volumes.xml" })
        assertTrue(plan.propChanges.any { it.key == "ro.config.media_vol_steps" && it.afterValue == "30" })
        assertTrue(plan.alsaChanges.any { it.control == "RX0 HPF cut off" && it.afterValue == "CF_NEG_3DB_4HZ" })
        assertTrue(plan.requiresReboot)

        // Reverting back to stock removes overlays cleanly
        val revertPlan = planner.buildPlan(
            hw = hw,
            previousConfig = plan.targetConfig,
            targetConfig = TweakConfig(),
            baselineMeta = BaselineSnapshotMeta(),
            expertMode = false,
            stockReader = { stockFiles[it] },
        )
        assertTrue(revertPlan.removedOverlayPaths.contains("/vendor/etc/mixer_paths.xml"))
    }

    @Test
    fun `profile serializer round-trips TweakConfig cleanly`() {
        val original = TweakConfig(
            volumeSteps = 45,
            mediaVolumeGain = 90,
            bitDepth = BitDepthOption.BIT_24,
            sampleRate = SampleRateOption.HZ_96000,
            disableLimitersAndDrc = true,
            headphoneHpf4Hz = true,
        )
        val json = ProfileSerializer.exportToJson(original, "Pixel Demo")
        val imported = ProfileSerializer.importFromJson(json)
        assertTrue(imported.isSuccess)
        assertEquals(original, imported.getOrThrow().config)
    }

    @Test
    fun `resampler tweaks, HPF, and OEM effect disable never break Dolby Atmos`() {
        val hw = DeviceHardwareProfile(model = "TestPhone", deviceCodename = "test", androidRelease = "15")

        val safeConfig = TweakConfig(
            buildPropEngineTweaks = true,
            disableLimitersAndDrc = true,
            headphoneHpf4Hz = true,
            disableSpatializer = true,
            disableOemEffects = true,
        )
        val safeProps = AudioPatchFunctions.synthesizeSystemProps(safeConfig, hw)

        // Clean resampler props must be present
        assertEquals("144", safeProps["ro.audio.resampler.psd.stopband"])
        // Dolby-breaking / bypass props must NOT be set by resampler/safe tweaks
        assertFalse(safeProps.containsKey("aaudio.mmap_exclusive_policy"))
        assertFalse(safeProps.containsKey("aaudio.mmap_policy"))
        assertFalse(safeProps.containsKey("persist.audio.hifi.int_codec"))
        assertFalse(safeProps.containsKey("vendor.audio.playback.dsp.pathdelay"))
        assertFalse(safeProps.containsKey("ro.vendor.audio.dolby.dax.support"))
        assertFalse(safeProps.containsKey("persist.vendor.audio.dolby.disable"))

        // HPF 4Hz must NOT turn off Dolby DS2 OnOff
        val mixerXml = """<mixer><ctl name="RX0 HPF cut off" value="CF_NEG_3DB_25HZ" /><ctl name="DS2 OnOff" value="1" /></mixer>"""
        val patchedHpf = AudioPatchFunctions.patchMixerPathsHpfAndAnalog(mixerXml, hw)
        assertTrue(patchedHpf.contains("""name="RX0 HPF cut off" value="CF_NEG_3DB_4HZ""""))
        assertTrue(patchedHpf.contains("""name="DS2 OnOff" value="1""""))

        // Separate toggles emit their own props cleanly
        val bypassProps = AudioPatchFunctions.synthesizeSystemProps(
            TweakConfig(aaudioMmapLowLatency = true, hifiDirectPathProps = true),
            hw,
        )
        assertEquals("2", bypassProps["aaudio.mmap_exclusive_policy"])
        assertEquals("true", bypassProps["persist.audio.hifi.int_codec"])
        assertEquals("false", bypassProps["vendor.audio.playback.dsp.pathdelay"])

        // BASIC preset must be Dolby-safe
        val basic = CuratedPresets.configFor(PresetId.BASIC, hw)
        assertFalse(basic.isDisableAllEffects)
        assertFalse(basic.aaudioMmapLowLatency)
        assertFalse(basic.hifiDirectPathProps)
        assertTrue(basic.buildPropEngineTweaks)
        assertTrue(basic.disableOemEffects)
    }
}
