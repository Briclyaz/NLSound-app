package com.nlsound.core.audio.acdb

/**
 * Zero-QWSP dictionary & XML resolver for Qualcomm AudioReach (PAL / SPF) and Legacy AudioDB (QDSP6).
 */
data class AcdbExternalDictionary(
    val keyNames: Map<UInt, String> = emptyMap(),
    val valueNames: Map<UInt, Map<UInt, String>> = emptyMap(),
    val flatValueNames: Map<UInt, String> = emptyMap(),
) {
    fun resolveKeyName(keyId: UInt): String =
        keyNames[keyId] ?: AcdbKeyCatalog.DEFAULT_PAL_KEY_NAMES[keyId] ?: "Key_0x${keyId.toString(16)}"

    /** Resolves a value name strictly from parsed device XML dictionaries (no built-in PAL fallbacks). */
    fun resolveDeviceValueName(keyId: UInt, valueId: UInt): String? =
        valueNames[keyId]?.get(valueId) ?: flatValueNames[valueId]

    fun resolveValueName(keyId: UInt, valueId: UInt): String {
        valueNames[keyId]?.get(valueId)?.let { return it }
        AcdbKeyCatalog.DEFAULT_PAL_VALUE_NAMES[keyId]?.get(valueId)?.let { return it }
        flatValueNames[valueId]?.let { return it }
        return when (keyId) {
            AcdbKeyCatalog.KEY_SAMPLING_RATE -> "${valueId}Hz"
            AcdbKeyCatalog.KEY_BIT_WIDTH -> "${valueId}bit"
            AcdbKeyCatalog.KEY_CHANNELS -> "${valueId}ch"
            AcdbKeyCatalog.KEY_VOLUME -> "Level_$valueId"
            else -> "0x${valueId.toString(16)}"
        }
    }

    operator fun plus(other: AcdbExternalDictionary): AcdbExternalDictionary {
        if (other.keyNames.isEmpty() && other.valueNames.isEmpty() && other.flatValueNames.isEmpty()) return this
        val mergedValues = LinkedHashMap<UInt, MutableMap<UInt, String>>()
        for ((k, map) in valueNames) mergedValues.getOrPut(k) { LinkedHashMap() }.putAll(map)
        for ((k, map) in other.valueNames) mergedValues.getOrPut(k) { LinkedHashMap() }.putAll(map)
        return AcdbExternalDictionary(
            keyNames = keyNames + other.keyNames,
            valueNames = mergedValues,
            flatValueNames = flatValueNames + other.flatValueNames,
        )
    }
}

data class LegacyPlatformDictionary(
    val deviceNamesById: Map<Int, String> = emptyMap(),
    val appTypeNamesById: Map<Int, String> = emptyMap(),
    /** Full `<device name="..." acdb_id="..."/>` map preserving multi-alias devices (e.g. USB -> acdb_id 10). */
    val allDeviceMappings: Map<String, Int> = emptyMap(),
    /** Max physical/configured input mic count parsed from `<config_params>` (`input_mic_max_count` / `oplus_mic_count`). */
    val maxInputMicCount: Int? = null,
) {
    fun resolveDeviceName(deviceId: Int, fallbackCategory: String = ""): String {
        deviceNamesById[deviceId]?.let { return it }
        AcdbKeyCatalog.DEFAULT_LEGACY_DEVICE_NAMES[deviceId]?.let { return it }
        return if (fallbackCategory.isNotBlank()) "${fallbackCategory}_DEV_$deviceId" else "ACDB_DEV_$deviceId"
    }

    fun resolveAppTypeName(appType: Int): String =
        appTypeNamesById[appType]
            ?: AcdbKeyCatalog.DEFAULT_LEGACY_APP_TYPES[appType]
            ?: "APP_0x${appType.toUInt().toString(16)}"

    operator fun plus(other: LegacyPlatformDictionary): LegacyPlatformDictionary {
        val mergedMicMax = listOfNotNull(maxInputMicCount, other.maxInputMicCount).minOrNull()
        return LegacyPlatformDictionary(
            deviceNamesById = deviceNamesById + other.deviceNamesById,
            appTypeNamesById = appTypeNamesById + other.appTypeNamesById,
            allDeviceMappings = allDeviceMappings + other.allDeviceMappings,
            maxInputMicCount = mergedMicMax,
        )
    }
}

object AcdbKeyCatalog {

    const val KEY_STREAM_RX: UInt = 0xA1000000u
    const val KEY_DEVICE_RX: UInt = 0xA2000000u
    const val KEY_DEVICE_TX: UInt = 0xA3000000u
    const val KEY_VOLUME: UInt = 0xA4000000u
    const val KEY_SAMPLING_RATE: UInt = 0xA5000000u
    const val KEY_BIT_WIDTH: UInt = 0xA6000000u
    const val KEY_PAUSE: UInt = 0xA7000000u
    const val KEY_DEVICE_MUTE: UInt = 0xA8000000u
    const val KEY_CHANNELS: UInt = 0xA9000000u
    const val KEY_INSTANCE: UInt = 0xAB000000u
    const val KEY_DEVICE_PP_RX: UInt = 0xAC000000u
    const val KEY_DEVICE_PP_TX: UInt = 0xAD000000u
    const val KEY_STREAM_PP_RX: UInt = 0xAE000000u
    const val KEY_STREAM_TX: UInt = 0xB1000000u
    const val KEY_POPLESS_EQ_SWITCH: UInt = 0xB2000000u
    const val KEY_PBE_SWITCH: UInt = 0xB6000000u
    const val KEY_BASS_BOOST_SWITCH: UInt = 0xB7000000u
    const val KEY_DYNAMIC_RANGE_SWITCH: UInt = 0xB8000000u
    const val KEY_VIRTUALIZER_SWITCH: UInt = 0xB9000000u
    const val KEY_SP_DEV_MAP: UInt = 0xBE000000u
    const val KEY_MSPP_MODE: UInt = 0xE2000000u
    const val KEY_SPEAKER_ROTATION: UInt = 0xEF000000u

    const val VAL_SP_DEV_MAP_DISABLE: UInt = 0x00000000u
    const val VAL_SP_DEV_MAP_RIGHT_MONO: UInt = 0x00000001u
    const val VAL_SP_DEV_MAP_LEFT_MONO: UInt = 0x00000002u
    const val VAL_SP_DEV_MAP_LEFT_RIGHT: UInt = 0x00000003u

