package com.nlsound.core.smartpa.adapter

import com.nlsound.core.smartpa.codec.tfa.TfaBitfieldCatalog
import com.nlsound.core.smartpa.codec.tfa.TfaBitfieldEntry
import com.nlsound.core.smartpa.codec.tfa.TfaContainerCodec
import com.nlsound.core.smartpa.codec.tfa.TfaContainerParsed
import com.nlsound.core.smartpa.model.AmpApplyMode
import com.nlsound.core.smartpa.model.AmpBusType
import com.nlsound.core.smartpa.model.AmpCapabilityCategory
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpChipNode
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpFirmwareFileInfo
import com.nlsound.core.smartpa.model.AmpFirmwareRole
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.model.AmpProfileSnapshot
import com.nlsound.core.smartpa.model.AmpRawInspectorNode
import com.nlsound.core.smartpa.model.AmpTunableParam
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.verify.AmpPureKotlinVerifier

object Tfa98xxAdapter : AmpVendorAdapter {
    override val family: AmpFamily = AmpFamily.TFA98XX

    override fun supports(input: AmpProbeInput): Boolean {
        if (input.firmwarePaths.any {
                val n = it.substringAfterLast('/').lowercase()
                n.startsWith("tfa") && n.endsWith(".cnt")
            }
        ) {
            return true
        }
        if (input.detectedChips.any {
                val tok = "${it.driverName} ${it.compatible}".lowercase()
                tok.contains("tfa98") || tok.contains("tfa99")
            }
        ) {
            return true
        }
        return input.alsaControls.any {
            val n = it.name.lowercase()
            n.startsWith("tfa98") || n.startsWith("tfa99") || n.startsWith("tfa ") || n.startsWith("tfa_")
        }
    }

    override fun inspect(
        input: AmpProbeInput,
        stockFileBytes: Map<String, ByteArray>,
    ): AmpWorkspaceSnapshot {
        val baseSnapshot = GenericLiveAlsaAmpAdapter.inspect(input, stockFileBytes)
        val cntPaths = input.firmwarePaths
            .filter {
                val n = it.substringAfterLast('/').lowercase()
                n.startsWith("tfa") && n.endsWith(".cnt")
            }
            .distinct()
            .sorted()

        val parsedContainers = LinkedHashMap<String, TfaContainerParsed>()
        val firmwareInfos = mutableListOf<AmpFirmwareFileInfo>()
        for (path in cntPaths) {
            val bytes = stockFileBytes[path]
            val parsed = bytes?.let { TfaContainerCodec.parse(it) }
            if (parsed != null) {
                parsedContainers[path] = parsed
                firmwareInfos += AmpFirmwareFileInfo(
                    path = path,
                    family = AmpFamily.TFA98XX,
                    role = AmpFirmwareRole.CONTAINER,
                    sizeBytes = bytes.size.toLong(),
                    validHeader = parsed.crcValid,
                    formatTag = parsed.magic,
                    summary = "${parsed.chipType.ifBlank { "TFA98xx" }} · ${parsed.devices.size} dev · CRC ${if (parsed.crcValid) "OK" else "BAD"}",
                )
            } else {
                val report = bytes?.let { AmpPureKotlinVerifier.verifyBytes(path, it) }
                firmwareInfos += AmpFirmwareFileInfo(
                    path = path,
                    family = AmpFamily.TFA98XX,
                    role = AmpFirmwareRole.CONTAINER,
                    sizeBytes = bytes?.size?.toLong() ?: 0L,
                    validHeader = report?.ok ?: false,
                    formatTag = report?.formatTag.orEmpty(),
                    summary = report?.error?.ifBlank { "${report.formatTag} OK" } ?: "Not loaded",
                )
            }
        }

        val chips = buildMergedChips(input, parsedContainers.values.firstOrNull())
        val profiles = buildProfiles(parsedContainers)
        val profileNames = profiles.map { it.name.lowercase() }.toSet()
        val telemetry = enrichTelemetryFromAlsa(input, chips, profileNames, baseSnapshot.telemetry)
        val inspectorTree = buildInspectorTree(parsedContainers, baseSnapshot.liveParams)

        return AmpWorkspaceSnapshot(
            family = AmpFamily.TFA98XX,
            chips = chips,
            telemetry = telemetry,
            firmwareFiles = firmwareInfos,
            profiles = profiles,
            liveParams = baseSnapshot.liveParams,
            inspectorTree = inspectorTree,
            warnings = baseSnapshot.warnings,
        )
    }

