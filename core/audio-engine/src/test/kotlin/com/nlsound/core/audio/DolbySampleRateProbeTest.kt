package com.nlsound.core.audio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DolbySampleRateProbeTest {

    @Test
    fun parseAudioEffectsXml_detectsSwDapFindX6Style() {
        val xml = """
            <audio_effects_conf>
              <libraries>
                <library name="dap" path="libswdap_sp.so"/>
              </libraries>
              <effects>
                <effect name="dap" library="dap" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa"/>
              </effects>
            </audio_effects_conf>
        """.trimIndent()
        val res = DolbySampleRateProbe.parseAudioEffectsXml(xml)
        assertTrue(res.hasSwDap)
        assertFalse(res.isHardwareOnly)
        assertEquals("libswdap_sp.so", res.swLibraryName)
    }

    @Test
    fun parseAudioEffectsXml_detectsHwOnlyAndIgnoresCommentedProxy() {
        val xml = """
            <audio_effects_conf>
              <libraries>
                <library name="dap" path="libhwdap.so"/>
                <!-- <library name="dap_sw" path="libswdap.so"/> -->
              </libraries>
              <effects>
                <effect name="dap" library="dap" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa"/>
                <!--
                <effectProxy name="dap" library="proxy" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa">
                  <libsw library="dap_sw" uuid="6ab06da4-c516-4611-8166-452799218539"/>
                </effectProxy>
                -->
              </effects>
            </audio_effects_conf>
        """.trimIndent()
        val res = DolbySampleRateProbe.parseAudioEffectsXml(xml)
        assertFalse(res.hasSwDap)
        assertTrue(res.isHardwareOnly)
        assertNull(res.swLibraryName)
        assertNull(res.maxSafeMixerRateHz)
    }

    @Test
    fun parseAudioEffectsXml_detectsSwBranchInsideEffectProxy() {
        val xml = """
            <audio_effects_conf>
              <libraries>
                <library name="proxy" path="libeffectproxy.so"/>
                <library name="dap_sw" path="libswdap_v3_6.so"/>
                <library name="dap_hw" path="libhwdap_v3_6.so"/>
              </libraries>
              <effects>
                <effectProxy name="dap" library="proxy" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa">
                  <libsw library="dap_sw" uuid="6ab06da4-c516-4611-8166-452799218539"/>
                  <libhw library="dap_hw" uuid="a0c30891-8246-4aef-b8ad-d53e26da0253"/>
                </effectProxy>
              </effects>
            </audio_effects_conf>
        """.trimIndent()
        val res = DolbySampleRateProbe.parseAudioEffectsXml(xml)
        assertTrue(res.hasSwDap)
        assertFalse(res.isHardwareOnly)
        assertEquals("libswdap_v3_6.so", res.swLibraryName)
    }

    @Test
    fun parseAudioEffectsXml_returnsEmptyWhenDolbyAbsent() {
        val xml = """
            <audio_effects_conf>
              <libraries><library name="bundle" path="libbundlewrapper.so"/></libraries>
              <effects><effect name="equalizer" library="bundle" uuid="ce772f20-847d-11df-bb17-0002a5d5c51b"/></effects>
            </audio_effects_conf>
        """.trimIndent()
        val res = DolbySampleRateProbe.parseAudioEffectsXml(xml)
        assertFalse(res.hasSwDap)
        assertFalse(res.isHardwareOnly)
        assertNull(res.maxSafeMixerRateHz)
    }

    @Test
    fun extractSupportedRates_syntheticElf48kAnd192k() {
        val elf48 = buildSyntheticElf64Aarch64("dap_cpdp_query_memory", listOf(44_100, 48_000))
        val rates48 = DolbySampleRateProbe.extractSupportedRatesFromElf64Aarch64(elf48)
        assertEquals(listOf(44_100, 48_000), rates48)

        val fullRates = listOf(32_000, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000)
        val elf192 = buildSyntheticElf64Aarch64("dap_cpdp_query_memory", fullRates)
        val rates192 = DolbySampleRateProbe.extractSupportedRatesFromElf64Aarch64(elf192)
        assertEquals(fullRates, rates192)

        assertTrue(DolbySampleRateProbe.extractSupportedRatesFromElf64Aarch64(ByteArray(16)).isEmpty())
    }

    @Test
    fun probe_fallsBackTo192kWhenLibraryUnreadableOrCorrupt() {
        val xmlMap = mapOf(
            "/odm/etc/audio_effects.xml" to """
                <audio_effects_conf>
                  <libraries><library name="dap" path="libswdap_sp.so"/></libraries>
                  <effects><effect name="dap" library="dap" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa"/></effects>
                </audio_effects_conf>
            """.trimIndent(),
        )
        val res = DolbySampleRateProbe.probe(xmlMap) { byteArrayOf(0x01, 0x02, 0x03) }
        assertTrue(res.hasSwDap)
        assertEquals(192_000, res.maxSafeMixerRateHz)
        assertTrue(res.supportedRatesHz.isEmpty())
    }

    @Test
    fun probe_realAristotleLibswdap385_ifPresent() {
        val soFile = File("/data/data/com.termux/files/home/device_dumps/xiaomi_13t_aristotle_mt6896/fs/vendor/lib64/soundfx/libswdap_3_8_5.so")
        if (!soFile.exists()) return
        val xmlMap = mapOf(
            "/vendor/etc/audio_effects.xml" to """
                <audio_effects_conf>
                  <libraries><library name="dap" path="libswdap_3_8_5.so"/></libraries>
                  <effects><effect name="dap" library="dap" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa"/></effects>
                </audio_effects_conf>
            """.trimIndent(),
        )
        val res = DolbySampleRateProbe.probe(xmlMap) { path ->
            if (path == "/vendor/lib64/soundfx/libswdap_3_8_5.so") soFile.readBytes() else null
        }
        assertTrue(res.hasSwDap)
        assertEquals(
            listOf(32_000, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000),
            res.supportedRatesHz,
        )
        assertEquals(192_000, res.maxSafeMixerRateHz)
    }

    @Test
    fun overlaySynthesizer_clampsMixerForSwDolbyUnlessBypassedOrDisabled() {
        val policyPath = "/vendor/etc/audio_policy_configuration.xml"
        val stockPolicy = """
            <audioPolicyConfiguration version="7.0">
              <modules>
                <module name="primary">
                  <mixPorts>
                    <mixPort name="deep_buffer" role="source" flags="AUDIO_OUTPUT_FLAG_DEEP_BUFFER">
                      <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                    <mixPort name="direct_pcm" role="source" flags="AUDIO_OUTPUT_FLAG_DIRECT">
                      <profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="48000 192000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                  </mixPorts>
                </module>
              </modules>
            </audioPolicyConfiguration>
        """.trimIndent()

        fun synthesizeWith(
            halTruth: HalBinaryTruthReport,
            config: TweakConfig,
        ): String {
            val hw = DeviceHardwareProfile(
                deviceCodename = "test_dev",
                inventory = AudioFileInventory(audioPolicies = listOf(policyPath)),
                capabilities = AudioCapabilities(
                    halTruth = halTruth,
                    pcmTruth = PcmTruthReport(
                        routes = mapOf(
                            PcmOutputRoute.WIRED to PcmRouteCapability(
                                route = PcmOutputRoute.WIRED,
                                maxBitDepth = BitDepthOption.BIT_32,
                                maxSampleRate = SampleRateOption.HZ_384000,
                                supportedBitDepths = listOf(BitDepthOption.STOCK, BitDepthOption.BIT_24, BitDepthOption.BIT_32),
                                supportedSampleRates = SampleRateOption.entries,
                                confidence = PcmProofConfidence.KERNEL_BE_PROVEN,
                            ),
                        ),
                    ),
                ),
            )
            val result = runBlocking {
                OverlaySynthesizer().synthesize(
                    rawConfig = config,
                    hw = hw,
                    readStockBytes = { p -> if (p == policyPath) stockPolicy.toByteArray(Charsets.UTF_8) else null },
                )
            }
            return result.files.values.first().patchedBytes.toString(Charsets.UTF_8)
        }

        val swDolbyTruth = HalBinaryTruthReport(
            hasDolbyStack = true,
            dolbySwDapMaxSampleRateHz = 192_000,
            dolbyIsHardwareOnly = false,
        )

        // 1. Default: compat active -> deep_buffer capped at 192000, direct_pcm keeps 384000
        val guarded = synthesizeWith(
            swDolbyTruth,
            TweakConfig(sampleRate = SampleRateOption.HZ_384000),
        )
        val deepGuarded = extractMixPortBlock(guarded, "deep_buffer")
        val directGuarded = extractMixPortBlock(guarded, "direct_pcm")
        assertTrue(deepGuarded.contains("192000"))
        assertFalse(deepGuarded.contains("384000"))
        assertTrue(directGuarded.contains("384000"))

        // 2. Bypassed compat -> deep_buffer gets 384000
        val bypassed = synthesizeWith(
            swDolbyTruth,
            TweakConfig(sampleRate = SampleRateOption.HZ_384000, bypassDolbySampleRateGuard = true),
        )
        assertTrue(extractMixPortBlock(bypassed, "deep_buffer").contains("384000"))

        // 3. All effects disabled -> deep_buffer gets 384000
        val disabledFx = synthesizeWith(
            swDolbyTruth,
            TweakConfig(sampleRate = SampleRateOption.HZ_384000, effectsPolicy = EffectsPolicyOption.DISABLE_ALL),
        )
        assertTrue(extractMixPortBlock(disabledFx, "deep_buffer").contains("384000"))

        // 4. Hardware-only Dolby -> deep_buffer gets 384000
        val hwOnlyTruth = HalBinaryTruthReport(
            hasDolbyStack = true,
            dolbyIsHardwareOnly = true,
        )
        val hwOnly = synthesizeWith(
            hwOnlyTruth,
            TweakConfig(sampleRate = SampleRateOption.HZ_384000),
        )
        assertTrue(extractMixPortBlock(hwOnly, "deep_buffer").contains("384000"))
    }

    @Test
    fun tweakConfig_bypassFlagDiffsWithoutInflatingStockActiveCount() {
        val stock = TweakConfig()
        val withBypass = TweakConfig(bypassDolbySampleRateGuard = true)
        assertEquals(0, withBypass.activeCount)
        assertEquals(1, withBypass.diffCountFrom(stock))
    }

    private fun extractMixPortBlock(xml: String, name: String): String {
        val start = xml.indexOf("""name="$name"""")
        assertTrue("mixPort $name not found", start >= 0)
        val end = xml.indexOf("</mixPort>", start)
        return xml.substring(start, end)
    }

    private fun buildSyntheticElf64Aarch64(symbolName: String, rates: List<Int>): ByteArray {
        val textBytes = ByteBuffer.allocate(rates.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (rate in rates) {
            val low16 = rate and 0xFFFF
            val high16 = (rate ushr 16) and 0xFFFF
            // MOVZ W0, #low16, LSL #0
            textBytes.putInt(0x52800000 or (low16 shl 5))
            // MOVK W0, #high16, LSL #16
            textBytes.putInt(0x72A00000 or (high16 shl 5))
        }
        val text = textBytes.array()
        val dynstr = ("\u0000" + symbolName + "\u0000").toByteArray(Charsets.US_ASCII)
        val symSize = 24
        val dynsym = ByteBuffer.allocate(symSize * 2).order(ByteOrder.LITTLE_ENDIAN)
        // Entry 0: NULL
        dynsym.position(symSize)
        dynsym.putInt(1) // st_name
        dynsym.put(0x12) // st_info: GLOBAL FUNC
        dynsym.put(0) // st_other
        dynsym.putShort(1) // st_shndx -> .text (section 1)
        dynsym.putLong(0x1000L) // st_value
        dynsym.putLong(text.size.toLong()) // st_size

        val ehdrSize = 64
        val textOff = ehdrSize
        val dynstrOff = textOff + text.size
        val dynsymOff = dynstrOff + dynstr.size
        val shoff = dynsymOff + dynsym.capacity()
        val shCount = 4 // NULL, .text, .dynstr, .dynsym
        val total = shoff + shCount * 64

        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        // ELF header
        buf.put(0x7F).put('E'.code.toByte()).put('L'.code.toByte()).put('F'.code.toByte())
        buf.put(2) // ELFCLASS64
        buf.put(1) // ELFDATA2LSB
        buf.put(1) // EV_CURRENT
        buf.position(16)
        buf.putShort(3) // ET_DYN
        buf.putShort(183) // EM_AARCH64
        buf.putInt(1) // EV_CURRENT
        buf.position(40)
        buf.putLong(shoff.toLong())
        buf.position(52)
        buf.putShort(64) // e_ehsize
        buf.putShort(0) // e_phentsize
        buf.putShort(0) // e_phnum
        buf.putShort(64) // e_shentsize
        buf.putShort(shCount.toShort())
        buf.putShort(0) // e_shstrndx

        // Section payloads
        buf.position(textOff); buf.put(text)
        buf.position(dynstrOff); buf.put(dynstr)
        buf.position(dynsymOff); buf.put(dynsym.array())

        // Section headers
        fun putShdr(type: Int, addr: Long, off: Long, size: Long, link: Int, entSize: Long) {
            val base = buf.position()
            buf.putInt(0) // sh_name
            buf.putInt(type)
            buf.putLong(0) // sh_flags
            buf.putLong(addr)
            buf.putLong(off)
            buf.putLong(size)
            buf.putInt(link)
            buf.putInt(0) // sh_info
            buf.putLong(4) // sh_addralign
            buf.putLong(entSize)
            buf.position(base + 64)
        }
        buf.position(shoff)
        putShdr(0, 0, 0, 0, 0, 0) // 0: NULL
        putShdr(1, 0x1000, textOff.toLong(), text.size.toLong(), 0, 0) // 1: .text
        putShdr(3, 0, dynstrOff.toLong(), dynstr.size.toLong(), 0, 0) // 2: .dynstr
        putShdr(11, 0, dynsymOff.toLong(), dynsym.capacity().toLong(), 2, 24) // 3: .dynsym
        return buf.array()
    }
}