    const val MID_SHARED_MEM_EP: UInt = 0x07001000u
    const val MID_RD_SHARED_MEM_EP: UInt = 0x07001001u
    const val MID_GAIN: UInt = 0x07001002u
    const val MID_PCM_CNV: UInt = 0x07001003u
    const val MID_PCM_ENC: UInt = 0x07001004u
    const val MID_PCM_DEC: UInt = 0x07001005u
    const val MID_PLACEHOLDER_ENC: UInt = 0x07001008u
    const val MID_PLACEHOLDER_DEC: UInt = 0x07001009u
    const val MID_SAL: UInt = 0x07001010u
    const val MID_SPLITTER: UInt = 0x07001011u
    const val MID_CHMIXER: UInt = 0x07001013u
    const val MID_MSIIR: UInt = 0x07001014u
    const val MID_MFC: UInt = 0x07001015u
    const val MID_DYNAMIC_RESAMPLER: UInt = 0x07001016u
    const val MID_IIR_MBDRC: UInt = 0x07001017u
    const val MID_IIR_RESAMPLER: UInt = 0x07001018u
    const val MID_SOFT_PAUSE: UInt = 0x07001019u
    const val MID_DATA_LOGGING: UInt = 0x0700101Au
    const val MID_VOL_CTRL: UInt = 0x0700101Bu
    const val MID_I2S_SINK: UInt = 0x0700100Au
    const val MID_TDM_SINK: UInt = 0x0700100Eu
    const val MID_CODEC_DMA_SINK: UInt = 0x07001023u
    const val MID_FIR_FILTER: UInt = 0x07001022u
    const val MID_POPLESS_EQUALIZER: UInt = 0x07001045u
    const val MID_SHOEBOX: UInt = 0x07001058u
    /** Official `MODULE_ID_REVERB` (`0x07001059`) in `api_reverb.h` / QACT `Definitions.xml`. */
    const val MID_REVERB: UInt = 0x07001059u
    /** Legacy alias kept for recipe compatibility with older saved JSON recipes. */
    const val MID_DYNAMIC_RANGE_PROC: UInt = MID_REVERB
    const val MID_WR_SHMEM_CLIENT: UInt = 0x0700105Cu
    const val MID_RD_SHMEM_CLIENT: UInt = 0x0700105Du
    const val MID_BASS_BOOST: UInt = 0x07001062u
    /** Official `MODULE_ID_AUDIOSPHERE` (`0x07001063`) — Qualcomm speaker spatializer. */
    const val MID_AUDIOSPHERE: UInt = 0x07001063u
    const val MID_VIRTUALIZER: UInt = 0x07001064u
    const val MID_DRC: UInt = 0x07001066u
    const val MID_PBE: UInt = 0x07001067u
    const val MID_AIG: UInt = 0x07001068u
    const val MID_FFECNS: UInt = 0x0700102Du
    const val MID_FFNS: UInt = 0x0700102Eu
    const val MID_FLUENCE_SM_V2: UInt = 0x07001031u
    const val MID_FLUENCE_EF: UInt = 0x07001033u
    const val MID_EANS: UInt = 0x07001043u
    const val MID_AVC_RX: UInt = 0x07001052u
    const val MID_POP_SUPPRESSOR: UInt = 0x07001072u
    const val MID_WIDE_VOICE: UInt = 0x07001073u
    const val MID_FLUENCE_NN: UInt = 0x070010A3u
    const val MID_FLUENCE_NN_NS: UInt = 0x070010D9u
    const val MID_SPEAKER_PROTECTION: UInt = 0x0700109Du
    const val MID_SPEAKER_PROTECTION_V5: UInt = 0x070010E2u
    const val MID_SPEAKER_PROTECTION_V7: UInt = 0x0701000Fu
    val AUDIO_REACH_SP_MIDS: Set<UInt> = setOf(
        MID_SPEAKER_PROTECTION,
        MID_SPEAKER_PROTECTION_V5,
        MID_SPEAKER_PROTECTION_V7,
    )
    const val MID_MSPP: UInt = 0x070010DEu
    const val MID_MFC_OSRC: UInt = 0x07001192u
    const val MID_CONGESTION_BUF: UInt = 0x07010004u
    const val MID_JITTER_BUF: UInt = 0x07010005u

    const val PID_GAIN: UInt = 0x08001006u
    const val PID_PCM_OUTPUT_FORMAT_CFG: UInt = 0x08001008u
    const val PID_MEDIA_FORMAT: UInt = 0x0800100Cu
    const val PID_SAL_OUTPUT_CFG: UInt = 0x08001016u
    const val PID_SAL_INPUT_INFO: UInt = 0x08001017u
    const val PID_SAL_LIMITER_ENABLE: UInt = 0x0800101Eu
    const val PID_CHMIXER_COEFF: UInt = 0x0800101Fu
    const val PID_MSIIR_ENABLE: UInt = 0x08001020u
    const val PID_MSIIR_PREGAIN: UInt = 0x08001021u
    const val PID_MSIIR_CONFIG_PARAMS: UInt = 0x08001022u
    const val PID_MFC_OUTPUT_MEDIA_FORMAT: UInt = 0x08001024u
    const val PID_DYNAMIC_RESAMPLER_CONFIG: UInt = 0x08001025u
    const val PID_MODULE_ENABLE: UInt = 0x08001026u
    const val PID_IIR_MBDRC_CONFIG_PARAMS: UInt = 0x08001028u
    const val PID_IIR_MBDRC_FILTER_XOVER_FREQS: UInt = 0x08001029u
    const val PID_SOFT_PAUSE_RAMP_PARAMETERS: UInt = 0x0800102Du
    const val PID_IIR_RESAMPLER_OUT_CFG: UInt = 0x08001033u
    const val PID_DYNAMIC_RESAMPLER_OUT_CFG: UInt = 0x08001034u
    const val PID_VOL_CTRL_MASTER_GAIN: UInt = 0x08001035u
    const val PID_VOL_CTRL_MASTER_MUTE: UInt = 0x08001036u
    const val PID_VOL_CTRL_GAIN_RAMP_PARAMETERS: UInt = 0x08001037u
    const val PID_VOL_CTRL_MULTICHANNEL_GAIN: UInt = 0x08001038u
    const val PID_VOL_CTRL_MULTICHANNEL_MUTE: UInt = 0x08001039u
    const val PID_VOL_CTRL_MUTE_RAMP_PARAMETERS: UInt = 0x0800103Du
    const val PID_SAL_LIMITER_STATIC_CFG: UInt = 0x08001047u
    const val PID_MFC_RESAMPLER_CFG: UInt = 0x0800104Du
    const val PID_SAL_LIMITER_CFG: UInt = 0x08001050u
    const val PID_REVERB_MODE: UInt = 0x080010FDu
    const val PID_REVERB_PRESET: UInt = 0x080010FEu
    const val PID_REVERB_WET_MIX: UInt = 0x080010FFu
    const val PID_EQ_CONFIG: UInt = 0x0800110Cu
    const val PID_BASS_BOOST_MODE: UInt = 0x0800112Cu
    const val PID_BASS_BOOST_STRENGTH: UInt = 0x0800112Du
    const val PID_AUDIOSPHERE_STRENGTH: UInt = 0x0800112Eu
    const val PID_AUDIOSPHERE_CONFIG_MODE: UInt = 0x0800112Fu
    const val PID_VIRTUALIZER_STRENGTH: UInt = 0x08001136u
    const val PID_DRC_CONFIG: UInt = 0x0800113Eu
    const val PID_PBE_CONFIG: UInt = 0x08001150u
    const val PID_AIG_CONFIG: UInt = 0x08001151u
    const val PID_GAIN_MODULE_GAIN: UInt = 0x08001175u
    const val PID_SP_STATIC_CFG: UInt = 0x080011E8u
    const val PID_SP_OP_MODE: UInt = 0x080011E9u
    const val PID_SP_DYNAMIC_CFG: UInt = 0x080011ECu
    const val PID_SP_V5_DYNAMIC_CFG: UInt = 0x08001532u
    const val PID_IIR_MBDRC_CONFIG_PARAMS_V2: UInt = 0x08001A86u
    const val PID_IIR_MBDRC_FILTER_XOVER_FREQS_V2: UInt = 0x08001A87u
    const val PID_VOL_CTRL_MULTICHANNEL_GAIN_V2: UInt = 0x08001A88u
    const val PID_VOL_CTRL_MULTICHANNEL_MUTE_V2: UInt = 0x08001A89u
    const val PID_MSIIR_ENABLE_V2: UInt = 0x08001A8Au
    const val PID_MSIIR_PREGAIN_V2: UInt = 0x08001A8Bu
    const val PID_MSIIR_CONFIG_PARAMS_V2: UInt = 0x08001A8Cu
    const val PID_SP_V7_STATIC_CFG: UInt = 0x08001B3Cu
    const val PID_SP_V7_DYNAMIC_CFG: UInt = 0x08001B43u
    const val PID_MFC_OSRC_RESAMPLER_CFG: UInt = 0x08001C1Du