    private fun normalizeI2cHexAddr(raw: String): String {
        val low = raw.trim().lowercase()
        if (low.startsWith("0x")) return "0x" + low.removePrefix("0x").trimStart('0').ifEmpty { "0" }
        if (low.contains('-')) return "0x" + low.substringAfter('-').trimStart('0').ifEmpty { "0" }
        return low
    }

    private val nonSpeakerCalibKeywords = listOf(
        "ultrasound", "hph", "headphone", "headset", "mic", "adc",
    )

    private fun enrichTelemetryFromAlsa(
        input: AmpProbeInput,
        chips: List<AmpChipNode>,
        profileNames: Set<String>,
        existing: List<com.nlsound.core.smartpa.model.AmpLiveTelemetry>,
    ): List<com.nlsound.core.smartpa.model.AmpLiveTelemetry> {
        val byChip = existing.associateBy { it.chipIndex }.toMutableMap()
        val missing = chips.any { byChip[it.chipIndex]?.re0MilliOhm == null }
        if (!missing) return existing

        val candidates = input.alsaControls.filter { ctl ->
            val low = ctl.name.lowercase().trim()
            val t = ctl.type.uppercase()
            val isInt = t == "INT" || t == "INTEGER" || t == "INT64"
            val isExcluded = nonSpeakerCalibKeywords.any { low.contains(it) }
            val isImpedName = !isExcluded && (
                (low.contains("tfa") && (low.contains("re25") || low.contains("imped") || low.contains("calib"))) ||
                    low.contains("default impedance") ||
                    low.endsWith(" calibration")
                )
            isInt && isImpedName && (ctl.max == null || ctl.max > 100L)
        }.sortedWith(
            compareBy<com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot> { ctl ->
                val low = ctl.name.lowercase().trim()
                val prefix = low.removeSuffix(" calibration").trim()
                when {
                    low.endsWith(" calibration") && prefix in profileNames -> 0
                    low.contains("tfa") -> 1
                    else -> 2
                }
            }.thenByDescending { it.count == chips.size },
        )
        val numRegex = Regex("""\d+""")
        for (ctl in candidates) {
            val vals = numRegex.findAll(ctl.value)
                .mapNotNull { it.value.toIntOrNull() }
                .filter { it in 2000..30000 }
                .toList()
            if (vals.isEmpty()) continue
            vals.forEachIndexed { idx, re0 ->
                if (idx >= chips.size) return@forEachIndexed
                val cur = byChip[idx]
                if (cur?.re0MilliOhm == null) {
                    byChip[idx] = (cur ?: com.nlsound.core.smartpa.model.AmpLiveTelemetry(
                        chipIndex = idx,
                        busAddress = chips[idx].busAddress,
                    )).copy(re0MilliOhm = re0, source = "alsa")
                }
            }
        }
        return byChip.values.sortedBy { it.chipIndex }
    }

    override fun applyBinaryOperations(
        targetPath: String,
        stockBytes: ByteArray,
        ops: List<AmpBinaryOperation>,
    ): AmpBinaryApplyOutcome {
        return TfaContainerCodec.applyOperations(stockBytes, ops)
    }

