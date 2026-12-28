package com.nlsound.core.smartpa

import com.nlsound.core.smartpa.adapter.AmpBinaryApplyOutcome
import com.nlsound.core.smartpa.adapter.AmpEngineRegistry
import com.nlsound.core.smartpa.adapter.Tfa98xxAdapter
import com.nlsound.core.smartpa.codec.tfa.TfaContainerCodec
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
    }
}
