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
        assertTrue(withRate.contains("""samplingRates="96000,384000""""))
        assertTrue(withRate.contains("""samplingRates="44100,48000,88200,96000,176400,192000,384000""""))
        assertTrue(withRate.contains("<!--\n            <profile name=\"\" format=\"AUDIO_FORMAT_PCM_24_BIT_PACKED\"\n                     samplingRates=\"96000\""))
        assertTrue(XmlBalanceValidator.validate(withRate).isValid)
    }

    @Test
    fun `XML containing 32000 Hz does NOT falsely unlock 32-bit PCM`() {
        val policyXml = """
            <audioPolicyConfiguration>
                <mixPorts>
                    <mixPort name="deep_buffer" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="32000,48000"/>
                    </mixPort>
                </mixPorts>
            </audioPolicyConfiguration>
        """.trimIndent()
        val report = PcmTruthAnalyzer.analyze(audioPolicyXmlSamples = listOf(policyXml))
        assertFalse(BitDepthOption.BIT_32 in report.overallSupportedBitDepths())
        assertTrue(BitDepthOption.BIT_16 in report.overallSupportedBitDepths())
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