    private fun buildMergedChips(
        input: AmpProbeInput,
        primaryCnt: TfaContainerParsed?,
    ): List<AmpChipNode> {
        val procByAddr = input.detectedChips.associateBy { normalizeI2cHexAddr(it.busAddress) }
        val cntDevices = primaryCnt?.devices.orEmpty()
        if (cntDevices.isEmpty()) {
            return GenericLiveAlsaAmpAdapter.inspect(input).chips
        }
        return cntDevices.mapIndexed { idx, dev ->
            val addr = "0x${dev.address.toString(16)}"
            val proc = (procByAddr[normalizeI2cHexAddr(addr)] ?: input.detectedChips.getOrNull(idx))?.procEntries.orEmpty()
            val role = when (cntDevices.size) {
                1 -> AmpChannelRole.ALL
                2 -> if (idx == 0) AmpChannelRole.LEFT else AmpChannelRole.RIGHT
                else -> when (idx) {
                    0 -> AmpChannelRole.LEFT
                    1 -> AmpChannelRole.RIGHT
                    2 -> AmpChannelRole.AUX_THIRD
                    else -> AmpChannelRole.QUAD_FOURTH
                }
            }
            val model = primaryCnt?.chipType?.takeIf { it.isNotBlank() }?.let { "TFA$it" } ?: "TFA98xx"
            AmpChipNode(
                chipIndex = idx,
                family = AmpFamily.TFA98XX,
                modelName = model,
                busType = AmpBusType.I2C,
                busAddress = addr,
                channelRole = role,
                hasOnboardDsp = true,
                driverVersion = proc["version"].orEmpty(),
                fwState = proc["fw-state"].orEmpty(),
                dspState = proc["dsp-state"].orEmpty(),
            )
        }
    }

    private fun buildProfiles(
        containers: Map<String, TfaContainerParsed>,
    ): List<AmpProfileSnapshot> {
        val byProfile = LinkedHashMap<String, MutableList<AmpTunableParam>>()
        val offsetUsers = HashMap<String, MutableSet<Int>>()
        for ((path, cnt) in containers) {
            for (dev in cnt.devices) {
                for (bf in dev.bitfields) {
                    if (TfaBitfieldCatalog.lookup(bf.fieldCode, cnt.chipType) == null) continue
                    val key = "$path|${TfaContainerCodec.DEVICE_INIT_PROFILE}|${bf.fileOffset}"
                    offsetUsers.getOrPut(key) { HashSet() } += dev.deviceIndex
                }
                for (prof in dev.profiles) {
                    for (bf in prof.bitfields) {
                        if (bf.isDefaultSection) continue
                        val key = "$path|${prof.name}|${bf.fileOffset}"
                        offsetUsers.getOrPut(key) { HashSet() } += dev.deviceIndex
                    }
                }
            }
        }
        val seenOffsets = HashSet<String>()

        for ((path, cnt) in containers) {
            for (dev in cnt.devices) {
                val devAddrLabel = "0x${dev.address.toString(16)}"
                for (bf in dev.bitfields) {
                    val meta = TfaBitfieldCatalog.lookup(bf.fieldCode, cnt.chipType) ?: continue
                    val dedupKey = "$path|${TfaContainerCodec.DEVICE_INIT_PROFILE}|${bf.fileOffset}"
                    if (!seenOffsets.add(dedupKey)) continue
                    val isShared = (offsetUsers[dedupKey]?.size ?: 1) > 1
                    byProfile.getOrPut(TfaContainerCodec.DEVICE_INIT_PROFILE) { mutableListOf() } +=
                        bitfieldToParam(
                            path = path,
                            profileName = TfaContainerCodec.DEVICE_INIT_PROFILE,
                            chipIndex = if (isShared) null else dev.deviceIndex,
                            chipAddrLabel = if (isShared) "" else devAddrLabel,
                            bf = bf,
                            title = meta.friendlyTitle,
                            rawName = "${meta.shortName} (0x${bf.fieldCode.toString(16)}, reg 0x${bf.register.toString(16)}[${bf.bitPos + bf.bitLen - 1}:${bf.bitPos}])",
                            semanticKey = meta.shortName,
                            category = meta.category,
                            detailOnly = meta.detailOnly,
                            enumLabels = meta.enumLabels,
                            unit = meta.unit,
                        )
                }

                for (prof in dev.profiles) {
                    for (bf in prof.bitfields) {
                        if (bf.isDefaultSection) continue
                        val meta = TfaBitfieldCatalog.lookup(bf.fieldCode, cnt.chipType)
                        val dedupKey = "$path|${prof.name}|${bf.fileOffset}"
                        if (!seenOffsets.add(dedupKey)) continue
                        val isShared = (offsetUsers[dedupKey]?.size ?: 1) > 1
                        byProfile.getOrPut(prof.name) { mutableListOf() } +=
                            bitfieldToParam(
                                path = path,
                                profileName = prof.name,
                                chipIndex = if (isShared) null else dev.deviceIndex,
                                chipAddrLabel = if (isShared) "" else devAddrLabel,
                                bf = bf,
                                title = meta?.friendlyTitle ?: "Bitfield 0x${bf.fieldCode.toString(16)}",
                                rawName = "${meta?.shortName ?: "BF"} (0x${bf.fieldCode.toString(16)}, reg 0x${bf.register.toString(16)}[${bf.bitPos + bf.bitLen - 1}:${bf.bitPos}])",
                                semanticKey = meta?.shortName.orEmpty(),
                                category = meta?.category ?: AmpCapabilityCategory.RAW_REGISTER,
                                detailOnly = meta?.detailOnly ?: true,
                                enumLabels = meta?.enumLabels.orEmpty(),
                                unit = meta?.unit.orEmpty(),
                            )
                    }
                }
            }
        }

        return byProfile.entries.map { (name, params) ->
            val label = when (name) {
                TfaContainerCodec.DEVICE_INIT_PROFILE -> "Device Init"
                else -> name.replaceFirstChar { it.uppercaseChar() }
            }
            val low = name.lowercase()
            val isService = low.endsWith(".cal") ||
                low.contains("calibrat") ||
                low.contains("mmi") ||
                low.contains("test")
            AmpProfileSnapshot(
                name = name,
                displayLabel = label,
                params = params,
                isServiceOrTest = isService,
            )
        }
    }

