package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32

class AudioFlingerAndTfaTest {

    @Test
    fun parsesMultiThreadDumpWithResamplingAndEffects() {
        val raw = """
            Output thread 0x7b20, name AudioOut_D, tid 1821, type 0 (MIXER):
              Standby: no
              Output device: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              Sample rate: 96000 Hz
              HAL format: 0x6 (AUDIO_FORMAT_PCM_24_BIT_PACKED)
              HAL channel count: 2
              Latency (ms): 24
              FastMixer: active
              Tracks of which 1 are active
                Id Active Client Session Format SRate
                42 yes 10412 18 0x6 48000
              Effect Chains:
                2 effects for session 0
                Effect 0xb4007200 name=Dolby Atmos state=ACTIVE uuid=9d4921da-8225-4f29-aefa-39537a04bcaa
                Effect 0xb4007290 name=Volume state=ACTIVE uuid=119341a0-8469-11df-81f9-0002a5d5c51b

            Output thread 0x7c80, name AudioOut_15, tid 1844, type 1 (DIRECT):
              Standby: yes
              Output device: 0x4000 (AUDIO_DEVICE_OUT_USB_DEVICE)
              Sample rate: 192000 Hz
              HAL format: 0x3 (AUDIO_FORMAT_PCM_32_BIT)
              HAL channel count: 2
              Latency (ms): 12
              Effect Chains:
                0 effects for session 0
        """.trimIndent()

        val report = AudioFlingerParser.parse(raw)
        assertTrue(report.isAvailable)
        assertEquals(2, report.threads.size)
        assertTrue(report.isPlaybackActive)

        val primary = report.primaryThread
        assertNotNull(primary)
        assertEquals("AudioOut_D", primary!!.name)
        assertEquals(OutputThreadType.MIXER, primary.threadType)
        assertEquals(AudioOutputDeviceType.SPEAKER, primary.outputDevice)
        assertEquals(96000, primary.halSampleRateHz)
        assertEquals(24, primary.halBitDepthBits)
        assertEquals(2, primary.channelCount)
        assertEquals(24, primary.latencyMs)
        assertTrue(primary.fastMixerActive)

        assertTrue(report.isResampling)
        assertEquals(48000, report.resampledFromHz)
        assertEquals(96000, report.resampledToHz)
        assertEquals(1, report.coloringEffects.size)
        assertEquals("Dolby Atmos", report.coloringEffects.first().brandLabel)

        val cfg = TweakConfig(
            bitDepth = BitDepthOption.BIT_24,
            sampleRate = SampleRateOption.HZ_96000,
            effectsPolicy = EffectsPolicyOption.DISABLE_ALL,
            directPcmRouting = true,
        )
        val checks = AudioFlingerParser.evaluateAlignment(report, cfg)
        assertEquals(4, checks.size)
        assertTrue(checks.first { it.kind == AlignmentCheckKind.SAMPLE_RATE }.matched)
        assertTrue(checks.first { it.kind == AlignmentCheckKind.BIT_DEPTH }.matched)
        assertFalse(checks.first { it.kind == AlignmentCheckKind.EFFECTS }.matched)
        assertTrue(checks.first { it.kind == AlignmentCheckKind.DIRECT_PCM }.matched)
    }

    @Test
    fun tfaCntPatcherReplacesPatternsAndWritesValidLittleEndianCrc32() {
        val original = byteArrayOf(
            'P'.code.toByte(), 'M'.code.toByte(), '3'.code.toByte(),
            0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
            0x00, 0x00, 0x00, 0x00,
            0x11, 0x22,
            0x07, 0x00, 0x63, 0x5F,
            0x33,
            0x07, 0x00, 0x63, 0x61,
            0x44,
        )
        val res = TfaCntPatcher.patch(original, anaVolume = 3)
        assertTrue(res.modified)
        assertEquals(2, res.replacements)
        assertEquals(0x03.toByte(), res.patchedBytes[16])
        assertEquals(0x03.toByte(), res.patchedBytes[21])

        val expectedCrc = CRC32().apply { update(res.patchedBytes, 14, res.patchedBytes.size - 14) }.value
        val actualLe = (res.patchedBytes[10].toLong() and 0xFF) or
            ((res.patchedBytes[11].toLong() and 0xFF) shl 8) or
            ((res.patchedBytes[12].toLong() and 0xFF) shl 16) or
            ((res.patchedBytes[13].toLong() and 0xFF) shl 24)
        assertEquals(expectedCrc, actualLe)
    }

