package com.nlsound.core.smartpa.adapter

import com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot
import com.nlsound.core.smartpa.model.AmpApplyMode
import com.nlsound.core.smartpa.model.AmpCapabilityCategory
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpChipNode
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpFirmwareFileInfo
import com.nlsound.core.smartpa.model.AmpLiveTelemetry
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.model.AmpTunableParam
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.recipe.AmpPatchRecipe
import com.nlsound.core.smartpa.verify.AmpPureKotlinVerifier
import com.nlsound.core.smartpa.verify.AmpVerificationReport

sealed class AmpBinaryApplyOutcome {
    data class Applied(
        val patchedBytes: ByteArray,
        val modified: Boolean,
        val summaryDiff: String = "",
        val warnings: List<String> = emptyList(),
    ) : AmpBinaryApplyOutcome()

    data class SkippedUnsupported(val reason: String) : AmpBinaryApplyOutcome()

    data class Failed(val error: String) : AmpBinaryApplyOutcome()
}

interface AmpVendorAdapter {
    val family: AmpFamily

    fun supports(input: AmpProbeInput): Boolean

    fun inspect(
        input: AmpProbeInput,
        stockFileBytes: Map<String, ByteArray> = emptyMap(),
    ): AmpWorkspaceSnapshot

    fun applyBinaryOperations(
        targetPath: String,
        stockBytes: ByteArray,
        ops: List<AmpBinaryOperation>,
    ): AmpBinaryApplyOutcome = AmpBinaryApplyOutcome.SkippedUnsupported(
        "Binary patching not yet implemented for $family",
    )

    fun verifyBytes(path: String, bytes: ByteArray): AmpVerificationReport =
        AmpPureKotlinVerifier.verifyBytes(path, bytes)
}

object GenericLiveAlsaAmpAdapter : AmpVendorAdapter {
    override val family: AmpFamily = AmpFamily.UNKNOWN

    private val SMARTPA_CTL_KEYWORDS = listOf(
        "tfa", "tas25", "tas27", "aw_dev", "aw88", "aw87", "cs35l", "cs40l",
        "sipa", "sia81", "fs18", "fs19", "max983", "smartpa", "amp dsp",
        "boost output voltage", "boost current limit", "bde ", "dre en",
        "ramp switch", "speaker volume", "digital gain", "feedback enable",
        "adsp working mode",
    )

