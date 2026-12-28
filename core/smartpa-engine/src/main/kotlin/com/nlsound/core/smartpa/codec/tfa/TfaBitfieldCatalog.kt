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
        TfaBitfieldMeta(
            fieldCode = 0x5F63,
            shortName = "TDMSPKG",
            friendlyTitle = "Analog Speaker Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x6163,
            shortName = "TDMSPKG",
            friendlyTitle = "Analog Speaker Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x6123,
            shortName = "TDMDCG",
            friendlyTitle = "TDM Digital Gain",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7695,
            shortName = "DCVOS",
            friendlyTitle = "Boost Voltage (2nd stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7635,
            shortName = "DCVOF",
            friendlyTitle = "Boost Voltage (1st stage)",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7033,
            shortName = "DCMCC",
            friendlyTitle = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0040,
            shortName = "DCA",
            friendlyTitle = "DC-to-DC Boost Enable",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Off (Follower)", 1 to "Active Boost"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x62E1,
            shortName = "LNMODE",
            friendlyTitle = "Low-Noise Gain Mode",
            category = AmpCapabilityCategory.DYNAMICS_AND_PROTECTION,
            enumLabels = mapOf(0 to "Standard", 1 to "Low-Noise", 2 to "Reserved", 3 to "Ultra Low-Noise"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x64E1,
            shortName = "LPM1MODE",
            friendlyTitle = "Low-Power Mode 1",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Auto", 1 to "Forced Off", 2 to "Forced On", 3 to "Mode 3"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x60E1,
            shortName = "IPM",
            friendlyTitle = "Idle Power Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Normal", 1 to "Idle Saver", 2 to "Deep Idle", 3 to "Mode 3"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0240,
            shortName = "INPLEV",
            friendlyTitle = "Input Level Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(0 to "Speaker (0 dB)", 1 to "Receiver (-6 dB)"),
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7444,
            shortName = "DCTRIP",
            friendlyTitle = "Boost Trip Level 1st",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7534,
            shortName = "DCTRIP2",
            friendlyTitle = "Boost Trip Level 2nd",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x7584,
            shortName = "DCTRIPT",
            friendlyTitle = "Boost Trip Track Level",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0203,
            shortName = "AUDFS",
            friendlyTitle = "Audio Sample Rate",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x0255,
            shortName = "FRACTDEL",
            friendlyTitle = "Current-Sense Fractional Delay",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x5900,
            shortName = "PWMFREQ",
            friendlyTitle = "PWM Clock Select",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0xB190,
            shortName = "TROS",
            friendlyTitle = "External Temp Sensor",
            category = AmpCapabilityCategory.CALIBRATION_AND_TELEMETRY,
            detailOnly = true,
        ),
        TfaBitfieldMeta(
            fieldCode = 0x2310,
            shortName = "TDMDCE",
            friendlyTitle = "TDM Sink Enable",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
        ),
    ).associateBy { it.fieldCode }

    fun lookup(fieldCode: Int): TfaBitfieldMeta? = entries[fieldCode and 0xFFFF]
}
