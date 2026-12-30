package com.nlsound.core.smartpa.adapter

import com.nlsound.core.smartpa.codec.cirrus.CirrusAuxFileCodec
import com.nlsound.core.smartpa.codec.cirrus.CirrusBincfgParsed
import com.nlsound.core.smartpa.codec.cirrus.CirrusControlCatalog
import com.nlsound.core.smartpa.codec.cirrus.CirrusDeltaTextParsed
import com.nlsound.core.smartpa.codec.cirrus.CirrusWmdrCodec
import com.nlsound.core.smartpa.codec.cirrus.CirrusWmfwCodec
import com.nlsound.core.smartpa.codec.cirrus.WmdrParsed
import com.nlsound.core.smartpa.codec.cirrus.WmfwAlgControlBlock
import com.nlsound.core.smartpa.codec.cirrus.WmfwAlgRegion
import com.nlsound.core.smartpa.codec.cirrus.WmfwParsed
import com.nlsound.core.smartpa.model.AmpApplyMode
import com.nlsound.core.smartpa.model.AmpBusType
import com.nlsound.core.smartpa.model.AmpCapabilityCategory
import com.nlsound.core.smartpa.model.AmpChannelRole
import com.nlsound.core.smartpa.model.AmpChipNode
import com.nlsound.core.smartpa.model.AmpControlValueType
import com.nlsound.core.smartpa.model.AmpFamily
import com.nlsound.core.smartpa.model.AmpFirmwareFileInfo
import com.nlsound.core.smartpa.model.AmpLiveTelemetry
import com.nlsound.core.smartpa.model.AmpProbeInput
import com.nlsound.core.smartpa.model.AmpProfileSnapshot
import com.nlsound.core.smartpa.model.AmpRawInspectorNode
import com.nlsound.core.smartpa.model.AmpTunableParam
import com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot
import com.nlsound.core.smartpa.recipe.AmpBinaryOperation
import com.nlsound.core.smartpa.verify.AmpPureKotlinVerifier
import com.nlsound.core.smartpa.verify.AmpVerificationReport

/**
 * Cirrus Logic SmartPA adapter supporting CS35L41 / CS35L41B / CS35L45 / CS35L56 / CS40Lxx.
 * - `.wmfw` DSP executable firmware is inspected strictly read-only.
 * - `.bin` (`WMDR`) coefficient containers are parsed, cross-referenced with `.wmfw` 0xF2 symbols,
 *   and support targeted lossless patching.
 * - Live ALSA / `cs_dsp` controls are classified safely (preserving multi-bit Noise Gate registers).
 */
object CirrusAdapter : AmpVendorAdapter {
    override val family: AmpFamily = AmpFamily.CIRRUS_CS35L

    override fun supports(input: AmpProbeInput): Boolean {
        if (input.firmwarePaths.any { AmpPureKotlinVerifier.detectFamilyByPath(it) == AmpFamily.CIRRUS_CS35L }) {
            return true
        }
        if (input.detectedChips.any {
                val tok = "${it.driverName} ${it.compatible}".lowercase()
                tok.contains("cs35l") || tok.contains("cs40l") || tok.contains("cirrus")
            }
        ) {
            return true
        }
        return input.alsaControls.any { CirrusControlCatalog.isStrongCirrusControlName(it.name) }
    }