    const val LEGACY_MID_FB_SPKR_PROT_RX: UInt = 0x0001025Fu
    const val LEGACY_MID_MSIIR: UInt = 0x0001031Fu
    const val LEGACY_MID_AIG: UInt = 0x00010716u
    /** QACT 7.4 `AUDPROC_MODULE_ID_RESAMPLER` — "AUDIO HIGH THD RESAMPLER" (BLOCK_LIST v2). */
    const val LEGACY_MID_RESAMPLER: UInt = 0x00010719u
    const val LEGACY_MID_BASS_BOOST: UInt = 0x000108A1u
    const val LEGACY_MID_VIRTUALIZER: UInt = 0x000108A5u
    const val LEGACY_MID_REVERB: UInt = 0x000108AAu
    const val LEGACY_MID_POPLESS_EQ: UInt = 0x000108BAu
    const val LEGACY_MID_MBDRC_V2: UInt = 0x0001090Bu
    const val LEGACY_MID_SOFT_PAUSE: UInt = 0x00010910u
    const val LEGACY_MID_IIR_MBDRC: UInt = 0x00010943u
    const val LEGACY_MID_VOL_CTRL: UInt = 0x00010BFEu
    const val LEGACY_MID_IIR_MBDRC_PRE: UInt = 0x00010C02u
    const val LEGACY_MID_MBDRC: UInt = 0x00010C06u
    const val LEGACY_MID_PBE: UInt = 0x00010C2Au
    /** QACT 7.4 `AUDPROC_MODULE_ID_TX_MIC_GAIN_CTRL` — "AUDIO MIC GAIN". */
    const val LEGACY_MID_MIC_GAIN_CTRL: UInt = 0x00010C35u
    /** QACT 7.4 `AUDPROC_MODULE_ID_RX_CODEC_GAIN_CTRL` — "AUDIO RX CODEC GAIN" (deprecated module). */
    const val LEGACY_MID_RX_CODEC_GAIN_CTRL: UInt = 0x00010C37u
    const val LEGACY_MID_IIR_TUNING_FILTER: UInt = 0x00010C3Du
    const val LEGACY_MID_IIR_AUX: UInt = 0x00010C41u
    const val LEGACY_MID_VOICE_AIG: UInt = 0x00010F00u
    const val LEGACY_MID_FLUENCE_SM: UInt = 0x00010F31u
    const val LEGACY_MID_FLUENCE_DM: UInt = 0x00010F32u
    const val LEGACY_MID_FLUENCE_EF: UInt = 0x00010F33u
    const val LEGACY_MID_FLUENCE_BROADSIDE: UInt = 0x00010F34u
    const val LEGACY_MID_FLUENCE_TMIC: UInt = 0x00010F35u
    const val LEGACY_MID_FLUENCE_QMIC: UInt = 0x00010F36u
    const val LEGACY_MID_SOFT_VOL_MASTER: UInt = 0x000111D2u
    const val LEGACY_MID_SOFT_VOL_STEREO: UInt = 0x000111D3u
    /** Xiaomi `MMISOUND_SPK_FX` speaker-FX wrapper (OEM `0x1000A100`); empty config banks attenuate bass. */
    const val LEGACY_MID_MMISOUND_SPK_FX: UInt = 0x1000A100u

    const val LEGACY_PID_SP_ENABLE: UInt = 0x00010203u
    const val LEGACY_PID_SP_STATIC_CFG: UInt = 0x00010261u
    const val LEGACY_PID_SP_PILOT_MODE: UInt = 0x00010262u
    const val LEGACY_PID_SP_HPF_CFG: UInt = 0x00010263u
    const val LEGACY_PID_SP_EX_CFG: UInt = 0x00010264u
    const val LEGACY_PID_SP_TH_CFG: UInt = 0x00010265u
    const val LEGACY_PID_SP_ACM_CFG: UInt = 0x00010266u
    const val LEGACY_PID_MSIIR_ENABLE: UInt = 0x0001031Cu
    const val LEGACY_PID_MSIIR_PREGAIN: UInt = 0x0001031Du
    const val LEGACY_PID_MSIIR_CONFIG: UInt = 0x0001031Eu
    const val LEGACY_PID_AIG_ENABLE: UInt = 0x00010717u
    const val LEGACY_PID_AIG_CONFIG: UInt = 0x00010718u
    const val LEGACY_PID_BASS_BOOST_ENABLE: UInt = 0x000108A3u
    const val LEGACY_PID_VIRTUALIZER_ENABLE: UInt = 0x000108A9u
    const val LEGACY_PID_REVERB_ENABLE: UInt = 0x000108AFu
    const val LEGACY_PID_MBDRC_V2_CONFIG: UInt = 0x0001090Cu
    const val LEGACY_PID_MBDRC_V2_XOVER: UInt = 0x0001090Du
    /** QACT 7.4 `AUDPROC_PARAM_ID_DYNAMIC_RESAMPLER_MODE_CONFIG` (4 B) on `LEGACY_MID_RESAMPLER`. */
    const val LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG: UInt = 0x00010911u
    const val LEGACY_PID_IIR_MBDRC_ENABLE: UInt = 0x00010944u
    const val LEGACY_PID_IIR_MBDRC_CONFIG: UInt = 0x00010945u
    const val LEGACY_PID_IIR_MBDRC_XOVER: UInt = 0x00010946u
    const val LEGACY_PID_POPLESS_EQ_ENABLE: UInt = 0x000108BBu
    const val LEGACY_PID_POPLESS_EQ_CONFIG: UInt = 0x000108BCu
    const val LEGACY_PID_IIR_MBDRC_PRE_ENABLE: UInt = 0x00010C03u
    const val LEGACY_PID_IIR_MBDRC_PRE_PREGAIN: UInt = 0x00010C04u
    const val LEGACY_PID_IIR_MBDRC_PRE_CONFIG: UInt = 0x00010C05u
    const val LEGACY_PID_MBDRC_ENABLE: UInt = 0x00010C07u
    const val LEGACY_PID_MBDRC_CONFIG: UInt = 0x00010C08u
    const val LEGACY_PID_VOL_CTRL_SOFT_STEPPING: UInt = 0x00010C29u
    const val LEGACY_PID_PBE_ENABLE: UInt = 0x00010C2Bu
    /** QACT 7.4 `AUDPROC_PARAM_ID_TX_MIC_GAIN` — Q13 u16 gain + reserved u16. */
    const val LEGACY_PID_TX_MIC_GAIN: UInt = 0x00010C36u
    /** QACT 7.4 `AUDPROC_PARAM_ID_RX_CODEC_GAIN` — Q13 u16 gain + reserved u16. */
    const val LEGACY_PID_RX_CODEC_GAIN: UInt = 0x00010C38u
    const val LEGACY_PID_IIR_ENABLE: UInt = 0x00010C3Eu
    const val LEGACY_PID_IIR_PREGAIN: UInt = 0x00010C3Fu
    const val LEGACY_PID_IIR_CONFIG_PARAMS: UInt = 0x00010C40u
    const val LEGACY_PID_IIR_AUX_ENABLE: UInt = 0x00010C42u
    const val LEGACY_PID_IIR_AUX_PREGAIN: UInt = 0x00010C43u
    const val LEGACY_PID_IIR_AUX_CONFIG: UInt = 0x00010C44u
    const val LEGACY_PID_PBE_CONFIG: UInt = 0x00010C49u
    const val LEGACY_PID_VOICE_MOD_ENABLE: UInt = 0x00010E00u
    const val LEGACY_PID_VOICE_AIG_CONFIG: UInt = 0x00010E17u
    const val LEGACY_PID_STEREO_GAIN: UInt = 0x000111D4u
    const val LEGACY_PID_MASTER_GAIN: UInt = 0x000111D5u
    /** `MMISOUND_SPK_FX` main enable switch (4 B) on `LEGACY_MID_MMISOUND_SPK_FX`. */
    const val LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE: UInt = 0x1000A100u
    /** `MMISOUND_SPK_FX` secondary enable switch (4 B) on `LEGACY_MID_MMISOUND_SPK_FX`. */
    const val LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE: UInt = 0x1000A101u

    val DEFAULT_PAL_KEY_NAMES: Map<UInt, String> = AcdbSpfMetadataCatalog.PAL_KEY_NAMES + mapOf(
        KEY_DEVICE_MUTE to "DeviceMute",
        KEY_POPLESS_EQ_SWITCH to "PoplessEQ_Switch",
        KEY_BASS_BOOST_SWITCH to "BassBoost_Switch",
        KEY_MSPP_MODE to "MSPP_Mode",
        KEY_SPEAKER_ROTATION to "SpeakerRotation",
    )

