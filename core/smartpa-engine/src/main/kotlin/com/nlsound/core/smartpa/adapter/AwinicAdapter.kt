package com.nlsound.core.smartpa.adapter

import com.nlsound.core.smartpa.codec.awinic.AcfContainerParsed
import com.nlsound.core.smartpa.codec.awinic.AwinicAcfCodec
import com.nlsound.core.smartpa.codec.awinic.AwinicRegisterCatalog
import com.nlsound.core.smartpa.model.AmpApplyMode
import com.nlsound.core.smartpa.model.AmpBusType
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpChipNode
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpFirmwareFileInfo
import com.nlsound.core.smartpa.model.AmpFirmwareRole
import com.nlsound.core.smartpa.model.AmpMonitorProfile
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.model.AmpProfileSnapshot
import com.nlsound.core.smartpa.model.AmpRawInspectorNode
import com.nlsound.core.smartpa.model.AmpTunableParam
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.verify.AmpPureKotlinVerifier

object AwinicAdapter : AmpVendorAdapter {
    override val family: AmpFamily = AmpFamily.AWINIC_AW88X

    private val SERVICE_PROFILE_KEYS = setOf("mmi", "bypass", "calib", "calibration")

    override fun supports(input: AmpProbeInput): Boolean {
        if (input.firmwarePaths.any { AmpPureKotlinVerifier.detectFamilyByPath(it) == AmpFamily.AWINIC_AW88X }) {
            return true
        }
        if (input.detectedChips.any {
                val tok = "${it.driverName} ${it.compatible}".lowercase()
                tok.contains("aw88") || tok.contains("aw87")
            }
        ) {
            return true
        }
        return input.alsaControls.any {
            val n = it.name.lowercase()
            n.startsWith("aw_dev") || n.startsWith("aw88") || n.startsWith("aw87")
        }
    }

    override fun inspect(
        input: AmpProbeInput,
        stockFileBytes: Map<String, ByteArray>,
    ): AmpWorkspaceSnapshot {
        val baseSnapshot = GenericLiveAlsaAmpAdapter.inspect(input, stockFileBytes)
        val awPaths = input.firmwarePaths
            .filter { AmpPureKotlinVerifier.detectFamilyByPath(it) == AmpFamily.AWINIC_AW88X }
            .distinct()
            .sorted()

        val parsedContainers = LinkedHashMap<String, AcfContainerParsed>()
        val rawSktuneV1 = LinkedHashMap<String, com.nlsound.core.smartpa.codec.awinic.SktuneSectionParsed>()
        val firmwareInfos = mutableListOf<AmpFirmwareFileInfo>()
        for (path in awPaths) {
            val bytes = stockFileBytes[path]
            val parsed = bytes?.let { AwinicAcfCodec.parse(it, sourcePath = path) }
            if (parsed != null) {
                parsedContainers[path] = parsed
                val crcOk = parsed.allChecksumsValid
                firmwareInfos += AmpFirmwareFileInfo(
                    path = path,
                    family = AmpFamily.AWINIC_AW88X,
                    role = AmpPureKotlinVerifier.detectRoleByPath(path),
                    sizeBytes = bytes.size.toLong(),
                    validHeader = crcOk,
                    formatTag = "ACF v${parsed.acfVersion}",
                    summary = "${parsed.project.ifBlank { "Awinic" }} · ${parsed.sections.size} sec · CRC ${if (crcOk) "OK" else "BAD"}",
                )
            } else {
                val v1 = bytes?.let { com.nlsound.core.smartpa.codec.awinic.AwinicSktuneCodec.parseRawFile(it, path) }
                if (v1 != null) {
                    rawSktuneV1[path] = v1
                    firmwareInfos += AmpFirmwareFileInfo(
                        path = path,
                        family = AmpFamily.AWINIC_AW88X,
                        role = AmpPureKotlinVerifier.detectRoleByPath(path),
                        sizeBytes = bytes.size.toLong(),
                        validHeader = true,
                        formatTag = "SKTune v1",
                        summary = "SKTune v1 · EQ=${v1.eqBank?.bands?.size ?: 0} · Prot=${if (v1.speakerProt != null) "OK" else "-"}",
                    )
                } else {
                    val report = bytes?.let { AmpPureKotlinVerifier.verifyBytes(path, it) }
                    firmwareInfos += AmpFirmwareFileInfo(
                        path = path,
                        family = AmpFamily.AWINIC_AW88X,
                        role = AmpPureKotlinVerifier.detectRoleByPath(path),
                        sizeBytes = bytes?.size?.toLong() ?: 0L,
                        validHeader = report?.ok ?: false,
                        formatTag = report?.formatTag.orEmpty(),
                        summary = report?.error?.ifBlank { "${report.formatTag} OK" } ?: "Not loaded",
                    )
                }
            }
        }

        val chips = buildMergedChips(input, parsedContainers)
        val profiles = buildProfiles(parsedContainers)
        val monitorProfiles = buildMonitorProfiles(parsedContainers)
        val dspEqBanks = parsedContainers.values.flatMap { it.sections }.mapNotNull { it.sktune?.eqBank } +
            rawSktuneV1.values.mapNotNull { it.eqBank }
        val speakerProtBlocks = parsedContainers.values.flatMap { it.sections }.mapNotNull { it.sktune?.speakerProt } +
            rawSktuneV1.values.mapNotNull { it.speakerProt }
        val inspectorTree = buildInspectorTree(parsedContainers, baseSnapshot.liveParams)

        return AmpWorkspaceSnapshot(
            family = AmpFamily.AWINIC_AW88X,
            chips = chips,
            telemetry = baseSnapshot.telemetry,
            firmwareFiles = firmwareInfos,
            profiles = profiles,
            liveParams = baseSnapshot.liveParams,
            dspEqBanks = dspEqBanks,
            speakerProtBlocks = speakerProtBlocks,
            monitorProfiles = monitorProfiles,
            inspectorTree = inspectorTree,
            warnings = baseSnapshot.warnings,
        )
    }

