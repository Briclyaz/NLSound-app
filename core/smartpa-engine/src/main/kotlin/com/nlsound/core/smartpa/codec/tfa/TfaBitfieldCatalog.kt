package com.nlsound.core.smartpa.codec.tfa

import com.nlsound.core.smartpa.model.AmpCapabilityCategory

data class TfaBitfieldMeta(
    val fieldCode: Int,
    val shortName: String,
    val friendlyTitle: String,
    val category: AmpCapabilityCategory,
    val detailOnly: Boolean = false,
    val enumLabels: Map<Int, String> = emptyMap(),
    val unit: String = "",
)

object TfaBitfieldCatalog {

    private val entries: Map<Int, TfaBitfieldMeta> = listOf(
        // TDMSPKG (Analog Speaker Gain)
        TfaBitfieldMeta(
            fieldCode = 0x5F63, // 9873/75/78
            shortName = "TDMSPKG",
            friendlyTitle = "Analog Speaker Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x6163, // 9874/72
            shortName = "TDMSPKG",
            friendlyTitle = "Analog Speaker Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5743, // 9894
            shortName = "TDMSPKG",
            friendlyTitle = "Analog Speaker Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5F54, // 986x/67
            shortName = "TDMSPKG",
            friendlyTitle = "Analog Speaker Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        // TDMDCG (TDM Digital Gain) — note: 0x6123 collides with TDMSPKG on TFA9912
        TfaBitfieldMeta(
            fieldCode = 0x6123, // 9874/72 (9912 handled in lookup())
            shortName = "TDMDCG",
            friendlyTitle = "TDM Digital Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5F23, // 9878
            shortName = "TDMDCG",
            friendlyTitle = "TDM Digital Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5703, // 9894
            shortName = "TDMDCG",
            friendlyTitle = "TDM Digital Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        // AMPGAIN (Amplifier Gain)
        TfaBitfieldMeta(
            fieldCode = 0x5257, // 9872..9878/986x/9912
            shortName = "AMPGAIN",
            friendlyTitle = "Amplifier Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5287, // 9894
            shortName = "AMPGAIN",
            friendlyTitle = "Amplifier Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        // VOL (Digital Volume)
        TfaBitfieldMeta(
            fieldCode = 0x0687, // 9896
            shortName = "VOL",
            friendlyTitle = "Digital Volume",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5187, // 9894/9912
            shortName = "VOL",
            friendlyTitle = "Digital Volume",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        // HPFBYP (Bypass Hardware HPF)
        TfaBitfieldMeta(
            fieldCode = 0x5150, // 9872..9878/986x/9912
            shortName = "HPFBYP",
            friendlyTitle = "Bypass Hardware HPF",
            category = AmpCapabilityCategory.EQ_AND_FILTERS,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x00D0, // 9894
            shortName = "HPFBYP",
            friendlyTitle = "Bypass Hardware HPF",
            category = AmpCapabilityCategory.EQ_AND_FILTERS,
        ),
        // DCVOS (Boost Voltage 2nd stage)
        TfaBitfieldMeta(
            fieldCode = 0x7695,
            shortName = "DCVOS",
            friendlyTitle = "Boost Voltage (2nd stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7687, // 9875/986x/67
            shortName = "DCVOS",
            friendlyTitle = "Boost Voltage (2nd stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7065, // 9894
            shortName = "DCVOS",
            friendlyTitle = "Boost Voltage (2nd stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7002, // 9872
            shortName = "DCVOS",
            friendlyTitle = "Boost Voltage (2nd stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        // DCVOF (Boost Voltage 1st stage)
        TfaBitfieldMeta(
            fieldCode = 0x7635,
            shortName = "DCVOF",
            friendlyTitle = "Boost Voltage (1st stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7607, // 9875
            shortName = "DCVOF",
            friendlyTitle = "Boost Voltage (1st stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7005, // 9894
            shortName = "DCVOF",
            friendlyTitle = "Boost Voltage (1st stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7402, // 9872
            shortName = "DCVOF",
            friendlyTitle = "Boost Voltage (1st stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        // DCMCC (Boost Peak Current Limit)
        TfaBitfieldMeta(
            fieldCode = 0x7033, // 9874/72/9912
            shortName = "DCMCC",
            friendlyTitle = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7003, // 9873/75/78
            shortName = "DCMCC",
            friendlyTitle = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x70C3, // 9894
            shortName = "DCMCC",
            friendlyTitle = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5A13, // 986x/67
            shortName = "DCMCC",
            friendlyTitle = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0733, // 9896
            shortName = "DCMCC",
            friendlyTitle = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0732, // 9890
            shortName = "DCMCC",
            friendlyTitle = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        // DCA (DC-to-DC Boost Enable)
        TfaBitfieldMeta(
            fieldCode = 0x0040,
            shortName = "DCA",
            friendlyTitle = "DC-to-DC Boost Enable",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Off (Follower)", 1 to "Active Boost"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0940, // 9896
            shortName = "DCA",
            friendlyTitle = "DC-to-DC Boost Enable",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Off (Follower)", 1 to "Active Boost"),
        ),
        // DCIE (Boost Converter Enable)
        TfaBitfieldMeta(
            fieldCode = 0x7060, // 9873/75/78/986x/67
            shortName = "DCIE",
            friendlyTitle = "Boost Converter Enable",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7090, // 9874/72/9912
            shortName = "DCIE",
            friendlyTitle = "Boost Converter Enable",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7120, // 9894
            shortName = "DCIE",
            friendlyTitle = "Boost Converter Enable",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x07A0, // 9896
            shortName = "DCIE",
            friendlyTitle = "Boost Converter Enable",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        // LNMODE / LNM (Low-Noise Gain Mode)
        TfaBitfieldMeta(
            fieldCode = 0x62E1,
            shortName = "LNMODE",
            friendlyTitle = "Low-Noise Gain Mode",
            category = AmpCapabilityCategory.DYNAMICS_AND_PROTECTION,
            enumLabels = mapOf(0 to "Standard", 1 to "Low-Noise", 2 to "Reserved", 3 to "Ultra Low-Noise"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5881, // 9894
            shortName = "LNMODE",
            friendlyTitle = "Low-Noise Gain Mode",
            category = AmpCapabilityCategory.DYNAMICS_AND_PROTECTION,
            enumLabels = mapOf(0 to "Standard", 1 to "Low-Noise", 2 to "Reserved", 3 to "Ultra Low-Noise"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7CE1, // 986x/67
            shortName = "LNM",
            friendlyTitle = "Low-Noise Mode",
            category = AmpCapabilityCategory.DYNAMICS_AND_PROTECTION,
        ),
        // LPM1MODE (Low-Power Mode 1)
        TfaBitfieldMeta(
            fieldCode = 0x64E1,
            shortName = "LPM1MODE",
            friendlyTitle = "Low-Power Mode 1",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Auto", 1 to "Forced Off", 2 to "Forced On", 3 to "Mode 3"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5AC1, // 9894
            shortName = "LPM1MODE",
            friendlyTitle = "Low-Power Mode 1",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Auto", 1 to "Forced Off", 2 to "Forced On", 3 to "Mode 3"),
        ),
        // IPM (Idle Power Mode)
        TfaBitfieldMeta(
            fieldCode = 0x60E1,
            shortName = "IPM",
            friendlyTitle = "Idle Power Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Normal", 1 to "Idle Saver", 2 to "Deep Idle", 3 to "Mode 3"),
        ),
        // INPLEV (Input Level Mode)
        TfaBitfieldMeta(
            fieldCode = 0x0240,
            shortName = "INPLEV",
            friendlyTitle = "Input Level Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Speaker (0 dB)", 1 to "Receiver (-6 dB)"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x2030, // 9875/986x/67
            shortName = "INPLEV",
            friendlyTitle = "Input Level Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Speaker (0 dB)", 1 to "Receiver (-6 dB)"),
        ),
        // DCTRIP (Boost Trip Level 1st)
        TfaBitfieldMeta(
            fieldCode = 0x7444,
            shortName = "DCTRIP",
            friendlyTitle = "Boost Trip Level 1st",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7204, // 9894
            shortName = "DCTRIP",
            friendlyTitle = "Boost Trip Level 1st",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7504, // 9912
            shortName = "DCTRIP",
            friendlyTitle = "Boost Trip Level 1st",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7509, // 9867
            shortName = "DCTRIP",
            friendlyTitle = "Boost Trip Level 1st",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0A04, // 9896
            shortName = "DCTRIP",
            friendlyTitle = "Boost Trip Level 1st",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        // DCTRIP2 (Boost Trip Level 2nd)
        TfaBitfieldMeta(
            fieldCode = 0x7534,
            shortName = "DCTRIP2",
            friendlyTitle = "Boost Trip Level 2nd",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7254, // 9894
            shortName = "DCTRIP2",
            friendlyTitle = "Boost Trip Level 2nd",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7554, // 9912
            shortName = "DCTRIP2",
            friendlyTitle = "Boost Trip Level 2nd",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        // DCTRIPT (Boost Trip Track Level)
        TfaBitfieldMeta(
            fieldCode = 0x7584,
            shortName = "DCTRIPT",
            friendlyTitle = "Boost Trip Track Level",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x72A4, // 9894
            shortName = "DCTRIPT",
            friendlyTitle = "Boost Trip Track Level",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x75A4, // 9867/9912
            shortName = "DCTRIPT",
            friendlyTitle = "Boost Trip Track Level",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        // AUDFS (Audio Sample Rate)
        TfaBitfieldMeta(
            fieldCode = 0x0203,
            shortName = "AUDFS",
            friendlyTitle = "Audio Sample Rate",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
            enumLabels = mapOf(
                0 to "8 kHz",
                1 to "11.025 kHz",
                2 to "12 kHz",
                3 to "16 kHz",
                4 to "22.05 kHz",
                5 to "24 kHz",
                6 to "32 kHz",
                7 to "44.1 kHz",
                8 to "48 kHz",
                9 to "96 kHz",
                10 to "192 kHz",
            ),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x04C3, // 9896
            shortName = "AUDFS",
            friendlyTitle = "Audio Sample Rate",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
            enumLabels = mapOf(
                0 to "8 kHz",
                1 to "11.025 kHz",
                2 to "12 kHz",
                3 to "16 kHz",
                4 to "22.05 kHz",
                5 to "24 kHz",
                6 to "32 kHz",
                7 to "44.1 kHz",
                8 to "48 kHz",
                9 to "96 kHz",
                10 to "192 kHz",
            ),
        ),
        // FRACTDEL (Current-Sense Fractional Delay)
        TfaBitfieldMeta(
            fieldCode = 0x0255,
            shortName = "FRACTDEL",
            friendlyTitle = "Current-Sense Fractional Delay",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0256, // 986x/67
            shortName = "FRACTDEL",
            friendlyTitle = "Current-Sense Fractional Delay",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        // PWMFREQ (PWM Clock Select)
        TfaBitfieldMeta(
            fieldCode = 0x5900,
            shortName = "PWMFREQ",
            friendlyTitle = "PWM Clock Select",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x04A0, // 986x/67
            shortName = "PWMFREQ",
            friendlyTitle = "PWM Clock Select",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        // TROS (External Temp Sensor)
        TfaBitfieldMeta(
            fieldCode = 0xB190,
            shortName = "TROS",
            friendlyTitle = "External Temp Sensor",
            category = AmpCapabilityCategory.CALIBRATION_AND_TELEMETRY,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0800, // 9896
            shortName = "TROS",
            friendlyTitle = "External Temp Sensor",
            category = AmpCapabilityCategory.CALIBRATION_AND_TELEMETRY,
            detailOnly = true,
        ),
        // TDMDCE (TDM Sink Enable)
        TfaBitfieldMeta(
            fieldCode = 0x2310,
            shortName = "TDMDCE",
            friendlyTitle = "TDM Sink Enable",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x2130, // 9875/986x/67
            shortName = "TDMDCE",
            friendlyTitle = "TDM Sink Enable",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x2020, // 9894
            shortName = "TDMDCE",
            friendlyTitle = "TDM Sink Enable",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
    ).associateBy { it.fieldCode }

    private val tfa9912TdmsPkg = TfaBitfieldMeta(
        fieldCode = 0x6123,
        shortName = "TDMSPKG",
        friendlyTitle = "Analog Speaker Gain",
        category = AmpCapabilityCategory.GAIN_AND_POWER,
    )

    fun lookup(fieldCode: Int, chipType: String = ""): TfaBitfieldMeta? {
        val masked = fieldCode and 0xFFFF
        if (masked == 0x6123 && chipType.contains("9912")) {
            return tfa9912TdmsPkg
        }
        return entries[masked]
    }
}