    val DEFAULT_PAL_VALUE_NAMES: Map<UInt, Map<UInt, String>> = buildMap {
        putAll(AcdbSpfMetadataCatalog.PAL_VALUE_NAMES)
        fun mergeKey(key: UInt, extra: Map<UInt, String>) {
            put(key, (get(key) ?: emptyMap()) + extra)
        }
        mergeKey(
            KEY_DEVICE_PP_RX,
            mapOf(
                0xAC000001u to "Default",
                0xAC000002u to "Audio_MBDRC",
                0xAC000003u to "Voip_MBDRC",
                0xAC000004u to "HFP_Sink",
                0xAC000005u to "Voice_Default",
                0xAC000006u to "Ultrasound_Gen",
                0xAC000007u to "Voice_RVE",
                0xAC000008u to "HPCM",
                0xAC00000Bu to "Audio_MSPP",
                0xAC000080u to "Game",
                0xAC000081u to "Karaoke",
            ),
        )
        mergeKey(KEY_DEVICE_MUTE, mapOf(0x0u to "Unmuted", 0x1u to "Muted"))
        mergeKey(KEY_INSTANCE, mapOf(0x0u to "Instance_1", 0x1u to "Instance_2", 0x2u to "Instance_3"))
        mergeKey(KEY_POPLESS_EQ_SWITCH, mapOf(0x0u to "Off", 0x1u to "On"))
        mergeKey(KEY_PBE_SWITCH, mapOf(0x0u to "Off", 0x1u to "On"))
        mergeKey(KEY_BASS_BOOST_SWITCH, mapOf(0x0u to "Off", 0x1u to "On"))
        mergeKey(KEY_DYNAMIC_RANGE_SWITCH, mapOf(0x0u to "Off", 0x1u to "On"))
        mergeKey(KEY_VIRTUALIZER_SWITCH, mapOf(0x0u to "Off", 0x1u to "On"))
        mergeKey(KEY_MSPP_MODE, mapOf(0x0u to "Mode_0", 0x1u to "Mode_1", 0x2u to "Mode_2", 0x3u to "Mode_3"))
        mergeKey(KEY_SPEAKER_ROTATION, mapOf(0x0u to "Rot_0", 0x1u to "Rot_90", 0x2u to "Rot_180", 0x3u to "Rot_270"))
    }

    val SPF_MODULE_NAMES: Map<UInt, String> = AcdbSpfMetadataCatalog.SPF_MODULE_NAMES + mapOf(
        MID_SAL to "SAL_LIMITER",
        MID_MSIIR to "MSIIR_BIQUAD_EQ",
        MID_MFC to "MFC_CONVERTER",
        MID_PBE to "PBE_BASS",
        MID_AIG to "AIG_AUTO_GAIN",
        0x0700106Fu to "GAIN_EXT",
        MID_MSPP to "MSPP",
    )

    val SPF_PARAM_NAMES: Map<UInt, String> = AcdbSpfMetadataCatalog.SPF_PARAM_NAMES + mapOf(
        PID_SAL_INPUT_INFO to "PARAM_ID_SAL_INPUT_INFO",
        PID_PBE_CONFIG to "PARAM_ID_PBE_PARAMS",
        PID_AIG_CONFIG to "PARAM_ID_AIG_CONFIG",
        PID_GAIN_MODULE_GAIN to "PARAM_ID_GAIN_MODULE_GAIN",
        0x10013D11u to "PARAM_ID_AWINIC_SKTUNE_RX_ENABLE",
    )

    val DEFAULT_LEGACY_DEVICE_NAMES: Map<Int, String> = mapOf(
        4 to "SND_DEVICE_IN_HANDSET_MIC",
        7 to "SND_DEVICE_OUT_HANDSET",
        8 to "SND_DEVICE_IN_HEADSET_MIC",
        10 to "SND_DEVICE_OUT_HEADPHONES",
        11 to "SND_DEVICE_IN_SPEAKER_MIC",
        14 to "SND_DEVICE_OUT_SPEAKER_MONO",
        15 to "SND_DEVICE_OUT_SPEAKER",
        18 to "SND_DEVICE_OUT_VOICE_HANDSET",
        20 to "SND_DEVICE_OUT_BT_SCO",
        21 to "SND_DEVICE_IN_BT_SCO_MIC",
        22 to "SND_DEVICE_OUT_BT_A2DP",
        24 to "SND_DEVICE_OUT_HDMI",
        34 to "SND_DEVICE_OUT_VOICE_SPEAKER",
        41 to "SND_DEVICE_IN_HANDSET_DMIC",
        43 to "SND_DEVICE_IN_SPEAKER_DMIC",
        45 to "SND_DEVICE_OUT_USB_HEADSET",
        52 to "SND_DEVICE_OUT_VOICE_HEADPHONES",
        66 to "SND_DEVICE_OUT_BT_SCO",
        101 to "SND_DEVICE_OUT_VOICE_SPEAKER_PROTECTED",
        102 to "SND_DEVICE_IN_CAPTURE_VI_FEEDBACK",
        124 to "SND_DEVICE_OUT_SPEAKER_PROTECTED",
        134 to "SND_DEVICE_OUT_SPEAKER_PROTECTED_VBAT",
        150 to "SND_DEVICE_OUT_VOICE_SPEAKER_2_PROTECTED",
    )

    val DEFAULT_LEGACY_APP_TYPES: Map<Int, String> = mapOf(
        0x11130 to "APP_TYPE_GENERAL_PLAYBACK (69936)",
        0x11131 to "APP_TYPE_SYSTEM_SOUNDS (69937)",
        0x11132 to "APP_TYPE_LOW_LATENCY (69938)",
        0x11133 to "APP_TYPE_ULTRA_LOW_LATENCY (69939)",
        0x11134 to "APP_TYPE_OFFLOAD_HIFI (69940)",
        0x11135 to "APP_TYPE_GENERAL_RECORD (69941)",
        0x11136 to "APP_TYPE_VOICE_RECOGNITION (69942)",
        0x11137 to "APP_TYPE_VOIP (69943)",
        0x11138 to "APP_TYPE_HIFI_24BIT (69944)",
    )

    val LEGACY_MODULE_NAMES: Map<UInt, String> = mapOf(
        LEGACY_MID_FB_SPKR_PROT_RX to "AFE_FB_SPKR_PROT_RX",
        LEGACY_MID_MSIIR to "AUDPROC_MS_IIR_TUNING_FILTER",
        LEGACY_MID_AIG to "AUDPROC_AIG_AUTO_GAIN",
        LEGACY_MID_RESAMPLER to "AUDIO_HIGH_THD_RESAMPLER",
        LEGACY_MID_BASS_BOOST to "AUDPROC_BASS_BOOST",
        LEGACY_MID_VIRTUALIZER to "AUDPROC_VIRTUALIZER",
        LEGACY_MID_REVERB to "AUDPROC_REVERB",
        LEGACY_MID_POPLESS_EQ to "AUDPROC_POPLESS_EQUALIZER",
        LEGACY_MID_MBDRC_V2 to "AUDPROC_MBDRC_V2",
        LEGACY_MID_SOFT_PAUSE to "AUDPROC_SOFT_PAUSE",
        LEGACY_MID_IIR_MBDRC to "AUDPROC_IIR_MBDRC",
        LEGACY_MID_VOL_CTRL to "AUDPROC_VOL_CTRL",
        LEGACY_MID_IIR_MBDRC_PRE to "AUDPROC_IIR_PRE_MBDRC",
        LEGACY_MID_MBDRC to "AUDPROC_MBDRC",
        LEGACY_MID_PBE to "AUDPROC_PBE_BASS",
        LEGACY_MID_MIC_GAIN_CTRL to "AUDIO_MIC_GAIN",
        LEGACY_MID_RX_CODEC_GAIN_CTRL to "AUDIO_RX_CODEC_GAIN",
        LEGACY_MID_IIR_TUNING_FILTER to "AUDPROC_IIR_TUNING_FILTER",
        LEGACY_MID_IIR_AUX to "AUDPROC_IIR_AUX_FILTER",
        LEGACY_MID_VOICE_AIG to "VOICE_AIG_AUTO_GAIN",
        LEGACY_MID_FLUENCE_SM to "VOICE_FLUENCE_SM_ECNS",
        LEGACY_MID_FLUENCE_DM to "VOICE_FLUENCE_DM_ECNS",
        LEGACY_MID_FLUENCE_EF to "VOICE_FLUENCE_EF_ECNS",
        LEGACY_MID_FLUENCE_BROADSIDE to "VOICE_FLUENCE_BROADSIDE_ECNS",
        LEGACY_MID_FLUENCE_TMIC to "VOICE_FLUENCE_TMIC_ECNS",
        LEGACY_MID_FLUENCE_QMIC to "VOICE_FLUENCE_QMIC_ECNS",
        LEGACY_MID_SOFT_VOL_MASTER to "AUDPROC_SOFT_VOL_MASTER",
        LEGACY_MID_SOFT_VOL_STEREO to "AUDPROC_SOFT_VOL_STEREO",
        0x0001090Du to "AFE_HW_MAD",
        0x0001023Bu to "AFE_SPKR_PROT_FB_VI",
        LEGACY_MID_MMISOUND_SPK_FX to "XIAOMI_MISOUND",
        0x1000FF50u to "TI_TAS25XX_SMARTPA_RX",
        0x1000FF51u to "TI_TAS25XX_SMARTPA_TX",
    )