    override fun inspect(
        input: AmpProbeInput,
        stockFileBytes: Map<String, ByteArray>,
    ): AmpWorkspaceSnapshot {
        val baseSnapshot = GenericLiveAlsaAmpAdapter.inspect(input, stockFileBytes)
        val cirrusPaths = input.firmwarePaths
            .filter { AmpPureKotlinVerifier.detectFamilyByPath(it) == AmpFamily.CIRRUS_CS35L }
            .distinct()
            .sorted()

        val parsedWmfw = LinkedHashMap<String, WmfwParsed>()
        val wmfwControlsByAlgId = LinkedHashMap<Int, WmfwAlgControlBlock>()
        val algRegionsByAlgId = LinkedHashMap<Int, WmfwAlgRegion>()
        for (path in cirrusPaths) {
            val bytes = stockFileBytes[path] ?: continue
            if (path.endsWith(".wmfw", ignoreCase = true) || CirrusWmfwCodec.isWmfwMagic(bytes)) {
                val wmfw = CirrusWmfwCodec.parse(bytes, sourcePath = path)
                parsedWmfw[path] = wmfw
                if (wmfw.valid) {
                    for (alg in wmfw.algorithmControls) {
                        wmfwControlsByAlgId.putIfAbsent(alg.algId, alg)
                    }
                    for (rgn in wmfw.allAlgRegions()) {
                        algRegionsByAlgId.putIfAbsent(rgn.algId, rgn)
                    }
                    wmfw.haloIdHeader?.let { idHdr ->
                        algRegionsByAlgId.putIfAbsent(
                            idHdr.fwId,
                            WmfwAlgRegion(
                                algId = idHdr.fwId,
                                versionRaw = idHdr.fwVerRaw,
                                versionText = idHdr.fwVerText,
                                xmBase = idHdr.xmBase,
                                xmSize = idHdr.xmSize,
                                ymBase = idHdr.ymBase,
                                ymSize = idHdr.ymSize,
                            ),
                        )
                    }
                    wmfw.adspIdHeader?.let { idHdr ->
                        algRegionsByAlgId.putIfAbsent(
                            idHdr.fwId,
                            WmfwAlgRegion(
                                algId = idHdr.fwId,
                                versionRaw = idHdr.fwVerRaw,
                                versionText = idHdr.fwVerText,
                                xmBase = idHdr.xmOrDmBase,
                                xmSize = 0,
                                ymBase = idHdr.ymBase,
                                ymSize = 0,
                            ),
                        )
                    }
                }
            }
        }

        val parsedWmdr = LinkedHashMap<String, WmdrParsed>()
        val parsedBincfg = LinkedHashMap<String, CirrusBincfgParsed>()
        val parsedDeltaTexts = LinkedHashMap<String, CirrusDeltaTextParsed>()
        val compatibilityWarnings = mutableListOf<String>()
        for (path in cirrusPaths) {
            val bytes = stockFileBytes[path] ?: continue
            if (path in parsedWmfw) continue
            when {
                path.endsWith(".bincfg", ignoreCase = true) || CirrusAuxFileCodec.isBincfgMagic(bytes) -> {
                    parsedBincfg[path] = CirrusAuxFileCodec.parseBincfg(bytes, sourcePath = path)
                }
                path.endsWith(".txt", ignoreCase = true) -> {
                    parsedDeltaTexts[path] = CirrusAuxFileCodec.parseDeltaText(bytes, sourcePath = path)
                }
                CirrusWmdrCodec.isWmdrMagic(bytes) || path.endsWith(".bin", ignoreCase = true) -> {
                    val wmdr = CirrusWmdrCodec.parse(
                        bytes = bytes,
                        sourcePath = path,
                        wmfwControlsByAlgId = wmfwControlsByAlgId,
                        algRegionsByAlgId = algRegionsByAlgId,
                    )
                    parsedWmdr[path] = wmdr
                    if (wmdr.valid) {
                        val fileName = path.substringAfterLast('/')
                        val wmfwFwVer = parsedWmfw.values.firstNotNullOfOrNull { it.firmwareVersionRaw()?.takeIf { v -> v != 0 } }
                        if (wmfwFwVer != null && wmdr.fwRevisionRaw != 0 && wmdr.fwRevisionRaw != wmfwFwVer) {
                            compatibilityWarnings += "$fileName: WMDR fw rev ${CirrusWmfwCodec.formatVersionTriplet(wmdr.fwRevisionRaw)} != WMFW ${CirrusWmfwCodec.formatVersionTriplet(wmfwFwVer)}"
                        }
                        for (blk in wmdr.blocks) {
                            if (blk.algVerRaw == 0) continue
                            val expectedAlg = algRegionsByAlgId[blk.algId] ?: continue
                            val blkVer = blk.algVerRaw ushr 8
                            if (expectedAlg.versionRaw != 0 && blkVer != expectedAlg.versionRaw) {
                                compatibilityWarnings += "$fileName: alg 0x${blk.algId.toString(16)} ver ${CirrusWmfwCodec.formatVersionTriplet(blkVer)} != WMFW ${expectedAlg.versionText}"
                            }
                        }
                    }
                }
            }
        }

        val firmwareInfos = cirrusPaths.map { path ->
            val wmfw = parsedWmfw[path]
            val wmdr = parsedWmdr[path]
            val bincfg = parsedBincfg[path]
            val deltaTxt = parsedDeltaTexts[path]
            val bytes = stockFileBytes[path]
            when {
                wmfw != null -> {
                    val algVer = wmfw.allAlgRegions().firstOrNull()?.versionText
                    val ctlCount = wmfw.algorithmControls.sumOf { it.controls.size }
                    AmpFirmwareFileInfo(
                        path = path,
                        family = AmpFamily.CIRRUS_CS35L,
                        role = AmpPureKotlinVerifier.detectRoleByPath(path),
                        sizeBytes = bytes?.size?.toLong() ?: 0L,
                        validHeader = wmfw.valid,
                        formatTag = "WMFW v${wmfw.formatVersion}",
                        summary = if (wmfw.valid) {
                            buildString {
                                append(wmfw.coreName)
                                if (!algVer.isNullOrBlank()) append(" · v").append(algVer)
                                append(" · ").append(ctlCount).append(" ctls")
                                append(" · read-only")
                            }
                        } else {
                            wmfw.error
                        },
                    )
                }
                wmdr != null -> {
                    val pp = wmdr.passport
                    AmpFirmwareFileInfo(
                        path = path,
                        family = AmpFamily.CIRRUS_CS35L,
                        role = AmpPureKotlinVerifier.detectRoleByPath(path),
                        sizeBytes = bytes?.size?.toLong() ?: 0L,
                        validHeader = wmdr.valid,
                        formatTag = "WMDR v${wmdr.formatVersion}",
                        summary = if (wmdr.valid) {
                            buildString {
                                append(pp?.amplifierModel?.ifBlank { wmdr.coreName } ?: wmdr.coreName)
                                if (!pp?.deployGroup.isNullOrBlank()) append(" · ").append(pp.deployGroup)
                                if (pp?.amplifierGainDb != null) append(" · ").append(pp.amplifierGainDb).append(" dB")
                                append(" · ").append(wmdr.blocks.size).append(" blk")
                            }
                        } else {
                            wmdr.error
                        },
                    )
                }
                bincfg != null -> {
                    AmpFirmwareFileInfo(
                        path = path,
                        family = AmpFamily.CIRRUS_CS35L,
                        role = com.nlsound.core.smartpa.model.AmpFirmwareRole.REG_CONFIG,
                        sizeBytes = bytes?.size?.toLong() ?: 0L,
                        validHeader = bincfg.valid,
                        formatTag = if (bincfg.valid) "BINCFG v${bincfg.version}" else "BINCFG",
                        summary = if (bincfg.valid) "${bincfg.entryCount} entries · read-only" else bincfg.error,
                    )
                }
                deltaTxt != null -> {
                    AmpFirmwareFileInfo(
                        path = path,
                        family = AmpFamily.CIRRUS_CS35L,
                        role = com.nlsound.core.smartpa.model.AmpFirmwareRole.REG_CONFIG,
                        sizeBytes = bytes?.size?.toLong() ?: 0L,
                        validHeader = deltaTxt.valid,
                        formatTag = "DELTA_TXT",
                        summary = if (deltaTxt.valid) {
                            "${deltaTxt.entries.size} entries · ${deltaTxt.referencedBins.size} bins · read-only"
                        } else {
                            deltaTxt.error
                        },
                    )
                }
                else -> {
                    val report = bytes?.let { verifyBytes(path, it) }
                    AmpFirmwareFileInfo(
                        path = path,
                        family = AmpFamily.CIRRUS_CS35L,
                        role = AmpPureKotlinVerifier.detectRoleByPath(path),
                        sizeBytes = bytes?.size?.toLong() ?: 0L,
                        validHeader = report?.ok ?: false,
                        formatTag = report?.formatTag.orEmpty(),
                        summary = report?.error?.ifBlank { "${report.formatTag} OK" } ?: "Not loaded",
                    )
                }
            }
        }

        val (chips, prefixToChipIdx) = buildChipsAndPrefixMap(input, parsedWmfw, parsedWmdr)

        val liveParams = input.alsaControls
            .filter { CirrusControlCatalog.isCirrusControlName(it.name) }
            .map { ctl ->
                val (prefix, _) = CirrusControlCatalog.parseChannelPrefix(ctl.name)
                val chipIdx = prefix?.lowercase()?.let { prefixToChipIdx[it] }
                    ?: if (chips.size == 1) chips.first().chipIndex else null
                CirrusControlCatalog.classifyControl(ctl, chipIdx)
            }

        val alsaTelemetry = CirrusControlCatalog.extractAlsaTelemetry(
            alsaControls = input.alsaControls,
            chips = chips,
            prefixToChipIdx = prefixToChipIdx,
        )
        val mergedTelemetry = mergeTelemetry(baseSnapshot.telemetry, alsaTelemetry)
        val profiles = buildProfiles(parsedWmdr, chips)

        val dspExtractions = LinkedHashMap<String, com.nlsound.core.smartpa.codec.cirrus.CirrusWmdrDspExtraction>()
        val dspEqBanks = mutableListOf<com.nlsound.core.smartpa.model.AmpDspEqBank>()
        val dspFirBlocks = mutableListOf<com.nlsound.core.smartpa.model.AmpDspFirBlock>()
        val speakerProtBlocks = mutableListOf<com.nlsound.core.smartpa.model.AmpSpeakerProtSummary>()
        val postEffectProfiles = mutableListOf<com.nlsound.core.smartpa.model.AmpPostEffectProfile>()
        for ((path, wmdr) in parsedWmdr) {
            val raw = stockFileBytes[path] ?: continue
            val ext = com.nlsound.core.smartpa.codec.cirrus.CirrusCsplDspCodec.extractFromWmdr(wmdr, raw, path)
            dspExtractions[path] = ext
            dspEqBanks += ext.eqBanks
            ext.firBlock?.let { dspFirBlocks += it }
            ext.speakerProt?.let { speakerProtBlocks += it }
            ext.postEffectProfile?.let { postEffectProfiles += it }
        }
        fun channelOrderKey(tag: String): Int = when {
            tag.startsWith("channel_left") -> 0
            tag.startsWith("channel_right") -> 1
            tag.startsWith("channel_bottom") -> 2
            tag.startsWith("channel_top") -> 3
            else -> 4
        }
        dspEqBanks.sortBy { channelOrderKey(it.scenarioTag) }
        dspFirBlocks.sortBy { channelOrderKey(it.scenarioTag) }
        speakerProtBlocks.sortBy { channelOrderKey(it.scenarioTag) }
        postEffectProfiles.sortBy { channelOrderKey(it.scenarioTag) }

        val inspectorTree = buildInspectorTree(
            parsedWmfw,
            parsedWmdr,
            parsedBincfg,
            parsedDeltaTexts,
            wmfwControlsByAlgId,
            liveParams,
            dspExtractions,
        )

        return AmpWorkspaceSnapshot(
            family = AmpFamily.CIRRUS_CS35L,
            chips = chips,
            telemetry = mergedTelemetry,
            firmwareFiles = firmwareInfos,
            profiles = profiles,
            liveParams = liveParams,
            dspEqBanks = dspEqBanks,
            dspFirBlocks = dspFirBlocks,
            speakerProtBlocks = speakerProtBlocks,
            postEffectProfiles = postEffectProfiles,
            inspectorTree = inspectorTree,
            warnings = baseSnapshot.warnings + compatibilityWarnings,
        )
    }