    override fun applyBinaryOperations(
        targetPath: String,
        stockBytes: ByteArray,
        ops: List<AmpBinaryOperation>,
    ): AmpBinaryApplyOutcome {
        if (AwinicAcfCodec.parse(stockBytes, sourcePath = targetPath) == null) {
            if (com.nlsound.core.smartpa.codec.awinic.AwinicSktuneCodec.parseRawFile(stockBytes, targetPath) != null) {
                return com.nlsound.core.smartpa.codec.awinic.AwinicSktuneCodec.applyRawFileOperations(stockBytes, targetPath, ops)
            }
        }
        return AwinicAcfCodec.applyOperations(stockBytes, ops)
    }

    private fun buildMergedChips(
        input: AmpProbeInput,
        containers: Map<String, AcfContainerParsed>,
    ): List<AmpChipNode> {
        val devIndices = LinkedHashSet<Int>()
        val modelByIdx = HashMap<Int, String>()
        for (cnt in containers.values) {
            for (sec in cnt.sections) {
                if (sec.dataType == AwinicAcfCodec.SEC_TYPE_HDR_REG ||
                    sec.dataType == AwinicAcfCodec.SEC_TYPE_REG ||
                    sec.dataType == AwinicAcfCodec.SEC_TYPE_MULTIBIN ||
                    sec.dataType == AwinicAcfCodec.SEC_TYPE_MONITOR
                ) {
                    devIndices += sec.devIndex
                    val model = sec.chipType.ifBlank { sec.devName }
                    if (model.isNotBlank() && !model.contains("xx", ignoreCase = true)) {
                        modelByIdx[sec.devIndex] = model.uppercase()
                    } else if (model.isNotBlank()) {
                        modelByIdx.putIfAbsent(sec.devIndex, model.uppercase())
                    }
                }
            }
        }

        if (devIndices.isEmpty()) {
            return GenericLiveAlsaAmpAdapter.inspect(input).chips
        }

        val sortedIdx = devIndices.sorted()
        val sysfsChips = input.detectedChips
        return sortedIdx.mapIndexed { pos, devIdx ->
            val sysfs = sysfsChips.getOrNull(pos)
            val role = when (sortedIdx.size) {
                1 -> AmpChannelRole.ALL
                2 -> if (pos == 0) AmpChannelRole.LEFT else AmpChannelRole.RIGHT
                else -> when (pos) {
                    0 -> AmpChannelRole.LEFT
                    1 -> AmpChannelRole.RIGHT
                    2 -> AmpChannelRole.AUX_THIRD
                    else -> AmpChannelRole.QUAD_FOURTH
                }
            }
            val model = modelByIdx[devIdx]?.takeIf { it.isNotBlank() }
                ?: sysfs?.driverName?.uppercase()?.takeIf { it.isNotBlank() }
                ?: "AW882xx"
            AmpChipNode(
                chipIndex = devIdx,
                family = AmpFamily.AWINIC_AW88X,
                modelName = model,
                busType = sysfs?.busType ?: AmpBusType.I2C,
                busAddress = sysfs?.busAddress.orEmpty(),
                channelRole = role,
                hasOnboardDsp = true,
                driverVersion = sysfs?.procEntries?.get("drv_ver").orEmpty(),
            )
        }
    }

