package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Module3VolumeTruthTest {

    @Test
    fun `resolveGainScale validates real TLV rejects broken Qualcomm TLV and stays honest on unknown codecs`() {
        val validTlv = AlsaControlInfo(
            id = 1,
            name = "Master Playback Volume",
            type = AlsaControlType.INT,
            currentValue = "168",
            minInt = 0,
            maxInt = 200,
            fromKernelIoctl = true,
            tlvMinCentibel = -8400,
            tlvStepCentibel = 50,
        )
        val proven = VolumeTruthAnalyzer.resolveGainScale(validTlv, listOf(validTlv.name), stockRaw = 168)
        assertEquals(DbScaleProofSource.KERNEL_TLV_PROVEN, proven.proofSource)
        assertEquals(0.5f, proven.stepDb!!, 0.001f)
        assertEquals(168, proven.zeroDbRaw)
        assertEquals(0.0f, proven.rawToAbsoluteDb(168)!!, 0.001f)
        assertEquals(6.0f, proven.deltaDbFromStock(180)!!, 0.001f)

        // Real Find X6 Pro broken vendor TLV: SCALE:0:1:0 on 0..124 digital volume
        val brokenQcom = AlsaControlInfo(
            id = 118,
            name = "RX_RX0 Digital Volume",
            type = AlsaControlType.INT,
            currentValue = "96",
            minInt = 0,
            maxInt = 124,
            fromKernelIoctl = true,
            tlvMinCentibel = 0,
            tlvStepCentibel = 1,
        )
        val qcomScale = VolumeTruthAnalyzer.resolveGainScale(brokenQcom, listOf(brokenQcom.name), stockRaw = 96)
        assertEquals(DbScaleProofSource.DRIVER_RANGE_PROVEN, qcomScale.proofSource)
        assertEquals(1.0f, qcomScale.stepDb!!, 0.001f)
        assertEquals(84, qcomScale.zeroDbRaw)
        assertEquals(12.0f, qcomScale.rawToAbsoluteDb(96)!!, 0.001f)
        assertTrue(qcomScale.isAboveDigitalZero(96))

        // Unknown codec with no TLV -> honest raw steps only
        val unknown = AlsaControlInfo(
            id = 5,
            name = "Custom DAC Gain",
            type = AlsaControlType.INT,
            currentValue = "32",
            minInt = 0,
            maxInt = 63,
            fromKernelIoctl = true,
        )
        val rawScale = VolumeTruthAnalyzer.resolveGainScale(unknown, listOf(unknown.name), stockRaw = 32)
        assertEquals(DbScaleProofSource.RAW_STEPS_ONLY, rawScale.proofSource)
        assertNull(rawScale.stepDb)
        assertFalse(rawScale.isDbScaleKnown)
    }

    @Test
    fun `incompatible gain scales are never mixed between TX_DEC and ADC`() {
        val txDec = AlsaControlInfo(
            id = 49,
            name = "TX_DEC0 Volume",
            type = AlsaControlType.INT,
            currentValue = "84",
            minInt = 0,
            maxInt = 124,
            fromKernelIoctl = true,
        )
        val adc = AlsaControlInfo(
            id = 220,
            name = "ADC1 Volume",
            type = AlsaControlType.INT,
            currentValue = "12",
            minInt = 0,
            maxInt = 26,
            fromKernelIoctl = true,
        )
        val caps = AudioCapabilityExtractor.extract(
            alsaControls = listOf(txDec, adc),
            mixerXmlSamples = listOf(
                """
                <mixer>
                    <path name="speaker-mic">
                        <ctl name="TX_DEC0 Volume" value="84" />
                        <ctl name="ADC1 Volume" value="12" />
                    </path>
                </mixer>
                """.trimIndent(),
            ),
            volumeTableXmlSamples = emptyList(),
            audioPolicyXmlSamples = emptyList(),
            resourceManagerXmlSamples = emptyList(),
            currentMediaVolStepsProp = null,
            installedEffectPackages = emptyList(),
        )
        assertEquals(listOf("TX_DEC0 Volume"), caps.micVolumeControlNames)

        val hw = DeviceHardwareProfile(alsaControls = listOf(txDec, adc), capabilities = caps)
        val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            TweakConfig(hardwareTinymixTweaks = true, micSensitivityGain = 90),
            hw,
        ).associate { it.control to it.value }
        assertEquals("90", rules["TX_DEC0 Volume"])
        assertNull(rules["ADC1 Volume"])
    }

    @Test
    fun `patchMixerMicVolume skips root defaults and protected voice and camera paths`() {
        val xml = """
            <mixer>
                <ctl name="TX_DEC0 Volume" value="84" />
                <path name="handset-mic">
                    <ctl name="TX_DEC0 Volume" value="84" />
                </path>
                <path name="camera-mic">
                    <ctl name="TX_DEC0 Volume" value="84" />
                </path>
                <path name="speaker-mic">
                    <ctl name="TX_DEC0 Volume" value="84" />
                    <ctl name="ADC1 Volume" value="12" />
                </path>
            </mixer>
        """.trimIndent()
        val patched = AudioPatchFunctions.patchMixerMicVolume(xml, 92, listOf("TX_DEC0 Volume"))
        val lines = patched.lines()
        assertTrue(lines[1].contains("""value="84"""")) // root untouched
        assertTrue(lines[3].contains("""value="84"""")) // handset-mic untouched
        assertTrue(lines[6].contains("""value="84"""")) // camera-mic untouched
        assertTrue(lines[9].contains("""value="92"""")) // speaker-mic patched
        assertTrue(lines[10].contains("""value="12"""")) // ADC1 untouched
    }

    @Test
    fun `commented points in OPLUS default_volume_tables do not pollute curve or get patched`() {
        val xml = """
            <volumes>
                <reference name="DEFAULT_MEDIA_VOLUME_CURVE">
                <!-- #ifndef OPLUS_BUG_STABILITY
                    <point>1,-5800</point>
                    <point>100,0</point>
                #else -->
                    <point>1,-7000</point>
                    <point>100,-2100</point>
                    <point>160,-150</point>
                <!-- #endif -->
                </reference>
            </volumes>
        """.trimIndent()
        val pts = AudioCapabilityExtractor.extractCurvePoints(
            xml,
            Regex("""<reference name="DEFAULT_MEDIA_VOLUME_CURVE[^"]*""""),
        )
        assertEquals(listOf(1, 100, 160), pts.map { it.stepIndex })

        val patched = AudioPatchFunctions.patchVolumeTables(
            xml,
            DeviceHardwareProfile(inventory = AudioFileInventory(volumeTables = listOf("/my_product/etc/default_volume_tables.xml"))),
        )
        assertTrue(patched.contains("<point>1,-5800</point>")) // commented preserved
        assertTrue(patched.contains("<point>160,0</point>")) // active max lifted to 0

        val sim = InfographicMath.computePatchedVolumeCurve(pts, maxIndex = 160, isSpeaker = false)
        assertEquals(0, sim.last().attenuationMillibels)

        // A 1..100 headset curve on a 160-step OPLUS ROM must still get its real 1..100 patch overrides
        val headset100 = listOf(
            VolumeCurvePoint(1, -4950),
            VolumeCurvePoint(33, -3350),
            VolumeCurvePoint(66, -1700),
            VolumeCurvePoint(100, 0),
        )
        val patched100 = InfographicMath.computePatchedVolumeCurve(headset100, maxIndex = 160, isSpeaker = false)
        assertEquals(listOf(-6400, -3800, -1800, 0), patched100.map { it.attenuationMillibels })
        assertEquals(-64f, InfographicMath.interpolateVolumeDb(patched100, 0f), 0.05f)
        assertEquals(0f, InfographicMath.interpolateVolumeDb(patched100, 1f), 0.05f)
        assertTrue(InfographicMath.interpolateVolumeDb(patched100, 0.5f) in -38f..-18f)
    }

    @Test
    fun `volume steps truth dynamically detects sub-step factor and keeps slider enabled when prop is alive`() {
        assertEquals(10, VolumeTruthAnalyzer.detectSubStepFactor(160, listOf(16, 16), steplessVolumeActive = true))
        assertEquals(10, VolumeTruthAnalyzer.detectSubStepFactor(150, listOf(15), steplessVolumeActive = false))
        assertEquals(10, VolumeTruthAnalyzer.detectSubStepFactor(250, listOf(15), steplessVolumeActive = false, currentMediaVolStepsProp = 25))
        assertEquals(1, VolumeTruthAnalyzer.detectSubStepFactor(25, listOf(15), steplessVolumeActive = false))

        val capsClassic = AudioCapabilityExtractor.extract(
            alsaControls = emptyList(),
            mixerXmlSamples = emptyList(),
            volumeTableXmlSamples = emptyList(),
            audioPolicyXmlSamples = emptyList(),
            resourceManagerXmlSamples = emptyList(),
            currentMediaVolStepsProp = null,
            installedEffectPackages = emptyList(),
            liveStreamMusicMaxSteps = 160,
            steplessVolumeActive = true,
            detectedSubStepFactor = 10,
            romMaxStepsCap = 30,
            romMaxStepsProof = "vendor-services.jar: <= 30",
        )
        assertEquals(16, capsClassic.stockVolumeSteps)
        assertEquals(30, capsClassic.volumeTruth.effectiveMaxVolumeSteps)

        val hwWithCap30 = DeviceHardwareProfile(
            capabilities = capsClassic,
            inventory = AudioFileInventory(volumeTables = listOf("/my_product/etc/default_volume_tables.xml")),
        )
        assertEquals(30, TweakConfig(volumeSteps = 60).sanitizedForHardware(hwWithCap30).volumeSteps)

        val hwWithoutCap = DeviceHardwareProfile(
            capabilities = AudioCapabilities(stockVolumeSteps = 16, volumeCurveMaxIndex = 160),
            inventory = AudioFileInventory(volumeTables = listOf("/my_product/etc/default_volume_tables.xml")),
        )
        assertEquals(60, TweakConfig(volumeSteps = 60).sanitizedForHardware(hwWithoutCap).volumeSteps)

        val aliveTruth = PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "ro.config.media_vol_steps" to PropTruthEntry(
                    key = "ro.config.media_vol_steps",
                    isAlive = true,
                    primaryVerdict = PropVerdictKind.DEFAULT_INT,
                    compiledDefault = "-1",
                ),
            ),
        )
        val (statusHigh, _, _) = VolumeTruthAnalyzer.resolveVolumeStepsTruth(
            hasVolumeTables = true,
            liveStreamMusicMaxSteps = 160,
            volumeCurveMaxIndex = 160,
            propTruth = aliveTruth,
            steplessVolumeActive = true,
            isMtk = false,
            isXiaomi = false,
        )
        assertEquals(VolumeStepsSupportStatus.SUPPORTED, statusHigh)

        val hwLive = DeviceHardwareProfile(
            capabilities = AudioCapabilities(
                volumeTruth = VolumeTruthReport(
                    liveStreamMusicMaxSteps = 160,
                    detectedSubStepFactor = 10,
                    stepsStatus = VolumeStepsSupportStatus.SUPPORTED,
                ),
            ),
            inventory = AudioFileInventory(volumeTables = listOf("/my_product/etc/default_volume_tables.xml")),
            propTruth = aliveTruth,
        )
        assertEquals("30", SystemPropCatalog.resolve(TweakConfig(volumeSteps = 30), hwLive).propsToApply["ro.config.media_vol_steps"])
        assertEquals("60", SystemPropCatalog.resolve(TweakConfig(volumeSteps = 60), hwLive).propsToApply["ro.config.media_vol_steps"])
        assertEquals("160", SystemPropCatalog.resolve(TweakConfig(volumeSteps = 160), hwLive).propsToApply["ro.config.media_vol_steps"])

        val dynCurve = AudioCapabilityExtractor.defaultFallbackCurve(150, isSpeaker = false)
        assertEquals(150, dynCurve.last().stepIndex)

        val (xiaomiStatus, propAlive, _) = VolumeTruthAnalyzer.resolveVolumeStepsTruth(
            hasVolumeTables = true,
            liveStreamMusicMaxSteps = 15,
            volumeCurveMaxIndex = 100,
            propTruth = aliveTruth,
            steplessVolumeActive = false,
            isMtk = false,
            isXiaomi = true,
        )
        assertEquals(VolumeStepsSupportStatus.SUPPORTED, xiaomiStatus)
        assertEquals(true, propAlive)
    }

    @Test
    fun `DexVolumeStepsCapProbe detects real ROM cap from synthetic DEX and device JAR when readable`() {
        fun buildMinimalDex(withCap: Int?): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            fun writeU16(v: Int) {
                out.write(v and 0xFF)
                out.write((v ushr 8) and 0xFF)
            }
            fun writeU32(v: Int) {
                out.write(v and 0xFF)
                out.write((v ushr 8) and 0xFF)
                out.write((v ushr 16) and 0xFF)
                out.write((v ushr 24) and 0xFF)
            }
            fun encodeUleb128(v: Int): ByteArray {
                var n = v
                val b = java.io.ByteArrayOutputStream()
                do {
                    var byte = n and 0x7F
                    n = n ushr 7
                    if (n != 0) byte = byte or 0x80
                    b.write(byte)
                } while (n != 0)
                return b.toByteArray()
            }

            val strings = listOf(
                "Lcom/test/Vol;",
                "Landroid/os/SystemProperties;",
                "getInt",
                "ro.config.media_vol_steps",
            )
            // Layout: header(112), strIds(16), typeIds(8), methodIds(8), classDefs(32), stringData, classData, codeItem
            val strIdsOff = 112
            val typeIdsOff = strIdsOff + strings.size * 4
            val methodIdsOff = typeIdsOff + 2 * 4
            val classDefsOff = methodIdsOff + 1 * 8
            val stringDataStart = classDefsOff + 32

            val stringDataBuf = java.io.ByteArrayOutputStream()
            val stringDataOffs = IntArray(strings.size)
            for (i in strings.indices) {
                stringDataOffs[i] = stringDataStart + stringDataBuf.size()
                val raw = strings[i].toByteArray(Charsets.US_ASCII)
                stringDataBuf.write(encodeUleb128(raw.size))
                stringDataBuf.write(raw)
                stringDataBuf.write(0)
            }
            val classDataOff = stringDataStart + stringDataBuf.size()
            // Build code_item instructions
            val insns = mutableListOf<Int>()
            // const-string v0, "ro.config.media_vol_steps" (strId=3)
            insns.add(0x001A); insns.add(3)
            // const/4 v1, -1
            insns.add(0xF112)
            // invoke-static {v0, v1}, SystemProperties.getInt (mid=0)
            insns.add(0x2071); insns.add(0); insns.add(0x0010)
            // move-result v0
            insns.add(0x000A)
            if (withCap != null) {
                // const/16 v2, withCap
                insns.add(0x0213); insns.add(withCap)
                // if-gt v0, v2 -> +2 (0x36, regA=0, regB=2 => 0x2036)
                insns.add(0x2036); insns.add(2)
            } else {
                // if-eq v0, v1 -> +2 (AOSP pattern without upper cap)
                insns.add(0x1032); insns.add(2)
            }
            // return-void
            insns.add(0x000E)

            val codeOffUlebLen = encodeUleb128(classDataOff + 16).size
            val rawClassDataLen = 6 + codeOffUlebLen
            val pad = (4 - ((classDataOff + rawClassDataLen) % 4)) % 4
            val codeOff = classDataOff + rawClassDataLen + pad
            val classDataBuf = java.io.ByteArrayOutputStream()
            classDataBuf.write(encodeUleb128(0)) // staticFields
            classDataBuf.write(encodeUleb128(0)) // instanceFields
            classDataBuf.write(encodeUleb128(1)) // directMethods
            classDataBuf.write(encodeUleb128(0)) // virtualMethods
            classDataBuf.write(encodeUleb128(0)) // method_idx_diff
            classDataBuf.write(encodeUleb128(1)) // access_flags
            classDataBuf.write(encodeUleb128(codeOff)) // code_off
            repeat(pad) { classDataBuf.write(0) }

            // Header (112 bytes)
            out.write("dex\n035\u0000".toByteArray(Charsets.US_ASCII))
            repeat(48) { out.write(0) } // checksum/sig/fileSize/headerSize/endian/link/map
            writeU32(strings.size); writeU32(strIdsOff)
            writeU32(2); writeU32(typeIdsOff)
            writeU32(0); writeU32(0) // proto
            writeU32(0); writeU32(0) // field
            writeU32(1); writeU32(methodIdsOff)
            writeU32(1); writeU32(classDefsOff)
            writeU32(0); writeU32(0) // data
            // strIds
            stringDataOffs.forEach { writeU32(it) }
            // typeIds: 0->str[0], 1->str[1]
            writeU32(0); writeU32(1)
            // methodIds: classIdx=1 (SystemProperties), protoIdx=0, nameIdx=2 (getInt)
            writeU16(1); writeU16(0); writeU32(2)
            // classDefs: classIdx=0, classDataOff @ +24
            writeU32(0); writeU32(1); writeU32(0); writeU32(0); writeU32(0); writeU32(0); writeU32(classDataOff); writeU32(0)
            out.write(stringDataBuf.toByteArray())
            out.write(classDataBuf.toByteArray())
            // code_item header (16 bytes) + insns
            writeU16(4); writeU16(0); writeU16(0); writeU16(0); writeU32(0); writeU32(insns.size)
            insns.forEach { writeU16(it) }
            return out.toByteArray()
        }

        assertEquals(30, DexVolumeStepsCapProbe.detectMaxStepsCap(buildMinimalDex(30)))
        assertNull(DexVolumeStepsCapProbe.detectMaxStepsCap(buildMinimalDex(null)))

        // Synthetic VDEX container embedding DEX bytecode (with valid file_size @ offset 32)
        val dex30 = buildMinimalDex(30).also { buf ->
            val sz = buf.size
            buf[32] = (sz and 0xFF).toByte()
            buf[33] = ((sz ushr 8) and 0xFF).toByte()
            buf[34] = ((sz ushr 16) and 0xFF).toByte()
            buf[35] = ((sz ushr 24) and 0xFF).toByte()
        }
        val vdexHeader = "vdex027\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(32)
        assertEquals(30, DexVolumeStepsCapProbe.detectMaxStepsCapFromVdexBytes(vdexHeader + dex30))
        assertNull(DexVolumeStepsCapProbe.detectMaxStepsCapFromVdexBytes("vdex027\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(128)))

        // Zero-hardcode SYSTEMSERVERCLASSPATH parsing
        val parsedCp = DexVolumeStepsCapProbe.parseSystemServerClasspath(
            listOf(
                "/system/framework/services.jar",
                "/system_ext/framework/vendor-ext-svc.jar",
                "/my_product/framework/oem-audio.jar",
                "/apex/com.android.media/javalib/service-media-s.jar",
                "/apex/com.android.art/javalib/service-art.jar",
                "/apex/com.android.adservices/javalib/service-adservices.jar",
            ).joinToString(":"),
        )
        assertEquals(
            listOf(
                "/system/framework/services.jar",
                "/system_ext/framework/vendor-ext-svc.jar",
                "/my_product/framework/oem-audio.jar",
                "/apex/com.android.media/javalib/service-media-s.jar",
            ),
            parsedCp,
        )

        val vdexCandidates = DexVolumeStepsCapProbe.companionVdexPathsForJar("/system/framework/services.jar")
        assertTrue("/system/framework/oat/arm64/services.vdex" in vdexCandidates)
        val apexVdexCandidates = DexVolumeStepsCapProbe.companionVdexPathsForJar("/apex/com.android.media/javalib/service-media-s.jar")
        assertTrue("/system/framework/oat/arm64/apex@com.android.media@javalib@service-media-s.jar@classes.vdex" in apexVdexCandidates)

        // Zero-hardcode live device smoke test via SYSTEMSERVERCLASSPATH
        val liveJars = DexVolumeStepsCapProbe.parseSystemServerClasspath(System.getenv("SYSTEMSERVERCLASSPATH"))
        var liveBestCap: Int? = null
        for (jarPath in liveJars) {
            val jarFile = java.io.File(jarPath)
            if (jarFile.isFile && jarFile.canRead()) {
                val c = DexVolumeStepsCapProbe.detectMaxStepsCapFromJarBytes(jarFile.readBytes())
                if (c != null && (liveBestCap == null || c < liveBestCap)) {
                    liveBestCap = c
                }
            }
        }
        if (liveBestCap != null) {
            assertTrue("Detected cap $liveBestCap out of expected range", liveBestCap in 20..100)
        }
    }
}