    override fun applyBinaryOperations(
        targetPath: String,
        stockBytes: ByteArray,
        ops: List<AmpBinaryOperation>,
    ): AmpBinaryApplyOutcome {
        if (targetPath.endsWith(".wmfw", ignoreCase = true) || CirrusWmfwCodec.isWmfwMagic(stockBytes)) {
            return AmpBinaryApplyOutcome.SkippedUnsupported("Cirrus WMFW DSP executable firmware is read-only")
        }
        if (targetPath.endsWith(".bincfg", ignoreCase = true) || CirrusAuxFileCodec.isBincfgMagic(stockBytes)) {
            return AmpBinaryApplyOutcome.SkippedUnsupported("Cirrus bincfg tuning cap file is read-only")
        }
        if (targetPath.endsWith(".txt", ignoreCase = true)) {
            return AmpBinaryApplyOutcome.SkippedUnsupported("Cirrus fast-switch delta text file is read-only")
        }
        return CirrusWmdrCodec.applyOperations(targetPath, stockBytes, ops)
    }

    override fun verifyBytes(path: String, bytes: ByteArray): AmpVerificationReport {
        return when {
            path.endsWith(".wmfw", ignoreCase = true) || CirrusWmfwCodec.isWmfwMagic(bytes) ->
                CirrusWmfwCodec.verify(path, bytes)
            path.endsWith(".bincfg", ignoreCase = true) || CirrusAuxFileCodec.isBincfgMagic(bytes) ->
                CirrusAuxFileCodec.verifyBincfg(path, bytes)
            path.endsWith(".txt", ignoreCase = true) ->
                CirrusAuxFileCodec.verifyDeltaText(path, bytes)
            else -> CirrusWmdrCodec.verify(path, bytes)
        }
    }