    private fun buildProfiles(
        containers: Map<String, AcfContainerParsed>,
    ): List<AmpProfileSnapshot> {
        val byProfile = LinkedHashMap<String, MutableList<AmpTunableParam>>()
        for ((path, cnt) in containers) {
            for (sec in cnt.sections) {
                if (sec.registers.isEmpty()) continue
                val profKey = sec.effectiveProfileKey
                val regsByAddr = sec.registers.associateBy { it.address }
                val specs = AwinicRegisterCatalog.specsFor(sec.chipType)
                for (spec in specs) {
                    val reg = regsByAddr[spec.regAddr] ?: continue
                    val mask = (1 shl spec.bitLen) - 1
                    val rawVal = (reg.value ushr spec.bitStart) and mask
                    val valueType = when {
                        spec.enumLabels.isNotEmpty() -> AmpControlValueType.ENUM
                        spec.bitLen == 1 -> AmpControlValueType.BOOL
                        else -> AmpControlValueType.INT
                    }
                    val current = when (valueType) {
                        AmpControlValueType.BOOL -> if (rawVal != 0) "1" else "0"
                        AmpControlValueType.ENUM -> spec.enumLabels[rawVal] ?: rawVal.toString()
                        else -> rawVal.toString()
                    }
                    val enumOptions = if (valueType == AmpControlValueType.ENUM) {
                        val maxIdx = maxOf(spec.enumLabels.keys.maxOrNull() ?: 0, rawVal).coerceAtMost(mask)
                        (0..maxIdx).map { spec.enumLabels[it] ?: it.toString() }
                    } else {
                        emptyList()
                    }
                    val uiMax = spec.uiMaxOverride?.let { maxOf(it, rawVal) } ?: mask
                    val paramId = "awinic:$path:@${sec.index}:reg=0x${spec.regAddr.toString(16)}:bit=${spec.bitStart}:len=${spec.bitLen}"
                    byProfile.getOrPut(profKey) { mutableListOf() } += AmpTunableParam(
                        id = paramId,
                        category = spec.category,
                        title = spec.title,
                        rawName = "${spec.semanticKey} (reg 0x${spec.regAddr.toString(16)}[${spec.bitStart + spec.bitLen - 1}:${spec.bitStart}])",
                        semanticKey = spec.semanticKey,
                        applyMode = AmpApplyMode.FIRMWARE_REBOOT,
                        valueType = valueType,
                        currentValue = current,
                        stockValue = current,
                        minValue = 0.0,
                        maxValue = uiMax.toDouble(),
                        step = 1.0,
                        unit = spec.unit,
                        enumOptions = enumOptions,
                        chipIndex = sec.devIndex,
                        profileName = profKey,
                        detailOnly = false,
                        isServiceOrUnknown = spec.detailOnly,
                        sourceFilePath = path,
                    )
                }
            }
        }
        return byProfile.entries.map { (name, params) ->
            val label = name.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
            AmpProfileSnapshot(
                name = name,
                displayLabel = label,
                params = params,
                isServiceOrTest = name in SERVICE_PROFILE_KEYS,
            )
        }
    }

    private fun buildMonitorProfiles(
        containers: Map<String, AcfContainerParsed>,
    ): List<AmpMonitorProfile> {
        val out = mutableListOf<AmpMonitorProfile>()
        val seen = HashSet<String>()
        for (cnt in containers.values) {
            for (sec in cnt.sections) {
                val mon = sec.monitor ?: continue
                if (mon.tempZones.isEmpty() && mon.volZones.isEmpty()) continue
                if (seen.add(mon.id)) {
                    out += mon
                }
            }
        }
        return out.sortedBy { it.chipIndex }
    }

