package com.nlsound.core.smartpa.codec.awinic

import com.nlsound.core.smartpa.model.AmpCapabilityCategory

data class AwinicBitfieldSpec(
    val regAddr: Int,
    val bitStart: Int,
    val bitLen: Int,
    val semanticKey: String,
    val title: String,
    val category: AmpCapabilityCategory,
    val detailOnly: Boolean = false,
    val enumLabels: Map<Int, String> = emptyMap(),
    val unit: String = "",
    val uiMaxOverride: Int? = null,
) {
    val maxRawValue: Int get() = (1 shl bitLen) - 1
}

object AwinicRegisterCatalog {

    private val i2sSampleRateLabels = mapOf(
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
    )

    private val i2sBitDepthLabels = mapOf(
        0 to "16-bit",
        1 to "20-bit",
        2 to "24-bit",
        3 to "32-bit",
    )

    private val chSelLabels = mapOf(
        0 to "Reserved",
        1 to "Left",
        2 to "Right",
        3 to "Mono",
    )

    private val rcvModeLabels = mapOf(
        0 to "Speaker",
        1 to "Receiver",
    )

    private val aw882xxSpecs: List<AwinicBitfieldSpec> = listOf(
        AwinicBitfieldSpec(
            regAddr = 0x05,
            bitStart = 0,
            bitLen = 10,
            semanticKey = "AW_VOL",
            title = "Digital Attenuation",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            uiMaxOverride = 255,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x61,
            bitStart = 12,
            bitLen = 4,
            semanticKey = "AW_IPEAK",
            title = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x61,
            bitStart = 0,
            bitLen = 7,
            semanticKey = "AW_BST_VOUT",
            title = "Boost Output Voltage",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x04,
            bitStart = 7,
            bitLen = 1,
            semanticKey = "AW_RCV_MODE",
            title = "Output Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = rcvModeLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x04,
            bitStart = 8,
            bitLen = 1,
            semanticKey = "AW_HMUTE",
            title = "Hardware Mute",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 0,
            bitLen = 4,
            semanticKey = "AW_I2SSR",
            title = "I2S Sample Rate",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
            enumLabels = i2sSampleRateLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 6,
            bitLen = 2,
            semanticKey = "AW_I2SFS",
            title = "I2S Frame Bit Depth",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = i2sBitDepthLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x61,
            bitStart = 4,
            bitLen = 2,
            semanticKey = "AW_BST_MODE",
            title = "Boost Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(
                0 to "Transparent",
                1 to "Force Boost",
                2 to "Smart Boost 1",
                3 to "Smart Boost 2",
            ),
        ),
        AwinicBitfieldSpec(
            regAddr = 0x04,
            bitStart = 14,
            bitLen = 1,
            semanticKey = "AW_ULS_HMUTE",
            title = "Ultrasound Hardware Mute",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 10,
            bitLen = 2,
            semanticKey = "AW_CHSEL",
            title = "Channel Slot Select",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = chSelLabels,
        ),
    )

    private val aw882xxPid1852Specs: List<AwinicBitfieldSpec> = listOf(
        AwinicBitfieldSpec(
            regAddr = 0x0C,
            bitStart = 8,
            bitLen = 8,
            semanticKey = "AW_VOL",
            title = "Digital Attenuation",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x05,
            bitStart = 0,
            bitLen = 4,
            semanticKey = "AW_IPEAK",
            title = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x05,
            bitStart = 4,
            bitLen = 1,
            semanticKey = "AW_HMUTE",
            title = "Hardware Mute",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x04,
            bitStart = 7,
            bitLen = 1,
            semanticKey = "AW_RCV_MODE",
            title = "Output Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = rcvModeLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 0,
            bitLen = 4,
            semanticKey = "AW_I2SSR",
            title = "I2S Sample Rate",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
            enumLabels = i2sSampleRateLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 6,
            bitLen = 2,
            semanticKey = "AW_I2SFS",
            title = "I2S Frame Bit Depth",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = i2sBitDepthLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 10,
            bitLen = 2,
            semanticKey = "AW_CHSEL",
            title = "Channel Slot Select",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = chSelLabels,
        ),
    )

    private val aw882xxPid2032Specs: List<AwinicBitfieldSpec> = listOf(
        AwinicBitfieldSpec(
            regAddr = 0x05,
            bitStart = 6,
            bitLen = 10,
            semanticKey = "AW_VOL",
            title = "Digital Attenuation",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            uiMaxOverride = 255,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x05,
            bitStart = 0,
            bitLen = 4,
            semanticKey = "AW_IPEAK",
            title = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x05,
            bitStart = 4,
            bitLen = 1,
            semanticKey = "AW_HMUTE",
            title = "Hardware Mute",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x04,
            bitStart = 7,
            bitLen = 1,
            semanticKey = "AW_RCV_MODE",
            title = "Output Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = rcvModeLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 0,
            bitLen = 4,
            semanticKey = "AW_I2SSR",
            title = "I2S Sample Rate",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
            enumLabels = i2sSampleRateLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 6,
            bitLen = 2,
            semanticKey = "AW_I2SFS",
            title = "I2S Frame Bit Depth",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = i2sBitDepthLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 10,
            bitLen = 2,
            semanticKey = "AW_CHSEL",
            title = "Channel Slot Select",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = chSelLabels,
        ),
    )

    private fun aw884xxWithIpeak(regAddr: Int, bitStart: Int, bitLen: Int): List<AwinicBitfieldSpec> =
        aw882xxSpecs.map { spec ->
            if (spec.semanticKey == "AW_IPEAK") {
                spec.copy(regAddr = regAddr, bitStart = bitStart, bitLen = bitLen)
            } else {
                spec
            }
        }

    private val aw88461Specs: List<AwinicBitfieldSpec> = aw884xxWithIpeak(regAddr = 0x60, bitStart = 10, bitLen = 6)
    private val aw8847xSpecs: List<AwinicBitfieldSpec> = aw884xxWithIpeak(regAddr = 0x62, bitStart = 10, bitLen = 6)
    private val aw8848xSpecs: List<AwinicBitfieldSpec> = aw884xxWithIpeak(regAddr = 0x42, bitStart = 11, bitLen = 5)

    private val aw883xxSpecs: List<AwinicBitfieldSpec> = listOf(
        AwinicBitfieldSpec(
            regAddr = 0x05,
            bitStart = 6,
            bitLen = 10,
            semanticKey = "AW_VOL",
            title = "Digital Attenuation",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            uiMaxOverride = 255,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x60,
            bitStart = 0,
            bitLen = 4,
            semanticKey = "AW_IPEAK",
            title = "Boost Peak Current Limit",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x61,
            bitStart = 12,
            bitLen = 3,
            semanticKey = "AW_BST_MODE",
            title = "Boost Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = mapOf(
                0 to "Transparent",
                1 to "Force Boost",
                2 to "Smart Boost 1",
                3 to "Smart Boost 2",
            ),
        ),
        AwinicBitfieldSpec(
            regAddr = 0x04,
            bitStart = 7,
            bitLen = 1,
            semanticKey = "AW_RCV_MODE",
            title = "Output Mode",
            category = AmpCapabilityCategory.GAIN_AND_POWER,
            enumLabels = rcvModeLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x04,
            bitStart = 8,
            bitLen = 1,
            semanticKey = "AW_HMUTE",
            title = "Hardware Mute",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 0,
            bitLen = 4,
            semanticKey = "AW_I2SSR",
            title = "I2S Sample Rate",
            category = AmpCapabilityCategory.DRIVER_LIVE,
            detailOnly = true,
            enumLabels = i2sSampleRateLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 6,
            bitLen = 2,
            semanticKey = "AW_I2SFS",
            title = "I2S Frame Bit Depth",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = i2sBitDepthLabels,
        ),
        AwinicBitfieldSpec(
            regAddr = 0x06,
            bitStart = 10,
            bitLen = 2,
            semanticKey = "AW_CHSEL",
            title = "Channel Slot Select",
            category = AmpCapabilityCategory.RAW_REGISTER,
            detailOnly = true,
            enumLabels = chSelLabels,
        ),
    )

    fun specsFor(chipType: String): List<AwinicBitfieldSpec> {
        val low = chipType.lowercase()
        return when {
            low.contains("883") || low.contains("2049") || low.contains("2066") || low.contains("2183") ->
                aw883xxSpecs
            low.contains("88230") || low.contains("2032") || low.contains("2071") ->
                aw882xxPid2032Specs
            low.contains("1852") || low.contains("88257") ->
                aw882xxPid1852Specs
            low.contains("88461") || low.contains("2329") ->
                aw88461Specs
            low.contains("88470") || low.contains("88471") || low.contains("2330") ->
                aw8847xSpecs
            low.contains("88480") || low.contains("88698") || low.contains("2418") ->
                aw8848xSpecs
            else -> aw882xxSpecs
        }
    }
}