    private fun buildChipsAndPrefixMap(
        input: AmpProbeInput,
        parsedWmfw: Map<String, WmfwParsed>,
        parsedWmdr: Map<String, WmdrParsed>,
    ): Pair<List<AmpChipNode>, Map<String, Int>> {
        val passports = parsedWmdr.values.mapNotNull { it.passport }
        val primaryPassport = passports.firstOrNull()
        val passportModel = primaryPassport?.amplifierModel?.takeIf { it.isNotBlank() }
        val csplAlg = parsedWmfw.values
            .mapNotNull { it.haloIdHeader?.algorithms?.firstOrNull { a -> a.algId == CirrusWmdrCodec.CSPL_ALG_ID } }
            .firstOrNull()
        val fwStateText = when {
            csplAlg != null -> "CSPL v${csplAlg.versionText}"
            !primaryPassport?.clientTuningName.isNullOrBlank() -> primaryPassport.clientTuningName
            else -> ""
        }
        val dspStateText = buildString {
            val sr = primaryPassport?.sampleRateHz
            val gain = primaryPassport?.amplifierGainDb
            if (sr != null) append(sr / 1000).append(" kHz")
            if (gain != null) {
                if (isNotEmpty()) append(" · ")
                append(gain).append(" dB")
            }
        }

        // Collect ordered distinct ALSA channel prefixes
        val alsaPrefixes = input.alsaControls
            .filter { CirrusControlCatalog.isCirrusControlName(it.name) }
            .mapNotNull { CirrusControlCatalog.parseChannelPrefix(it.name).first }
            .distinctBy { it.lowercase() }

        // Collect distinct WMDR file roles
        val wmdrRoles = parsedWmdr.entries
            .map { (path, w) ->
                CirrusControlCatalog.channelRoleFromPrefix(null, w.passport?.deployGroup, path)
            }
            .filter { it != AmpChannelRole.ALL }
            .distinct()

        val rawChips = input.detectedChips.filter {
            val tok = "${it.driverName} ${it.compatible}".lowercase()
            tok.contains("cs35l") || tok.contains("cs40l") || tok.contains("cirrus")
        }.ifEmpty { input.detectedChips }

        val count = maxOf(rawChips.size, alsaPrefixes.size, wmdrRoles.size, 1)
        val prefixToChipIdx = LinkedHashMap<String, Int>()
        val chips = (0 until count).map { idx ->
            val rec = rawChips.getOrNull(idx)
            val prefix = alsaPrefixes.getOrNull(idx)
            if (prefix != null) {
                prefixToChipIdx[prefix.lowercase()] = idx
            }
            val role = when {
                prefix != null -> CirrusControlCatalog.channelRoleFromPrefix(prefix)
                idx < wmdrRoles.size -> wmdrRoles[idx]
                count == 2 -> if (idx == 0) AmpChannelRole.LEFT else AmpChannelRole.RIGHT
                count == 1 -> AmpChannelRole.ALL
                else -> when (idx) {
                    0 -> AmpChannelRole.LEFT
                    1 -> AmpChannelRole.RIGHT
                    2 -> AmpChannelRole.AUX_THIRD
                    else -> AmpChannelRole.QUAD_FOURTH
                }
            }
            val model = passportModel
                ?: rec?.driverName?.takeIf { it.isNotBlank() }?.uppercase()
                ?: rec?.compatible?.substringAfterLast(',')?.takeIf { it.isNotBlank() }?.uppercase()
                ?: "CS35Lxx"
            AmpChipNode(
                chipIndex = idx,
                family = AmpFamily.CIRRUS_CS35L,
                modelName = model,
                busType = rec?.busType ?: AmpBusType.I2C,
                busAddress = rec?.busAddress.orEmpty(),
                channelRole = role,
                hasOnboardDsp = true,
                driverVersion = rec?.procEntries?.get("version").orEmpty(),
                fwState = fwStateText,
                dspState = dspStateText,
            )
        }

        // Map alternate prefix aliases when chip roles match (e.g. "B " <-> MAIN_BOTTOM)
        for (p in alsaPrefixes) {
            val low = p.lowercase()
            if (low !in prefixToChipIdx) {
                val role = CirrusControlCatalog.channelRoleFromPrefix(p)
                chips.firstOrNull { it.channelRole == role }?.let { prefixToChipIdx[low] = it.chipIndex }
            }
        }
        return chips to prefixToChipIdx
    }

