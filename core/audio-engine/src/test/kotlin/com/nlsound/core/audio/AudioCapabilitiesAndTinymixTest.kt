package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCapabilitiesAndTinymixTest {

    private val sampleTinymixDump = listOf(
        "Number of controls: 9",
        "ctl\ttype\tnum\tname\tvalue",
        "0\tINT\t1\tRX_RX0 Digital Volume\t84 (range 0->124)",
        "1\tINT\t1\tRX_RX1 Digital Volume\t84 (range 0->124)",
        "2\tINT\t1\tTX_DEC0 Volume\t80 (range 0->112)",
        "3\tENUM\t1\tRX0 HPF cut off\tMIN_3DB_4Hz, >MIN_3DB_25Hz, MIN_3DB_75Hz",
        "4\tENUM\t1\tRX_HPH_PWR_MODE\tULP, LOHIFI, >NORMAL, HIFI",
        "5\tBOOL\t1\tSoftclip0 Enable\tOn",
        "6\tENUM\t1\tRX_CDC_DMA_RX_0 Format\t>S16_LE, S24_LE, S24_3LE, S32_LE",
        "7\tENUM\t1\tRX_CDC_DMA_RX_0 SampleRate\tKHZ_44P1, >KHZ_48, KHZ_96, KHZ_192",
        "8\tINT\t1\tTFA98XX ANA Volume\t7 (range 0->15)",
    )

    @Test
    fun `tinymix parser extracts INT ranges, ENUM options, active value and BOOL`() {
        val controls = TinymixParser.parseControls(sampleTinymixDump)
        assertEquals(9, controls.size)

        val rx0 = controls.first { it.name == "RX_RX0 Digital Volume" }
        assertEquals(AlsaControlType.INT, rx0.type)
        assertEquals("84", rx0.currentValue)
        assertEquals(0, rx0.minInt)
        assertEquals(124, rx0.maxInt)

        val hpf = controls.first { it.name == "RX0 HPF cut off" }
        assertEquals(AlsaControlType.ENUM, hpf.type)
        assertEquals("MIN_3DB_25Hz", hpf.currentValue)
        assertEquals(listOf("MIN_3DB_4Hz", "MIN_3DB_25Hz", "MIN_3DB_75Hz"), hpf.enumOptions)

        val softclip = controls.first { it.name == "Softclip0 Enable" }
        assertEquals(AlsaControlType.BOOL, softclip.type)
        assertEquals("1", softclip.currentValue)
    }

    @Test
    fun `tinymix verifier classifies OK, MISMATCH and ABSENT`() {
        val report = TinymixParser.compareTinymixDump(
            cardId = "0",
            contentsLines = sampleTinymixDump,
            expectedRules = listOf(
                TinymixRule("RX_RX0 Digital Volume", "84"),
                TinymixRule("Softclip0 Enable", "0"),
                TinymixRule("NonExistent Control", "1"),
            ),
        )
        assertEquals(1, report.okCount)
        assertEquals(1, report.mismatchCount)
        assertEquals(1, report.absentCount)
    }

    @Test
    fun `capability extractor reads real dynamic ranges, HPF enum and volume curves without codenames`() {
        val controls = TinymixParser.parseControls(sampleTinymixDump)
        val volumeXml = """
            <volumes>
                <reference name="DEFAULT_DEVICE_CATEGORY_HEADSET_VOLUME_CURVE">
                    <point>1,-6200</point>
                    <point>33,-3600</point>
                    <point>66,-1500</point>
                    <point>100,-200</point>
                </reference>
            </volumes>
        """.trimIndent()

        val caps = AudioCapabilityExtractor.extract(
            alsaControls = controls,
            mixerXmlSamples = emptyList(),
            volumeTableXmlSamples = listOf(volumeXml),
            audioPolicyXmlSamples = listOf("""<profile format="AUDIO_FORMAT_PCM_32_BIT" samplingRates="48000,96000,192000"/>"""),
            resourceManagerXmlSamples = emptyList(),
            currentMediaVolStepsProp = 25,
            installedEffectPackages = listOf("com.android.musicfx"),
            remoteAcdbArchiveName = "demo_acdb.zip",
        )

        assertTrue(caps.hasRxVolumeControl)
        assertEquals(84, caps.stockRxVolume)
        assertEquals(66, caps.rxVolumeMin)
        assertEquals(108, caps.rxVolumeMax)
        assertEquals(96, caps.rxSafeCap)

        assertTrue(caps.hasMicVolumeControl)
        assertEquals(80, caps.stockMicVolume)
        assertEquals(92, caps.micSafeCap)

        assertEquals("MIN_3DB_4Hz", caps.hpfTarget4HzEnum)
        assertEquals("MIN_3DB_25Hz", caps.hpfCurrentEnum)
        assertTrue(caps.hasHpfSupport)
        assertEquals(25, caps.stockVolumeSteps)
        assertEquals(4, caps.stockHeadsetCurve.size)
        assertTrue(BitDepthOption.BIT_32 in caps.supportedBitDepths)
        assertTrue(SampleRateOption.HZ_192000 in caps.supportedSampleRates)
        assertTrue(SampleRateOption.HZ_384000 in caps.supportedSampleRates)
        assertTrue(caps.supportsPrePatchedAcdb)
    }

    @Test
    fun `dynamic ALSA rule synthesizer only emits rules valid for actual device controls`() {
        val controls = TinymixParser.parseControls(sampleTinymixDump)
        val caps = AudioCapabilityExtractor.extract(
            alsaControls = controls,
            mixerXmlSamples = emptyList(),
            volumeTableXmlSamples = emptyList(),
            audioPolicyXmlSamples = emptyList(),
            resourceManagerXmlSamples = emptyList(),
            currentMediaVolStepsProp = 15,
            installedEffectPackages = emptyList(),
        )
        val hw = DeviceHardwareProfile(
            model = "TestPhone",
            deviceCodename = "testdev",
            socPlatform = "kalama",
            androidRelease = "15",
            capabilities = caps,
            alsaControls = controls,
        )

        val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = TweakConfig(
                mediaVolumeGain = 92,
                bitDepth = BitDepthOption.BIT_24,
                sampleRate = SampleRateOption.HZ_96000,
                headphoneHpf4Hz = true,
                hardwareTinymixTweaks = true,
            ),
            hw = hw,
        ).associate { it.control to it.value }

        assertEquals("92", rules["RX_RX0 Digital Volume"])
        assertEquals("0", rules["Softclip0 Enable"])
        assertEquals("HIFI", rules["RX_HPH_PWR_MODE"])
        assertEquals("MIN_3DB_4Hz", rules["RX0 HPF cut off"])
        assertEquals("S24_LE", rules["RX_CDC_DMA_RX_0 Format"])
        assertEquals("KHZ_96", rules["RX_CDC_DMA_RX_0 SampleRate"])
        assertNull("TFA98XX ANA Volume must not be auto-emitted as passthrough", rules["TFA98XX ANA Volume"])
        assertNull(rules["NonExistent SmartPA"])
    }

    @Test
    fun `zero-hardcode ALSA synthesizer covers TX MODE, RX_FIR, HPH Idle Detect, COMP switches, and mixer_paths sync skips comments and MMI paths`() {
        val tsv = listOf(
            "57\tENUM\t1\t0x3\tDEC0 MODE\tADC_DEFAULT\t\t\tADC_DEFAULT|ADC_LOW_PWR|ADC_HIGH_PERF",
            "128\tENUM\t1\t0x3\tHPH Idle Detect\tOFF\t\t\tOFF|ON",
            "130\tENUM\t1\t0x3\tRX_FIR Filter\tOFF\t\t\tOFF|ON",
            "131\tENUM\t1\t0x3\tRX_HPH HD2 Mode\tOFF\t\t\tOFF|ON",
            "132\tENUM\t1\t0x3\tRX_HPH_PWR_MODE\tULP\t\t\tULP|LOHIFI",
            "206\tENUM\t1\t0x3\tRX HPH Mode\tCLS_H_ULP\t\t\tCLS_H_ULP|CLS_H_HIFI",
            "207\tENUM\t1\t0x3\tTX0 MODE\tADC_NORMAL\t\t\tADC_INVALID|ADC_HIFI|ADC_LO_HIF|ADC_NORMAL|ADC_LP",
            "214\tBOOL\t1\t0x3\tHPHL_COMP Switch\t1",
            "238\tINT\t1\t0x3\tTFA98XX ANA Volume\t7\t0\t255",
        )
        val ctrls = TinymixParser.parseKernelCtlTsv(tsv)
        val hw = DeviceHardwareProfile(alsaControls = ctrls)

        val autoRules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = TweakConfig(hardwareTinymixTweaks = true),
            hw = hw,
        ).associate { it.control to it.value }

        assertEquals("ADC_HIGH_PERF", autoRules["DEC0 MODE"])
        assertEquals("ADC_HIFI", autoRules["TX0 MODE"])
        assertEquals("ON", autoRules["RX_FIR Filter"])
        assertEquals("ON", autoRules["HPH Idle Detect"])
        assertEquals("0", autoRules["HPHL_COMP Switch"])
        assertNull(autoRules["TFA98XX ANA Volume"])

        // When user explicitly pins TFA98XX ANA Volume = 3, mixer_paths sync updates speaker & headphones-and-haptics,
        // skips XML comments, receiver, and mmi-* paths, and injects commented-out root controls cleanly.
        val mixerXml = """
            <mixer>
                <!-- <ctl name="RX_HPH HD2 Mode" value="OFF" /> -->
                <ctl name="RX_FIR Filter" value="OFF" />
                <ctl name="HPHL_COMP Switch" value="1" />
                <path name="speaker">
                    <ctl name="TFA Profile" value="speaker" />
                </path>
                <path name="handset">
                    <ctl name="TFA Profile" value="receiver" />
                </path>
                <path name="mmi-receiver">
                    <ctl name="TFA Profile" value="receiver" />
                </path>
                <path name="mmi-speaker-right">
                    <ctl name="TFA Profile" value="speaker" />
                </path>
                <path name="headphones-and-haptics">
                    <ctl name="HPHL_COMP Switch" value="1" />
                </path>
                <path name="amic1">
                    <ctl name="TX0 MODE" value="ADC_LP" />
                </path>
            </mixer>
        """.trimIndent()

        val pinnedRules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = TweakConfig(
                hardwareTinymixTweaks = true,
                customTinymixRules = listOf(TinymixRule("TFA98XX ANA Volume", "3")),
            ),
            hw = hw,
        )
        val patched = AudioPatchFunctions.applyTinymixToMixerPaths(mixerXml, pinnedRules)

        // Commented-out root ctl must remain untouched, and a real root ctl must be injected
        assertTrue(patched.contains("""<!-- <ctl name="RX_HPH HD2 Mode" value="OFF" /> -->"""))
        assertTrue(patched.contains("""    <ctl name="RX_HPH HD2 Mode" value="ON" />"""))
        // Speaker gets TFA98XX ANA Volume=3; handset, mmi-receiver, mmi-speaker-right do NOT
        val speakerBlock = patched.substringAfter("""<path name="speaker">""").substringBefore("</path>")
        assertTrue(speakerBlock.contains("""<ctl name="TFA98XX ANA Volume" value="3" />"""))
        val mmiRcvBlock = patched.substringAfter("""<path name="mmi-receiver">""").substringBefore("</path>")
        assertFalse(mmiRcvBlock.contains("TFA98XX ANA Volume"))
        val mmiSpkBlock = patched.substringAfter("""<path name="mmi-speaker-right">""").substringBefore("</path>")
        assertFalse(mmiSpkBlock.contains("TFA98XX ANA Volume"))
        // headphones-and-haptics disables compander; amic1 upgrades TX0 MODE to ADC_HIFI
        val hhBlock = patched.substringAfter("""<path name="headphones-and-haptics">""").substringBefore("</path>")
        assertTrue(hhBlock.contains("""<ctl name="HPHL_COMP Switch" value="0" />"""))
        val amicBlock = patched.substringAfter("""<path name="amic1">""").substringBefore("</path>")
        assertTrue(amicBlock.contains("""<ctl name="TX0 MODE" value="ADC_HIFI" />"""))
    }

    @Test
    fun `sanitizedForHardware enforces Standard safety caps and unlocks in Expert mode`() {
        val caps = AudioCapabilities(
            hasRxVolumeControl = true,
            stockRxVolume = 84,
            rxVolumeMin = 66,
            rxVolumeMax = 108,
            rxSafeCap = 96,
            hasMicVolumeControl = true,
            stockMicVolume = 84,
            micVolumeMin = 66,
            micVolumeMax = 108,
            micSafeCap = 96,
        )
        val hw = DeviceHardwareProfile(
            capabilities = caps,
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths.xml"),
                acdbFiles = listOf("/vendor/etc/acdbdata/Speaker_cal.acdb"),
            ),
        )

        val aggressive = TweakConfig(
            mediaVolumeGain = 106,
            acdbMode = AcdbModeOption.ZERO_SPEAKER,
        )

        val standardSanitized = aggressive.sanitizedForHardware(hw, expertMode = false)
        assertEquals(96, standardSanitized.mediaVolumeGain)
        assertEquals(AcdbModeOption.ZERO_GENERAL, standardSanitized.acdbMode)

        val expertSanitized = aggressive.sanitizedForHardware(hw, expertMode = true)
        assertEquals(106, expertSanitized.mediaVolumeGain)
        assertEquals(AcdbModeOption.ZERO_SPEAKER, expertSanitized.acdbMode)
    }

    @Test
    fun `audio flinger parser detects resampling, direct thread and effects cleanly`() {
        val dump = """
            Output thread 0x7a1000, name AudioOut_D, tid 1200, type 1 (DIRECT):
              Standby: no
              Sample rate: 96000 Hz
              HAL format: 0x6 (pcm24)
              HAL channel count: 2
              Latency (ms): 18
              Output device: AUDIO_DEVICE_OUT_USB_HEADSET
              Tracks of which 1 are active
              Id Active Client Session Port Id S Rate  Fmt Chn mask  Profile
               1    yes   10123      42      14 A 44100 0x1 0x00000003 0
              Effect Chains:
                Effect 0: name=Dolby Atmos, uuid=9d4921da-8225-4f29-aefa-39537a04bcaa, state=ENABLED
        """.trimIndent()

        val report = AudioFlingerParser.parse(dump)
        assertTrue(report.isAvailable)
        assertNotNull(report.primaryThread)
        assertEquals(OutputThreadType.DIRECT, report.primaryThread!!.threadType)
        assertEquals(96000, report.primaryThread.halSampleRateHz)
        assertEquals(24, report.primaryThread.halBitDepthBits)
        assertTrue(report.isResampling)
        assertEquals(44100, report.resampledFromHz)
        assertEquals(96000, report.resampledToHz)
        assertEquals(1, report.coloringEffects.size)
        assertEquals("Dolby Atmos", report.coloringEffects.first().brandLabel)
        assertEquals(EffectCategory.VENDOR_DSP, report.coloringEffects.first().category)
    }

    @Test
    fun `butterworth HPF curve reflects -3 dB at cutoff frequency`() {
        val at4Hz = InfographicMath.butterworthHpfDb(freqHz = 4f, cutoffHz = 4f)
        val at25HzFor25 = InfographicMath.butterworthHpfDb(freqHz = 25f, cutoffHz = 25f)
        val passband = InfographicMath.butterworthHpfDb(freqHz = 100f, cutoffHz = 4f)
        assertEquals(-3.01f, at4Hz, 0.1f)
        assertEquals(-3.01f, at25HzFor25, 0.1f)
        assertTrue(passband > -0.05f)
        assertEquals(48, InfographicMath.generateHpfCurve(4f).size)
    }

    @Test
    fun `tinyalsa 2x glued device=0 prefix is stripped cleanly across BOOL, ENUM and INT`() {
        val dump = listOf(
            "Number of controls: 8",
            "ctl\ttype\tnum\tname \tdevice\tvalue",
            "131\tENUM\t1\tRX_HPH_PWR_MODE \t0ULP, > LOHIFI, ",
            "24\tENUM\t1\tTX DMIC MUX0 \t0> ZERO, DMIC0, DMIC1, ",
            "133\tBOOL\t1\tRX_Softclip Enable \t0Off",
            "195\tBOOL\t1\tLPI Enable \t0Off",
            "314\tBOOL\t1\tEAR_RDAC Switch \t0On",
            "243\tBOOL\t3\tTFA Stop \t0Off, Off, Off",
            "117\tINT\t1\tRX_RX0 Digital Volume \t096 (range 0->124)",
            "259\tINT\t2\tExternal HDMI Device \t0-1, -1 (range 0->2)",
        )
        val controls = TinymixParser.parseControls(dump).associateBy { it.name }

        assertEquals("LOHIFI", controls.getValue("RX_HPH_PWR_MODE").currentValue)
        assertEquals(listOf("ULP", "LOHIFI"), controls.getValue("RX_HPH_PWR_MODE").enumOptions)
        assertEquals("ZERO", controls.getValue("TX DMIC MUX0").currentValue)
        assertEquals(listOf("ZERO", "DMIC0", "DMIC1"), controls.getValue("TX DMIC MUX0").enumOptions)
        assertEquals("0", controls.getValue("RX_Softclip Enable").currentValue)
        assertEquals("0", controls.getValue("LPI Enable").currentValue)
        assertEquals("1", controls.getValue("EAR_RDAC Switch").currentValue)
        assertEquals("0", controls.getValue("TFA Stop").currentValue)
        assertEquals("96", controls.getValue("RX_RX0 Digital Volume").currentValue)
        assertEquals("-1 -1", controls.getValue("External HDMI Device").currentValue)

        val report = TinymixParser.compareTinymixDump(
            cardId = "0",
            contentsLines = dump,
            expectedRules = listOf(
                TinymixRule("RX_HPH_PWR_MODE", "LOHIFI"),
                TinymixRule("RX_Softclip Enable", "0"),
                TinymixRule("LPI Enable", "0"),
                TinymixRule("EAR_RDAC Switch", "1"),
            ),
        )
        assertEquals(4, report.okCount)
        assertFalse(report.hasIssues)
    }

    @Test
    fun `invalidCount and hasIssues reflect INVALID rows and headless 0Off parses`() {
        assertEquals(0, TinymixParser.parseBool("0Off"))
        assertEquals(1, TinymixParser.parseBool("0On"))

        val report = TinymixCheckReport(
            cardId = "0",
            rows = listOf(
                TinymixCheckRow("A", "0", "0", TinymixCheckStatus.OK),
                TinymixCheckRow("B", "", "-", TinymixCheckStatus.INVALID),
            ),
        )
        assertEquals(1, report.okCount)
        assertEquals(0, report.mismatchCount)
        assertEquals(0, report.absentCount)
        assertEquals(1, report.invalidCount)
        assertTrue(report.hasIssues)
    }
}
