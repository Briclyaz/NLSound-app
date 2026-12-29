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
    }

    @Test
    fun `voice call handset, UPD proximity, CS35L41 noise gate, and WCD938X enums are strictly protected`() {
        val wcd938xAlsa = listOf(
            AlsaControlInfo(117, "RX_RX0 Digital Volume", AlsaControlType.INT, "84", 0, 124),
            AlsaControlInfo(131, "RX_HPH_PWR_MODE", AlsaControlType.ENUM, "ULP", enumOptions = listOf("ULP", "LOHIFI")),
            AlsaControlInfo(206, "RX HPH Mode", AlsaControlType.ENUM, "CLS_H_ULP", enumOptions = listOf("CLS_H_LOHIFI", "CLS_H_ULP")),
            AlsaControlInfo(134, "AUX_HPF Enable", AlsaControlType.BOOL, "On"),
            AlsaControlInfo(93, "RX INT0 DEM MUX", AlsaControlType.ENUM, "NORMAL_DSM_OUT", enumOptions = listOf("NORMAL_DSM_OUT", "CLSH_DSM_OUT")),
            AlsaControlInfo(203, "HPH Type", AlsaControlType.INT, "0", 0, -1),
        )
        val hw = DeviceHardwareProfile(
            model = "Xiaomi 13 Ultra",
            deviceCodename = "ishtar",
            androidRelease = "16",
            ampVendor = AmpVendor.CIRRUS,
            codecVendor = CodecVendor.QUALCOMM_WCD,
            alsaControls = wcd938xAlsa,
        )

        val mixerXml = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="RX INT0 DEM MUX" value="NORMAL_DSM_OUT" />
                <ctl name="T Noise Gate" value="16245" />
                <ctl name="B Noise Gate" value="51" />
                <ctl name="RX_Softclip Enable" value="1" />
                <ctl name="RX_HPH_PWR_MODE" value="ULP" />
                <ctl name="RX HPH Mode" value="CLS_H_ULP" />
                <path name="handset">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                    <ctl name="EAR PA GAIN" value="G_6_DB" />
                    <ctl name="RX_HPH_PWR_MODE" value="ULP" />
                </path>
                <path name="headphones">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
            </mixer>
        """.trimIndent()

        // 1. DRC patch preserves Cirrus CS35L41 multi-bit Noise Gate registers & RX INT0 DEM MUX
        val drcPatched = AudioPatchFunctions.patchMixerPathsDrc(mixerXml)
        assertTrue(drcPatched.contains("""name="T Noise Gate" value="16245""""))
        assertTrue(drcPatched.contains("""name="B Noise Gate" value="51""""))
        assertTrue(drcPatched.contains("""name="RX INT0 DEM MUX" value="NORMAL_DSM_OUT""""))
        assertTrue(drcPatched.contains("""name="RX_Softclip Enable" value="0""""))

        // 2. HPF/Analog patch picks valid WCD938X enums (LOHIFI / CLS_H_LOHIFI) and skips handset path
        val hpfPatched = AudioPatchFunctions.patchMixerPathsHpfAndAnalog(mixerXml, hw)
        assertTrue(hpfPatched.contains("""name="RX_HPH_PWR_MODE" value="LOHIFI""""))
        assertTrue(hpfPatched.contains("""name="RX HPH Mode" value="CLS_H_LOHIFI""""))
        assertFalse(hpfPatched.contains("""value="CLS_H_HIFI""""))
        val handsetBlockHpf = hpfPatched.substringAfter("""<path name="handset">""").substringBefore("</path>")
        assertTrue(handsetBlockHpf.contains("""name="RX_HPH_PWR_MODE" value="ULP""""))

        // 3. Volume patch & applyTinymixToMixerPaths protect <path name="handset"> and root RX_RX0 default
        val volPatched = AudioPatchFunctions.patchMixerMediaVolume(mixerXml, 94)
        val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            TweakConfig(mediaVolumeGain = 94, hardwareTinymixTweaks = true),
            hw,
        )
        assertFalse("AUX_HPF Enable must not be disabled", rules.any { it.control == "AUX_HPF Enable" })
        assertFalse("RX INT0 DEM MUX must not be globally forced", rules.any { it.control == "RX INT0 DEM MUX" })
        assertFalse("INT control HPH Type must not receive ENUM string", rules.any { it.control == "HPH Type" })

        val synced = AudioPatchFunctions.applyTinymixToMixerPaths(volPatched, rules)
        val rootSection = synced.substringBefore("""<path """)
        val handsetBlock = synced.substringAfter("""<path name="handset">""").substringBefore("</path>")
        val headphonesBlock = synced.substringAfter("""<path name="headphones">""").substringBefore("</path>")
        assertTrue(rootSection.contains("""name="RX_RX0 Digital Volume" value="84""""))
        assertTrue(handsetBlock.contains("""name="RX_RX0 Digital Volume" value="84""""))
        assertTrue(headphonesBlock.contains("""name="RX_RX0 Digital Volume" value="94""""))

        // 4. ResourceManager leaves <upd_rx_handset> and PAL_DEVICE_OUT_HANDSET fractional_sr untouched
        val rmXml = """
            <resource_manager_info>
                <out-device>
                    <id>PAL_DEVICE_OUT_HANDSET</id>
                    <fractional_sr>0</fractional_sr>
                </out-device>
                <out-device>
                    <id>PAL_DEVICE_OUT_WIRED_HEADPHONE</id>
                    <bit_width>16</bit_width>
                    <fractional_sr>0</fractional_sr>
                </out-device>
                <upd_rx_handset>
                    <bit_width>16</bit_width>
                    <fractional_sr>0</fractional_sr>
                </upd_rx_handset>
            </resource_manager_info>
        """.trimIndent()
        val rmBit = AudioPatchFunctions.patchResourceManagerBitDepth(rmXml, BitDepthOption.BIT_24)
        val rmDrc = AudioPatchFunctions.patchResourceManagerDrc(rmBit, TweakConfig(disableLimitersAndDrc = true))
        val handsetRm = rmDrc.substringAfter("PAL_DEVICE_OUT_HANDSET").substringBefore("</out-device>")
        val updRm = rmDrc.substringAfter("<upd_rx_handset>").substringBefore("</upd_rx_handset>")
        val hpRm = rmDrc.substringAfter("PAL_DEVICE_OUT_WIRED_HEADPHONE").substringBefore("</out-device>")
        assertTrue(handsetRm.contains("<fractional_sr>0</fractional_sr>"))
        assertTrue(updRm.contains("<bit_width>16</bit_width>"))
        assertTrue(updRm.contains("<fractional_sr>0</fractional_sr>"))
        assertTrue(hpRm.contains("<bit_width>24</bit_width>"))
        assertTrue(hpRm.contains("<fractional_sr>1</fractional_sr>"))
    }

    @Test
    fun `TweakComplianceAuditor detects ALREADY_DONE, PARTIAL, and RECOMMENDED states accurately`() {
        val hw = DeviceHardwareProfile(
            model = "AuditPhone",
            deviceCodename = "audit",
            androidRelease = "15",
            alsaControls = listOf(
                AlsaControlInfo(1, "RX0 HPF cut off", AlsaControlType.ENUM, "CF_NEG_3DB_4HZ", enumOptions = listOf("CF_NEG_3DB_4HZ", "CF_NEG_3DB_25HZ")),
                AlsaControlInfo(2, "RX_Softclip Enable", AlsaControlType.BOOL, "Off"),
                AlsaControlInfo(3, "RX_HPH_PWR_MODE", AlsaControlType.ENUM, "ULP", enumOptions = listOf("ULP", "LOHIFI")),
            ),
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths.xml"),
                audioPolicies = listOf("/vendor/etc/audio_policy_configuration.xml"),
                ioPolicies = listOf("/vendor/etc/audio_io_policy.conf"),
            ),
        )
        val allSafeVolProps = AudioPatchFunctions.synthesizeSystemProps(TweakConfig(bypassSafeVolumeAndAacDrc = true), hw)
        val liveProps = LinkedHashMap<String, String>().apply {
            putAll(allSafeVolProps) // 100% SafeVol + AAC DRC props satisfied
            put("ro.audio.spatializer_enabled", "false")
            put("ro.audio.resampler.psd.stopband", "144") // 1 of 6 AOSP resampler props satisfied -> PARTIAL
        }
        val report = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = hw,
                liveProps = liveProps,
                audioPolicyXmlSamples = listOf("""<audioPolicyConfiguration speaker_drc_enabled="false"/>"""),
                mixerXmlSamples = listOf(
                    """
                    <mixer>
                        <ctl name="RX0 HPF cut off" value="CF_NEG_3DB_4HZ" />
                        <ctl name="RX_Softclip Enable" value="0" />
                        <ctl name="RX_HPH_PWR_MODE" value="ULP" />
                    </mixer>
                    """.trimIndent(),
                ),
                ioPolicyConfSamples = listOf(
                    """
                    direct_pcm_24 {
                        flags AUDIO_OUTPUT_FLAG_DIRECT|AUDIO_OUTPUT_FLAG_DIRECT_PCM
                    }
                    direct_pcm_32 {
                        flags AUDIO_OUTPUT_FLAG_DIRECT
                    }
                    """.trimIndent(),
                ),
            ),
        )

        assertEquals(TweakComplianceState.ALREADY_DONE, report[TweakCheckId.DRC_LIMITERS]?.state)
        assertEquals(TweakComplianceState.ALREADY_DONE, report[TweakCheckId.SAFE_VOLUME_AAC_DRC]?.state)
        assertEquals(TweakComplianceState.ALREADY_DONE, report[TweakCheckId.HPF_4HZ]?.state)
        assertEquals(TweakComplianceState.RECOMMENDED, report[TweakCheckId.HEADPHONE_ANALOG_HIFI]?.state)
        assertEquals(TweakComplianceState.ALREADY_DONE, report[TweakCheckId.DISABLE_SPATIALIZER]?.state)
        assertEquals(TweakComplianceState.PARTIAL, report[TweakCheckId.BUILDPROP_RESAMPLER]?.state)
        assertEquals(1, report[TweakCheckId.BUILDPROP_RESAMPLER]?.satisfiedCount)
        assertEquals(TweakComplianceState.PARTIAL, report[TweakCheckId.HARDWARE_TINYMIX]?.state)
        assertEquals(TweakComplianceState.PARTIAL, report[TweakCheckId.DIRECT_PCM_ROUTING]?.state)
        assertEquals(1, report[TweakCheckId.DIRECT_PCM_ROUTING]?.satisfiedCount)
        assertEquals(2, report[TweakCheckId.DIRECT_PCM_ROUTING]?.totalCount)
        assertEquals(TweakComplianceState.RECOMMENDED, report[TweakCheckId.AAUDIO_MMAP]?.state)
        assertEquals(TweakComplianceState.UNAVAILABLE, report[TweakCheckId.PAL_POWER_THROTTLING]?.state)
        assertEquals(TweakComplianceState.UNAVAILABLE, report[TweakCheckId.HIFI_DIRECT_PATH]?.state)
    }

    @Test
    fun `atomic controls isolate DRC, PAL throttling, HAL Hi-Fi, HPF and Analog Hi-Fi accurately across OEMs`() = runTest {
        // Scenario 1: Xiaomi/Qualcomm WCD938X ROM where DRC is completely off, protected handset path has COMP=1,
        // and no RX* HPF cut off control exists (only LOHIFI analog mode).
        val wcd938xAlsa = listOf(
            AlsaControlInfo(1, "RX_HPH_PWR_MODE", AlsaControlType.ENUM, "LOHIFI", enumOptions = listOf("ULP", "LOHIFI")),
            AlsaControlInfo(2, "RX HPH Mode", AlsaControlType.ENUM, "CLS_H_LOHIFI", enumOptions = listOf("CLS_H_LOHIFI", "CLS_H_ULP")),
        )
        val xiaomiMixer = """
            <mixer>
                <!-- <ctl name="Softclip0 Enable" value="1" /> -->
                <ctl name="RX_Softclip Enable" value="0" />
                <ctl name="RX_HPH_PWR_MODE" value="LOHIFI" />
                <ctl name="RX HPH Mode" value="CLS_H_LOHIFI" />
                <path name="handset">
                    <ctl name="COMP1 Switch" value="1" />
                </path>
            </mixer>
        """.trimIndent()
        val xiaomiRm = """
            <resource_manager_info>
                <config_params>
                    <param key="lowbattery_speaker_profile_support" value="true"/>
                    <param key="hifi_filter" value="false"/>
                </config_params>
            </resource_manager_info>
        """.trimIndent()
        val xiaomiPolicy = """<audioPolicyConfiguration speaker_drc_enabled="false"/>"""
        val xiaomiCaps = AudioCapabilityExtractor.extract(
            alsaControls = wcd938xAlsa,
            mixerXmlSamples = listOf(xiaomiMixer),
            volumeTableXmlSamples = emptyList(),
            audioPolicyXmlSamples = listOf(xiaomiPolicy),
            resourceManagerXmlSamples = listOf(xiaomiRm),
            currentMediaVolStepsProp = 15,
            installedEffectPackages = emptyList(),
        )
        assertFalse("WCD938X without RX* HPF cut off must NOT report HPF support", xiaomiCaps.hasHpfSupport)
        assertTrue(xiaomiCaps.hasAnalogHifiSupport)

        val xiaomiHw = DeviceHardwareProfile(
            model = "Xiaomi 13 Ultra",
            deviceCodename = "ishtar",
            isQualcomm = true,
            isXiaomi = true,
            alsaControls = wcd938xAlsa,
            capabilities = xiaomiCaps,
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths.xml"),
                audioPolicies = listOf("/vendor/etc/audio_policy_configuration.xml"),
                resourceManagers = listOf("/vendor/etc/resourcemanager.xml"),
            ),
        )
        val xiaomiAudit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = xiaomiHw,
                liveProps = emptyMap(),
                mixerXmlSamples = listOf(xiaomiMixer),
                audioPolicyXmlSamples = listOf(xiaomiPolicy),
                resourceManagerXmlSamples = listOf(xiaomiRm),
            ),
        )
        // Pure DRC MUST be ALREADY_DONE (not polluted by unset AAC props, PAL flags, XML comments, or handset COMP!)
        assertEquals(TweakComplianceState.ALREADY_DONE, xiaomiAudit[TweakCheckId.DRC_LIMITERS]?.state)
        // Safe Volume + AAC DRC is cleanly separated
        assertEquals(TweakComplianceState.RECOMMENDED, xiaomiAudit[TweakCheckId.SAFE_VOLUME_AAC_DRC]?.state)
        // PAL battery throttling is cleanly separated
        assertEquals(TweakComplianceState.RECOMMENDED, xiaomiAudit[TweakCheckId.PAL_POWER_THROTTLING]?.state)
        // HAL Hi-Fi is cleanly separated
        assertEquals(TweakComplianceState.RECOMMENDED, xiaomiAudit[TweakCheckId.HAL_HIFI_OFFLOAD]?.state)
        // HPF 4Hz is UNAVAILABLE (no false ALREADY_DONE from LOHIFI!)
        assertEquals(TweakComplianceState.UNAVAILABLE, xiaomiAudit[TweakCheckId.HPF_4HZ]?.state)
        // Analog Hi-Fi sees LOHIFI/CLS_H_LOHIFI is already optimal for WCD938X enum options -> ALREADY_DONE
        assertEquals(TweakComplianceState.ALREADY_DONE, xiaomiAudit[TweakCheckId.HEADPHONE_ANALOG_HIFI]?.state)

        // Scenario 2: Vendor feature regex safely flips quoted/unquoted target flags without touching unrelated tags
        val oplusFeatures = """
            <extend_features>
                <app_feature name="support_dolby" value="false"/>
                <app_feature name="support_24bit_record" value=false/>
                <bool name="support_earback">false</bool>
                <app_feature name="unrelated_flag" value=false/>
            </extend_features>
        """.trimIndent()
        val patchedFeat = AudioPatchFunctions.patchVendorDeviceFeatures(oplusFeatures)
        assertTrue(patchedFeat.contains("""name="support_dolby" value="true""""))
        assertTrue(patchedFeat.contains("""name="support_24bit_record" value=true"""))
        assertTrue(patchedFeat.contains("""<bool name="support_earback">true</bool>"""))
        assertTrue("Unrelated tag must never be modified", patchedFeat.contains("""name="unrelated_flag" value=false"""))

        // Scenario 3: Attribute-order-independent Spatializer & OEM effects + numeric AAudio thresholds
        val fxXml = """
            <audio_effects_conf>
                <effects>
                    <effect library="dap" name="dap" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa"/>
                    <effect library="sw_sp" name="spatializer" uuid="00000000-0000-0000-0000-000000000001"/>
                    <effect library="mi" name="misoundfx" uuid="00000000-0000-0000-0000-000000000002"/>
                    <!-- <effect name="dirac" library="dirac" uuid="0000"/> -->
                </effects>
            </audio_effects_conf>
        """.trimIndent()
        val pixelHw = DeviceHardwareProfile(
            model = "Pixel 9 Pro",
            deviceCodename = "caiman",
            isQualcomm = false,
            isMtk = false,
            inventory = AudioFileInventory(
                audioEffectsXml = listOf("/vendor/etc/audio_effects.xml"),
                ioPolicies = listOf("/vendor/etc/audio_io_policy.conf"),
            ),
        )
        val pixelAudit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = pixelHw,
                liveProps = mapOf(
                    "aaudio.mmap_policy" to "3",
                    "aaudio.mmap_exclusive_policy" to "3",
                    "aaudio.hw_burst_min_usec" to "2000",
                    "aaudio.mixer_bursts" to "2",
                    "audio.sys.routing.latency" to "0",
                ),
                audioEffectsXmlSamples = listOf(fxXml),
                ioPolicyConfSamples = listOf("default { flags AUDIO_OUTPUT_FLAG_PRIMARY }"),
            ),
        )
        // Spatializer present in XML with unset props must be RECOMMENDED, NOT ALREADY_DONE
        assertEquals(TweakComplianceState.RECOMMENDED, pixelAudit[TweakCheckId.DISABLE_SPATIALIZER]?.state)
        // misoundfx with reversed attribute order must be detected; commented dirac ignored
        assertEquals(TweakComplianceState.RECOMMENDED, pixelAudit[TweakCheckId.DISABLE_OEM_EFFECTS]?.state)
        assertTrue(pixelAudit[TweakCheckId.DISABLE_OEM_EFFECTS]!!.evidence.contains("misoundfx"))
        assertFalse(pixelAudit[TweakCheckId.DISABLE_OEM_EFFECTS]!!.evidence.contains("dirac"))
        // Better-than-target AAudio defaults (policy=3, burst=2000) must pass ALREADY_DONE
        assertEquals(TweakComplianceState.ALREADY_DONE, pixelAudit[TweakCheckId.AAUDIO_MMAP]?.state)
        // io_policy without direct_pcm_24/32 must be UNAVAILABLE, NOT ALREADY_DONE
        assertEquals(TweakComplianceState.UNAVAILABLE, pixelAudit[TweakCheckId.DIRECT_PCM_ROUTING]?.state)
        // Qualcomm Hi-Fi direct path must be UNAVAILABLE on non-Qualcomm Pixel
        assertEquals(TweakComplianceState.UNAVAILABLE, pixelAudit[TweakCheckId.HIFI_DIRECT_PATH]?.state)
        // Spatializer XML patcher removes spatializer while keeping Dolby dap intact
        val strippedSp = AudioPatchFunctions.patchAudioEffectsXmlSpatializer(fxXml)
        assertFalse(strippedSp.contains("""name="spatializer""""))
        assertTrue(strippedSp.contains("""name="dap""""))
        // Partial OEM patcher removes misoundfx while keeping Dolby dap & spatializer intact
        val strippedOem = AudioPatchFunctions.patchAudioEffectsXmlPartial(fxXml)
        assertFalse(strippedOem.contains("""name="misoundfx""""))
        assertTrue(strippedOem.contains("""name="dap""""))
        assertTrue(strippedOem.contains("""name="spatializer""""))
    }

    @Test
    fun `camera-critical media_codecs and microphone_characteristics XMLs are never categorized or overlaid by DRC`() = runTest {
        val cameraSensitivePaths = listOf(
            "/vendor/etc/media_codecs_c2_audio.xml",
            "/vendor/etc/media_codecs_google_audio.xml",
            "/vendor/etc/media_codecs_google_c2_audio.xml",
            "/vendor/etc/microphone_characteristics.xml",
            "/odm/etc/microphone_characteristics_kalama.xml",
        )
        for (path in cameraSensitivePaths) {
            val name = path.substringAfterLast('/').lowercase()
            assertFalse("Must exclude $path", AudioPathCategorizer.isAudioCandidateName(name, path.lowercase()))
        }
        val inv = AudioPathCategorizer.categorize(
            paths = cameraSensitivePaths + listOf(
                "/vendor/etc/media_codecs_dolby_audio.xml",
                "/vendor/etc/mixer_paths_kalama_mtp.xml",
            ),
        )
        assertTrue(inv.mediaCodecs.isEmpty())
        assertTrue(inv.micCharacteristics.isEmpty())
        assertEquals(listOf("/vendor/etc/media_codecs_dolby_audio.xml"), inv.dolbyCodecs)
        assertEquals(listOf("/vendor/etc/mixer_paths_kalama_mtp.xml"), inv.mixerPaths)

        // Even if mediaCodecs / micCharacteristics are injected into inventory directly,
        // OverlaySynthesizer must never modify or overlay them when enabling mediaVol + micVol + DRC.
        val codecXml = """
            <MediaCodecs>
                <MediaCodec name="c2.android.aac.encoder" type="audio/mp4a-latm">
                    <Limit name="channel-count" max="2" />
                    <Limit name="bitrate" range="8000-256000" />
                </MediaCodec>
            </MediaCodecs>
        """.trimIndent()
        val micXml = """
            <microphone_characteristics>
                <microphone id="bottom" max_spl="120.0" min_spl="30.0" sensitivity="-37.0" channel_mapping="AUDIO_MICROPHONE_CHANNEL_MAPPING_PROCESSED" />
            </microphone_characteristics>
        """.trimIndent()
        val mixerXml = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="TX_DEC0 Volume" value="84" />
                <ctl name="RX_Softclip Enable" value="1" />
                <path name="speaker">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
            </mixer>
        """.trimIndent()
        val stock = mapOf(
            "/vendor/etc/media_codecs_c2_audio.xml" to codecXml.toByteArray(),
            "/vendor/etc/microphone_characteristics.xml" to micXml.toByteArray(),
            "/vendor/etc/mixer_paths_kalama_mtp.xml" to mixerXml.toByteArray(),
        )
        val hw = DeviceHardwareProfile(
            model = "Xiaomi 13 Ultra",
            deviceCodename = "ishtar",
            androidRelease = "16",
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths_kalama_mtp.xml"),
                mediaCodecs = listOf("/vendor/etc/media_codecs_c2_audio.xml"),
                micCharacteristics = listOf("/vendor/etc/microphone_characteristics.xml"),
            ),
        )
        val state = OverlaySynthesizer().synthesize(
            rawConfig = TweakConfig(
                mediaVolumeGain = 92,
                micSensitivityGain = 90,
                disableLimitersAndDrc = true,
            ),
            hw = hw,
            readStockBytes = { stock[it] },
        )
        assertFalse(state.files.containsKey("/vendor/etc/media_codecs_c2_audio.xml"))
        assertFalse(state.files.containsKey("/vendor/etc/microphone_characteristics.xml"))
        assertTrue(state.files.containsKey("/vendor/etc/mixer_paths_kalama_mtp.xml"))
    }

    @Test
    fun `mediaVolumeGain preserves root RX defaults, skips camera and haptics paths, and omits live tinymix without flag`() = runTest {
        val mixerXml = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="WSA_RX0 Digital Volume" value="84" />
                <path name="speaker">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
                <path name="camcorder-mic">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
                <path name="camera-shutter">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
                <path name="haptics-playback">
                    <ctl name="WSA_RX0 Digital Volume" value="84" />
                </path>
                <path name="ultrasound-rx">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
            </mixer>
        """.trimIndent()
        val hw = DeviceHardwareProfile(
            model = "Xiaomi 13 Ultra",
            deviceCodename = "ishtar",
            androidRelease = "16",
            alsaControls = listOf(
                AlsaControlInfo(0, "RX_RX0 Digital Volume", AlsaControlType.INT, "84", 0, 124),
                AlsaControlInfo(1, "WSA_RX0 Digital Volume", AlsaControlType.INT, "84", 0, 124),
            ),
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths_kalama_mtp.xml"),
            ),
        )
        val state = OverlaySynthesizer().synthesize(
            rawConfig = TweakConfig(mediaVolumeGain = 92, hardwareTinymixTweaks = false),
            hw = hw,
            readStockBytes = { if (it == "/vendor/etc/mixer_paths_kalama_mtp.xml") mixerXml.toByteArray() else null },
        )

        assertTrue("Must not emit live tinymix rules when hardwareTinymixTweaks is disabled", state.tinymixRules.isEmpty())
        val patched = state.files.getValue("/vendor/etc/mixer_paths_kalama_mtp.xml").patchedBytes.toString(Charsets.UTF_8)
        val rootPart = patched.substringBefore("<path ")
        assertTrue(rootPart.contains("""name="RX_RX0 Digital Volume" value="84""""))
        assertTrue(rootPart.contains("""name="WSA_RX0 Digital Volume" value="84""""))
        assertTrue(patched.substringAfter("""<path name="speaker">""").substringBefore("</path>").contains("""value="92""""))
        assertTrue(patched.substringAfter("""<path name="camcorder-mic">""").substringBefore("</path>").contains("""value="84""""))
        assertTrue(patched.substringAfter("""<path name="camera-shutter">""").substringBefore("</path>").contains("""value="84""""))
        assertTrue(patched.substringAfter("""<path name="haptics-playback">""").substringBefore("</path>").contains("""value="84""""))
        assertTrue(patched.substringAfter("""<path name="ultrasound-rx">""").substringBefore("</path>").contains("""value="84""""))
    }

    @Test
    fun `all partition paths route to extra_partitions for surgical file-level bind-mount without directory OverlayFS`() {
        assertEquals(
            "/extra_partitions/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml" to true,
            AudioPatchFunctions.normalizeOverlayPath("/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml"),
        )
        assertEquals(
            "/extra_partitions/vendor/etc/audio_policy_configuration.xml" to true,
            AudioPatchFunctions.normalizeOverlayPath("/system/vendor/etc/audio_policy_configuration.xml"),
        )
        assertEquals(
            "/extra_partitions/odm/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml" to true,
            AudioPatchFunctions.normalizeOverlayPath("/odm/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml"),
        )
        assertEquals(
            "/extra_partitions/system/etc/audio_effects.xml" to true,
            AudioPatchFunctions.normalizeOverlayPath("/system/etc/audio_effects.xml"),
        )
        assertEquals(
            "/extra_partitions/product/etc/device_features/ishtar.xml" to true,
            AudioPatchFunctions.normalizeOverlayPath("/system/product/etc/device_features/ishtar.xml"),
        )
    }

    @Test
    fun `audioreach acdb is discovered, blocks zero modes, and maps prepatched archive to real stock path`() = runTest {
        val stockPath = "/vendor/etc/acdbdata/kalama/IDP_UPD_acdb_cal.acdb"
        val inv = AudioPathCategorizer.categorize(listOf(stockPath), deviceCodename = "ishtar")
        assertEquals(listOf(stockPath), inv.acdbFiles)
        assertFalse(inv.hasLegacyAcdbFiles)

        val hw = DeviceHardwareProfile(
            deviceCodename = "ishtar",
            inventory = inv,
            capabilities = AudioCapabilities(supportsPrePatchedAcdb = true, remoteAcdbArchiveName = "ishtar.zip"),
        )
        assertEquals(
            AcdbModeOption.STOCK,
            TweakConfig(acdbMode = AcdbModeOption.ZERO_BASIC).sanitizedForHardware(hw, expertMode = true).acdbMode,
        )
        assertEquals(
            AcdbModeOption.PREPATCHED_GITHUB,
            TweakConfig(acdbMode = AcdbModeOption.PREPATCHED_GITHUB).sanitizedForHardware(hw, expertMode = false).acdbMode,
        )

        val state = OverlaySynthesizer().synthesize(
            rawConfig = TweakConfig(acdbMode = AcdbModeOption.PREPATCHED_GITHUB),
            hw = hw,
            readStockBytes = { null },
            prePatchedAcdbFiles = mapOf(
                "IDP_UPD_acdb_cal.acdb" to byteArrayOf(1, 2, 3),
                "sub/extra_cal.acdb" to byteArrayOf(4, 5),
            ),
        )
        assertTrue(state.files.containsKey(stockPath))
        assertEquals("PREPATCHED_ACDB", state.files.getValue(stockPath).action)
        assertTrue(state.files.containsKey("/vendor/etc/acdbdata/sub/extra_cal.acdb"))
    }

    @Test
    fun `prepatched acdb target resolver maps nested zip paths to real stock paths without double prefix`() {
        val stock = listOf(
            "/vendor/etc/acdbdata/kalama/IDP_UPD_acdb_cal.acdb",
            "/odm/etc/acdbdata/MTP/Headset_cal.acdb",
        )
        assertEquals(
            listOf("/vendor/etc/acdbdata/kalama/IDP_UPD_acdb_cal.acdb"),
            OverlaySynthesizer.resolvePrePatchedAcdbTargets("IDP_UPD_acdb_cal.acdb", stock),
        )
        assertEquals(
            listOf("/vendor/etc/acdbdata/kalama/IDP_UPD_acdb_cal.acdb"),
            OverlaySynthesizer.resolvePrePatchedAcdbTargets("vendor/etc/acdbdata/kalama/IDP_UPD_acdb_cal.acdb", stock),
        )
        assertEquals(
            listOf("/vendor/etc/acdbdata/kalama/IDP_UPD_acdb_cal.acdb"),
            OverlaySynthesizer.resolvePrePatchedAcdbTargets("system/vendor/etc/acdbdata/kalama/IDP_UPD_acdb_cal.acdb", stock),
        )
        assertEquals(
            listOf("/odm/etc/acdbdata/MTP/Headset_cal.acdb"),
            OverlaySynthesizer.resolvePrePatchedAcdbTargets("custom_pack/Headset_cal.acdb", stock),
        )
        assertEquals(
            listOf("/vendor/etc/acdbdata/IDP/New_cal.acdb"),
            OverlaySynthesizer.resolvePrePatchedAcdbTargets("vendor/etc/acdbdata/IDP/New_cal.acdb", stock),
        )
    }

    @Test
    fun `analog hifi patching and tinymix sync are strictly upgrade-only and never downgrade HIFI to LOHIFI`() {
        val mixerXml = """
            <mixer>
                <ctl name="RX_HPH_PWR_MODE" value="ULP" />
                <ctl name="RX HPH Mode" value="CLS_H_ULP" />
                <path name="headphones-hifi">
                    <ctl name="RX_HPH_PWR_MODE" value="HIFI" />
                    <ctl name="RX HPH Mode" value="CLS_AB_HIFI" />
                </path>
                <path name="headphones-lohifi">
                    <ctl name="RX_HPH_PWR_MODE" value="LOHIFI" />
                    <ctl name="RX HPH Mode" value="CLS_H_LOHIFI" />
                </path>
            </mixer>
        """.trimIndent()
        val hw = DeviceHardwareProfile(
            alsaControls = listOf(
                AlsaControlInfo(131, "RX_HPH_PWR_MODE", AlsaControlType.ENUM, "ULP", enumOptions = listOf("ULP", "LOHIFI"), fromKernelIoctl = true),
                AlsaControlInfo(
                    205,
                    "RX HPH Mode",
                    AlsaControlType.ENUM,
                    "CLS_H_ULP",
                    enumOptions = listOf("CLS_H_ULP", "CLS_H_LOHIFI", "CLS_H_HIFI", "CLS_AB_HIFI"),
                    fromKernelIoctl = true,
                ),
            ),
        )

        val patched = AudioPatchFunctions.patchMixerPathsAnalogHifi(mixerXml, hw)
        val rootPart = patched.substringBefore("<path ")
        assertTrue(rootPart.contains("""name="RX_HPH_PWR_MODE" value="LOHIFI""""))
        assertTrue(rootPart.contains("""name="RX HPH Mode" value="CLS_H_HIFI""""))

        val hifiPath = patched.substringAfter("""<path name="headphones-hifi">""").substringBefore("</path>")
        assertTrue("Must not downgrade HIFI -> LOHIFI", hifiPath.contains("""name="RX_HPH_PWR_MODE" value="HIFI""""))
        assertTrue("Must not downgrade CLS_AB_HIFI -> CLS_H_HIFI", hifiPath.contains("""name="RX HPH Mode" value="CLS_AB_HIFI""""))

        val lohifiPath = patched.substringAfter("""<path name="headphones-lohifi">""").substringBefore("</path>")
        assertTrue(lohifiPath.contains("""name="RX_HPH_PWR_MODE" value="LOHIFI""""))
        assertTrue("Must upgrade CLS_H_LOHIFI -> CLS_H_HIFI", lohifiPath.contains("""name="RX HPH Mode" value="CLS_H_HIFI""""))

        // Auto tinymix sync must also never downgrade HIFI -> LOHIFI or CLS_AB_HIFI -> CLS_H_HIFI
        val autoSynced = AudioPatchFunctions.applyTinymixToMixerPaths(
            xml = patched,
            rules = listOf(
                TinymixRule("RX_HPH_PWR_MODE", "LOHIFI"),
                TinymixRule("RX HPH Mode", "CLS_H_HIFI"),
            ),
        )
        val hifiAfterAutoSync = autoSynced.substringAfter("""<path name="headphones-hifi">""").substringBefore("</path>")
        assertTrue(hifiAfterAutoSync.contains("""name="RX_HPH_PWR_MODE" value="HIFI""""))
        assertTrue(hifiAfterAutoSync.contains("""name="RX HPH Mode" value="CLS_AB_HIFI""""))

        // Explicit custom user rule still wins when listed in allowDowngradeControls
        val manualOverride = AudioPatchFunctions.applyTinymixToMixerPaths(
            xml = patched,
            rules = listOf(TinymixRule("RX_HPH_PWR_MODE", "ULP")),
            allowDowngradeControls = setOf("RX_HPH_PWR_MODE"),
        )
        assertTrue(
            manualOverride.substringAfter("""<path name="headphones-hifi">""").substringBefore("</path>")
                .contains("""name="RX_HPH_PWR_MODE" value="ULP""""),
        )

        // Compliance auditor agrees: patched XML with HIFI and CLS_AB_HIFI is 100% APPLIED
        val audit = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = hw,
                mixerXmlSamples = listOf(patched),
            ),
        )[TweakCheckId.HEADPHONE_ANALOG_HIFI]
        assertEquals(TweakComplianceState.ALREADY_DONE, audit?.state)
    }
}