    private fun mergeTelemetry(
        procTelemetry: List<AmpLiveTelemetry>,
        alsaTelemetry: List<AmpLiveTelemetry>,
    ): List<AmpLiveTelemetry> {
        if (alsaTelemetry.isEmpty()) return procTelemetry
        if (procTelemetry.isEmpty()) return alsaTelemetry
        val merged = LinkedHashMap<Int, AmpLiveTelemetry>()
        for (t in procTelemetry) merged[t.chipIndex] = t
        for (t in alsaTelemetry) {
            val cur = merged[t.chipIndex]
            merged[t.chipIndex] = if (cur == null) {
                t
            } else {
                cur.copy(
                    re0MilliOhm = cur.re0MilliOhm ?: t.re0MilliOhm,
                    f0Hz = cur.f0Hz ?: t.f0Hz,
                    tempCelsius = cur.tempCelsius ?: t.tempCelsius,
                    maxExcursionMm = cur.maxExcursionMm ?: t.maxExcursionMm,
                    calibrated = cur.calibrated ?: t.calibrated,
                    bypassed = cur.bypassed ?: t.bypassed,
                )
            }
        }
        return merged.values.toList()
    }

    private fun buildProfiles(
        parsedWmdr: Map<String, WmdrParsed>,
        chips: List<AmpChipNode>,
    ): List<AmpProfileSnapshot> {
        val byProfile = LinkedHashMap<String, MutableList<AmpTunableParam>>()
        for ((path, wmdr) in parsedWmdr) {
            if (!wmdr.valid) continue
            val lowName = path.substringAfterLast('/').lowercase()
            val isCalib = lowName.contains("cali") || lowName.contains("cal")
            val profName = if (isCalib) "calibration" else "protection"
            val role = CirrusControlCatalog.channelRoleFromPrefix(null, wmdr.passport?.deployGroup, path)
            val chipIdx = chips.firstOrNull { it.channelRole == role }?.chipIndex

            for (blk in wmdr.blocks) {
                for (mc in blk.matchedControls) {
                    val ctl = mc.control
                    if (!ctl.isWritable || ctl.lengthBytes != 4 || mc.rawIntValue == null) continue
                    val key = if (mc.isPackedHalo) {
                        "h24:${mc.relativeWordOffset}"
                    } else {
                        "u32:${mc.byteOffsetInItem}"
                    }
                    val paramId = "cirrus:$path:@${mc.itemIndex}:$key"
                    val isDiag = isDiagControlName(ctl.shortName)
                    val isModuleToggle = !isDiag &&
                        mc.rawIntValue in 0..1 &&
                        isModuleEnableControlName(ctl.shortName)
                    val isSysOrDiag = if (isModuleToggle) false else (ctl.isSys || isDiag)
                    val curVal = mc.rawIntValue.toString()
                    byProfile.getOrPut(profName) { mutableListOf() } += AmpTunableParam(
                        id = paramId,
                        category = if (isCalib) {
                            AmpCapabilityCategory.CALIBRATION_AND_TELEMETRY
                        } else {
                            AmpCapabilityCategory.DYNAMICS_AND_PROTECTION
                        },
                        title = if (isModuleToggle) "${mc.algName} · ${ctl.shortName}" else ctl.shortName,
                        rawName = "${mc.algName} · ${ctl.fullName} (0x${ctl.offset.toString(16)})",
                        applyMode = AmpApplyMode.FIRMWARE_REBOOT,
                        valueType = if (isModuleToggle) AmpControlValueType.BOOL else AmpControlValueType.INT,
                        currentValue = curVal,
                        stockValue = curVal,
                        minValue = if (isModuleToggle) 0.0 else 0.0,
                        maxValue = if (isModuleToggle) 1.0 else if (mc.isPackedHalo) 0xFF_FFFF.toDouble() else Int.MAX_VALUE.toDouble(),
                        step = 1.0,
                        chipIndex = chipIdx,
                        profileName = profName,
                        isServiceOrUnknown = isCalib || isSysOrDiag,
                        sourceFilePath = path,
                    )
                }
            }
        }
        return byProfile.entries.map { (name, params) ->
            AmpProfileSnapshot(
                name = name,
                displayLabel = name.replaceFirstChar { it.uppercaseChar() },
                params = params,
                isServiceOrTest = name == "calibration",
            )
        }
    }

    private fun isModuleEnableControlName(name: String): Boolean {
        val up = name.uppercase()
        return up == "ENABLE" || up.endsWith("_ENABLE") || up.endsWith("_EN") || up.endsWith("_ENBL")
    }

    private fun isDiagControlName(name: String): Boolean {
        val low = name.lowercase()
        return low.contains("cal_") || low.contains("diag_") || low.contains("bdlog_") ||
            low.contains("rtlog_") || low.contains("evntlg_") || low.contains("build_job") ||
            low.contains("halo_") || low.contains("command")
    }

