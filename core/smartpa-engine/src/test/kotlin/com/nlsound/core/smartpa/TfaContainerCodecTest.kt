package com.nlsound.core.smartpa

import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.adapter.AmpEngineRegistry
import com.nlsound.core.smartpa.adapter.Tfa98xxAdapter
import com.nlsound.core.smartpa.codec.tfa.TfaBitfieldCatalog
import com.nlsound.core.smartpa.codec.tfa.TfaContainerCodec
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.recipe.AmpBinaryOpKind
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.verify.AmpPureKotlinVerifier
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TfaContainerCodecTest {

    @Test
    fun parsesAndRoundTripsRealOnePlus7ProCntWhenPresent() {
        val path = "/data/data/com.termux/files/home/device_dumps/oneplus_7_pro_sm8150/NLSound_ACDB_Dump_OnePlus7Pro_SM8150_20261215_074509/fs/odm/firmware/tfa98xx.cnt"
        val file = File(path)
        if (!file.isFile) return

        val stockBytes = file.readBytes()
        val parsed = TfaContainerCodec.parse(stockBytes)
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.crcValid)
        assertEquals(2, parsed.devices.size)
        assertEquals(0x34, parsed.devices[0].address)
        assertEquals(0x35, parsed.devices[1].address)

        val speakerProf = parsed.devices[0].profiles.firstOrNull { it.name == "speaker" }
        assertNotNull(speakerProf)
        val gainBf = speakerProf!!.bitfields.firstOrNull { !it.isDefaultSection && it.fieldCode == 0x6163 }
        assertNotNull(gainBf)
        val origGain = gainBf!!.value

        val op = AmpBinaryOperation(
            id = "test_gain",
            targetPath = path,
            family = AmpFamily.TFA98XX,
            profileName = "speaker",
            kind = AmpBinaryOpKind.SET_BITFIELD,
            key = "@0x${gainBf.fileOffset.toString(16)}:0x6163",
            intValue = 7,
        )
        val outcome = TfaContainerCodec.applyOperations(stockBytes, listOf(op))
        assertTrue(outcome is AmpBinaryApplyOutcome.Applied)
        val applied = outcome as AmpBinaryApplyOutcome.Applied
        assertTrue(applied.modified)
        assertTrue(AmpPureKotlinVerifier.verifyBytes(path, applied.patchedBytes).ok)

        val reparsed = TfaContainerCodec.parse(applied.patchedBytes)!!
        assertEquals(7, reparsed.devices[0].profiles.first { it.name == "speaker" }.bitfields.first { it.fileOffset == gainBf.fileOffset }.value)

        // Revert to original stock value -> exact byte-for-byte match
        val revertOutcome = TfaContainerCodec.applyOperations(
            applied.patchedBytes,
            listOf(op.copy(intValue = origGain.toLong())),
        ) as AmpBinaryApplyOutcome.Applied
        assertArrayEquals(stockBytes, revertOutcome.patchedBytes)

        // Adapter inspection produces chips, profiles, and inspector tree
        val ws = Tfa98xxAdapter.inspect(
            AmpProbeInput(firmwarePaths = listOf(path)),
            mapOf(path to stockBytes),
        )
        assertEquals(AmpFamily.TFA98XX, ws.family)
        assertEquals(2, ws.chips.size)
        assertTrue(ws.profiles.any { it.name == "speaker" })
        assertTrue(ws.profiles.any { it.name == "receiver" })
        assertTrue(ws.profiles.any { it.name == TfaContainerCodec.DEVICE_INIT_PROFILE })
        assertTrue(ws.inspectorTree.isNotEmpty())
        assertEquals(AmpFamily.TFA98XX, AmpEngineRegistry.adapterFor(AmpFamily.TFA98XX).family)

        val audfsMeta = TfaBitfieldCatalog.lookup(0x0203)
        assertNotNull(audfsMeta)
        assertTrue(audfsMeta!!.detailOnly)
        assertEquals("48 kHz", audfsMeta.enumLabels[8])
        assertEquals("96 kHz", audfsMeta.enumLabels[9])
        assertEquals("192 kHz", audfsMeta.enumLabels[10])

        val audfsParam = ws.profiles.flatMap { it.params }.firstOrNull { it.semanticKey == "AUDFS" }
        if (audfsParam != null) {
            assertEquals(AmpControlValueType.ENUM, audfsParam.valueType)
            assertEquals(11, audfsParam.enumOptions.size)
            assertEquals("48 kHz", audfsParam.enumOptions[8])
        }
        val dcaParam = ws.profiles.flatMap { it.params }.firstOrNull { it.semanticKey == "DCA" }
        if (dcaParam != null) {
            assertEquals(AmpControlValueType.ENUM, dcaParam.valueType)
            assertEquals(2, dcaParam.enumOptions.size)
        }

        // Cross-generation Goodix catalog checks + 0x6123 collision handling
        assertEquals("DCMCC", TfaBitfieldCatalog.lookup(0x7003, "9873")?.shortName)
        assertEquals("TDMSPKG", TfaBitfieldCatalog.lookup(0x5743, "9894")?.shortName)
        assertEquals("HPFBYP", TfaBitfieldCatalog.lookup(0x5150, "9874")?.shortName)
        assertEquals("TDMDCG", TfaBitfieldCatalog.lookup(0x6123, "9874")?.shortName)
        assertEquals("TDMSPKG", TfaBitfieldCatalog.lookup(0x6123, "9912")?.shortName)

        // Binary INT 0..1 ALSA controls mapped to BOOL switches & impedance fallback
        val tfaBinaryAlsaWs = Tfa98xxAdapter.inspect(
            AmpProbeInput(
                firmwarePaths = listOf(path),
                alsaControls = listOf(
                    com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot(
                        numId = 1, name = "TFA Enable", type = "INT", count = 1, value = "1", min = 0, max = 1,
                    ),
                    com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot(
                        numId = 2, name = "TFA Mute", type = "INT", count = 1, value = "0", min = 0, max = 1,
                    ),
                    com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot(
                        numId = 3, name = "TFA98XX Calibration", type = "INT", count = 2, value = "7820 8140", min = 0, max = 20000,
                    ),
                ),
            ),
            mapOf(path to stockBytes),
        )
        assertEquals(AmpControlValueType.BOOL, tfaBinaryAlsaWs.liveParams.first { it.alsaControlName == "TFA Enable" }.valueType)
        assertEquals(AmpControlValueType.BOOL, tfaBinaryAlsaWs.liveParams.first { it.alsaControlName == "TFA Mute" }.valueType)
        assertEquals(7820, tfaBinaryAlsaWs.telemetry.first { it.chipIndex == 0 }.re0MilliOhm)
        assertEquals(8140, tfaBinaryAlsaWs.telemetry.first { it.chipIndex == 1 }.re0MilliOhm)

        // Zero-hardcode structural matching of "<profile> Calibration" ALSA controls
        assertTrue(com.nlsound.core.smartpa.adapter.GenericLiveAlsaAmpAdapter.isSmartPaControlName("stereo Calibration"))
        val tfaProfileCalibWs = Tfa98xxAdapter.inspect(
            AmpProbeInput(
                firmwarePaths = listOf(path),
                alsaControls = listOf(
                    com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot(
                        numId = 3653, name = "stereo Calibration", type = "INT", count = 2, value = "6643 6651", min = 0, max = 65535,
                    ),
                ),
            ),
            mapOf(path to stockBytes),
        )
        assertEquals(6643, tfaProfileCalibWs.telemetry.first { it.chipIndex == 0 }.re0MilliOhm)
        assertEquals(6651, tfaProfileCalibWs.telemetry.first { it.chipIndex == 1 }.re0MilliOhm)
    }
}
