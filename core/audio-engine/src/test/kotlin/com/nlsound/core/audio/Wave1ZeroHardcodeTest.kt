package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave1ZeroHardcodeTest {

    @Test
    fun `patchVolumeTables interpolates arbitrary point scales and keeps vendor guard`() {
        val hwOk = DeviceHardwareProfile(
            isMtk = false,
            isXiaomi = false,
            inventory = AudioFileInventory(volumeTables = listOf("/vendor/etc/default_volume_tables.xml")),
        )
        val hwMtk = hwOk.copy(isMtk = true)
        val hwXiaomi = hwOk.copy(isXiaomi = true)

        val xml100 = """
            <volumes>
                <reference name="DEFAULT_DEVICE_CATEGORY_HEADSET_VOLUME_CURVE">
                    <point>1,-5000</point>
                    <point>33,-3000</point>
                    <point>66,-1500</point>
                    <point>100,-200</point>
                </reference>
            </volumes>
        """.trimIndent()
        val patched100 = AudioPatchFunctions.patchVolumeTables(xml100, hwOk)
        assertTrue(patched100.contains("<point>1,-6400</point>"))
        assertTrue(patched100.contains("<point>33,-3800</point>"))
        assertTrue(patched100.contains("<point>66,-1800</point>"))
        assertTrue(patched100.contains("<point>100,0</point>"))
        // Vendor restrictions intentionally kept per user instruction
        assertEquals(xml100, AudioPatchFunctions.patchVolumeTables(xml100, hwMtk))
        assertEquals(xml100, AudioPatchFunctions.patchVolumeTables(xml100, hwXiaomi))

        val xmlCustom = """
            <volumes>
                <reference name="DEFAULT_DEVICE_CATEGORY_HEADSET_VOLUME_CURVE">
                    <point>0,-5000</point>
                    <point>50,-2500</point>
                    <point>100,-300</point>
                </reference>
            </volumes>
        """.trimIndent()
        val patchedCustom = AudioPatchFunctions.patchVolumeTables(xmlCustom, hwOk)
        assertTrue(patchedCustom.contains("<point>0,-6400</point>"))
        assertTrue(patchedCustom.contains("<point>100,0</point>"))
        assertFalse(patchedCustom.contains("<point>50,-2500</point>"))

        val xml160 = """
            <volumes>
                <reference name="DEFAULT_MEDIA_VOLUME_CURVE">
                    <point>0,-6400</point>
                    <point>80,-2000</point>
                    <point>160,-200</point>
                </reference>
            </volumes>
        """.trimIndent()
        val patched160 = AudioPatchFunctions.patchVolumeTables(xml160, hwOk)
        assertTrue(patched160.contains("<point>160,0</point>"))
        assertTrue(patched160.contains("<point>80,-2000</point>"))
    }

    @Test
    fun `patchAudioPolicyBitDepth gates on XML structure instead of isMtk`() {
        val mtkHw = DeviceHardwareProfile(isMtk = true)
        val xmlWithPcm = """
            <audioPolicyConfiguration>
                <mixPorts>
                    <mixPort name="primary output" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                </mixPorts>
            </audioPolicyConfiguration>
        """.trimIndent()
        val patched = AudioPatchFunctions.patchAudioPolicyBitDepth(xmlWithPcm, BitDepthOption.BIT_24, mtkHw)
        assertTrue(patched.contains("AUDIO_FORMAT_PCM_24_BIT_PACKED"))

        val xmlNoPcm = """
            <audioPolicyConfiguration>
                <mixPorts>
                    <mixPort name="primary output" role="source">
                        <profile name="" format="AUDIO_FORMAT_MP3" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                </mixPorts>
            </audioPolicyConfiguration>
        """.trimIndent()
        assertEquals(xmlNoPcm, AudioPatchFunctions.patchAudioPolicyBitDepth(xmlNoPcm, BitDepthOption.BIT_24, mtkHw))
    }

    @Test
    fun `TfaCntPatcher patches non-0x07 stock volume and protects PM3 header`() {
        val bytes = ByteArray(22)
        bytes[0] = 'P'.code.toByte()
        bytes[1] = 'M'.code.toByte()
        bytes[2] = '3'.code.toByte()
        // Plant fake matching bytes inside header [4..7]
        bytes[4] = 0x05; bytes[5] = 0x00; bytes[6] = 0x63; bytes[7] = 0x5F
        // Real payload entry with stock volume 0x05 (not 0x07)
        bytes[14] = 0x05; bytes[15] = 0x00; bytes[16] = 0x63; bytes[17] = 0x5F

        val res = TfaCntPatcher.patch(bytes, anaVolume = 3)
        assertTrue(res.modified)
        assertEquals(1, res.replacements)
        assertEquals(0x05.toByte(), res.patchedBytes[4]) // header untouched
        assertEquals(0x03.toByte(), res.patchedBytes[14]) // payload updated
    }

    @Test
    fun `AudioCapabilityExtractor discovers extended RX and DEC indices dynamically`() {
        val mixer = """
            <mixer>
                <path name="speaker">
                    <ctl name="RX3 Digital Volume" value="84" />
                    <ctl name="DEC4 Volume" value="84" />
                    <ctl name="RX4 HPF cut off" value="CF_NEG_3DB_150HZ" />
                </path>
            </mixer>
        """.trimIndent()
        val caps = AudioCapabilityExtractor.extract(
            alsaControls = emptyList(),
            mixerXmlSamples = listOf(mixer),
            volumeTableXmlSamples = emptyList(),
            audioPolicyXmlSamples = emptyList(),
            resourceManagerXmlSamples = emptyList(),
            currentMediaVolStepsProp = 10,
            installedEffectPackages = emptyList(),
        )
        assertEquals(TweakConfig.VOLUME_STEPS_MIN, caps.stockVolumeSteps)
        assertTrue(caps.rxVolumeControlNames.contains("RX3 Digital Volume"))
        assertTrue(caps.micVolumeControlNames.contains("DEC4 Volume"))
        assertTrue(caps.hasHpfSupport)

        val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = TweakConfig(hardwareTinymixTweaks = true, mediaVolumeGain = 90),
            hw = DeviceHardwareProfile(capabilities = caps),
        )
        assertEquals(listOf(TinymixRule("RX3 Digital Volume", "90")), rules)
    }

    @Test
    fun `OverlaySynthesizer resolves exotic OEM partitions dynamically`() {
        val targets = OverlaySynthesizer.resolvePrePatchedAcdbTargets(
            entryName = "system/my_stock/etc/acdbdata/foo.acdb",
            stockAcdbFiles = listOf("/my_stock/etc/acdbdata/foo.acdb"),
        )
        assertEquals(listOf("/my_stock/etc/acdbdata/foo.acdb"), targets)
        assertEquals(
            "/extra_partitions/system/etc/audio_policy.conf" to true,
            AudioPatchFunctions.normalizeOverlayPath("/system/etc/audio_policy.conf"),
        )
        assertEquals(
            "/extra_partitions/my_stock/etc/acdbdata/foo.acdb" to true,
            AudioPatchFunctions.normalizeOverlayPath("/system/my_stock/etc/acdbdata/foo.acdb"),
        )
    }

    @Test
    fun `DolbyEffectUuids and new vendor enum display names match`() {
        assertTrue(DolbyEffectUuids.matchesDapUuid(DolbyEffectUuids.EFFECT_UUID_DAP_STR))
        assertTrue(DolbyEffectUuids.matchesDapUuid(DolbyEffectUuids.EFFECT_TYPE_DAP_STR.uppercase()))
        assertFalse(DolbyEffectUuids.matchesDapUuid("00000000-0000-0000-0000-000000000000"))
        assertEquals("FourSemi", HardwareNameFormatter.ampVendorDisplayName(AmpVendor.FOURSEMI))
        assertEquals("Sillumin", HardwareNameFormatter.ampVendorDisplayName(AmpVendor.SILLUMIN))
        assertEquals("MediaTek", HardwareNameFormatter.codecVendorDisplayName(CodecVendor.MEDIATEK))
    }

    @Test
    fun `buildAudioPipeline omits AudioFlinger and DSP on direct ALSA bypass`() {
        val idleAf = AudioFlingerReport(
            isAvailable = true,
            isPlaybackActive = false,
            threads = listOf(
                AudioFlingerThreadInfo(
                    name = "AudioOut_D",
                    threadType = OutputThreadType.MIXER,
                    rawType = "MIXER",
                    isActive = false,
                    isStandby = true,
                    outputDevice = AudioOutputDeviceType.SPEAKER,
                    rawDeviceLabel = "AUDIO_DEVICE_OUT_SPEAKER",
                    halSampleRateHz = 48000,
                    halFormatRaw = "AUDIO_FORMAT_PCM_8_24_BIT",
                    halFormatLabel = "PCM 24-bit",
                    halBitDepthBits = 24,
                    channelCount = 2,
                    latencyMs = 20,
                    fastMixerActive = false,
                ),
            ),
        )
        val directStream = ActiveAudioStream(
            source = "USB DAC",
            cardName = "USB-Audio",
            path = "/proc/asound",
            format = "S32_LE",
            sampleRate = "384000 Hz",
            channels = "2ch",
            rawDetails = "USB-Audio · S32_LE · 384000 Hz · 2ch",
            ownerPid = 12345,
            ownerPackage = "com.extreamsd.usbaudioplayerpro",
            ownerApp = "UAPP",
            isDirectBypass = true,
        )
        val snap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(audioFlinger = idleAf, streams = listOf(directStream)),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
        )
        assertTrue(snap.isPlaying)
        assertTrue(snap.isDirectAlsaBypass)
        assertTrue(snap.isBitPerfectClean)
        assertFalse(snap.isResampling)
        assertTrue(snap.nodes.none { it.stage == PipelineNodeStage.AUDIO_FLINGER })
        assertTrue(snap.nodes.none { it.stage == PipelineNodeStage.DSP_EFFECTS })
        val halNode = snap.nodes.first { it.stage == PipelineNodeStage.HAL_ALSA }
        assertEquals("384 kHz", halNode.primaryMetric)
        assertEquals("S32_LE", halNode.secondaryMetric)
    }

    @Test
    fun `buildAudioPipeline keeps AudioFlinger and resampling for Nekogram on USB DAC`() {
        val activeAf = AudioFlingerReport(
            isAvailable = true,
            isPlaybackActive = true,
            isResampling = true,
            resampledFromHz = 44100,
            resampledToHz = 48000,
            activeSourceApp = "Nekogram",
            activeSourcePackage = "tw.nekomimi.nekogram",
            activeSourceSampleRateHz = 44100,
            activeSourceFormat = "16-bit",
            primaryThread = AudioFlingerThreadInfo(
                name = "AudioOut_25",
                threadType = OutputThreadType.MIXER,
                rawType = "MIXER",
                isActive = true,
                isStandby = false,
                outputDevice = AudioOutputDeviceType.USB_DAC,
                rawDeviceLabel = "AUDIO_DEVICE_OUT_USB_HEADSET",
                halSampleRateHz = 48000,
                halFormatRaw = "AUDIO_FORMAT_PCM_8_24_BIT",
                halFormatLabel = "24-bit",
                halBitDepthBits = 24,
                channelCount = 2,
                latencyMs = 148,
                fastMixerActive = false,
            ),
        )
        val nonBypassInternal = ActiveAudioStream(
            source = "ALSA pcm0p",
            cardName = "parrotqrdsndcar",
            path = "/proc/asound",
            format = "S24_LE",
            sampleRate = "48000 Hz",
            channels = "2ch",
            rawDetails = "",
            isDirectBypass = false,
        )
        val nonBypassUsb = ActiveAudioStream(
            source = "USB DAC",
            cardName = "Pro",
            path = "/proc/asound",
            format = "S32_LE",
            sampleRate = "48000 Hz",
            channels = "2ch",
            rawDetails = "",
            isDirectBypass = false,
        )
        val snap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(
                audioFlinger = activeAf,
                streams = listOf(nonBypassInternal, nonBypassUsb),
            ),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
        )
        assertFalse(snap.isDirectAlsaBypass)
        assertTrue(snap.isResampling)
        assertEquals(AudioOutputDeviceType.USB_DAC, snap.outputDevice)
        assertTrue(snap.nodes.any { it.stage == PipelineNodeStage.AUDIO_FLINGER })
        assertEquals("Nekogram", snap.nodes.first { it.stage == PipelineNodeStage.SOURCE }.primaryMetric)
        val halNode = snap.nodes.first { it.stage == PipelineNodeStage.HAL_ALSA }
        assertEquals("48 kHz", halNode.primaryMetric)
        assertEquals("S32_LE", halNode.secondaryMetric)
        assertTrue(halNode.branchTags.contains("USB DAC"))
    }
}