    private fun bitfieldToParam(
        path: String,
        profileName: String,
        chipIndex: Int?,
        chipAddrLabel: String,
        bf: TfaBitfieldEntry,
        title: String,
        rawName: String,
        semanticKey: String = "",
        category: AmpCapabilityCategory,
        detailOnly: Boolean,
        enumLabels: Map<Int, String>,
        unit: String,
    ): AmpTunableParam {
        val valueType = when {
            enumLabels.isNotEmpty() -> AmpControlValueType.ENUM
            bf.bitLen == 1 -> AmpControlValueType.BOOL
            else -> AmpControlValueType.INT
        }
        val current = when (valueType) {
            AmpControlValueType.BOOL -> if (bf.value != 0) "1" else "0"
            AmpControlValueType.ENUM -> enumLabels[bf.value] ?: bf.value.toString()
            else -> bf.value.toString()
        }
        val enumOptions = if (valueType == AmpControlValueType.ENUM) {
            val maxIdx = maxOf(enumLabels.keys.maxOrNull() ?: 0, bf.value).coerceAtMost(bf.maxValue)
            (0..maxIdx).map { enumLabels[it] ?: it.toString() }
        } else {
            emptyList()
        }
        return AmpTunableParam(
            id = "tfa:$path:$profileName:@0x${bf.fileOffset.toString(16)}:0x${bf.fieldCode.toString(16)}",
            category = category,
            title = title,
            rawName = if (chipAddrLabel.isNotBlank()) "$rawName · $chipAddrLabel" else rawName,
            semanticKey = semanticKey,
            applyMode = AmpApplyMode.FIRMWARE_REBOOT,
            valueType = valueType,
            currentValue = current,
            stockValue = current,
            minValue = 0.0,
            maxValue = bf.maxValue.toDouble(),
            step = 1.0,
            unit = unit,
            enumOptions = enumOptions,
            chipIndex = chipIndex,
            profileName = profileName,
            detailOnly = false,
            isServiceOrUnknown = detailOnly,
            sourceFilePath = path,
        )
    }