    private fun buildInspectorTree(
        containers: Map<String, AcfContainerParsed>,
        liveParams: List<AmpTunableParam>,
    ): List<AmpRawInspectorNode> {
        val nodes = mutableListOf<AmpRawInspectorNode>()
        for ((path, cnt) in containers) {
            val fileName = path.substringAfterLast('/')
            val secNodes = cnt.sections.map { sec ->
                val children = mutableListOf<AmpRawInspectorNode>()
                if (sec.registers.isNotEmpty()) {
                    children += sec.registers.map { reg ->
                        AmpRawInspectorNode(
                            id = "$path:sec${sec.index}:reg:0x${reg.address.toString(16)}",
                            label = "REG 0x${reg.address.toString(16).padStart(2, '0')}",
                            subtitle = "0x${reg.value.toString(16).padStart(4, '0')}",
                            kind = "REG",
                        )
                    }
                }
                sec.monitor?.let { mon ->
                    children += AmpRawInspectorNode(
                        id = "$path:sec${sec.index}:mon:flags",
                        label = "Flags 0x${mon.enableFlagRaw.toString(16)}",
                        subtitle = "en=${mon.monitorEnabled} vbat=${mon.volEnabled} temp=${mon.tempEnabled} gain=${mon.gainEnabled} vmax=${mon.vmaxEnabled} ipeak=${mon.ipeakEnabled}",
                        kind = "GROUP",
                    )
                    if (mon.volZones.isNotEmpty()) {
                        children += AmpRawInspectorNode(
                            id = "$path:sec${sec.index}:mon:vol",
                            label = "VBAT Zones (${mon.volZones.size})",
                            kind = "GROUP",
                            children = mon.volZones.map { z ->
                                AmpRawInspectorNode(
                                    id = "$path:sec${sec.index}:mon:vol:${z.index}",
                                    label = "${z.minVal}–${z.maxVal} mV",
                                    subtitle = "gain=${"%.2f".format(z.gainDb)} dB · vmax=${"%.2f".format(z.vmaxDb)} dB · ipeak=${z.ipeakRaw ushr mon.ipeakShift}",
                                    kind = "ZONE",
                                )
                            },
                        )
                    }
                    if (mon.tempZones.isNotEmpty()) {
                        children += AmpRawInspectorNode(
                            id = "$path:sec${sec.index}:mon:temp",
                            label = "Temp Zones (${mon.tempZones.size})",
                            kind = "GROUP",
                            children = mon.tempZones.map { z ->
                                AmpRawInspectorNode(
                                    id = "$path:sec${sec.index}:mon:temp:${z.index}",
                                    label = "${z.minVal}–${z.maxVal} °C",
                                    subtitle = "gain=${"%.2f".format(z.gainDb)} dB · vmax=${"%.2f".format(z.vmaxDb)} dB · ipeak=${z.ipeakRaw ushr mon.ipeakShift}",
                                    kind = "ZONE",
                                )
                            },
                        )
                    }
                }
                sec.sktune?.let { sk ->
                    sk.eqBank?.let { eq ->
                        children += AmpRawInspectorNode(
                            id = "$path:sec${sec.index}:skt:eq",
                            label = "SKTune EQ (${eq.bands.size} bands)",
                            subtitle = "${eq.channelCount} ch · ${eq.sampleRateHz} Hz",
                            kind = "GROUP",
                        )
                    }
                    sk.speakerProt?.let { sp ->
                        val ch0 = sp.channels.firstOrNull()
                        children += AmpRawInspectorNode(
                            id = "$path:sec${sec.index}:skt:prot",
                            label = "SKTune Protection",
                            subtitle = "Xmax=${ch0?.xmaxMm?.let { "%.2f mm".format(it) } ?: "-"} · Tmax=${ch0?.tmaxC ?: "-"} °C · Lim=${ch0?.exGainLimitDb?.let { "%.1f dB".format(it) } ?: "-"}",
                            kind = "GROUP",
                        )
                    }
                }
                AmpRawInspectorNode(
                    id = "$path:sec:${sec.index}",
                    label = "[${sec.index}] ${AwinicAcfCodec.secTypeLabel(sec.dataType)} · dev${sec.devIndex} · ${sec.effectiveProfileKey}",
                    subtitle = "${sec.chipType} · ${sec.dataSize} B · CRC8 ${if (sec.crc8Valid) "OK" else "BAD"}" +
                        when (sec.sum32Valid) {
                            true -> " · SUM OK"
                            false -> " · SUM BAD"
                            null -> ""
                        },
                    kind = "GROUP",
                    children = children,
                )
            }
            nodes += AmpRawInspectorNode(
                id = "acf:$path",
                label = fileName,
                subtitle = "ACF v${cnt.acfVersion} · ${cnt.project.ifBlank { cnt.custom }} · ${cnt.sections.size} sec · ${if (cnt.allChecksumsValid) "CRC OK" else "CHECK"}",
                kind = "FILE",
                children = secNodes,
            )
        }
        if (liveParams.isNotEmpty()) {
            nodes += AmpRawInspectorNode(
                id = "alsa:awinic:live",
                label = "ALSA Controls (${liveParams.size})",
                kind = "GROUP",
                children = liveParams.map { p ->
                    AmpRawInspectorNode(
                        id = p.id,
                        label = p.rawName,
                        subtitle = p.currentValue,
                        kind = "CTL",
                    )
                },
            )
        }
        return nodes
    }
}