    @Test
    fun xmlBalanceValidatorAndUnifiedDiffWorkCorrectly() {
        val valid = "<mixer><!-- <fake> --><ctl name=\"A\" value=\"1\" /></mixer>"
        assertTrue(XmlBalanceValidator.validate(valid).isValid)
        assertFalse(XmlBalanceValidator.validate("<mixer><path name=\"p\"></mixer>").isValid)

        val diff = UnifiedDiffGenerator.generate("line1\nvalue=84\nline3", "line1\nvalue=96\nline3", "/vendor/etc/mixer_paths.xml")
        assertTrue(diff.contains("--- a/vendor/etc/mixer_paths.xml"))
        assertTrue(diff.contains("-value=84"))
        assertTrue(diff.contains("+value=96"))
    }

    @Test
    fun parsesAndroid15TrackTableWithLeadingCountHex8FormatAndSpotifyClient() {
        val rawAf = """
            Output thread 0xb4007a10, name AudioOut_D, tid 2104, type 0 (MIXER):
              Standby: yes
              Output device: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              Sample rate: 48000 Hz
              HAL format: 0x1 (AUDIO_FORMAT_PCM_16_BIT)
              HAL channel count: 2
              2 Tracks of which 0 are active
                Type     Id Active Client Session Port Id S  Flags   Format Chn mask  SRate ST Usg CT
                        101     no   9001      14      33 S  0x000 00000001 00000003  48000  3   1  2

            Output thread 0xb4007b50, name AudioOut_15, tid 2198, type 2 (OFFLOAD):
              Standby: no
              Output device: 0x80 (AUDIO_DEVICE_OUT_BLUETOOTH_A2DP)
              Sample rate: 44100 Hz
              HAL format: 0x0b000000 (AUDIO_FORMAT_VORBIS)
              HAL channel count: 2
              Latency (ms): 40
              1 Tracks of which 1 are active
                Type     Id Active Client Session Port Id S  Flags   Format Chn mask  SRate ST Usg CT
                OFFLOAD 211    yes  14231     281     312 A  0x000 0b000000 00000003  44100  3   1  2
        """.trimIndent()

        val report = AudioFlingerParser.parse(rawAf)
        assertTrue(report.isAvailable)
        assertTrue(report.isPlaybackActive)
        assertEquals("AudioOut_15", report.primaryThread?.name)
        assertEquals(OutputThreadType.OFFLOAD, report.primaryThread?.threadType)
        assertEquals(14231, report.activeSourcePid)
        assertEquals(44100, report.activeSourceSampleRateHz)
        assertEquals("Vorbis", report.activeSourceFormat)

        val dumpsysAudio = """
            AudioPlaybackConfiguration piid:84 deviceIds:[2] type:android.media.SoundPool u/pid:1000/1234 state:stopped attr:usage=USAGE_ASSISTANCE_SONIFICATION pkgName=com.android.systemui
            AudioPlaybackConfiguration piid:91 deviceIds:[8] type:android.media.MediaPlayer u/pid:10245/14231 state:started attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_MUSIC pkgName=com.spotify.music
        """.trimIndent()
        val clients = AudioFlingerParser.parseActivePlaybackClients(dumpsysAudio)
        assertEquals(1, clients.size)
        assertEquals(14231, clients.first().pid)
        assertEquals("com.spotify.music", clients.first().packageName)

        val enriched = report.copy(activeSourceApp = "Spotify", activeSourcePackage = "com.spotify.music")
        val snap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(audioFlinger = enriched),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
            codecLabel = "WCD9385",
            ampLabel = "CS35L45",
        )
        assertTrue(snap.isPlaying)
        val sourceNode = snap.nodes.first { it.stage == PipelineNodeStage.SOURCE }
        assertEquals("Spotify", sourceNode.primaryMetric)
        assertTrue(sourceNode.secondaryMetric.contains("44.1 kHz"))
    }

    @Test
    fun hardwareNameFormatterCleansXiaomiSkuAndSoundWireCodecSuffixes() {
        val x13u = HardwareNameFormatter.resolveDeviceDisplayName(
            marketNameCandidates = listOf("", "Xiaomi 13 Ultra"),
            manufacturer = "Xiaomi",
            brand = "Xiaomi",
            model = "2304FPN6DG",
        )
        assertEquals("Xiaomi 13 Ultra", x13u)

        val x13uShortMarket = HardwareNameFormatter.resolveDeviceDisplayName(
            marketNameCandidates = listOf("13 Ultra"),
            manufacturer = "Xiaomi",
            brand = "xiaomi",
            model = "2304FPN6DG",
        )
        assertEquals("Xiaomi 13 Ultra", x13uShortMarket)

        assertEquals("WCD938x", HardwareNameFormatter.normalizeChipToken("wcd938x-slave"))
        assertEquals("WCD9385", HardwareNameFormatter.normalizeChipToken("qcom,wcd9385-codec"))
        assertEquals(
            "WCD9385",
            HardwareNameFormatter.selectBestChipModel(listOf("wcd938x-slave", "qcom,wcd9385-codec")),
        )
        assertEquals(
            "WCD938x",
            HardwareNameFormatter.selectBestChipModel(listOf("wcd938x-slave")),
        )
        assertEquals("Qualcomm", HardwareNameFormatter.codecVendorDisplayName(CodecVendor.QUALCOMM_WCD, "WCD9385"))
        assertEquals(
            "CS35L45",
            HardwareNameFormatter.selectBestChipModel(listOf("CS35LXX", "cirrus,cs35l45-amp")),
        )
        assertEquals("Cirrus Logic", HardwareNameFormatter.ampVendorDisplayName(AmpVendor.CIRRUS, "CS35L45"))
    }

    @Test
    fun fastMixerIsNotFalselyReportedForIdleOrNormalMixerOrNonMixerOrLocalLog() {
        val normalMusicDump = """
            Output thread 0xb4007a10, name AudioOut_D, tid 2104, type 0 (MIXER):
              Standby: no
              Output device: {type:0x2, @:}
              Sample rate: 48000 Hz
              HAL format: 0x6 (AUDIO_FORMAT_PCM_24_BIT_PACKED)
              HAL channel count: 2
              FastMixer command=MIX_WRITE writeSequence=42 framesWritten=19200
              1 Tracks of which 1 are active
                Type     Id Active Client Session Port Id S  Flags   Format Chn mask  SRate ST Usg CT
                MIXER   101    yes  12000      14      33 A  0x000 00000006 00000003  48000  3   1  2
              Effect Chains:
                1 effects for session 0
                Effect 0xb4001000 name=Dirac Audio state=INITIALIZED uuid=11111111-2222-3333-4444-555555555555
              Local log:
                10:00:01 FastMixer: active
                10:00:02 Effect 0xb4001111 name=MiSound state=ACTIVE

            Input thread 0xb4009999, name AudioIn_22, tid 3011, type 0 (RECORD):
              Effect Chains:
                1 effects for session 19
                Effect 0xb4002000 name=Noise Suppression state=ACTIVE uuid=aaaa1111-2222-3333-4444-555555555555
        """.trimIndent()

        val report = AudioFlingerParser.parse(normalMusicDump)
        val primary = report.primaryThread!!
        assertEquals(AudioOutputDeviceType.SPEAKER, primary.outputDevice)
        assertFalse("NormalMixer track (Flags 0x000) must not report FastMixer", primary.fastMixerActive)
        assertTrue("INITIALIZED effect and Input/Local log effects must not count as active coloring DSP", report.coloringEffects.isEmpty())

        val snap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(audioFlinger = report),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
        )
        val afNode = snap.nodes.first { it.stage == PipelineNodeStage.AUDIO_FLINGER }
        assertEquals("NormalMixer", afNode.secondaryMetric)
        assertFalse(afNode.branchTags.contains("FastMixer"))

        // Idle COLD_IDLE MixerThread must also report fastMixerActive = false & Standby
        val idleDump = """
            Output thread 0xb4007a10, name AudioOut_D, tid 2104, type 0 (MIXER):
              Standby: yes
              Output device: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              Sample rate: 48000 Hz
              HAL format: 0x1 (AUDIO_FORMAT_PCM_16_BIT)
              FastMixer command=COLD_IDLE writeSequence=0 framesWritten=0
        """.trimIndent()
        val idleReport = AudioFlingerParser.parse(idleDump)
        assertFalse(idleReport.primaryThread!!.fastMixerActive)
        val idleSnap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(audioFlinger = idleReport),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
        )
        val idleAf = idleSnap.nodes.first { it.stage == PipelineNodeStage.AUDIO_FLINGER }
        assertEquals("Standby", idleAf.secondaryMetric)
        assertFalse(idleAf.branchTags.contains("FastMixer"))

        // Real FAST track (Flags 0x004 = AUDIO_OUTPUT_FLAG_FAST) on MIXER MUST report fastMixerActive = true
        val fastTrackDump = """
            Output thread 0xb4007a10, name AudioOut_D, tid 2104, type 0 (MIXER):
              Standby: no
              Output device: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              Sample rate: 48000 Hz
              HAL format: 0x5 (AUDIO_FORMAT_PCM_FLOAT)
              Total latency (ms): 12
              FastMixer command=MIX_WRITE writeSequence=88
              1 Tracks of which 1 are active
                Type     Id Active Client Session Port Id S  Flags   Format Chn mask  SRate ST Usg CT
                MIXER   205    yes  15000      22      41 A  0x004 00000005 00000003  48000  3   1  2
        """.trimIndent()
        val fastReport = AudioFlingerParser.parse(fastTrackDump)
        val fastPrimary = fastReport.primaryThread!!
        assertTrue(fastPrimary.fastMixerActive)
        assertEquals(12, fastPrimary.latencyMs)

        // Mmap thread is recognized as MMAP and never reports FastMixer
        val mmapDump = """
            Mmap thread 0xb4008800, name AudioOut_35, tid 4412, type 5 (MMAP):
              Standby: no
              Output devices: [AUDIO_DEVICE_OUT_USB_DEVICE]
              Sample rate: 96000 Hz
              HAL format: 0x6 (AUDIO_FORMAT_PCM_24_BIT_PACKED)
              Latency: 6 ms
        """.trimIndent()
        val mmapReport = AudioFlingerParser.parse(mmapDump)
        assertEquals(OutputThreadType.MMAP, mmapReport.primaryThread?.threadType)
        assertEquals(AudioOutputDeviceType.USB_DAC, mmapReport.primaryThread?.outputDevice)
        assertEquals(6, mmapReport.primaryThread?.latencyMs)
        assertFalse(mmapReport.primaryThread!!.fastMixerActive)
    }

    @Test
    fun parsesAndroid16DumpPrefersNonStandbyThreadParsesPidUidAndExcludesOrphanEffects() {
        val rawAf = """
            Notification Clients:
               pid    uid  name
              2049   1000  android.uid.system
              4345  10112  org.lineageos.audiofx
             16004  10175  tw.nekomimi.nekogram

            Output thread 0xb40000720a76cd00, name AudioOut_D, tid 1951, type 0 (MIXER):
              Standby: yes
              Sample rate: 48000 Hz
              HAL format: 0x4 (AUDIO_FORMAT_PCM_8_24_BIT)
              Channel count: 2
              Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              4 Tracks of which 1 are active
                Type     Id Active Client(pid/uid) Session Port Id S  Flags   Format Chn mask  SRate ST Usg CT
                   S     66    yes    2049/   1000     209      43 A  0x200 00000001 00000003  44100  1   d  4
              0 Effect Chains

            Output thread 0xb4000071f7330d00, name AudioOut_25, tid 1968, type 0 (MIXER):
              Standby: no
              Sample rate: 48000 Hz
              HAL format: 0x4 (AUDIO_FORMAT_PCM_8_24_BIT)
              Channel count: 2
              Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              1 Tracks of which 1 are active
                Type     Id Active Client(pid/uid) Session Port Id S  Flags   Format Chn mask  SRate ST Usg CT
                         98    yes   16004/  10175     561      75 A  0x000 00000001 00000003  48000  3   1  3
              0 Effect Chains
              Orphan Effect Chains
                2 effects for session 113
                Effect ID 11:
                  Session State Registered Internal Enabled Suspended:
                  00113   002   y          n        y       n
                  Descriptor:
                  - UUID: c8e70ecd-48ca-456e-8a4f-0002a5d5c51b
                  - name: Equalizer
                  - implementor: NXP Software Ltd.
        """.trimIndent()

        val report = AudioFlingerParser.parse(rawAf)
        assertEquals("AudioOut_25", report.primaryThread?.name)
        assertFalse(report.primaryThread!!.isStandby)
        assertEquals(16004, report.activeSourcePid)
        assertEquals("tw.nekomimi.nekogram", report.activeSourcePackage)
        assertEquals(48000, report.activeSourceSampleRateHz)
        assertFalse(report.isResampling)
        assertTrue("Orphan effect chains must not count as active DSP", report.effects.isEmpty())
        assertFalse(report.hasDolbyEffect)

        val snap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(
                audioFlinger = report,
                streams = listOf(
                    ActiveAudioStream(
                        source = "ALSA pcm1p",
                        cardName = "parrotqrdsndcar",
                        path = "/proc/asound",
                        format = "S24_LE",
                        sampleRate = "48000 Hz",
                        channels = "2 ch",
                        rawDetails = "",
                    ),
                ),
            ),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
            dolbyBroken = true, // must be ignored when Dolby is absent
            codecLabel = "NWCD937X-CODECT",
            ampLabel = "NSIPA_I2C_LT",
            dolbyPresentOnDevice = false,
        )

        assertFalse(snap.hasDolbyStack)
        val src = snap.nodes.first { it.stage == PipelineNodeStage.SOURCE }
        assertEquals("Nekogram", src.primaryMetric)
        val dsp = snap.nodes.first { it.stage == PipelineNodeStage.DSP_EFFECTS }
        assertEquals("Direct / Flat", dsp.primaryMetric)
        assertEquals("0 DSP", dsp.secondaryMetric)
        val hal = snap.nodes.first { it.stage == PipelineNodeStage.HAL_ALSA }
        assertEquals("48 kHz", hal.primaryMetric)
        assertTrue(hal.branchTags.contains("WCD937x"))
        val out = snap.nodes.first { it.stage == PipelineNodeStage.OUTPUT }
        assertEquals("SPEAKER", out.primaryMetric)
        assertTrue(out.branchTags.contains("parrotqrdsndcar"))
    }

    @Test
    fun parsesAndroid16MultilineEffectIdBlocksForGenericDspAndDolby() {
        val rawWithEq = """
            Output thread 0xb4000071f7330d00, name AudioOut_25, tid 1968, type 0 (MIXER):
              Standby: no
              Sample rate: 48000 Hz
              HAL format: 0x4 (AUDIO_FORMAT_PCM_8_24_BIT)
              Channel count: 2
              Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              1 Tracks of which 1 are active
                Type     Id Active Client(pid/uid) Session Port Id S  Flags   Format Chn mask  SRate
                         98    yes   16004/  10175     561      75 A  0x000 00000001 00000003  48000
              1 Effect Chains
                2 effects for session 561
                Effect ID 11:
                  Session State Registered Internal Enabled Suspended:
                  00561   002   y          n        y       n
                  Descriptor:
                  - UUID: c8e70ecd-48ca-456e-8a4f-0002a5d5c51b
                  - TYPE: 0bed4300-ddd6-11db-8f34-0002a5d5c51b
                  - name: Equalizer
                  - implementor: NXP Software Ltd.
                Effect ID 11 HAL dump:
                Effect ID 19:
                  Session State Registered Internal Enabled Suspended:
                  00561   000   y          n        n       n
                  Descriptor:
                  - UUID: 14804144-a5ee-4d24-aa88-0002a5d5c51b
                  - name: Dynamic Bass Boost
                  - implementor: NXP Software Ltd.
        """.trimIndent()

        val eqReport = AudioFlingerParser.parse(rawWithEq)
        assertEquals(2, eqReport.effects.size)
        assertEquals(1, eqReport.coloringEffects.size)
        assertEquals("Equalizer", eqReport.coloringEffects.first().brandLabel)
        assertFalse(eqReport.hasDolbyEffect)

        val eqSnap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(audioFlinger = eqReport),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
            dolbyPresentOnDevice = false,
        )
        assertFalse(eqSnap.hasDolbyStack)
        val eqDsp = eqSnap.nodes.first { it.stage == PipelineNodeStage.DSP_EFFECTS }
        assertEquals("Equalizer", eqDsp.primaryMetric)
        assertEquals("1 DSP", eqDsp.secondaryMetric)

        val rawWithDolby = """
            Output thread 0xb4000071f7330d00, name AudioOut_D, tid 1951, type 0 (MIXER):
              Standby: no
              Sample rate: 48000 Hz
              HAL format: 0x4 (AUDIO_FORMAT_PCM_8_24_BIT)
              Channel count: 2
              Output devices: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)
              1 Effect Chains
                1 effects for session 0
                Effect ID 7:
                  Session State Registered Internal Enabled Suspended:
                  00000   002   y          n        y       n
                  Descriptor:
                  - UUID: 9d4921da-8225-4f29-aefa-39537a04bcaa
                  - TYPE: 46d279d9-9be7-453d-9d7c-ef937f675587
                  - name: DAP
                  - implementor: Dolby Laboratories
        """.trimIndent()

        val dolbyReport = AudioFlingerParser.parse(rawWithDolby)
        assertTrue(dolbyReport.hasDolbyEffect)
        assertTrue(dolbyReport.hasActiveDolbyEffect)
        val dolbySnap = InfographicMath.buildAudioPipeline(
            diag = DiagnosticsSnapshot(audioFlinger = dolbyReport),
            dolbyDetected = false,
            dolbyEnabled = false,
            dolbyProfileLabel = "",
            dolbyPresentOnDevice = false,
        )
        assertTrue(dolbySnap.hasDolbyStack)
        val dolbyDsp = dolbySnap.nodes.first { it.stage == PipelineNodeStage.DSP_EFFECTS }
        assertEquals("Dolby Atmos", dolbyDsp.primaryMetric)
        assertEquals(PipelineNodeHealth.ACTIVE, dolbyDsp.health)
    }

    @Test
    fun normalizesOfModaliasChipsAndHumanizesPackageNames() {
        assertEquals("WCD937x", HardwareNameFormatter.normalizeChipToken("of:Nwcd937x-codecT<NULL>Cqcom,wcd937x-codec"))
        assertEquals("WCD937x", HardwareNameFormatter.normalizeChipToken("NWCD937X-CODECT"))
        assertEquals("SIPA", HardwareNameFormatter.normalizeChipToken("NSIPA_I2C_LT"))
        assertEquals(
            "WCD937x",
            HardwareNameFormatter.selectBestChipModel(listOf("WSA2_CORE_CLK", "wsa-macro", "of:Nwcd937x-codecT<NULL>Cqcom,wcd937x-codec")),
        )
        assertEquals("Nekogram", HardwareNameFormatter.humanizePackageName("tw.nekomimi.nekogram"))
        assertEquals("Spotify", HardwareNameFormatter.humanizePackageName("com.spotify.music"))
        assertEquals("Twelve", HardwareNameFormatter.humanizePackageName("org.lineageos.twelve"))
        assertEquals("Youtube", HardwareNameFormatter.humanizePackageName("com.google.android.apps.youtube.music"))
    }
}
