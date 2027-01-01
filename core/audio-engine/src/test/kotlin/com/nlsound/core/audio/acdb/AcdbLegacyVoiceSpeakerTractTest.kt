package com.nlsound.core.audio.acdb

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression for Bug A (docs/HANDOFF_nlsound_app.md §5): speakerphone routes
 * (VOICE_SPEAKER*) fell into HANDSET_VOICE because the generic `voice_` branch
 * was evaluated before the `speaker` branch, so SPEAKER-targeted SP/HPF recipes
 * skipped their records (dev 101 VOICE_SPEAKER_PROTECTED and dev 150
 * VOICE_SPEAKER_2_PROTECTED/_VBAT in IDP_Speaker_cal.acdb on joyeuse) and the
 * HPF configuration stayed forever on loudspeaker calls.
 */
class AcdbLegacyVoiceSpeakerTractTest {

    @Test
    fun voiceSpeakerProtectedClassifiesAsSpeaker() {
        // Mandatory regression from the handoff fix plan (dev 101).
        assertEquals(
            AcdbTractCategory.SPEAKER,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_VOICE_SPEAKER_PROTECTED", ""),
        )
    }

    @Test
    fun voiceSpeakerVariantsClassifyAsSpeaker() {
        // dev 150 names resolved from audio_platform_info.xml on joyeuse.
        assertEquals(
            AcdbTractCategory.SPEAKER,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_VOICE_SPEAKER_2_PROTECTED", "Speaker"),
        )
        assertEquals(
            AcdbTractCategory.SPEAKER,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_VOICE_SPEAKER_2_PROTECTED_VBAT", "Speaker"),
        )
        assertEquals(
            AcdbTractCategory.SPEAKER,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_VOICE_SPEAKER", "Handset"),
        )
    }

    @Test
    fun plainVoiceDevicesStayHandsetVoice() {
        assertEquals(
            AcdbTractCategory.HANDSET_VOICE,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_VOICE_HANDSET", ""),
        )
        assertEquals(
            AcdbTractCategory.HANDSET_VOICE,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_HANDSET", ""),
        )
        assertEquals(
            AcdbTractCategory.HANDSET_VOICE,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_VOICE_HEADPHONES", ""),
        )
    }

    @Test
    fun fileCategoryDoesNotCapturePlainVoiceDevicesIntoSpeaker() {
        // fileCategory ("Speaker") is concatenated into the match string; the
        // voice+speaker -> SPEAKER rule must look at deviceName only.
        assertEquals(
            AcdbTractCategory.HANDSET_VOICE,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_VOICE_HANDSET", "Speaker"),
        )
    }

    @Test
    fun dev150FallbackNameResolvesToVoiceSpeaker2Protected() {
        // DEFAULT_LEGACY_DEVICE_NAMES must carry acdb_id 150 (joyeuse audio_platform_info.xml:
        // SND_DEVICE_OUT_VOICE_SPEAKER_2_PROTECTED / _VBAT) so speakerphone SP records never
        // fall back to the generic "<category>_DEV_150" name outside XML parsing.
        val dict = LegacyPlatformDictionary()
        val resolved = dict.resolveDeviceName(150, "Speaker")
        assertEquals("SND_DEVICE_OUT_VOICE_SPEAKER_2_PROTECTED", resolved)
        assertEquals(
            AcdbTractCategory.SPEAKER,
            AcdbKeyCatalog.classifyLegacyDevice(resolved, "Speaker"),
        )
    }

    @Test
    fun otherTractsUnchanged() {
        assertEquals(
            AcdbTractCategory.SPEAKER,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_OUT_SPEAKER_PROTECTED", ""),
        )
        assertEquals(
            AcdbTractCategory.CAPTURE_MIC,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_IN_VOICE_REC_QMIC_FLUENCE", ""),
        )
        assertEquals(
            AcdbTractCategory.SPEAKER_FEEDBACK_VI,
            AcdbKeyCatalog.classifyLegacyDevice("SND_DEVICE_IN_CAPTURE_VI_FEEDBACK_MONO_1", ""),
        )
    }
}