    private val PRIM_OHM_REGEX = Regex("""Prim\s*:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val RANGE_OHM_REGEX = Regex("""Min\s*:\s*(\d+).*?Max\s*:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val FRES_REGEX = Regex("""(\d+(?:\.\d+)?)""")

    override fun supports(input: AmpProbeInput): Boolean = true

    override fun inspect(
        input: AmpProbeInput,
        stockFileBytes: Map<String, ByteArray>,
    ): AmpWorkspaceSnapshot {
        val detectedFamily = detectFamily(input)
        val chips = input.detectedChips.mapIndexed { idx, rec ->
            val role = when (input.detectedChips.size) {
                1 -> AmpChannelRole.ALL
                2 -> if (idx == 0) AmpChannelRole.LEFT else AmpChannelRole.RIGHT
                else -> when (idx) {
                    0 -> AmpChannelRole.LEFT
                    1 -> AmpChannelRole.RIGHT
                    2 -> AmpChannelRole.AUX_THIRD
                    else -> AmpChannelRole.QUAD_FOURTH
                }
            }
            val model = rec.driverName.ifBlank { rec.compatible.substringAfterLast(',') }
                .ifBlank { detectedFamily.name }
            AmpChipNode(
                chipIndex = idx,
                family = detectedFamily,
                modelName = model,
                busType = rec.busType,
                busAddress = rec.busAddress,
                channelRole = role,
                hasOnboardDsp = detectedFamily in setOf(
                    AmpFamily.TFA98XX,
                    AmpFamily.CIRRUS_CS35L,
                    AmpFamily.AWINIC_AW88X,
                    AmpFamily.TI_TAS25X_27X,
                ),
                driverVersion = rec.procEntries["version"].orEmpty(),
                fwState = rec.procEntries["fw-state"].orEmpty(),
                dspState = rec.procEntries["dsp-state"].orEmpty(),
            )
        }

        val telemetry = input.detectedChips.mapIndexedNotNull { idx, rec ->
            parseTelemetry(idx, rec.busAddress, rec.procEntries)
        }

        val firmwareFiles = input.firmwarePaths.distinct().sorted().map { path ->
            val bytes = stockFileBytes[path]
            val report = bytes?.let { AmpPureKotlinVerifier.verifyBytes(path, it) }
            AmpFirmwareFileInfo(
                path = path,
                family = AmpPureKotlinVerifier.detectFamilyByPath(path),
                role = AmpPureKotlinVerifier.detectRoleByPath(path),
                sizeBytes = bytes?.size?.toLong() ?: 0L,
                validHeader = report?.ok ?: false,
                formatTag = report?.formatTag.orEmpty(),
                summary = report?.error?.ifBlank { "${report.formatTag} OK" }.orEmpty(),
            )
        }

        val liveParams = input.alsaControls
            .filter { isSmartPaControlName(it.name) }
            .map { ctl -> mapAlsaControlToParam(ctl) }

        return AmpWorkspaceSnapshot(
            family = detectedFamily,
            chips = chips,
            telemetry = telemetry,
            firmwareFiles = firmwareFiles,
            liveParams = liveParams,
        )
    }

    private fun detectFamily(input: AmpProbeInput): AmpFamily {
        for (path in input.firmwarePaths) {
            val f = AmpPureKotlinVerifier.detectFamilyByPath(path)
            if (f != AmpFamily.UNKNOWN) return f
        }
        for (chip in input.detectedChips) {
            val token = "${chip.driverName} ${chip.compatible}".lowercase()
            when {
                token.contains("tfa98") || token.contains("tfa99") -> return AmpFamily.TFA98XX
                token.contains("cs35l") || token.contains("cs40l") -> return AmpFamily.CIRRUS_CS35L
                token.contains("aw88") || token.contains("aw87") -> return AmpFamily.AWINIC_AW88X
                token.contains("tas25") || token.contains("tas27") -> return AmpFamily.TI_TAS25X_27X
                token.contains("sipa") || token.contains("sia81") -> return AmpFamily.SIPA
                token.contains("fs16") || token.contains("fs18") || token.contains("fs19") -> return AmpFamily.FOURSEMI
                token.contains("max983") -> return AmpFamily.MAXIM
                token.contains("wsa88") -> return AmpFamily.WSA
            }
        }
        for (ctl in input.alsaControls) {
            val n = ctl.name.lowercase()
            when {
                n.startsWith("tfa") -> return AmpFamily.TFA98XX
                n.startsWith("tas25") || n.startsWith("tas27") -> return AmpFamily.TI_TAS25X_27X
                n.startsWith("aw_dev") || n.startsWith("aw88") -> return AmpFamily.AWINIC_AW88X
                n.startsWith("cs35l") || n.startsWith("cs40l") -> return AmpFamily.CIRRUS_CS35L
            }
        }
        return AmpFamily.UNKNOWN
    }

    private fun parseTelemetry(
        chipIndex: Int,
        busAddress: String,
        proc: Map<String, String>,
    ): AmpLiveTelemetry? {
        if (proc.isEmpty()) return null
        val impRaw = proc["r_impedance"].orEmpty()
        val re0 = PRIM_OHM_REGEX.find(impRaw)?.groupValues?.get(1)?.toIntOrNull()
        val rangeRaw = proc["range"].orEmpty()
        val rangeMatch = RANGE_OHM_REGEX.find(rangeRaw)
        val reMin = rangeMatch?.groupValues?.get(1)?.toIntOrNull()
        val reMax = rangeMatch?.groupValues?.get(2)?.toIntOrNull()
        val f0 = proc["FRES"]?.let { FRES_REGEX.find(it)?.groupValues?.get(1)?.toFloatOrNull() }
            ?.takeIf { it > 0f }
        val temp = proc["TEMP"]?.trim()?.toFloatOrNull()
        val q = proc["q"]?.trim()?.toFloatOrNull()
        if (re0 == null && reMin == null && f0 == null && temp == null && q == null) return null
        return AmpLiveTelemetry(
            chipIndex = chipIndex,
            busAddress = busAddress,
            re0MilliOhm = re0,
            reMinMilliOhm = reMin,
            reMaxMilliOhm = reMax,
            f0Hz = f0,
            qFactor = q,
            tempCelsius = temp,
            source = "procfs",
        )
    }

    fun isSmartPaControlName(name: String): Boolean {
        val low = name.lowercase()
        return SMARTPA_CTL_KEYWORDS.any { low.contains(it) }
    }

    private val SERVICE_CTL_KEYWORDS = listOf(
        "calibration", "default impedance", "chip_selector", "tfa stop",
        "check_feedback", "factory test", "debug_enable", "set_spk_id",
        "set_t_calib", "set_re_", "get_f0", "get_q", "get_re", "get_tv",
    )

    fun isServiceControlName(name: String): Boolean {
        val low = name.lowercase()
        return SERVICE_CTL_KEYWORDS.any { low.contains(it) }
    }

    private fun mapAlsaControlToParam(ctl: AmpAlsaControlSnapshot): AmpTunableParam {
        val low = ctl.name.lowercase()
        val category = when {
            low.contains("vol") || low.contains("gain") || low.contains("boost") ||
                low.contains("level") || low.contains("output") -> AmpCapabilityCategory.GAIN_AND_POWER
            low.contains("calib") || low.contains("impedance") || low.contains("get_f0") ||
                low.contains("get_q") || low.contains("get_re") || low.contains("get_tv") -> AmpCapabilityCategory.CALIBRATION_AND_TELEMETRY
            low.contains("bde") || low.contains("dre") || low.contains("limiter") ||
                low.contains("bypass") || low.contains("feedback") || low.contains("ramp") -> AmpCapabilityCategory.DYNAMICS_AND_PROTECTION
            else -> AmpCapabilityCategory.DRIVER_LIVE
        }
        val valueType = when (ctl.type.uppercase()) {
            "BOOL" -> AmpControlValueType.BOOL
            "ENUM" -> AmpControlValueType.ENUM
            "BYTE", "BYTES" -> AmpControlValueType.BYTES_HEX
            else -> AmpControlValueType.INT
        }
        return AmpTunableParam(
            id = "alsa:${ctl.name}",
            category = category,
            title = ctl.name,
            rawName = ctl.name,
            applyMode = AmpApplyMode.LIVE_AND_PERSIST,
            valueType = valueType,
            currentValue = ctl.value,
            stockValue = ctl.value,
            minValue = ctl.min?.toDouble(),
            maxValue = ctl.max?.toDouble(),
            step = 1.0.takeIf { valueType == AmpControlValueType.INT },
            enumOptions = ctl.enumItems,
            isServiceOrUnknown = isServiceControlName(ctl.name) || valueType == AmpControlValueType.BYTES_HEX,
            alsaControlName = ctl.name,
            tlvHint = ctl.tlv,
        )
    }
}

object AmpEngineRegistry {
    private val adapters = mutableListOf<AmpVendorAdapter>()

