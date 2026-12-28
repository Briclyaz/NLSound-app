package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmTruthAnalyzerTest {

    @Test
    fun `Find X6 Pro real probes clamp speaker to 48kHz and reject sink PCM_FLOAT`() {
        val tsv = listOf(
            "0\t0\tCODEC_DMA-LPAIF_RXTX-RX-0 multicodec-0\tOK\t8000\t384000\t16\t32\t384\tS16_LE,S24_LE,S24_3LE,S32_LE\t44100,48000,88200,96000,176400,192000,352800,384000",
            "0\t17\tTDM-LPAIF-RX-SECONDARY multicodec-17\tOK\t8000\t48000\t16\t32\t384\tS16_LE,S24_LE,S32_LE\t44100,48000",
            "0\t12\tUSB_AUDIO-RX snd-soc-dummy-dai-12\tOK\t8000\t384000\t8\t32\t384\tS8,U8,S16_LE,S24_LE,S24_3LE,S32_LE\t44100,48000,88200,96000,176400,192000,352800,384000",
        )
        val probes = PcmTruthAnalyzer.parseProbeTsv(tsv)
        val rmXml = """
            <resource_manager_info>
                <out-device>
                    <id>PAL_DEVICE_OUT_WIRED_HEADPHONE</id>
                    <back_end_name>CODEC_DMA-LPAIF_RXTX-RX-0</back_end_name>
                    <bit_width>24</bit_width>
                    <samplerate>48000</samplerate>
                </out-device>
                <out-device>
                    <id>PAL_DEVICE_OUT_SPEAKER</id>
                    <back_end_name>TDM-LPAIF-RX-SECONDARY</back_end_name>
                    <bit_width>32</bit_width>
                    <samplerate>48000</samplerate>
                </out-device>
                <out-device>
                    <id>PAL_DEVICE_OUT_USB_DEVICE</id>
                    <back_end_name>USB_AUDIO-RX</back_end_name>
                </out-device>
            </resource_manager_info>
        """.trimIndent()
        val policyXml = """
            <audioPolicyConfiguration>
                <mixPorts>
                    <mixPort name="deep_buffer" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="48000"/>
                    </mixPort>
                    <mixPort name="record_24" role="sink">
                        <profile name="" format="AUDIO_FORMAT_PCM_FLOAT" samplingRates="48000,96000,192000"/>
                    </mixPort>
                </mixPorts>
            </audioPolicyConfiguration>
        """.trimIndent()

        val report = PcmTruthAnalyzer.analyze(
            kernelPcmProbes = probes,
            resourceManagerXmlSamples = listOf(rmXml),
            audioPolicyXmlSamples = listOf(policyXml),
            halSupportsPlaybackFloat = false,
        )

        assertFalse("PCM_FLOAT on role=sink must NOT enable playback Float", report.playbackFloatSupported)
        assertFalse(BitDepthOption.FLOAT in report.overallSupportedBitDepths())

        val wired = report.route(PcmOutputRoute.WIRED)!!
        assertEquals(PcmProofConfidence.KERNEL_BE_PROVEN, wired.confidence)
        assertEquals(SampleRateOption.HZ_384000, wired.maxSampleRate)
        assertEquals(BitDepthOption.BIT_32, wired.maxBitDepth)

        val speaker = report.route(PcmOutputRoute.SPEAKER)!!
        assertEquals(PcmProofConfidence.KERNEL_BE_PROVEN, speaker.confidence)
        assertEquals(SampleRateOption.HZ_48000, speaker.maxSampleRate)
        assertEquals(SampleRateOption.HZ_48000, report.effectiveSampleRate(SampleRateOption.HZ_192000, PcmOutputRoute.SPEAKER))
        assertTrue(report.isClampedSampleRate(SampleRateOption.HZ_192000, PcmOutputRoute.SPEAKER))

        val usb = report.route(PcmOutputRoute.USB)!!
        assertEquals(PcmProofConfidence.FE_GENERIC_UNVERIFIED, usb.confidence)
    }

    @Test
    fun `USB DAC stream0 descriptor keeps host ceiling intact and caps runtime output only`() {
        val desc = PcmTruthAnalyzer.parseUsbStreamDescriptors(
            cardId = 1,
            cardName = "USB-Audio-1.0",
            streamText = """
                Playback:
                  Status: Stop
                  Interface 1
                    Altset 1
                    Format: S16_LE
                    Rates: 48000
                Capture:
                  Format: S16_LE
                  Rates: 16000
            """.trimIndent(),
        )!!
        val report = PcmTruthAnalyzer.analyze(usbDacDescriptors = listOf(desc))
        val usb = report.route(PcmOutputRoute.USB)!!
        assertEquals(PcmProofConfidence.USB_DESCRIPTOR_PROVEN, usb.confidence)
        assertEquals("USB-Audio-1.0", usb.connectedDeviceName)
        assertEquals(SampleRateOption.HZ_48000, usb.connectedMaxSampleRate)
        assertEquals(BitDepthOption.BIT_16, usb.connectedMaxBitDepth)
        assertEquals(SampleRateOption.HZ_48000, report.runtimeSampleRateFor(SampleRateOption.HZ_384000, PcmOutputRoute.USB))
        assertEquals(BitDepthOption.BIT_16, report.runtimeBitDepthFor(BitDepthOption.BIT_32, PcmOutputRoute.USB))
        // Host ceiling stays 32-bit / 384 kHz so user's saved Hi-Res preference is NEVER wiped by a cheap dongle
        assertEquals(SampleRateOption.HZ_384000, usb.maxSampleRate)
        assertEquals(BitDepthOption.BIT_32, usb.maxBitDepth)
        val hw = DeviceHardwareProfile(capabilities = AudioCapabilities(pcmTruth = report))
        val sanitized = TweakConfig(usbBitDepth = BitDepthOption.BIT_32, usbSampleRate = SampleRateOption.HZ_384000)
            .sanitizedForHardware(hw)
        assertEquals(BitDepthOption.BIT_32, sanitized.usbBitDepth)
        assertEquals(SampleRateOption.HZ_384000, sanitized.usbSampleRate)
    }

    @Test
    fun `multiline OPLUS audio_policy_configuration patches bit depth and sample rate cleanly`() {
        val oplusXml = """
            <audioPolicyConfiguration>
                <mixPorts>
                    <mixPort name="deep_buffer" role="source"
                             flags="AUDIO_OUTPUT_FLAG_DEEP_BUFFER">
                        <!--
                        <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED"
                                 samplingRates="96000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                        -->
                        <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED"
                                 samplingRates="96000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                </mixPorts>
            </audioPolicyConfiguration>
        """.trimIndent()

        val withBits = AudioPatchFunctions.patchAudioPolicyBitDepth(
            xml = oplusXml,
            wiredBit = BitDepthOption.BIT_32,
            speakerBit = BitDepthOption.BIT_32,
            usbBit = BitDepthOption.BIT_32,
            wiredMaxHz = 384000,
            speakerMaxHz = 48000,
            usbMaxHz = 384000,
            hw = DeviceHardwareProfile(),
        )
        assertTrue(withBits.contains("AUDIO_FORMAT_PCM_32_BIT"))
        assertTrue(XmlBalanceValidator.validate(withBits).isValid)

        val withRate = AudioPatchFunctions.patchAudioPolicySampleRate(
            xml = withBits,
            wiredHz = 384000,
            speakerHz = 48000,
            usbHz = 384000,
            mixerHz = 384000,
        )
        // Stock profile stays FIRST and recovers 48000 baseline; appended 32-bit profile lists 48000 first
        assertTrue(withRate.contains("""samplingRates="48000,96000,384000""""))
        assertTrue(withRate.contains("""samplingRates="48000,44100,88200,96000,176400,192000,384000""""))
        assertTrue(
            "Stock profile must stay before appended 32-bit profile in deep_buffer",
            withRate.indexOf("""samplingRates="48000,96000,384000"""") <
                withRate.indexOf("AUDIO_FORMAT_PCM_32_BIT"),
        )
        assertTrue(withRate.contains("<!--\n            <profile name=\"\" format=\"AUDIO_FORMAT_PCM_24_BIT_PACKED\"\n                     samplingRates=\"96000\""))
        assertTrue(XmlBalanceValidator.validate(withRate).isValid)
    }

    @Test
    fun `bootloop guards preserve primary fast profile, compressed offload, dynamic hifi_playback, backend_conf TDM cap, and PAL usecases`() {
        val probes = PcmTruthAnalyzer.parseProbeTsv(
            listOf(
                "0\t0\tCODEC_DMA-LPAIF_RXTX-RX-0 multicodec-0\tOK\t8000\t384000\t16\t32\t384\tS16_LE,S24_LE,S24_3LE,S32_LE\t44100,48000,88200,96000,176400,192000,352800,384000",
                "0\t17\tTDM-LPAIF-RX-SECONDARY multicodec-17\tOK\t8000\t48000\t16\t32\t384\tS16_LE,S24_LE,S32_LE\t44100,48000",
            ),
        )
        val rmXml = """
            <resource_manager_info>
                <out-device>
                    <id>PAL_DEVICE_NONE</id>
                    <samplerate>48000</samplerate>
                    <bit_width>16</bit_width>
                </out-device>
                <out-device>
                    <id>PAL_DEVICE_OUT_PROXY</id>
                    <samplerate>48000</samplerate>
                    <bit_width>16</bit_width>
                </out-device>
                <out-device>
                    <id>PAL_DEVICE_OUT_SPEAKER</id>
                    <back_end_name>TDM-LPAIF-RX-SECONDARY</back_end_name>
                    <samplerate>48000</samplerate>
                    <bit_width>32</bit_width>
                    <supported_bit_format>PAL_AUDIO_FMT_PCM_S32_LE</supported_bit_format>
                    <usecase>
                        <name>PAL_STREAM_ULTRASOUND</name>
                        <samplerate>96000</samplerate>
                    </usecase>
                </out-device>
                <out-device>
                    <id>PAL_DEVICE_OUT_WIRED_HEADPHONE</id>
                    <back_end_name>CODEC_DMA-LPAIF_RXTX-RX-0</back_end_name>
                    <bit_width>24</bit_width>
                    <samplerate>48000</samplerate>
                    <usecase>
                        <name>PAL_STREAM_VOICE_CALL</name>
                        <samplerate>48000</samplerate>
                        <bit_width>16</bit_width>
                    </usecase>
                    <usecase>
                        <name>PAL_STREAM_VOIP_RX</name>
                        <samplerate>48000</samplerate>
                        <bit_width>16</bit_width>
                    </usecase>
                </out-device>
            </resource_manager_info>
        """.trimIndent()
        val pcmTruth = PcmTruthAnalyzer.analyze(
            kernelPcmProbes = probes,
            resourceManagerXmlSamples = listOf(rmXml),
        )
        val hw = DeviceHardwareProfile(
            capabilities = AudioCapabilities(pcmTruth = pcmTruth),
        )

        // 1. audio_policy_configuration.xml V7.0 guards (space-delimited samplingRates — ZERO commas!)
        val policyXml = """
            <audioPolicyConfiguration version="7.0" xmlns:xi="http://www.w3.org/2001/XInclude">
                <mixPorts>
                    <mixPort name="primary output" role="source" flags="AUDIO_OUTPUT_FLAG_FAST AUDIO_OUTPUT_FLAG_PRIMARY">
                        <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                    <mixPort name="deep_buffer" role="source" flags="AUDIO_OUTPUT_FLAG_DEEP_BUFFER">
                        <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                    <mixPort name="hifi_playback" role="source" />
                    <mixPort name="compressed_offload" role="source" flags="AUDIO_OUTPUT_FLAG_DIRECT AUDIO_OUTPUT_FLAG_COMPRESS_OFFLOAD">
                        <profile name="" format="AUDIO_FORMAT_MP3" samplingRates="44100 48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                        <profile name="" format="AUDIO_FORMAT_AAC_LC" samplingRates="44100 48000 96000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                </mixPorts>
                <devicePorts>
                    <devicePort tagName="Speaker" role="sink" type="AUDIO_DEVICE_OUT_SPEAKER">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </devicePort>
                </devicePorts>
            </audioPolicyConfiguration>
        """.trimIndent()

        val withBits = AudioPatchFunctions.patchAudioPolicyBitDepth(
            xml = policyXml,
            wiredBit = BitDepthOption.BIT_32,
            speakerBit = BitDepthOption.BIT_32,
            usbBit = BitDepthOption.BIT_32,
            wiredMaxHz = 384000,
            speakerMaxHz = 48000,
            usbMaxHz = 384000,
            hw = hw,
        )
        val patchedPolicy = AudioPatchFunctions.patchAudioPolicySampleRate(
            xml = withBits,
            wiredHz = 384000,
            speakerHz = 48000,
            usbHz = 384000,
            mixerHz = 384000,
        )
        val primaryBlock = patchedPolicy.substringAfter("""name="primary output"""").substringBefore("</mixPort>")
        val deepBlock = patchedPolicy.substringAfter("""name="deep_buffer"""").substringBefore("</mixPort>")
        val offloadBlock = patchedPolicy.substringAfter("""name="compressed_offload"""").substringBefore("</mixPort>")
        val speakerBlock = patchedPolicy.substringAfter("""type="AUDIO_DEVICE_OUT_SPEAKER"""").substringBefore("</devicePort>")

        assertFalse("V7.0 audio_policy_configuration.xml must NEVER contain commas in samplingRates", Regex("""samplingRates="[^"]*,[^"]*"""").containsMatchIn(patchedPolicy))
        assertFalse("PRIMARY|FAST must not get PCM_32_BIT profile", primaryBlock.contains("AUDIO_FORMAT_PCM_32_BIT"))
        assertFalse("PRIMARY|FAST must stay at speakerMaxHz 48000", primaryBlock.contains("384000"))
        assertTrue("deep_buffer uses space delimiter in V7.0", deepBlock.contains("""samplingRates="48000 384000""""))
        assertTrue("deep_buffer keeps stock profile first", deepBlock.indexOf("AUDIO_FORMAT_PCM_24_BIT_PACKED") < deepBlock.indexOf("AUDIO_FORMAT_PCM_32_BIT"))
        assertTrue("Speaker keeps stock profile first", speakerBlock.indexOf("AUDIO_FORMAT_PCM_16_BIT") < speakerBlock.indexOf("AUDIO_FORMAT_PCM_32_BIT"))
        assertFalse("Speaker must stay <= 48000", speakerBlock.contains("384000"))
        assertTrue("Dynamic self-closing hifi_playback stays untouched", patchedPolicy.contains("""<mixPort name="hifi_playback" role="source" />"""))
        assertFalse("compressed_offload MP3/AAC must not receive 384000", offloadBlock.contains("384000"))

        // 2. backend_conf.xml guards
        val backendConf = """
            <config>
                <device name="TDM-LPAIF-RX-SECONDARY" rate="48000" ch="4" bits="32" />
                <device name="CODEC_DMA-LPAIF_RXTX-RX-0" rate="48000" ch="2" bits="24" />
                <device name="UNKNOWN-TDM-SMARTPA" rate="48000" ch="2" bits="24" />
            </config>
        """.trimIndent()
        val patchedBackend = AudioPatchFunctions.patchBackendConfSampleRate(
            xml = AudioPatchFunctions.patchBackendConfBitDepth(
                xml = backendConf,
                wiredBit = BitDepthOption.BIT_32,
                speakerBit = BitDepthOption.BIT_32,
                usbBit = BitDepthOption.BIT_32,
                hw = hw,
            ),
            wiredHz = 384000,
            speakerHz = 48000,
            usbHz = 384000,
            hw = hw,
        )
        assertTrue(patchedBackend.contains("""name="TDM-LPAIF-RX-SECONDARY" rate="48000" ch="4" bits="32""""))
        assertTrue(patchedBackend.contains("""name="CODEC_DMA-LPAIF_RXTX-RX-0" rate="384000" ch="2" bits="32""""))
        assertTrue(patchedBackend.contains("""name="UNKNOWN-TDM-SMARTPA" rate="48000" ch="2" bits="24""""))

        // 3. resourcemanager.xml guards (PAL_DEVICE_NONE, PAL_DEVICE_OUT_PROXY, nested <usecase>)
        val patchedRm = AudioPatchFunctions.patchResourceManagerSampleRate(
            xml = AudioPatchFunctions.patchResourceManagerBitDepth(
                xml = rmXml,
                wiredBit = BitDepthOption.BIT_32,
                speakerBit = BitDepthOption.BIT_32,
                usbBit = BitDepthOption.BIT_32,
            ),
            wiredHz = 384000,
            speakerHz = 48000,
            usbHz = 384000,
        )
        val noneBlock = patchedRm.substringAfter("<id>PAL_DEVICE_NONE</id>").substringBefore("</out-device>")
        val proxyBlock = patchedRm.substringAfter("<id>PAL_DEVICE_OUT_PROXY</id>").substringBefore("</out-device>")
        val speakerRmBlock = patchedRm.substringAfter("<id>PAL_DEVICE_OUT_SPEAKER</id>").substringBefore("</out-device>")
        val wiredRmBlock = patchedRm.substringAfter("<id>PAL_DEVICE_OUT_WIRED_HEADPHONE</id>").substringBefore("</out-device>")
        val voiceUsecase = wiredRmBlock.substringAfter("PAL_STREAM_VOICE_CALL").substringBefore("</usecase>")
        val voipUsecase = wiredRmBlock.substringAfter("PAL_STREAM_VOIP_RX").substringBefore("</usecase>")

        assertTrue(noneBlock.contains("<samplerate>48000</samplerate>") && noneBlock.contains("<bit_width>16</bit_width>"))
        assertTrue(proxyBlock.contains("<samplerate>48000</samplerate>") && proxyBlock.contains("<bit_width>16</bit_width>"))
        assertTrue("Ultrasound usecase must stay 96000", speakerRmBlock.substringAfter("PAL_STREAM_ULTRASOUND").contains("<samplerate>96000</samplerate>"))
        assertTrue("Wired header updated to 32-bit / 384kHz", wiredRmBlock.substringBefore("<usecase>").contains("<bit_width>32</bit_width>"))
        assertTrue("Wired header updated to 384kHz", wiredRmBlock.substringBefore("<usecase>").contains("<samplerate>384000</samplerate>"))
        assertTrue("Voice call usecase protected", voiceUsecase.contains("<samplerate>48000</samplerate>") && voiceUsecase.contains("<bit_width>16</bit_width>"))
        assertTrue("VoIP usecase protected", voipUsecase.contains("<samplerate>48000</samplerate>") && voipUsecase.contains("<bit_width>16</bit_width>"))
    }

    @Test
    fun `unverified routes stay unlocked up to 32-bit and 384 kHz regardless of stock XML or ALSA enums`() {
        val policyXml = """
            <audioPolicyConfiguration>
                <mixPorts>
                    <mixPort name="deep_buffer" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000"/>
                    </mixPort>
                </mixPorts>
            </audioPolicyConfiguration>
        """.trimIndent()
        val probes = PcmTruthAnalyzer.parseProbeTsv(
            listOf(
                "0\t1\tTDM-LPAIF-RX-SECONDARY multicodec-1\tBUSY\t0\t0\t0\t0\t0\t\t",
                "0\t2\tUSB_AUDIO-RX snd-soc-dummy-dai-2\tOK\t8000\t48000\t16\t16\t2\tS16_LE\t48000",
            ),
        )
        val alsaControls = listOf(
            AlsaControlInfo(
                name = "TDM_RX_0 SampleRate",
                type = AlsaControlType.ENUM,
                enumOptions = listOf("KHZ_48", "S16_LE"),
            ),
        )
        val report = PcmTruthAnalyzer.analyze(
            kernelPcmProbes = probes,
            alsaControls = alsaControls,
            audioPolicyXmlSamples = listOf(policyXml),
            halSupportsPlaybackFloat = false,
        )
        for (route in PcmOutputRoute.entries) {
            val cap = report.route(route)!!
            assertEquals(PcmProofConfidence.FE_GENERIC_UNVERIFIED, cap.confidence)
            assertEquals(BitDepthOption.BIT_32, cap.maxBitDepth)
            assertEquals(SampleRateOption.HZ_384000, cap.maxSampleRate)
            assertFalse(BitDepthOption.FLOAT in cap.supportedBitDepths)
            assertEquals(SampleRateOption.HZ_384000, report.effectiveSampleRate(SampleRateOption.HZ_384000, route))
            assertFalse(report.isClampedSampleRate(SampleRateOption.HZ_384000, route))
        }
    }

    @Test
    fun `per-route patchAudioPolicySampleRate protects voice, voip, haptics, sink and speaker`() {
        val xml = """
            <audioPolicyConfiguration>
                <mixPorts>
                    <mixPort name="primary output" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000"/>
                    </mixPort>
                    <mixPort name="direct_pcm" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="48000"/>
                    </mixPort>
                    <mixPort name="voip_rx" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="16000,48000"/>
                    </mixPort>
                    <mixPort name="quad mic" role="sink">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000"/>
                    </mixPort>
                </mixPorts>
                <devicePorts>
                    <devicePort tagName="Speaker" type="AUDIO_DEVICE_OUT_SPEAKER" role="sink">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000"/>
                    </devicePort>
                    <devicePort tagName="Headphones" type="AUDIO_DEVICE_OUT_WIRED_HEADPHONE" role="sink">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000"/>
                    </devicePort>
                </devicePorts>
            </audioPolicyConfiguration>
        """.trimIndent()

        val patched = AudioPatchFunctions.patchAudioPolicySampleRate(
            xml = xml,
            wiredHz = 192000,
            speakerHz = 48000,
            usbHz = 192000,
            mixerHz = 192000,
        )
        assertTrue(patched.contains("""name="primary output" role="source">""" + "\n" + """            <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000,192000"/>"""))
        assertTrue(patched.contains("""name="direct_pcm" role="source">""" + "\n" + """            <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="48000,192000"/>"""))
        assertTrue(patched.contains("""type="AUDIO_DEVICE_OUT_WIRED_HEADPHONE" role="sink">""" + "\n" + """            <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000,192000"/>"""))
        assertTrue(patched.contains("""type="AUDIO_DEVICE_OUT_SPEAKER" role="sink">""" + "\n" + """            <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000"/>"""))
        assertTrue(patched.contains("""name="voip_rx" role="source">""" + "\n" + """            <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="16000,48000"/>"""))
        assertTrue(patched.contains("""name="quad mic" role="sink">""" + "\n" + """            <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000"/>"""))
    }
}