    private fun buildInspectorTree(
        parsedWmfw: Map<String, WmfwParsed>,
        parsedWmdr: Map<String, WmdrParsed>,
        parsedBincfg: Map<String, CirrusBincfgParsed>,
        parsedDeltaTexts: Map<String, CirrusDeltaTextParsed>,
        wmfwControlsByAlgId: Map<Int, WmfwAlgControlBlock>,
        liveParams: List<AmpTunableParam>,
        dspExtractions: Map<String, com.nlsound.core.smartpa.codec.cirrus.CirrusWmdrDspExtraction> = emptyMap(),
    ): List<AmpRawInspectorNode> {
        val nodes = mutableListOf<AmpRawInspectorNode>()

        for ((path, wmdr) in parsedWmdr) {
            val fileName = path.substringAfterLast('/')
            val children = mutableListOf<AmpRawInspectorNode>()
            wmdr.passport?.let { pp ->
                val ppChildren = mutableListOf<AmpRawInspectorNode>()
                if (pp.amplifierModel.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:model", "Model", pp.amplifierModel, "META")
                }
                pp.amplifierGainDb?.let {
                    ppChildren += AmpRawInspectorNode("$path:pp:gain", "Amplifier Gain", "$it dB", "META")
                }
                if (pp.clientTuningName.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:tuning", "Tuning", "${pp.clientTuningName} (${pp.clientName} ${pp.clientVersion})", "META")
                }
                if (pp.signalChain.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:chain", "Signal Chain", "${pp.signalChain} v${pp.signalChainVersion}", "META")
                }
                if (pp.sampleRateHz != null) {
                    ppChildren += AmpRawInspectorNode("$path:pp:sr", "Sample Rate", "${pp.sampleRateHz} Hz · buf ${pp.internalBufferSize ?: "-"}", "META")
                }
                if (pp.deployGroup.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:group", "Deploy Group", pp.deployGroup, "META")
                }
                if (pp.checksum.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:csum", "Checksum", pp.checksum, "META")
                }
                if (pp.deviceName.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:device", "Device", pp.deviceName, "META")
                }
                if (pp.firmwareName.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:fw", "Firmware", pp.firmwareName, "META")
                }
                if (pp.bspVersion.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:bsp", "BSP", pp.bspVersion, "META")
                }
                if (pp.timestamp.isNotBlank()) {
                    ppChildren += AmpRawInspectorNode("$path:pp:ts", "Timestamp", pp.timestamp, "META")
                }
                if (pp.extraSettings.isNotEmpty()) {
                    ppChildren += AmpRawInspectorNode(
                        id = "$path:pp:settings",
                        label = "Settings (${pp.extraSettings.size})",
                        kind = "GROUP",
                        children = pp.extraSettings.entries.map { (k, v) ->
                            AmpRawInspectorNode("$path:pp:set:$k", k, v, "META")
                        },
                    )
                }
                if (pp.featureBlocks.isNotEmpty()) {
                    ppChildren += AmpRawInspectorNode(
                        id = "$path:pp:features",
                        label = "Feature Blocks (${pp.featureBlocks.size})",
                        kind = "GROUP",
                        children = pp.featureBlocks.mapIndexed { idx, fb ->
                            AmpRawInspectorNode("$path:pp:fb:$idx", fb, "", "META")
                        },
                    )
                }
                children += AmpRawInspectorNode(
                    id = "$path:passport",
                    label = "LabSuite Passport",
                    subtitle = "${pp.amplifierModel} · ${pp.deployGroup.ifBlank { pp.clientTuningName }}",
                    kind = "GROUP",
                    children = ppChildren,
                )
            }

            for (blk in wmdr.blocks) {
                val algName = wmfwControlsByAlgId[blk.algId]?.algName
                val blkChildren = mutableListOf<AmpRawInspectorNode>()
                blk.csplHeader?.let { hdr ->
                    blkChildren += AmpRawInspectorNode(
                        id = "$path:blk:${blk.index}:cspl",
                        label = "CSPL Header",
                        subtitle = "${hdr.totalWords} words · plat=${hdr.platformId} · ${hdr.sampleRateHz} Hz · buf=${hdr.bufferSize}",
                        kind = "META",
                    )
                }
                val ext = dspExtractions[path]
                if (ext?.csplGraph != null && ext.csplGraph.blockIndex == blk.index) {
                    val g = ext.csplGraph
                    val vmStatus = if (g.complete) "${g.decodedOpsCount}/${g.numOps} ops" else "${g.decodedOpsCount}/${g.numOps} partial"
                    blkChildren += AmpRawInspectorNode(
                        id = "$path:blk:${blk.index}:vm",
                        label = "CSPL VM Graph",
                        subtitle = "$vmStatus · ${g.eqSlots.size} EQ/HPF slots",
                        kind = "META",
                    )
                    g.thermalCurve?.let { tc ->
                        val tRange = "${"%.1f".format(java.util.Locale.US, tc.tempsC.first())}–${"%.1f".format(java.util.Locale.US, tc.tempsC.last())} °C"
                        val gMax = "${"%.1f".format(java.util.Locale.US, tc.gainsDb.last())} dB"
                        val rePart = tc.re0MilliOhm?.let { " · Re0 ${"%.2f".format(java.util.Locale.US, it / 1000.0)} Ω" }.orEmpty()
                        blkChildren += AmpRawInspectorNode(
                            id = "$path:blk:${blk.index}:thermal",
                            label = "Protect Lite Thermal LUT (${tc.pointCount} pts)",
                            subtitle = "$tRange → $gMax$rePart",
                            kind = "META",
                        )
                    }
                    g.excursionModel?.let { ex ->
                        blkChildren += AmpRawInspectorNode(
                            id = "$path:blk:${blk.index}:excursion",
                            label = "Protect Lite Excursion Model",
                            subtitle = "F0 ${ex.f0Hz} Hz · Q ${"%.2f".format(java.util.Locale.US, ex.qResonance)} · Xmax ${"%.3f".format(java.util.Locale.US, ex.xmaxMm)} mm",
                            kind = "META",
                        )
                    }
                    g.audioFir?.let { fir ->
                        blkChildren += AmpRawInspectorNode(
                            id = "$path:blk:${blk.index}:fir",
                            label = "Linear-Phase FIR (${fir.tapCount} taps)",
                            subtitle = "${"%.2f".format(java.util.Locale.US, fir.groupDelayMs)} ms · 100 Hz ${"%.1f".format(java.util.Locale.US, fir.lowDb)} dB · 1 kHz ${"%.1f".format(java.util.Locale.US, fir.midDb)} dB · 10 kHz ${"%.1f".format(java.util.Locale.US, fir.highDb)} dB",
                            kind = "META",
                        )
                    }
                }
                if (ext != null) {
                    for (peq in ext.peq10Banks.filter { it.blockIndex == blk.index }) {
                        val active = peq.bands.count { !it.bypassed }
                        blkChildren += AmpRawInspectorNode(
                            id = "$path:blk:${blk.index}:peq10:${peq.bankIndex}",
                            label = "PEQ10 Bank ${peq.bankIndex}",
                            subtitle = "${if (peq.enabled) "ON" else "OFF"} · $active/${peq.bands.size} active bands",
                            kind = "META",
                        )
                    }
                    ext.cs56Mbdrc?.takeIf { it.blockIndex == blk.index }?.let { mb ->
                        val xStr = if (mb.xoverFreqsHz.isNotEmpty()) {
                            " · Xover ${mb.xoverFreqsHz.joinToString("/") { "${it.toInt()} Hz" }}"
                        } else {
                            ""
                        }
                        blkChildren += AmpRawInspectorNode(
                            id = "$path:blk:${blk.index}:mbdrc",
                            label = "MBDRC (${mb.numBands} bands)",
                            subtitle = "${if (mb.enabled) "ON" else "OFF"}$xStr",
                            kind = "META",
                        )
                    }
                    ext.cs56ProtectLite?.takeIf { it.blockIndex == blk.index }?.let { pl ->
                        val tRange = "${"%.1f".format(java.util.Locale.US, pl.tempsC.first())}–${"%.1f".format(java.util.Locale.US, pl.tempsC.last())} °C"
                        val gMax = "${"%.1f".format(java.util.Locale.US, pl.gainsDb.last())} dB"
                        val ov = pl.overTempC?.let { " · OT ${it.toInt()} °C" }.orEmpty()
                        blkChildren += AmpRawInspectorNode(
                            id = "$path:blk:${blk.index}:protect_lite",
                            label = "PROTECT_LITE Thermal LUT (5 pts)",
                            subtitle = "${if (pl.protectEnabled) "ON" else "OFF"} · $tRange → $gMax$ov",
                            kind = "META",
                        )
                    }
                }
                if (blk.matchedControls.isNotEmpty()) {
                    blkChildren += blk.matchedControls.map { mc ->
                        AmpRawInspectorNode(
                            id = "$path:blk:${blk.index}:ctl:${mc.control.offset}:${mc.control.shortName}",
                            label = mc.control.shortName,
                            subtitle = "off=0x${mc.control.offset.toString(16)} · ${mc.control.lengthBytes}B · ${mc.control.flagsLabel()} · ${mc.rawBytesHex}",
                            kind = "CTL",
                        )
                    }
                }
                val algLabel = when {
                    algName != null -> "$algName (0x${blk.algId.toString(16)})"
                    blk.algId != 0 -> "alg 0x${blk.algId.toString(16)}"
                    else -> ""
                }
                children += AmpRawInspectorNode(
                    id = "$path:blk:${blk.index}",
                    label = "[${blk.index}] ${CirrusWmdrCodec.itemTypeName(blk.rawType)}" +
                        if (algLabel.isNotBlank()) " · $algLabel" else "",
                    subtitle = "off=0x${blk.effectiveOffset.toString(16)} · ${blk.lengthBytes} B" +
                        if (blk.algVerRaw != 0) " · v${blk.algVerText}" else "",
                    kind = "GROUP",
                    hexPreview = blk.headHex,
                    children = blkChildren,
                )
            }

            val pp = wmdr.passport
            nodes += AmpRawInspectorNode(
                id = "wmdr:$path",
                label = fileName,
                subtitle = "WMDR v${wmdr.formatVersion} · ${pp?.amplifierModel?.ifBlank { wmdr.coreName } ?: wmdr.coreName} · ${wmdr.blocks.size} blk · ${if (wmdr.valid) "OK" else "ERR"}",
                kind = "FILE",
                children = children,
            )
        }

        for ((path, wmfw) in parsedWmfw) {
            val fileName = path.substringAfterLast('/')
            val children = mutableListOf<AmpRawInspectorNode>()
            val headerChildren = mutableListOf<AmpRawInspectorNode>()
            headerChildren += AmpRawInspectorNode(
                id = "$path:hdr:mem",
                label = "Memory Map",
                subtitle = "XM=${wmfw.xmSize} YM=${wmfw.ymSize} PM=${wmfw.pmSize} ZM=${wmfw.zmSize}",
                kind = "META",
            )
            if (wmfw.timestampSec != 0L) {
                headerChildren += AmpRawInspectorNode(
                    id = "$path:hdr:ts",
                    label = "Timestamp",
                    subtitle = wmfw.timestampSec.toString(),
                    kind = "META",
                )
            }
            wmfw.haloIdHeader?.let { idHdr ->
                headerChildren += AmpRawInspectorNode(
                    id = "$path:hdr:halo",
                    label = "HALO_ID_HDR (fw 0x${idHdr.fwId.toString(16)} v${idHdr.fwVerText})",
                    subtitle = "${idHdr.algorithms.size} algorithms · core=0x${idHdr.coreId.toString(16)}",
                    kind = "GROUP",
                    children = idHdr.algorithms.map { alg ->
                        AmpRawInspectorNode(
                            id = "$path:hdr:alg:0x${alg.algId.toString(16)}",
                            label = "0x${alg.algId.toString(16).padStart(6, '0')} · v${alg.versionText}",
                            subtitle = "XM=0x${alg.xmBase.toString(16)}+${alg.xmSize} · YM=0x${alg.ymBase.toString(16)}+${alg.ymSize}",
                            kind = "META",
                        )
                    },
                )
            }
            wmfw.adspIdHeader?.let { idHdr ->
                headerChildren += AmpRawInspectorNode(
                    id = "$path:hdr:adsp",
                    label = "ADSP_ID_HDR (fw 0x${idHdr.fwId.toString(16)} v${idHdr.fwVerText})",
                    subtitle = "${idHdr.algorithms.size} algorithms · core=0x${idHdr.coreId.toString(16)}",
                    kind = "GROUP",
                    children = idHdr.algorithms.map { alg ->
                        AmpRawInspectorNode(
                            id = "$path:hdr:adsp:alg:0x${alg.algId.toString(16)}",
                            label = "0x${alg.algId.toString(16).padStart(6, '0')} · v${alg.versionText}",
                            subtitle = "XM/DM=0x${alg.xmBase.toString(16)} · YM=0x${alg.ymBase.toString(16)}",
                            kind = "META",
                        )
                    },
                )
            }
            wmfw.infoTexts.forEachIndexed { idx, txt ->
                headerChildren += AmpRawInspectorNode("$path:hdr:info:$idx", "Info", txt, "META")
            }
            children += AmpRawInspectorNode(
                id = "$path:hdr",
                label = "Header & Memory Map",
                subtitle = "${wmfw.coreName} · ${wmfw.regions.size} regions",
                kind = "GROUP",
                children = headerChildren,
            )

            if (wmfw.algorithmControls.isNotEmpty()) {
                val totalCtls = wmfw.algorithmControls.sumOf { it.controls.size }
                children += AmpRawInspectorNode(
                    id = "$path:algs",
                    label = "DSP Algorithms & Controls ($totalCtls)",
                    kind = "GROUP",
                    children = wmfw.algorithmControls.map { alg ->
                        AmpRawInspectorNode(
                            id = "$path:alg:0x${alg.algId.toString(16)}",
                            label = "${alg.algName.ifBlank { "ALG" }} (0x${alg.algId.toString(16)})",
                            subtitle = "${alg.controls.size} controls",
                            kind = "GROUP",
                            children = alg.controls.map { ctl ->
                                AmpRawInspectorNode(
                                    id = "$path:alg:0x${alg.algId.toString(16)}:ctl:${ctl.memType}:${ctl.offset}:${ctl.shortName}",
                                    label = ctl.shortName,
                                    subtitle = "${CirrusWmfwCodec.regionTypeName(ctl.memType)}@0x${ctl.offset.toString(16)} · ${ctl.lengthBytes}B · ${ctl.flagsLabel()}",
                                    kind = "CTL",
                                )
                            },
                        )
                    },
                )
            }

            nodes += AmpRawInspectorNode(
                id = "wmfw:$path",
                label = fileName,
                subtitle = "WMFW v${wmfw.formatVersion} · ${wmfw.coreName} · read-only · ${if (wmfw.valid) "OK" else "ERR"}",
                kind = "FILE",
                children = children,
            )
        }

        for ((path, bincfg) in parsedBincfg) {
            val fileName = path.substringAfterLast('/')
            nodes += AmpRawInspectorNode(
                id = "bincfg:$path",
                label = fileName,
                subtitle = if (bincfg.valid) {
                    "BINCFG v${bincfg.version} · ${bincfg.entryCount} entries · read-only"
                } else {
                    "BINCFG ERR · ${bincfg.error}"
                },
                kind = "FILE",
            )
        }

        for ((path, dt) in parsedDeltaTexts) {
            val fileName = path.substringAfterLast('/')
            val children = mutableListOf<AmpRawInspectorNode>()
            if (dt.referencedBins.isNotEmpty()) {
                children += AmpRawInspectorNode(
                    id = "$path:bins",
                    label = "Referenced Bins (${dt.referencedBins.size})",
                    kind = "GROUP",
                    children = dt.referencedBins.mapIndexed { idx, b ->
                        AmpRawInspectorNode("$path:bin:$idx", b, "", "META")
                    },
                )
            }
            if (dt.entries.isNotEmpty()) {
                children += dt.entries.take(64).mapIndexed { idx, e ->
                    AmpRawInspectorNode(
                        id = "$path:entry:$idx",
                        label = e.addressOrKey.ifBlank { e.rawLine },
                        subtitle = if (e.addressOrKey.isNotBlank()) e.value else "",
                        kind = "META",
                    )
                }
            }
            nodes += AmpRawInspectorNode(
                id = "delta:$path",
                label = fileName,
                subtitle = if (dt.valid) {
                    "DELTA_TXT · ${dt.entries.size} entries · read-only"
                } else {
                    "DELTA_TXT ERR · ${dt.error}"
                },
                kind = "FILE",
                children = children,
            )
        }

        if (liveParams.isNotEmpty()) {
            nodes += AmpRawInspectorNode(
                id = "alsa:cirrus:live",
                label = "ALSA Controls (${liveParams.size})",
                kind = "GROUP",
                children = liveParams.map { p ->
                    AmpRawInspectorNode(
                        id = p.id,
                        label = p.rawName,
                        subtitle = buildString {
                            append(p.currentValue)
                            if (p.tlvHint.isNotBlank()) append(" · ").append(p.tlvHint)
                        },
                        kind = "CTL",
                    )
                },
            )
        }

        return nodes
    }
}