    init {
        register(Tfa98xxAdapter)
    }

    fun register(adapter: AmpVendorAdapter) {
        adapters.removeAll { it.family == adapter.family }
        adapters.add(adapter)
    }

    fun adapterFor(family: AmpFamily): AmpVendorAdapter {
        return adapters.firstOrNull { it.family == family } ?: GenericLiveAlsaAmpAdapter
    }

    fun adapterFor(input: AmpProbeInput): AmpVendorAdapter {
        return adapters.firstOrNull { it.supports(input) } ?: GenericLiveAlsaAmpAdapter
    }

    fun inspectWorkspace(
        input: AmpProbeInput,
        stockFileBytes: Map<String, ByteArray> = emptyMap(),
    ): AmpWorkspaceSnapshot {
        return adapterFor(input).inspect(input, stockFileBytes)
    }

    fun applyRecipeToFile(
        targetPath: String,
        stockBytes: ByteArray,
        recipe: AmpPatchRecipe,
    ): AmpBinaryApplyOutcome {
        val ops = recipe.binaryOps.filter { it.enabled && it.targetPath == targetPath }
        if (ops.isEmpty()) {
            return AmpBinaryApplyOutcome.Applied(
                patchedBytes = stockBytes,
                modified = false,
            )
        }
        val family = ops.first().family.takeIf { it != AmpFamily.UNKNOWN }
            ?: AmpPureKotlinVerifier.detectFamilyByPath(targetPath)
        return adapterFor(family).applyBinaryOperations(targetPath, stockBytes, ops)
    }

    fun verifyFirmwareBytes(path: String, bytes: ByteArray): AmpVerificationReport {
        val family = AmpPureKotlinVerifier.detectFamilyByPath(path)
        return adapterFor(family).verifyBytes(path, bytes)
    }
}