    val LEGACY_PARAM_NAMES: Map<UInt, String> = mapOf(
        LEGACY_PID_SP_ENABLE to "AFE_PARAM_SP_V2_ENABLE",
        LEGACY_PID_SP_STATIC_CFG to "AFE_PARAM_SP_V2_STATIC_CFG",
        LEGACY_PID_SP_PILOT_MODE to "AFE_PARAM_SP_V2_PILOT_MODE",
        LEGACY_PID_SP_HPF_CFG to "AFE_PARAM_SP_V2_HPF_CFG",
        LEGACY_PID_SP_EX_CFG to "AFE_PARAM_SP_V2_EXCURSION_CFG",
        LEGACY_PID_SP_TH_CFG to "AFE_PARAM_SP_V2_THERMAL_CFG",
        LEGACY_PID_SP_ACM_CFG to "AFE_PARAM_SP_V2_ACM_CFG",
        LEGACY_PID_MSIIR_ENABLE to "AUDPROC_PARAM_MSIIR_ENABLE",
        LEGACY_PID_MSIIR_PREGAIN to "AUDPROC_PARAM_MSIIR_PREGAIN",
        LEGACY_PID_MSIIR_CONFIG to "AUDPROC_PARAM_MSIIR_CONFIG",
        LEGACY_PID_AIG_ENABLE to "AUDPROC_PARAM_AIG_ENABLE",
        LEGACY_PID_AIG_CONFIG to "AUDPROC_PARAM_AIG_CONFIG",
        LEGACY_PID_BASS_BOOST_ENABLE to "AUDPROC_PARAM_BASS_BOOST_ENABLE",
        LEGACY_PID_VIRTUALIZER_ENABLE to "AUDPROC_PARAM_VIRTUALIZER_ENABLE",
        LEGACY_PID_REVERB_ENABLE to "AUDPROC_PARAM_REVERB_ENABLE",
        LEGACY_PID_MBDRC_V2_CONFIG to "AUDPROC_PARAM_MBDRC_V2_CONFIG",
        LEGACY_PID_MBDRC_V2_XOVER to "AUDPROC_PARAM_MBDRC_V2_XOVER",
        LEGACY_PID_DYNAMIC_RESAMPLER_MODE_CONFIG to "AUDPROC_PARAM_DYNAMIC_RESAMPLER_MODE_CONFIG",
        LEGACY_PID_IIR_MBDRC_ENABLE to "AUDPROC_PARAM_IIR_MBDRC_ENABLE",
        LEGACY_PID_IIR_MBDRC_CONFIG to "AUDPROC_PARAM_IIR_MBDRC_CONFIG",
        LEGACY_PID_IIR_MBDRC_XOVER to "AUDPROC_PARAM_IIR_MBDRC_XOVER",
        LEGACY_PID_POPLESS_EQ_ENABLE to "AUDPROC_PARAM_EQ_ENABLE",
        LEGACY_PID_POPLESS_EQ_CONFIG to "AUDPROC_PARAM_EQ_CONFIG",
        LEGACY_PID_IIR_MBDRC_PRE_ENABLE to "AUDPROC_PARAM_IIR_PRE_ENABLE",
        LEGACY_PID_IIR_MBDRC_PRE_PREGAIN to "AUDPROC_PARAM_IIR_PRE_PREGAIN",
        LEGACY_PID_IIR_MBDRC_PRE_CONFIG to "AUDPROC_PARAM_IIR_PRE_CONFIG",
        LEGACY_PID_MBDRC_ENABLE to "AUDPROC_PARAM_MBDRC_ENABLE",
        LEGACY_PID_MBDRC_CONFIG to "AUDPROC_PARAM_MBDRC_CONFIG",
        LEGACY_PID_VOL_CTRL_SOFT_STEPPING to "AUDPROC_PARAM_VOL_SOFT_STEPPING",
        LEGACY_PID_PBE_ENABLE to "AUDPROC_PARAM_PBE_ENABLE",
        LEGACY_PID_TX_MIC_GAIN to "AUDPROC_PARAM_TX_MIC_GAIN",
        LEGACY_PID_RX_CODEC_GAIN to "AUDPROC_PARAM_RX_CODEC_GAIN",
        LEGACY_PID_IIR_ENABLE to "AUDPROC_PARAM_IIR_ENABLE",
        LEGACY_PID_IIR_PREGAIN to "AUDPROC_PARAM_IIR_PREGAIN",
        LEGACY_PID_IIR_CONFIG_PARAMS to "AUDPROC_PARAM_IIR_CONFIG_PARAMS",
        LEGACY_PID_IIR_AUX_ENABLE to "AUDPROC_PARAM_IIR_AUX_ENABLE",
        LEGACY_PID_IIR_AUX_PREGAIN to "AUDPROC_PARAM_IIR_AUX_PREGAIN",
        LEGACY_PID_IIR_AUX_CONFIG to "AUDPROC_PARAM_IIR_AUX_CONFIG",
        LEGACY_PID_PBE_CONFIG to "AUDPROC_PARAM_PBE_CONFIG",
        LEGACY_PID_VOICE_MOD_ENABLE to "VOICE_PARAM_MOD_ENABLE",
        LEGACY_PID_VOICE_AIG_CONFIG to "VOICE_PARAM_AIG_CONFIG",
        LEGACY_PID_MMISOUND_SPK_MAIN_ENABLE to "MMISOUND_PARAM_SPK_MAIN_ENABLE",
        LEGACY_PID_MMISOUND_SPK_CFG1_ENABLE to "MMISOUND_PARAM_SPK_CFG1_ENABLE",
        LEGACY_PID_STEREO_GAIN to "AUDPROC_PARAM_STEREO_GAIN",
        LEGACY_PID_MASTER_GAIN to "AUDPROC_PARAM_MASTER_GAIN",
    )

    fun resolveSpfModuleName(moduleId: UInt): String =
        SPF_MODULE_NAMES[moduleId]
            ?: if (isVendorCustomModule(moduleId)) "VENDOR_MOD_0x${moduleId.toString(16)}"
            else "SPF_MOD_0x${moduleId.toString(16)}"

    fun resolveSpfParamName(paramId: UInt): String =
        SPF_PARAM_NAMES[paramId] ?: "PID_0x${paramId.toString(16)}"

    fun isVendorCustomModule(moduleId: UInt): Boolean {
        val topByte = (moduleId shr 24) and 0xFFu
        return topByte != 0x07u && moduleId > 0xFFFFu
    }

    /**
     * Identifies screen rotation / speaker orientation calibration keys (e.g. OPlus `0xEF000000`
     * `OplusSpeakerProtection::SetOrientationCal` `0°/90°/180°/270°`) so 1-tap OEM profile cloning
     * never overwrites landscape L/R channel swap matrices with portrait calibration.
     */
    fun isOrientationOrRotationKey(keyId: UInt, resolvedKeyName: String = ""): Boolean {
        if (keyId == KEY_SPEAKER_ROTATION) return true
        val low = (resolvedKeyName.ifEmpty { DEFAULT_PAL_KEY_NAMES[keyId].orEmpty() }).lowercase()
        return low.contains("rotat") || low.contains("orient")
    }