    private fun buildInspectorTree(
        containers: Map<String, TfaContainerParsed>,
        liveParams: List<AmpTunableParam>,
    ): List<AmpRawInspectorNode> {
        val nodes = mutableListOf<AmpRawInspectorNode>()
        for ((path, cnt) in containers) {
            val fileName = path.substringAfterLast('/')
            val devNodes = cnt.devices.map { dev ->
                val children = mutableListOf<AmpRawInspectorNode>()
                if (dev.registers.isNotEmpty()) {
                    children += AmpRawInspectorNode(
                        id = "$path:dev${dev.deviceIndex}:regs",
                        label = "Registers (${dev.registers.size})",
                        kind = "GROUP",
                        children = dev.registers.map { reg ->
                            AmpRawInspectorNode(
                                id = "$path:reg:${reg.fileOffset}",
                                label = "REG 0x${reg.address.toString(16).padStart(2, '0')}",
                                subtitle = "val=0x${reg.value.toString(16)} mask=0x${reg.mask.toString(16)}",
                                kind = "REG",
                            )
                        },
                    )
                }
                if (dev.bitfields.isNotEmpty()) {
                    children += AmpRawInspectorNode(
                        id = "$path:dev${dev.deviceIndex}:bfs",
                        label = "Device Bitfields (${dev.bitfields.size})",
                        kind = "GROUP",
                        children = dev.bitfields.map { bf ->
                            val meta = TfaBitfieldCatalog.lookup(bf.fieldCode, cnt.chipType)
                            AmpRawInspectorNode(
                                id = "$path:bf:${bf.fileOffset}",
                                label = "${meta?.shortName ?: "BF"} 0x${bf.fieldCode.toString(16).padStart(4, '0')}",
                                subtitle = "reg=0x${bf.register.toString(16)}[${bf.bitPos + bf.bitLen - 1}:${bf.bitPos}] val=${bf.value}",
                                kind = "BITFIELD",
                            )
                        },
                    )
                }
                if (dev.files.isNotEmpty()) {
                    children += AmpRawInspectorNode(
                        id = "$path:dev${dev.deviceIndex}:files",
                        label = "Embedded Files (${dev.files.size})",
                        kind = "GROUP",
                        children = dev.files.map { f ->
                            AmpRawInspectorNode(
                                id = "$path:file:${f.fileOffset}",
                                label = f.name,
                                subtitle = "${f.size} B" + if (f.isPatch) " · patch" else "",
                                kind = "FILE",
                            )
                        },
                    )
                }
                for (prof in dev.profiles) {
                    val activeBfs = prof.bitfields.filterNot { it.isDefaultSection }
                    val defaultBfs = prof.bitfields.filter { it.isDefaultSection }
                    children += AmpRawInspectorNode(
                        id = "$path:dev${dev.deviceIndex}:prof:${prof.name}:${prof.fileOffset}",
                        label = "Profile: ${prof.name}",
                        subtitle = "${activeBfs.size} active / ${defaultBfs.size} default BFs · ${prof.files.size} files",
                        kind = "PROFILE",
                        children = prof.bitfields.map { bf ->
                            val meta = TfaBitfieldCatalog.lookup(bf.fieldCode, cnt.chipType)
                            val tag = if (bf.isDefaultSection) "DEFAULT" else "ACTIVE"
                            AmpRawInspectorNode(
                                id = "$path:pbf:${prof.fileOffset}:${bf.fileOffset}",
                                label = "[$tag] ${meta?.shortName ?: "BF"} 0x${bf.fieldCode.toString(16).padStart(4, '0')}",
                                subtitle = "reg=0x${bf.register.toString(16)}[${bf.bitPos + bf.bitLen - 1}:${bf.bitPos}] val=${bf.value} @0x${bf.fileOffset.toString(16)}",
                                kind = "BITFIELD",
                            )
                        },
                    )
                }
                AmpRawInspectorNode(
                    id = "$path:dev${dev.deviceIndex}",
                    label = "Device 0x${dev.address.toString(16)} (${dev.name})",
                    subtitle = "${dev.profiles.size} profiles · ${dev.bitfields.size} init BFs · ${dev.registers.size} regs",
                    kind = "DEVICE",
                    children = children,
                )
            }
            nodes += AmpRawInspectorNode(
                id = path,
                label = "$fileName (${cnt.magic})",
                subtitle = "${cnt.customer}/${cnt.application}/${cnt.chipType} · ${cnt.size} B · CRC ${if (cnt.crcValid) "OK" else "BAD"}",
                kind = "CONTAINER",
                children = devNodes,
            )
        }
        if (liveParams.isNotEmpty()) {
            nodes += AmpRawInspectorNode(
                id = "live_alsa",
                label = "Live ALSA Controls (${liveParams.size})",
                kind = "GROUP",
                children = liveParams.map { lp ->
                    AmpRawInspectorNode(
                        id = lp.id,
                        label = lp.title,
                        subtitle = "${lp.valueType.name} = ${lp.currentValue}",
                        kind = "ALSA",
                    )
                },
            )
        }
        return nodes
    }
}
