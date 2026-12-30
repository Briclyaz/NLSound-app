package com.nlsound.core.smartpa.codec.cirrus

import com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot
import com.nlsound.core.smartpa.model.AmpApplyMode
import com.nlsound.core.smartpa.model.AmpCapabilityCategory
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpChipNode
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpLiveTelemetry
import com.nlsound.core.smartpa.model.AmpTunableParam
import kotlin.math.roundToInt

/**
 * Zero-hardcode classifier for Cirrus Logic CS35L41 / CS35L45 / CS35L56 / CS40Lxx
 * ALSA controls, channel prefixes, and cs_dsp live telemetry.
 */
object CirrusControlCatalog {
    const val TLV_BE32_BYTES_BOOL = "BE32_BYTES_BOOL"

    private val CHANNEL_PREFIX_REGEX = Regex(
        """^(BL|BR|TL|TR|B|T|L|R|Left|Right|Bottom|Top|AMP[1-4]|CS35L\d+[A-Z]?|CS40L\d+[A-Z]?)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    private val FILE_ROLE_PREFIX_REGEX = Regex("""^([BTLR]|left|right|bottom|top|rcv|spk)[-_]""", RegexOption.IGNORE_CASE)
    private val FILE_ROLE_SUFFIX_REGEX = Regex("""[-_](l[01]|r[01]|amp[1-4]|ampl|ampr)(?:\.bin)?$""", RegexOption.IGNORE_CASE)

    private val STRONG_CIRRUS_MARKERS = listOf(
        "cs35l", "cs40l", "cirrus sp", "halo_state", "halo_heartbeat",
        "cspl_", "dsp1 firmware", "boost class-h", "fast use case delta file",
        "amp pcm gain", "passport", "cal_set_status",
    )

    private val EXACT_OR_PREFIX_BASE_NAMES = listOf(
        "amp pcm gain",
        "analog pcm volume",
        "digital pcm volume",
        "speaker switch",
        "posture number",
        "boost class-h tracking enable",
        "boost target voltage",
        "boost peak current",
        "boost inductance",
        "dre switch",
        "pcm soft ramp",
        "invert class d switch",
        "amp gain zc switch",
        "passport",
        "fast use case switch enable",
        "fast use case delta file",
        "dsp1 firmware",
        "dsp1 preload switch",
        "amp enable switch",
        "pcm source",
        "dacpcm source",
        "asp1tx",
        "dsp1rx",
        "asptx ref",
        "spksw gpio",
        "hw noise gate",
        "aux noise gate",
        "cal_set_status",
    )

    private val DSP1_CIRRUS_SUBTOKENS = listOf(
        "protection", "calibration", "cspl", "cal_r", "cal_ambient",
        "cal_status", "cal_checksum", "diag_f0", "attenuation",
        "ch_bal", "reduce_power", "spk_output_power", "halo_",
        "temp_coil", "bdlog_max", "protect_lite",
    )

    private val RAW_TELEM_PREFIXES = listOf(
        "halo_state", "halo_heartbeat", "cspl_", "bdlog_", "rtlog_", "evntlg_",
    )

    private val SERVICE_BASE_SUBSTRINGS = listOf(
        "noise gate",
        "amp enable switch",
        "dsp1 preload switch",
        "pcm source",
        "asptx",
        "asprx",
        "asp tx",
        "asp1tx",
        "dsp rx",
        "dsp1rx",
        "dacpcm source",
        "sclk force",
        "lrclk force",
        "spksw gpio",
        "cal_",
        "diag_",
        "bdlog_",
        "rtlog_",
        "evntlg_",
        "halo_",
        "cspl_state",
        "cspl_errorno",
        "cspl_command",
        "cspl_temperature",
        "spk_output_power",
        "cspl_update_params_config",
        "calibration",
        "firmware_state",
        "build_job",
        "audio_blk_size",
        "event_timeout",
        "dc_offset",
        "hibernate_",
        "multirate_",
        "global_sample_rate",
    )

    private val HEX_BYTE_TOKEN_REGEX = Regex("""^(?:0[xX])?[0-9a-fA-F]{1,2}$""")

    fun parseChannelPrefix(name: String): Pair<String?, String> {
        val trimmed = name.trim()
        val m = CHANNEL_PREFIX_REGEX.matchEntire(trimmed) ?: return null to trimmed
        val prefix = m.groupValues[1]
        val rest = m.groupValues[2].trim()
        if (rest.isEmpty()) return null to trimmed
        return prefix to rest
    }

    fun channelRoleFromPrefix(
        prefix: String?,
        deployGroup: String? = null,
        fileName: String? = null,
    ): AmpChannelRole {
        val p = prefix?.trim()?.lowercase().orEmpty()
        if (p.isNotEmpty()) {
            when (p) {
                "b", "bottom" -> return AmpChannelRole.MAIN_BOTTOM
                "t", "top" -> return AmpChannelRole.EARPIECE_TOP
                "l", "left", "tl", "bl", "l0" -> return AmpChannelRole.LEFT
                "r", "right", "tr", "br", "r0" -> return AmpChannelRole.RIGHT
                "l1" -> return AmpChannelRole.AUX_THIRD
                "r1" -> return AmpChannelRole.QUAD_FOURTH
            }
        }
        val dg = deployGroup?.trim()?.lowercase().orEmpty()
        if (dg.isNotEmpty()) {
            when {
                dg.contains("left") -> return AmpChannelRole.LEFT
                dg.contains("right") -> return AmpChannelRole.RIGHT
                dg.contains("bottom") -> return AmpChannelRole.MAIN_BOTTOM
                dg.contains("top") -> return AmpChannelRole.EARPIECE_TOP
            }
        }
        val fn = fileName?.substringAfterLast('/')?.lowercase().orEmpty()
        if (fn.isNotEmpty()) {
            FILE_ROLE_PREFIX_REGEX.find(fn)?.groupValues?.get(1)?.let { tok ->
                when (tok) {
                    "b", "bottom", "spk" -> return AmpChannelRole.MAIN_BOTTOM
                    "t", "top", "rcv" -> return AmpChannelRole.EARPIECE_TOP
                    "l", "left" -> return AmpChannelRole.LEFT
                    "r", "right" -> return AmpChannelRole.RIGHT
                }
            }
            FILE_ROLE_SUFFIX_REGEX.find(fn)?.groupValues?.get(1)?.let { tok ->
                when (tok) {
                    "l0", "ampl" -> return AmpChannelRole.LEFT
                    "r0", "ampr" -> return AmpChannelRole.RIGHT
                    "l1", "amp3" -> return AmpChannelRole.AUX_THIRD
                    "r1", "amp4" -> return AmpChannelRole.QUAD_FOURTH
                    "amp1" -> return AmpChannelRole.MAIN_BOTTOM
                    "amp2" -> return AmpChannelRole.EARPIECE_TOP
                }
            }
        }
        return AmpChannelRole.ALL
    }

    fun isStrongCirrusControlName(name: String): Boolean {
        val low = name.trim().lowercase()
        return STRONG_CIRRUS_MARKERS.any { low.contains(it) }
    }

    fun isCirrusControlName(name: String): Boolean {
        val low = name.trim().lowercase()
        if (low.isEmpty()) return false
        if (low.contains("cs35l") || low.contains("cs40l") || low.contains("cirrus sp")) return true
        if (RAW_TELEM_PREFIXES.any { low.contains(it) }) return true

        val (prefix, base) = parseChannelPrefix(name)
        val baseLow = base.lowercase()

        if (EXACT_OR_PREFIX_BASE_NAMES.any { baseLow == it || baseLow.startsWith(it) }) {
            return true
        }
        if (prefix != null && baseLow == "noise gate") {
            return true
        }
        if (baseLow.contains("dsp1") && DSP1_CIRRUS_SUBTOKENS.any { baseLow.contains(it) }) {
            return true
        }
        return false
    }

    fun isWritable(ctl: AmpAlsaControlSnapshot): Boolean =
        ctl.accessMask == 0 || (ctl.accessMask and 0x2) != 0

    fun classifyControl(
        ctl: AmpAlsaControlSnapshot,
        chipIndex: Int?,
    ): AmpTunableParam {
        val (_, base) = parseChannelPrefix(ctl.name)
        val baseLow = base.lowercase()
        val fullLow = ctl.name.lowercase()
        val typeUpper = ctl.type.uppercase()
        val isBytes4 = (typeUpper == "BYTE" || typeUpper == "BYTES") && ctl.count == 4
        val writable = isWritable(ctl)

        // Noise Gate on CS35L41 is ALWAYS a multi-bit register (e.g. 51, 16245), NEVER boolean!
        if (baseLow.contains("noise gate")) {
            return AmpTunableParam(
                id = "alsa:${ctl.name}",
                category = AmpCapabilityCategory.DYNAMICS_AND_PROTECTION,
                title = base,
                rawName = ctl.name,
                applyMode = AmpApplyMode.LIVE_AND_PERSIST,
                valueType = AmpControlValueType.INT,
                currentValue = ctl.value,
                stockValue = ctl.value,
                minValue = ctl.min?.toDouble(),
                maxValue = ctl.max?.toDouble(),
                step = 1.0,
                chipIndex = chipIndex,
                isServiceOrUnknown = true,
                alsaControlName = ctl.name,
                tlvHint = ctl.tlv,
            )
        }

        // 4-byte writable cs_dsp BYTES toggles (CSPL_ENABLE / REDUCE_POWER)
        if (isBytes4 && writable && fullLow.endsWith("cspl_enable")) {
            val normHex = normalizeBe32Hex(ctl.value)
            return AmpTunableParam(
                id = "alsa:${ctl.name}",
                category = AmpCapabilityCategory.DYNAMICS_AND_PROTECTION,
                title = "Speaker protection (CSPL)",
                rawName = ctl.name,
                semanticKey = "CIRRUS_CSPL_ENABLE",
                applyMode = AmpApplyMode.LIVE_AND_PERSIST,
                valueType = AmpControlValueType.BOOL,
                currentValue = normHex,
                stockValue = normHex,
                chipIndex = chipIndex,
                isServiceOrUnknown = false,
                alsaControlName = ctl.name,
                tlvHint = TLV_BE32_BYTES_BOOL,
            )
        }
        if (isBytes4 && writable && fullLow.endsWith("reduce_power")) {
            val normHex = normalizeBe32Hex(ctl.value)
            return AmpTunableParam(
                id = "alsa:${ctl.name}",
                category = AmpCapabilityCategory.GAIN_AND_POWER,
                title = "Reduce output power",
                rawName = ctl.name,
                semanticKey = "CIRRUS_REDUCE_POWER",
                applyMode = AmpApplyMode.LIVE_AND_PERSIST,
                valueType = AmpControlValueType.BOOL,
                currentValue = normHex,
                stockValue = normHex,
                chipIndex = chipIndex,
                isServiceOrUnknown = false,
                alsaControlName = ctl.name,
                tlvHint = TLV_BE32_BYTES_BOOL,
            )
        }

        val isBinaryInt = (typeUpper == "INT" || typeUpper == "INTEGER" || typeUpper == "INT64") &&
            ctl.count <= 1 && ctl.min == 0L && ctl.max == 1L
        val defaultValueType = when {
            typeUpper == "BOOL" || isBinaryInt -> AmpControlValueType.BOOL
            typeUpper == "ENUM" -> AmpControlValueType.ENUM
            typeUpper == "BYTE" || typeUpper == "BYTES" -> AmpControlValueType.BYTES_HEX
            else -> AmpControlValueType.INT
        }

        val (semanticKey, title, category, forceService) = when {
            baseLow == "amp pcm gain" || baseLow == "analog pcm volume" ->
                Quad("CIRRUS_AMP_GAIN", "Amplifier gain", AmpCapabilityCategory.GAIN_AND_POWER, false)
            baseLow == "digital pcm volume" || baseLow == "speaker volume" ->
                Quad("CIRRUS_DIG_VOL", "Digital PCM volume", AmpCapabilityCategory.GAIN_AND_POWER, false)
            baseLow == "speaker switch" ->
                Quad("CIRRUS_SPK_SWITCH", "Speaker enable", AmpCapabilityCategory.GAIN_AND_POWER, false)
            baseLow == "posture number" ->
                Quad("CIRRUS_POSTURE", "Posture profile", AmpCapabilityCategory.DRIVER_LIVE, false)
            baseLow == "boost target voltage" ->
                Quad("CIRRUS_BST_VOUT", "Boost target voltage", AmpCapabilityCategory.GAIN_AND_POWER, false)
            baseLow == "boost peak current" ->
                Quad("CIRRUS_BST_IPEAK", "Boost peak current", AmpCapabilityCategory.GAIN_AND_POWER, false)
            baseLow == "boost class-h tracking enable" ->
                Quad("CIRRUS_CLASS_H", "Class-H boost tracking", AmpCapabilityCategory.GAIN_AND_POWER, false)
            baseLow == "dre switch" ->
                Quad("CIRRUS_DRE", "Dynamic range enhancement", AmpCapabilityCategory.DYNAMICS_AND_PROTECTION, false)
            baseLow == "passport" ->
                Quad("CIRRUS_PASSPORT", "Passport DSP", AmpCapabilityCategory.DYNAMICS_AND_PROTECTION, false)
            baseLow == "pcm soft ramp" ->
                Quad("CIRRUS_SOFT_RAMP", "PCM soft ramp", AmpCapabilityCategory.DRIVER_LIVE, false)
            baseLow == "amp gain zc switch" ->
                Quad("CIRRUS_GAIN_ZC", "Zero-cross gain ramp", AmpCapabilityCategory.DRIVER_LIVE, false)
            baseLow == "invert class d switch" ->
                Quad("CIRRUS_INVERT_CLASS_D", "Invert Class-D output", AmpCapabilityCategory.DRIVER_LIVE, false)
            baseLow == "fast use case switch enable" ->
                Quad("CIRRUS_FAST_USECASE_EN", "Fast use-case switch", AmpCapabilityCategory.DRIVER_LIVE, false)
            baseLow == "fast use case delta file" ->
                Quad("CIRRUS_FAST_USECASE_FILE", "Use-case delta profile", AmpCapabilityCategory.DRIVER_LIVE, false)
            baseLow == "dsp1 firmware" ->
                Quad("CIRRUS_DSP_FW", "DSP1 firmware mode", AmpCapabilityCategory.DRIVER_LIVE, ctl.enumItems.size <= 1)
            fullLow.endsWith("ch_bal") || fullLow.contains("channel_balance") ->
                Quad("CIRRUS_CH_BAL", "Channel balance", AmpCapabilityCategory.GAIN_AND_POWER, defaultValueType == AmpControlValueType.BYTES_HEX)
            fullLow.endsWith("attenuation") ->
                Quad("CIRRUS_ATTENUATION", "DSP attenuation", AmpCapabilityCategory.GAIN_AND_POWER, defaultValueType == AmpControlValueType.BYTES_HEX)
            fullLow.contains("cal_") || fullLow.contains("diag_") ->
                Quad("", base, AmpCapabilityCategory.CALIBRATION_AND_TELEMETRY, true)
            else ->
                Quad("", base, AmpCapabilityCategory.DRIVER_LIVE, true)
        }

        val isService = forceService ||
            !writable ||
            defaultValueType == AmpControlValueType.BYTES_HEX ||
            SERVICE_BASE_SUBSTRINGS.any { fullLow.contains(it) }

        return AmpTunableParam(
            id = "alsa:${ctl.name}",
            category = category,
            title = title,
            rawName = ctl.name,
            semanticKey = semanticKey,
            applyMode = AmpApplyMode.LIVE_AND_PERSIST,
            valueType = defaultValueType,
            currentValue = ctl.value,
            stockValue = ctl.value,
            minValue = ctl.min?.toDouble(),
            maxValue = ctl.max?.toDouble(),
            step = 1.0.takeIf { defaultValueType == AmpControlValueType.INT },
            enumOptions = ctl.enumItems,
            chipIndex = chipIndex,
            isServiceOrUnknown = isService,
            alsaControlName = ctl.name,
            tlvHint = ctl.tlv,
        )
    }

    fun extractAlsaTelemetry(
        alsaControls: List<AmpAlsaControlSnapshot>,
        chips: List<AmpChipNode>,
        prefixToChipIdx: Map<String, Int>,
    ): List<AmpLiveTelemetry> {
        if (alsaControls.isEmpty()) return emptyList()
        data class Acc(
            var re0: Int? = null,
            var calStatus: Boolean? = null,
            var bypassed: Boolean? = null,
            var tempC: Float? = null,
            var liveTempC: Float? = null,
            var maxExcMm: Float? = null,
            var f0Hz: Float? = null,
        )
        val byChip = LinkedHashMap<Int, Acc>()

        for (ctl in alsaControls) {
            val (prefix, _) = parseChannelPrefix(ctl.name)
            val chipIdx = prefix?.lowercase()?.let { prefixToChipIdx[it] }
                ?: if (chips.size == 1) chips.first().chipIndex else 0
            val low = ctl.name.lowercase()
            val u32 = parseBe32Value(ctl.value) ?: continue
            when {
                low.endsWith("cal_r_selected") || low.endsWith("cal_r") -> {
                    val mOhm = (u32.toDouble() * 5857.142857 / 8192.0).roundToInt()
                    if (mOhm in 1500..32000) {
                        val acc = byChip.getOrPut(chipIdx) { Acc() }
                        if (acc.re0 == null || low.endsWith("cal_r_selected")) {
                            acc.re0 = mOhm
                        }
                    }
                }
                low.endsWith("cal_status") -> {
                    byChip.getOrPut(chipIdx) { Acc() }.calStatus = u32 != 0
                }
                low.endsWith("cspl_enable") || low.endsWith("protect_lite_en") -> {
                    byChip.getOrPut(chipIdx) { Acc() }.bypassed = u32 == 0
                }
                low.endsWith("cspl_temperature") || low.endsWith("temp_coil_c") || low.endsWith("temp_coil_est") -> {
                    // Cirrus CSPL / PROTECT_LITE coil temperature: unsigned Q14 (°C)
                    val c = u32.toFloat() / 16384.0f
                    if (c in 0.5f..150.0f) {
                        byChip.getOrPut(chipIdx) { Acc() }.liveTempC = c
                    }
                }
                low.endsWith("bdlog_max_temp") -> {
                    val c = u32.toFloat() / 16384.0f
                    if (c in 0.5f..150.0f) {
                        val acc = byChip.getOrPut(chipIdx) { Acc() }
                        if (acc.liveTempC == null) acc.liveTempC = c
                    }
                }
                low.endsWith("bdlog_max_exc") -> {
                    // Cirrus CSPL excursion logger: unsigned Q19 (mm)
                    val mm = u32.toFloat() / 524288.0f
                    if (mm in 0.01f..5.0f) {
                        byChip.getOrPut(chipIdx) { Acc() }.maxExcMm = mm
                    }
                }
                low.endsWith("cal_ambient") -> {
                    if (u32 in 0..80) {
                        byChip.getOrPut(chipIdx) { Acc() }.tempC = u32.toFloat()
                    }
                }
                low.endsWith("diag_f0") -> {
                    if (u32 in 100..4000) {
                        byChip.getOrPut(chipIdx) { Acc() }.f0Hz = u32.toFloat()
                    }
                }
            }
        }

        return byChip.entries.mapNotNull { (idx, acc) ->
            val effectiveTemp = acc.liveTempC ?: acc.tempC
            if (acc.re0 == null && acc.calStatus == null && acc.bypassed == null &&
                effectiveTemp == null && acc.maxExcMm == null && acc.f0Hz == null
            ) {
                return@mapNotNull null
            }
            val busAddr = chips.firstOrNull { it.chipIndex == idx }?.busAddress.orEmpty()
            AmpLiveTelemetry(
                chipIndex = idx,
                busAddress = busAddr,
                re0MilliOhm = acc.re0,
                f0Hz = acc.f0Hz,
                tempCelsius = effectiveTemp,
                maxExcursionMm = acc.maxExcMm,
                calibrated = acc.calStatus,
                bypassed = acc.bypassed,
                source = "cs_dsp_alsa",
            )
        }
    }

    fun normalizeBe32Hex(raw: String): String {
        val v = parseBe32Value(raw) ?: 0
        return String.format(
            java.util.Locale.US,
            "%02x %02x %02x %02x",
            (v ushr 24) and 0xFF,
            (v ushr 16) and 0xFF,
            (v ushr 8) and 0xFF,
            v and 0xFF,
        )
    }

    fun parseBe32Value(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(' ', ',', '\t').filter { it.isNotEmpty() }
        if (parts.size == 4 && parts.all { HEX_BYTE_TOKEN_REGEX.matches(it) }) {
            var res = 0
            for (p in parts) {
                val b = p.removePrefix("0x").removePrefix("0X").toIntOrNull(16) ?: return null
                res = (res shl 8) or (b and 0xFF)
            }
            return res
        }
        return trimmed.toIntOrNull()
            ?: trimmed.removePrefix("0x").removePrefix("0X").takeIf { trimmed.startsWith("0x", true) }?.toIntOrNull(16)
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