    fun resolveLegacyModuleName(moduleId: UInt): String =
        LEGACY_MODULE_NAMES[moduleId] ?: "QDSP_MOD_0x${moduleId.toString(16)}"

    fun resolveLegacyParamName(paramId: UInt): String =
        LEGACY_PARAM_NAMES[paramId] ?: "QDSP_PID_0x${paramId.toString(16)}"

    fun cleanGalsDisplayAlias(rawAlias: String): String {
        val pipeIdx = rawAlias.indexOf('|')
        val body = if (pipeIdx >= 0) rawAlias.substring(pipeIdx + 1) else rawAlias
        return body.trim()
    }

    fun synthesizeGraphAlias(gkv: List<AcdbKeyVal>, dict: AcdbExternalDictionary): String {
        if (gkv.isEmpty()) return "EmptyGraph"
        return gkv.joinToString("_") { kv ->
            val kName = dict.resolveKeyName(kv.keyId)
            val vName = dict.resolveValueName(kv.keyId, kv.valueId)
            if (vName.startsWith(kName, ignoreCase = true)) vName else "${kName}_$vName"
        }
    }

    val PLAYBACK_OUTPUT_TRACTS: Set<AcdbTractCategory> = setOf(
        AcdbTractCategory.SPEAKER,
        AcdbTractCategory.HEADPHONES,
        AcdbTractCategory.BLUETOOTH,
        AcdbTractCategory.USB,
        AcdbTractCategory.HDMI,
    )

    data class AudioReachSubgraphPartition(
        val allSubgraphsByCategory: Map<AcdbTractCategory, Set<UInt>>,
        val cleanRxSubgraphsByCategory: Map<AcdbTractCategory, Set<UInt>>,
        val exclusiveDeviceSubgraphsByCategory: Map<AcdbTractCategory, Set<UInt>>,
        val sharedStreamSubgraphs: Set<UInt>,
        val cleanGraphCountByCategoryAndSubgraph: Map<Pair<AcdbTractCategory, UInt>, Int>,
    )

    fun isCleanPlaybackRxGraph(graph: AudioReachGraphDef): Boolean {
        val gkv = graph.gkv
        val hasTxKey = gkv.any {
            it.keyId == KEY_DEVICE_TX || it.keyId == KEY_STREAM_TX || it.keyId == KEY_DEVICE_PP_TX
        }
        if (hasTxKey) return false
        val streamRx = gkv.firstOrNull { it.keyId == KEY_STREAM_RX }?.valueId
        if (streamRx == 0xA1000003u) return false // PCM_Rx_Loopback (EC reference)
        val low = graph.displayAlias.lowercase()
        if (low.contains("devicetx") || low.contains("streamtx") || low.contains("devicepp_tx") ||
            low.contains("rx_loopback") || low.contains("vi_tx")
        ) {
            return false
        }
        return true
    }

    fun partitionAudioReachSubgraphs(db: AudioReachDatabase): AudioReachSubgraphPartition {
        val allByCat = HashMap<AcdbTractCategory, LinkedHashSet<UInt>>()
        val cleanByCat = HashMap<AcdbTractCategory, LinkedHashSet<UInt>>()
        val freqMap = HashMap<Pair<AcdbTractCategory, UInt>, Int>()
        val pureStreamOnlySgs = LinkedHashSet<UInt>()

        for (g in db.graphs) {
            allByCat.getOrPut(g.tractCategory) { LinkedHashSet() }.addAll(g.subgraphIds)
            if (isCleanPlaybackRxGraph(g)) {
                cleanByCat.getOrPut(g.tractCategory) { LinkedHashSet() }.addAll(g.subgraphIds)
                for (sgId in g.subgraphIds) {
                    val key = g.tractCategory to sgId
                    freqMap[key] = (freqMap[key] ?: 0) + 1
                }
                val hasStreamKey = g.gkv.any { it.keyId == KEY_STREAM_RX || it.keyId == KEY_STREAM_PP_RX }
                val hasDeviceKey = g.gkv.any { it.keyId == KEY_DEVICE_RX || it.keyId == KEY_DEVICE_PP_RX }
                if (hasStreamKey && !hasDeviceKey) {
                    pureStreamOnlySgs.addAll(g.subgraphIds)
                }
            }
        }

        val allKnownSgIds = LinkedHashSet<UInt>()
        allKnownSgIds.addAll(db.subgraphs.keys)
        db.graphs.forEach { allKnownSgIds.addAll(it.subgraphIds) }

        val sharedStream = LinkedHashSet<UInt>()
        val exclusiveByCat = HashMap<AcdbTractCategory, LinkedHashSet<UInt>>()

        for (sgId in allKnownSgIds) {
            val playbackOwners = PLAYBACK_OUTPUT_TRACTS.filter { cat ->
                cleanByCat[cat]?.contains(sgId) == true
            }
            when {
                playbackOwners.size >= 2 -> {
                    sharedStream += sgId
                }

                playbackOwners.size == 1 -> {
                    if (sgId in pureStreamOnlySgs) {
                        sharedStream += sgId
                    } else {
                        exclusiveByCat.getOrPut(playbackOwners.single()) { LinkedHashSet() }.add(sgId)
                    }
                }

                sgId in pureStreamOnlySgs -> {
                    sharedStream += sgId
                }
            }
        }

        // For non-playback categories (e.g. HANDSET_VOICE, CAPTURE_MIC), populate exclusiveByCat
        // minus sharedStream and playback-exclusive DevicePP subgraphs so mic/voice tweaks never
        // mutate media playback output graphs.
        val playbackExclusiveSgs = PLAYBACK_OUTPUT_TRACTS.flatMapTo(HashSet()) { cat ->
            exclusiveByCat[cat].orEmpty()
        }
        for ((cat, sgs) in allByCat) {
            if (cat !in PLAYBACK_OUTPUT_TRACTS) {
                val filtered = LinkedHashSet<UInt>()
                for (sg in sgs) {
                    if (sg !in sharedStream && sg !in playbackExclusiveSgs) filtered += sg
                }
                exclusiveByCat[cat] = filtered
            }
        }

        return AudioReachSubgraphPartition(
            allSubgraphsByCategory = allByCat,
            cleanRxSubgraphsByCategory = cleanByCat,
            exclusiveDeviceSubgraphsByCategory = exclusiveByCat,
            sharedStreamSubgraphs = sharedStream,
            cleanGraphCountByCategoryAndSubgraph = freqMap,
        )
    }

    fun classifyAudioReachGraph(gkv: List<AcdbKeyVal>, displayAlias: String): AcdbTractCategory {
        val lower = displayAlias.lowercase()
        val devRx = gkv.firstOrNull { it.keyId == KEY_DEVICE_RX }?.valueId
        val devTx = gkv.firstOrNull { it.keyId == KEY_DEVICE_TX }?.valueId
        val streamRx = gkv.firstOrNull { it.keyId == KEY_STREAM_RX }?.valueId
        val devPpRx = gkv.firstOrNull { it.keyId == KEY_DEVICE_PP_RX }?.valueId
        val hasTxSide = devTx != null ||
            gkv.any { it.keyId == KEY_STREAM_TX || it.keyId == KEY_DEVICE_PP_TX } ||
            lower.contains("devicetx") ||
            lower.contains("streamtx") ||
            lower.contains("devicepp_tx")

        if (devRx == 0xA200000Au || devRx == 0xA200000Bu || devTx == 0xA300000Bu ||
            devPpRx == 0xAC000006u || lower.contains("ultrasound")
        ) {
            return AcdbTractCategory.ULTRASOUND
        }
        if (devRx == 0xA2000009u || streamRx == 0xA1000015u || devTx == 0xA300000Cu || lower.contains("haptic")) {
            return AcdbTractCategory.HAPTICS
        }
        if (devTx == 0xA3000009u || lower.contains("vi_tx") || lower.contains("spkr_prot")) {
            return AcdbTractCategory.SPEAKER_FEEDBACK_VI
        }
        if (streamRx == 0xA1000005u || streamRx == 0xA100000Cu || streamRx == 0xA100000Du ||
            streamRx == 0xA1000010u || streamRx == 0xA1000016u ||
            streamRx == 0xA1000017u || devRx == 0xA2000004u ||
            lower.contains("voice_call") || lower.contains("voip") || lower.contains("handset") ||
            lower.contains("hfp_rx") || lower.contains("hfp_tx")
        ) {
            if (hasTxSide && streamRx == null) return AcdbTractCategory.CAPTURE_MIC
            return AcdbTractCategory.HANDSET_VOICE
        }
        // Any remaining graph carrying TX / Mic / EC-ref keys (including DeviceRX=Speaker + DeviceTX=Speaker_Mic
        // or PCM_Rx_Loopback + DeviceTX) is a capture / EC-NS / SVA graph, never media playback.
        if (hasTxSide) {
            return AcdbTractCategory.CAPTURE_MIC
        }
        // Standalone PCM_Rx_Loopback without DeviceTX is an internal EC reference loopback, not media playback.
        if (streamRx == 0xA1000003u || lower.contains("rx_loopback")) {
            return AcdbTractCategory.OTHER
        }
        when (devRx) {
            0xA2000001u -> return AcdbTractCategory.SPEAKER
            0xA2000002u -> return AcdbTractCategory.HEADPHONES
            0xA2000003u -> return AcdbTractCategory.BLUETOOTH
            0xA2000005u -> return AcdbTractCategory.USB
            0xA2000006u -> return AcdbTractCategory.HDMI
        }
        if (lower.contains("_mic") || lower.contains("capture") || lower.contains("record")) {
            return AcdbTractCategory.CAPTURE_MIC
        }
        return when {
            lower.contains("speaker") -> AcdbTractCategory.SPEAKER
            lower.contains("usb") -> AcdbTractCategory.USB
            lower.contains("bt_rx") || lower.contains("bluetooth") || lower.contains("a2dp") -> AcdbTractCategory.BLUETOOTH
            lower.contains("hdmi") -> AcdbTractCategory.HDMI
            lower.contains("headphone") || lower.contains("headset") -> AcdbTractCategory.HEADPHONES
            else -> AcdbTractCategory.OTHER
        }
    }

    fun classifyLegacyDevice(deviceName: String, fileCategory: String): AcdbTractCategory {
        val low = (deviceName + " " + fileCategory).lowercase()
        val devLow = deviceName.lowercase()
        return when {
            low.contains("vi_feedback") || low.contains("spkr_calib") -> AcdbTractCategory.SPEAKER_FEEDBACK_VI
            low.contains("ultrasound") -> AcdbTractCategory.ULTRASOUND
            low.contains("haptic") -> AcdbTractCategory.HAPTICS
            low.contains("_in_") || low.contains("_mic") || low.contains("capture") -> AcdbTractCategory.CAPTURE_MIC
            // Speakerphone routes (voice call played on the main loudspeaker, e.g. dev 34
            // VOICE_SPEAKER, dev 101 VOICE_SPEAKER_PROTECTED, dev 150 VOICE_SPEAKER_2_PROTECTED/_VBAT)
            // belong to the SPEAKER tract so SP/HPF recipes also cover loudspeaker calls.
            // Checked against deviceName ONLY: fileCategory ("Speaker") is concatenated into
            // `low` and would otherwise capture plain voice devices inside Speaker files.
            devLow.contains("voice_") && devLow.contains("speaker") -> AcdbTractCategory.SPEAKER
            low.contains("voice_") || low.contains("handset") -> AcdbTractCategory.HANDSET_VOICE
            low.contains("speaker_and_") -> AcdbTractCategory.SPEAKER
            low.contains("usb") -> AcdbTractCategory.USB
            low.contains("bt_") || low.contains("bluetooth") || low.contains("a2dp") -> AcdbTractCategory.BLUETOOTH
            low.contains("hdmi") -> AcdbTractCategory.HDMI
            low.contains("headphone") || low.contains("headset") -> AcdbTractCategory.HEADPHONES
            low.contains("speaker") -> AcdbTractCategory.SPEAKER
            low.contains("global") -> AcdbTractCategory.GLOBAL_SYSTEM
            else -> AcdbTractCategory.OTHER
        }
    }

    private val KEY_TAG_REGEX = Regex(
        """<KEY\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bid\s*=\s*["'](0x[0-9a-fA-F]+|\d+)["'][^>]*>(.*?)</KEY>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val KEY_TAG_ALT_REGEX = Regex(
        """<KEY\b[^>]*\bid\s*=\s*["'](0x[0-9a-fA-F]+|\d+)["'][^>]*\bname\s*=\s*["']([^"']+)["'][^>]*>(.*?)</KEY>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val VALUE_VAL_NAME_REGEX = Regex(
        """<VALUE\b[^>]*\bval\s*=\s*["'](0x[0-9a-fA-F]+|\d+)["'][^>]*\bname\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val VALUE_NAME_VAL_REGEX = Regex(
        """<VALUE\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bval\s*=\s*["'](0x[0-9a-fA-F]+|\d+)["']""",
        RegexOption.IGNORE_CASE,
    )

    fun parseKvh2Xml(xml: String): AcdbExternalDictionary {
        if (xml.isBlank()) return AcdbExternalDictionary()
        val keyNames = LinkedHashMap<UInt, String>()
        val valueNames = LinkedHashMap<UInt, MutableMap<UInt, String>>()
        val flatValues = LinkedHashMap<UInt, String>()

        fun processKeyBlock(kName: String, kIdStr: String, body: String) {
            val kId = parseFlexibleUInt(kIdStr) ?: return
            keyNames.putIfAbsent(kId, kName.trim())
            val map = valueNames.getOrPut(kId) { LinkedHashMap() }
            for (m in VALUE_VAL_NAME_REGEX.findAll(body)) {
                val vId = parseFlexibleUInt(m.groupValues[1]) ?: continue
                val vName = m.groupValues[2].trim()
                if (vName.isNotEmpty()) {
                    map.putIfAbsent(vId, vName)
                    if (vId > 0xFFFFu) flatValues.putIfAbsent(vId, vName)
                }
            }
            for (m in VALUE_NAME_VAL_REGEX.findAll(body)) {
                val vName = m.groupValues[1].trim()
                val vId = parseFlexibleUInt(m.groupValues[2]) ?: continue
                if (vName.isNotEmpty()) {
                    map.putIfAbsent(vId, vName)
                    if (vId > 0xFFFFu) flatValues.putIfAbsent(vId, vName)
                }
            }
        }

        for (m in KEY_TAG_REGEX.findAll(xml)) {
            processKeyBlock(m.groupValues[1], m.groupValues[2], m.groupValues[3])
        }
        for (m in KEY_TAG_ALT_REGEX.findAll(xml)) {
            processKeyBlock(m.groupValues[2], m.groupValues[1], m.groupValues[3])
        }
        return AcdbExternalDictionary(keyNames, valueNames, flatValues)
    }

    private val USECASE_KV_LINE_REGEX = Regex(
        """<(?:graph_kv|cal_kv|kv)\b[^>]*\bkey\s*=\s*["'](0x[0-9a-fA-F]+|\d+)["'][^>]*\bvalue\s*=\s*["'](0x[0-9a-fA-F]+|\d+)["'][^>]*/?>\s*(?:<!--\s*([^-]+?)\s*-->)?""",
        RegexOption.IGNORE_CASE,
    )
    private val NAMED_CUSTOM_CONFIG_REGEX = Regex(
        """<custom-config\b[^>]*\bkey\s*=\s*["']([^"']+)["'][^>]*>(.*?)</custom-config>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val NAMED_USECASE_BLOCK_REGEX = Regex(
        """<(?:usecase|mode|config|profile)\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*>(.*?)</(?:usecase|mode|config|profile)>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val VENDOR_SCENARIO_PREFIX_REGEX = Regex(
        """^(?:aw_|awinic_|spkr_|speaker_|mode_|scene_|prof_|profile_|cal_|ckv_)""",
        RegexOption.IGNORE_CASE,
    )

    fun parseUsecaseKvManagerXml(xml: String): AcdbExternalDictionary {
        if (xml.isBlank()) return AcdbExternalDictionary()
        val valueNames = LinkedHashMap<UInt, MutableMap<UInt, String>>()
        val flatValues = LinkedHashMap<UInt, String>()
        for (m in USECASE_KV_LINE_REGEX.findAll(xml)) {
            val kId = parseFlexibleUInt(m.groupValues[1]) ?: continue
            val vId = parseFlexibleUInt(m.groupValues[2]) ?: continue
            val comment = m.groupValues[3].trim()
            if (comment.isNotEmpty() && comment.length <= 64) {
                val cleanLabel = comment.substringAfter('-').trim().ifEmpty { comment }
                valueNames.getOrPut(kId) { LinkedHashMap() }.putIfAbsent(vId, cleanLabel)
                if (vId > 0xFFFFu) flatValues.putIfAbsent(vId, cleanLabel)
            }
        }
        fun processNamedBlocks(regex: Regex) {
            for (block in regex.findAll(xml)) {
                val rawName = block.groupValues[1].trim()
                if (rawName.isEmpty() || rawName.length > 64) continue
                val body = block.groupValues[2]
                for (kv in USECASE_KV_LINE_REGEX.findAll(body)) {
                    val kId = parseFlexibleUInt(kv.groupValues[1]) ?: continue
                    val vId = parseFlexibleUInt(kv.groupValues[2]) ?: continue
                    if (kId < 0xC0000000u && kId in DEFAULT_PAL_KEY_NAMES) continue
                    valueNames.getOrPut(kId) { LinkedHashMap() }.putIfAbsent(vId, rawName)
                }
            }
        }
        processNamedBlocks(NAMED_CUSTOM_CONFIG_REGEX)
        processNamedBlocks(NAMED_USECASE_BLOCK_REGEX)
        return AcdbExternalDictionary(valueNames = valueNames, flatValueNames = flatValues)
    }

    fun normalizeVendorScenarioName(rawName: String): Pair<String, Boolean> {
        val clean = rawName.trim()
        if (clean.isEmpty()) return "default" to false
        val low = clean.lowercase()
        if (low.contains("mmi") || low.contains("factory") || low.contains("cali")) {
            return if (low.contains("receiver") || low.contains("handset") || low.contains("earpiece")) {
                "mmi_receiver" to true
            } else {
                "mmi_playback" to true
            }
        }
        return when {
            low.contains("voip") || low.contains("comm") -> "voip" to false
            low.contains("ring") -> "ringtone" to false
            low.contains("voice") || low.contains("incall") || low.contains("call") -> "voice" to false
            low.contains("movie") || low.contains("video") || low.contains("cinema") -> "movie" to false
            low.contains("game") || low.contains("gaming") -> "game" to false
            low.contains("music") || low.contains("media") || low.contains("playback") ||
                low.contains("normal") || low.contains("default") -> "media" to false
            low.contains("receiver") || low.contains("handset") || low.contains("earpiece") -> "receiver" to false
            low.contains("safe") -> "speaker_safe" to false
            low.contains("reverse") -> "speaker_reverse" to false
            low.contains("protect") -> "speaker_protected" to false
            else -> {
                val stripped = clean.replace(VENDOR_SCENARIO_PREFIX_REGEX, "")
                    .ifBlank { clean }
                    .replace('_', ' ')
                    .replace('-', ' ')
                    .trim()
                val pretty = stripped.split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
                    .joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercaseChar() } }
                pretty to false
            }
        }
    }

    private val ACDB_IDS_BLOCK_REGEX = Regex(
        """<acdb_ids>(.*?)</acdb_ids>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val DEVICE_ACDB_ID_REGEX = Regex(
        """<device\b[^>]*\bname\s*=\s*["']([^"']+)["'][^>]*\bacdb_id\s*=\s*["'](-?\d+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val PARAM_ACDB_ID_REGEX = Regex(
        """<param\b[^>]*\b([A-Za-z0-9_]+)\s*=\s*["'](-?\d+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val APP_TYPE_ENTRY_REGEX = Regex(
        """<app\b[^>]*/>""",
        RegexOption.IGNORE_CASE,
    )
    private val XML_ATTR_REGEX = Regex("""([A-Za-z0-9_]+)\s*=\s*["']([^"']+)["']""")

    fun parseLegacyPlatformInfoXml(xml: String): LegacyPlatformDictionary {
        if (xml.isBlank()) return LegacyPlatformDictionary()
        val devMap = LinkedHashMap<Int, String>()
        val namesById = LinkedHashMap<Int, LinkedHashSet<String>>()
        val appMap = LinkedHashMap<Int, String>()
        val allMappings = LinkedHashMap<String, Int>()
        val micCounts = mutableListOf<Int>()

        for (block in ACDB_IDS_BLOCK_REGEX.findAll(xml)) {
            val inner = block.groupValues[1]
            for (m in DEVICE_ACDB_ID_REGEX.findAll(inner)) {
                val name = m.groupValues[1].trim()
                val id = m.groupValues[2].toIntOrNull() ?: continue
                if (id >= 0 && name.isNotEmpty()) {
                    namesById.getOrPut(id) { LinkedHashSet() }.add(name)
                    allMappings.putIfAbsent(name, id)
                }
            }
            for (m in PARAM_ACDB_ID_REGEX.findAll(inner)) {
                val name = m.groupValues[1].trim()
                val id = m.groupValues[2].toIntOrNull() ?: continue
                if (id >= 0 && name.isNotEmpty()) {
                    namesById.getOrPut(id) { LinkedHashSet() }.add(name)
                    allMappings.putIfAbsent(name, id)
                }
            }
        }
        for ((id, names) in namesById) {
            val canonical = DEFAULT_LEGACY_DEVICE_NAMES[id]
            val cats = names.mapTo(HashSet()) { classifyLegacyDevice(it, "") }
            val canonicalMatchesXml = canonical != null && classifyLegacyDevice(canonical, "") in cats
            devMap[id] = if (canonicalMatchesXml && cats.size > 1) canonical else names.first()
        }

        for (m in APP_TYPE_ENTRY_REGEX.findAll(xml)) {
            val attrs = XML_ATTR_REGEX.findAll(m.value).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
            val idStr = attrs["id"] ?: continue
            val id = parseFlexibleUInt(idStr)?.toInt() ?: continue
            val mode = attrs["mode"].orEmpty()
            val uc = attrs["uc_type"].orEmpty()
            val bw = attrs["bit_width"].orEmpty()
            val rate = attrs["max_rate"].orEmpty()
            val label = listOfNotNull(
                uc.takeIf { it.isNotEmpty() },
                mode.takeIf { it.isNotEmpty() },
                bw.takeIf { it.isNotEmpty() }?.let { "${it}bit" },
                rate.takeIf { it.isNotEmpty() }?.let { "${it}Hz" },
            ).joinToString("_").ifEmpty { "APP_$id" }
            appMap.putIfAbsent(id, "$label ($id)")
        }

        val micCountParamRegex = Regex(
            """<param\b[^>]*\bkey\s*=\s*["'](?:input_mic_max_count|oplus_mic_count)["'][^>]*\bvalue\s*=\s*["'](\d+)["'][^>]*/?>""",
            RegexOption.IGNORE_CASE,
        )
        for (m in micCountParamRegex.findAll(xml)) {
            val v = m.groupValues[1].toIntOrNull()
            if (v != null && v in 1..8) micCounts += v
        }

        return LegacyPlatformDictionary(devMap, appMap, allMappings, micCounts.minOrNull())
    }

    internal fun parseFlexibleUInt(raw: String): UInt? {
        val clean = raw.trim()
        return if (clean.startsWith("0x", ignoreCase = true)) {
            clean.substring(2).toUIntOrNull(16)
        } else {
            clean.toUIntOrNull(10)
        }
    }
}
