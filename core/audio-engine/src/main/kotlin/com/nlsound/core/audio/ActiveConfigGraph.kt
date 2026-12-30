package com.nlsound.core.audio

import kotlinx.serialization.Serializable

@Serializable
enum class ConfigDomain {
    AUDIO_POLICY,
    VOLUME_TABLES,
    RESOURCE_MANAGER,
    MIXER_PATHS,
    AUDIO_EFFECTS,
    ACDB_CALIBRATION,
}

@Serializable
enum class ConfigProofSource {
    DUMPSYS_AUDIO_POLICY,
    XI_INCLUDE_GRAPH,
    LIVE_HAL_OPEN_FD,
    CALFILE_SYSTEM_PROP,
    PAL_ODM_OVERRIDE,
    PAL_CARD_VARIANT,
    LIVE_KERNEL_MATCH,
    AOSP_SEARCH_ORDER,
    FALLBACK_ALL,
}

@Serializable
data class ActiveConfigDomainReport(
    val domain: ConfigDomain,
    val activePaths: List<String> = emptyList(),
    val skippedPaths: List<String> = emptyList(),
    val proofSource: ConfigProofSource = ConfigProofSource.FALLBACK_ALL,
    val proofDetail: String = "",
)

@Serializable
data class ActiveConfigGraph(
    val audioPolicyRoot: String = "",
    val soundCardName: String = "",
    val domains: List<ActiveConfigDomainReport> = emptyList(),
    val kernelControlProbed: Boolean = false,
    val totalAlsaControls: Int = 0,
    val writableAlsaControls: Int = 0,
    val readOnlyOrLockedSkipped: Int = 0,
) {
    val allActivePaths: List<String>
        get() = domains.flatMap { it.activePaths }.distinct()

    val allSkippedPaths: List<String>
        get() = domains.flatMap { it.skippedPaths }.distinct()

    /**
     * Only paths whose inactivity is proven (never heuristic AOSP/fallback skips)
     * plus hard-banned factory/test/diag mixer XMLs. Safe for auto-unmount/cleanup.
     */
    val provenObsoletePaths: List<String>
        get() {
            val provenSources = setOf(
                ConfigProofSource.DUMPSYS_AUDIO_POLICY,
                ConfigProofSource.XI_INCLUDE_GRAPH,
                ConfigProofSource.LIVE_HAL_OPEN_FD,
                ConfigProofSource.CALFILE_SYSTEM_PROP,
                ConfigProofSource.PAL_ODM_OVERRIDE,
                ConfigProofSource.PAL_CARD_VARIANT,
                ConfigProofSource.LIVE_KERNEL_MATCH,
            )
            return buildSet {
                for (d in domains) {
                    for (p in d.skippedPaths) {
                        if (d.proofSource in provenSources ||
                            ActiveConfigGraphResolver.isFactoryOrDiagMixerPath(p) ||
                            ActiveConfigGraphResolver.isFactoryOrDiagAcdbPath(p)
                        ) {
                            add(p)
                        }
                    }
                }
            }.toList()
        }

    val activeTotalCount: Int
        get() = allActivePaths.size

    val skippedTotalCount: Int
        get() = allSkippedPaths.size

    fun domain(domain: ConfigDomain): ActiveConfigDomainReport? =
        domains.firstOrNull { it.domain == domain }
}

data class ActiveConfigGraphResult(
    val activeInventory: AudioFileInventory,
    val graph: ActiveConfigGraph,
)

/**
 * Pure stateless resolver that determines which audio XML configs are ACTUALLY active on this
 * device — replacing the legacy blind "patch every XML across every partition/SKU" behavior.
 */
object ActiveConfigGraphResolver {

    private val XI_INCLUDE_REGEX = Regex(
        """<xi:include\b[^>]*\bhref\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )

    private val VOLUME_TABLE_NAME_REGEX = Regex(
        """(.*audio_policy_volumes.*|.*default_volume_tables.*|.*volume_tables.*)\.xml$""",
        RegexOption.IGNORE_CASE,
    )

    private val FOREIGN_BOARD_TOKENS = setOf("cdp", "qrd", "grd", "idp", "hdk", "atp", "rumi", "mtp")

    private val AUXILIARY_POLICY_SUBSTRINGS = listOf(
        "r_submix_audio_policy",
        "virtual_audio_policy",
    )

    private val FACTORY_DIAG_TOKEN_REGEX = Regex(
        """(?:^|[._-])(ftm|cit|diag|test)(?:[._-]|$)""",
        RegexOption.IGNORE_CASE,
    )

    private val FACTORY_DIAG_ACDB_DIR_REGEX = Regex(
        """/(ftm|mos|cit|diag)(?:/|$)""",
        RegexOption.IGNORE_CASE,
    )

    fun isFactoryOrDiagAcdbPath(path: String): Boolean {
        val norm = normalizePath(path)
        if (FACTORY_DIAG_ACDB_DIR_REGEX.containsMatchIn(norm)) return true
        val stem = norm.substringAfterLast('/').substringBeforeLast('.')
        return FACTORY_DIAG_TOKEN_REGEX.containsMatchIn(stem)
    }

    private val OVERLAY_MIXER_REGEX = Regex(
        """mixer_paths.*overlay.*\.xml$""",
        RegexOption.IGNORE_CASE,
    )

    private val CTL_NAME_REGEX = Regex(
        """<ctl\b[^>]*\bname\s*=\s*["']([^"']+)["']""",
    )

    private val UUID_REGEX = Regex(
        """\b([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isFactoryOrDiagMixerPath(path: String): Boolean {
        val base = path.substringAfterLast('/').lowercase()
        if (!base.endsWith(".xml")) return false
        val stem = base.removeSuffix(".xml")
        return FACTORY_DIAG_TOKEN_REGEX.containsMatchIn(stem)
    }

    fun isOverlayMixerPath(path: String): Boolean =
        OVERLAY_MIXER_REGEX.containsMatchIn(path.substringAfterLast('/'))

    fun extractCardVariantTokens(soundCardName: String): List<String> {
        val clean = soundCardName.trim().lowercase()
        if (clean.isEmpty()) return emptyList()
        val stripped = clean
            .replace(Regex("""-snd-card$"""), "")
            .replace(Regex("""_snd_card$"""), "")
            .replace(Regex("""-snd-$"""), "")
            .replace(Regex("""sndcar$"""), "")
            .trim('-', '_')
        if (stripped.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        out += stripped.replace('-', '_')
        out += stripped
        val parts = stripped.split('-', '_').filter { it.isNotEmpty() }
        if (parts.size >= 2) {
            out += "${parts[0]}_${parts[1]}"
            if (parts[1].length >= 2) out += parts[1]
        }
        return out.toList()
    }

    fun extractXiIncludes(xml: String): List<String> {
        val cleaned = AudioPatchFunctions.stripXmlComments(xml)
        return XI_INCLUDE_REGEX.findAll(cleaned)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    fun resolveIncludePath(
        href: String,
        parentFilePath: String,
        searchDirs: List<String>,
        existingPaths: Set<String>,
    ): String? {
        if (href.startsWith("/")) {
            val norm = normalizePath(href)
            return norm.takeIf { it in existingPaths }
        }
        val parentDir = parentFilePath.substringBeforeLast('/', "")
        val candidates = buildList {
            if (parentDir.isNotEmpty()) add(normalizePath("$parentDir/$href"))
            searchDirs.forEach { add(normalizePath("$it/$href")) }
        }.distinct()
        return candidates.firstOrNull { it in existingPaths }
    }

    fun resolve(
        rawInventory: AudioFileInventory,
        audioPolicyConfigSource: String?,
        policyXmlByPath: Map<String, String>,
        existingPaths: Set<String>,
        soundCardName: String,
        boardPlatform: String,
        hardwareSku: String,
        codecHint: String = "",
        alsaControls: List<AlsaControlInfo> = emptyList(),
        palReadsOdmEtc: Boolean? = null,
        mixerXmlByPath: Map<String, String> = emptyMap(),
        audioEffectsXmlByPath: Map<String, String> = emptyMap(),
        liveEffectUuids: Set<String> = emptySet(),
        isAidlEffectHal: Boolean? = null,
        effectsConfigSearchDirs: List<String> = emptyList(),
        audioEffectsCanonicalPaths: Map<String, String> = emptyMap(),
        liveHalOpenAcdbPaths: List<String> = emptyList(),
        calfileProps: List<String> = emptyList(),
        deviceCodename: String = "",
        hwPlatform: String = "",
        vendorSkuCandidates: List<String> = emptyList(),
    ): ActiveConfigGraphResult {
        val allExisting = (existingPaths + policyXmlByPath.keys).toSet()
        val cardVariants = extractCardVariantTokens(soundCardName)
        val cardFirstToken = soundCardName.trim().lowercase()
            .split('-', '_')
            .firstOrNull { it.length >= 2 }
            .orEmpty()
        val skuDirs = buildList {
            for (cand in vendorSkuCandidates) {
                val c = cand.trim().lowercase()
                if (c.isNotEmpty()) add("/vendor/etc/audio/sku_$c")
            }
            val sku = hardwareSku.trim().lowercase()
            val plat = boardPlatform.trim().lowercase()
            if (sku.isNotEmpty()) add("/vendor/etc/audio/sku_$sku")
            if (cardFirstToken.isNotEmpty()) {
                val cardSkuDir = "/vendor/etc/audio/sku_$cardFirstToken"
                if (allExisting.any { it.startsWith("$cardSkuDir/") }) add(cardSkuDir)
            }
            if (plat.isNotEmpty() && plat != sku) add("/vendor/etc/audio/sku_$plat")
        }.distinct()
        val searchDirs = (listOf("/odm/etc", "/my_product/etc") + skuDirs + listOf("/vendor/etc", "/system/etc")).distinct()

        // 1. AudioPolicy + Volume Tables (dumpsys root + recursive xi:include graph)
        val policyRootCandidates = buildList {
            skuDirs.forEach { add("$it/audio_policy_configuration.xml") }
        }
        val aospPolicyCandidates = listOf(
            "/odm/etc/audio_policy_configuration.xml",
            "/my_product/etc/audio_policy_configuration.xml",
        ) + policyRootCandidates + listOf(
            "/vendor/etc/audio_policy_configuration.xml",
            "/system/etc/audio_policy_configuration.xml",
        )

        val cleanedSource = audioPolicyConfigSource?.trim()?.takeIf { it.isNotEmpty() }?.let(::normalizePath)
        val (policyRoot, policyProof) = when {
            cleanedSource != null && cleanedSource in allExisting ->
                cleanedSource to ConfigProofSource.DUMPSYS_AUDIO_POLICY
            else -> {
                val found = aospPolicyCandidates.firstOrNull { it in allExisting }
                if (found != null) found to ConfigProofSource.AOSP_SEARCH_ORDER
                else null to ConfigProofSource.FALLBACK_ALL
            }
        }

        val activePolicies = LinkedHashSet<String>()
        val activeVolumes = LinkedHashSet<String>()
        val auxiliarySkipped = LinkedHashSet<String>()
        if (policyRoot != null) {
            val visited = HashSet<String>()
            fun walk(path: String, depth: Int) {
                if (depth > 4 || !visited.add(path)) return
                val name = path.substringAfterLast('/')
                val lower = name.lowercase()
                when {
                    VOLUME_TABLE_NAME_REGEX.matches(name) -> activeVolumes += path
                    AUXILIARY_POLICY_SUBSTRINGS.any { lower.contains(it) } -> auxiliarySkipped += path
                    else -> activePolicies += path
                }
                val xml = policyXmlByPath[path] ?: return
                for (href in extractXiIncludes(xml)) {
                    val resolved = resolveIncludePath(href, path, searchDirs, allExisting) ?: continue
                    walk(resolved, depth + 1)
                }
            }
            walk(policyRoot, 0)

            // AIDL Audio HAL primary module config (`audio_module_config_primary.xml`):
            // On Android 14-16 AIDL HALs, `audio_policy_configuration.xml` omits `<module name="primary">`
            // because the primary HAL ports (speaker, deep_buffer_out, usb_headset, usb_headset_mic)
            // live in `audio_module_config_primary.xml`.
            val preAidlPolicyXml = activePolicies.mapNotNull { policyXmlByPath[it] }
                .joinToString("\n") { AudioPatchFunctions.stripXmlComments(it) }
            val hasLegacyPrimaryModule = Regex("""<module\b[^>]*\bname\s*=\s*"primary"""").containsMatchIn(preAidlPolicyXml)
            if (!hasLegacyPrimaryModule) {
                val aidlPrimaryDirs = (
                    listOf("/odm/etc/audio", "/odm/etc", "/my_product/etc/audio", "/my_product/etc") +
                        skuDirs +
                        listOf("/vendor/etc/audio", "/vendor/etc", "/system/etc")
                    ).distinct()
                val aidlPrimary = aidlPrimaryDirs
                    .map { "$it/audio_module_config_primary.xml" }
                    .firstOrNull { it in allExisting }
                    ?: rawInventory.audioPolicies.firstOrNull {
                        it.substringAfterLast('/').equals("audio_module_config_primary.xml", ignoreCase = true)
                    }
                if (aidlPrimary != null) {
                    activePolicies += aidlPrimary
                }
            }

            // USB safety guard: keep usb_audio_policy_configuration.xml if active policy lacks USB defs
            val combinedPolicyXml = activePolicies.mapNotNull { policyXmlByPath[it] }.joinToString("\n")
            val hasUsbInActive = combinedPolicyXml.contains("AUDIO_DEVICE_OUT_USB_") ||
                combinedPolicyXml.contains("""connection="usb"""") ||
                (combinedPolicyXml.contains("""<module name="usb"""") && combinedPolicyXml.contains("AUDIO_DEVICE_IN_USB_"))
            if (!hasUsbInActive) {
                rawInventory.audioPolicies
                    .filter { it.substringAfterLast('/').contains("usb_audio_policy", ignoreCase = true) }
                    .forEach { activePolicies += it }
            }
        } else {
            // Pure AIDL AOSP layouts without legacy audio_policy_configuration.xml
            val aidlPrimary = rawInventory.audioPolicies.firstOrNull {
                it.substringAfterLast('/').equals("audio_module_config_primary.xml", ignoreCase = true)
            }
            if (aidlPrimary != null) {
                activePolicies += aidlPrimary
            }
        }

        val finalPolicies = if (activePolicies.isNotEmpty()) activePolicies.toList().sorted() else rawInventory.audioPolicies
        val skippedPolicies = rawInventory.audioPolicies.filterNot { it in finalPolicies }.sorted()
        val policyDomain = ActiveConfigDomainReport(
            domain = ConfigDomain.AUDIO_POLICY,
            activePaths = finalPolicies,
            skippedPaths = skippedPolicies,
            proofSource = if (activePolicies.isNotEmpty()) policyProof else ConfigProofSource.FALLBACK_ALL,
            proofDetail = policyRoot.orEmpty(),
        )

        val finalVolumes = if (activeVolumes.isNotEmpty()) activeVolumes.toList().sorted() else rawInventory.volumeTables
        val skippedVolumes = rawInventory.volumeTables.filterNot { it in finalVolumes }.sorted()
        val volumeDomain = ActiveConfigDomainReport(
            domain = ConfigDomain.VOLUME_TABLES,
            activePaths = finalVolumes,
            skippedPaths = skippedVolumes,
            proofSource = if (activeVolumes.isNotEmpty()) ConfigProofSource.XI_INCLUDE_GRAPH else ConfigProofSource.FALLBACK_ALL,
            proofDetail = if (activeVolumes.isNotEmpty() && policyRoot != null) "xi:include from ${policyRoot.substringAfterLast('/')}" else "",
        )

        // 2. ResourceManager (PAL /odm/etc override -> exact card variant -> AOSP -> filtered fallback)
        val allowOdmOverride = palReadsOdmEtc != false
        val rmDomain = resolvePalDomain(
            domain = ConfigDomain.RESOURCE_MANAGER,
            rawPaths = rawInventory.resourceManagers,
            prefix = "resourcemanager",
            cardVariants = cardVariants,
            skuDirs = skuDirs,
            codecHint = "",
            preBanned = emptyList(),
            allowOdmOverride = allowOdmOverride,
            xmlByPath = emptyMap(),
            alsaControls = emptyList(),
            preserveOverlayPairs = false,
        )

        // 3. Mixer Paths (always strip ftm/diag/cit/test first; preserve overlay pairs; cross-check controlC0)
        val bannedMixers = rawInventory.mixerPaths.filter(::isFactoryOrDiagMixerPath)
        val cleanMixers = rawInventory.mixerPaths.filterNot(::isFactoryOrDiagMixerPath)
        val mixerDomain = resolvePalDomain(
            domain = ConfigDomain.MIXER_PATHS,
            rawPaths = cleanMixers,
            prefix = "mixer_paths",
            cardVariants = cardVariants,
            skuDirs = skuDirs,
            codecHint = codecHint,
            preBanned = bannedMixers,
            allowOdmOverride = allowOdmOverride,
            xmlByPath = mixerXmlByPath,
            alsaControls = alsaControls,
            preserveOverlayPairs = true,
        )

        // 4. AudioEffects XML (AIDL/HIDL filter -> symlink dedup -> libeffectsconfig.so search dirs
        //    -> live AudioEffect UUID precision match -> audio_policy root dir & AOSP priority -> fail-open tie)
        val provenPolicyDir = policyRoot
            ?.takeIf { policyProof == ConfigProofSource.DUMPSYS_AUDIO_POLICY }
            ?.substringBeforeLast('/', "")
            ?.takeIf { it.isNotEmpty() }
        val baseEffectsDirs = buildList {
            if (provenPolicyDir != null) add(provenPolicyDir)
            add("/my_product/etc")
            add("/odm/etc/audio")
            add("/odm/etc")
            addAll(skuDirs)
            add("/vendor/etc/audio")
            add("/vendor/etc")
            add("/system/etc")
        }.distinct()
        val effectFileNames = when (isAidlEffectHal) {
            true -> listOf("audio_effects_config.xml", "audio_effects.xml")
            false -> listOf("audio_effects.xml", "audio_effects_config.xml")
            null -> listOf("audio_effects_config.xml", "audio_effects.xml")
        }
        val effectsCandidates = baseEffectsDirs.flatMap { dir ->
            effectFileNames.map { fname -> "$dir/$fname" }
        }
        val effectsDomain = resolveAudioEffectsDomain(
            rawEffects = rawInventory.audioEffectsXml,
            effectsCandidates = effectsCandidates,
            audioEffectsXmlByPath = audioEffectsXmlByPath,
            liveEffectUuids = liveEffectUuids,
            isAidlEffectHal = isAidlEffectHal,
            effectsConfigSearchDirs = effectsConfigSearchDirs,
            audioEffectsCanonicalPaths = audioEffectsCanonicalPaths,
            provenPolicyDir = provenPolicyDir,
        )

        val acdbDomain = resolveAcdbDomain(
            rawAcdbPaths = rawInventory.acdbFiles,
            liveHalOpenAcdbPaths = liveHalOpenAcdbPaths,
            calfileProps = calfileProps,
            cardVariants = cardVariants,
            hardwareSku = hardwareSku,
            boardPlatform = boardPlatform,
            deviceCodename = deviceCodename,
            hwPlatform = hwPlatform,
            allowOdmOverride = allowOdmOverride,
        )

        val activeInventory = rawInventory.copy(
            audioPolicies = finalPolicies,
            volumeTables = finalVolumes,
            resourceManagers = rmDomain.activePaths,
            mixerPaths = mixerDomain.activePaths,
            audioEffectsXml = effectsDomain.activePaths,
            acdbFiles = if (rawInventory.acdbFiles.isNotEmpty()) acdbDomain.activePaths else rawInventory.acdbFiles,
        )

        val kernelProbed = alsaControls.any { it.fromKernelIoctl }
        val writableCount = alsaControls.count { it.isMutableByUserspace }
        val skippedCtlCount = alsaControls.count { !it.isMutableByUserspace }

        val resolvedDomains = buildList {
            add(policyDomain)
            add(volumeDomain)
            add(rmDomain)
            add(mixerDomain)
            add(effectsDomain)
            if (rawInventory.acdbFiles.isNotEmpty()) add(acdbDomain)
        }

        val graph = ActiveConfigGraph(
            audioPolicyRoot = policyRoot.orEmpty(),
            soundCardName = soundCardName,
            domains = resolvedDomains,
            kernelControlProbed = kernelProbed,
            totalAlsaControls = alsaControls.size,
            writableAlsaControls = writableCount,
            readOnlyOrLockedSkipped = skippedCtlCount,
        )

        return ActiveConfigGraphResult(activeInventory = activeInventory, graph = graph)
    }

    private fun isEffectPathSupportedByBinary(path: String, binarySearchDirs: List<String>): Boolean {
        if (binarySearchDirs.isEmpty()) return true
        val dir = path.substringBeforeLast('/', "").lowercase()
        return binarySearchDirs.any { token ->
            val t = token.lowercase()
            if (t.endsWith("_")) dir.startsWith(t) else dir == t
        }
    }

    private fun resolveAudioEffectsDomain(
        rawEffects: List<String>,
        effectsCandidates: List<String>,
        audioEffectsXmlByPath: Map<String, String>,
        liveEffectUuids: Set<String>,
        isAidlEffectHal: Boolean? = null,
        effectsConfigSearchDirs: List<String> = emptyList(),
        audioEffectsCanonicalPaths: Map<String, String> = emptyMap(),
        provenPolicyDir: String? = null,
    ): ActiveConfigDomainReport {
        if (rawEffects.isEmpty()) {
            return ActiveConfigDomainReport(
                domain = ConfigDomain.AUDIO_EFFECTS,
                proofSource = ConfigProofSource.FALLBACK_ALL,
            )
        }

        // Step 1: Filter by active Effect HAL format (AIDL -> audio_effects_config.xml, HIDL -> audio_effects.xml)
        val halFiltered = when (isAidlEffectHal) {
            true -> rawEffects.filter { it.substringAfterLast('/').equals("audio_effects_config.xml", ignoreCase = true) }
                .ifEmpty { rawEffects }
            false -> rawEffects.filter { it.substringAfterLast('/').equals("audio_effects.xml", ignoreCase = true) }
                .ifEmpty { rawEffects }
            null -> rawEffects
        }

        // Step 2: Filter to directories actually compiled into libeffectsconfig.so (fail-open if none match)
        val binSupported = if (effectsConfigSearchDirs.isNotEmpty()) {
            halFiltered.filter { isEffectPathSupportedByBinary(it, effectsConfigSearchDirs) }
                .ifEmpty { halFiltered }
        } else {
            halFiltered
        }

        // Step 3: Deduplicate symlinks/bind-mounts pointing to the same canonical file, keeping priority order
        val priorityRank = effectsCandidates.withIndex().associate { (idx, p) -> p to idx }
        val orderedPool = binSupported.sortedWith(compareBy({ priorityRank[it] ?: Int.MAX_VALUE }, { it }))
        val dedupedPool = buildList {
            val seenCanonical = HashSet<String>()
            for (path in orderedPool) {
                val canonical = audioEffectsCanonicalPaths[path]?.let(::normalizePath) ?: path
                if (seenCanonical.add(canonical)) {
                    add(path)
                }
            }
        }

        // Step 4: Precision LIVE_KERNEL_MATCH: maximize live UUID hits, minimize dead/extra XML UUIDs
        if (liveEffectUuids.isNotEmpty() && audioEffectsXmlByPath.isNotEmpty()) {
            val liveLower = liveEffectUuids.mapTo(HashSet()) { it.lowercase() }
            data class EffectScore(val path: String, val hits: Int, val extra: Int)
            val scores = dedupedPool.mapNotNull { path ->
                val xml = audioEffectsXmlByPath[path] ?: return@mapNotNull null
                val clean = AudioPatchFunctions.stripXmlComments(xml)
                val xmlUuids = UUID_REGEX.findAll(clean)
                    .map { it.groupValues[1].lowercase() }
                    .toSet()
                val hits = xmlUuids.count { it in liveLower }
                val extra = xmlUuids.size - hits
                EffectScore(path, hits, extra)
            }
            val bestHits = scores.maxOfOrNull { it.hits } ?: 0
            if (bestHits > 0) {
                val topByHits = scores.filter { it.hits == bestHits }
                val minExtra = topByHits.minOf { it.extra }
                val tiedWinners = topByHits.filter { it.extra == minExtra }.map { it.path }

                // If one tied winner sits in the exact directory proven by dumpsys audio_policy, pick it;
                // otherwise fail-open and keep all physically distinct tied winners so patching never misses the active copy.
                val policyDirPick = if (provenPolicyDir != null && tiedWinners.size > 1) {
                    tiedWinners.firstOrNull { it.substringBeforeLast('/', "") == provenPolicyDir }
                } else {
                    null
                }
                val chosen = if (policyDirPick != null) listOf(policyDirPick) else tiedWinners
                val skipped = rawEffects.filterNot { it in chosen }.sorted()
                val detail = buildString {
                    append("$bestHits live UUIDs")
                    if (minExtra > 0) append(" ($minExtra extra)")
                    if (chosen.size > 1) append(" · ${chosen.size} tied fail-open")
                }
                return ActiveConfigDomainReport(
                    domain = ConfigDomain.AUDIO_EFFECTS,
                    activePaths = chosen.sorted(),
                    skippedPaths = skipped,
                    proofSource = ConfigProofSource.LIVE_KERNEL_MATCH,
                    proofDetail = detail,
                )
            }
        }

        // Step 5: Fallback search order (already filtered by AIDL/HIDL, libeffectsconfig.so dirs, and canonical dedup)
        val chosenEffect = effectsCandidates.firstOrNull { it in dedupedPool } ?: dedupedPool.firstOrNull()
        val finalEffects = if (chosenEffect != null) listOf(chosenEffect) else rawEffects
        val skippedEffects = rawEffects.filterNot { it in finalEffects }.sorted()
        return ActiveConfigDomainReport(
            domain = ConfigDomain.AUDIO_EFFECTS,
            activePaths = finalEffects,
            skippedPaths = skippedEffects,
            proofSource = if (chosenEffect != null) ConfigProofSource.AOSP_SEARCH_ORDER else ConfigProofSource.FALLBACK_ALL,
            proofDetail = chosenEffect.orEmpty(),
        )
    }

    private fun countKernelMixerHits(xml: String, kernelCtlNames: Set<String>): Int {
        val clean = AudioPatchFunctions.stripXmlComments(xml)
        return CTL_NAME_REGEX.findAll(clean)
            .map { it.groupValues[1].trim() }
            .distinct()
            .count { it in kernelCtlNames }
    }

    private fun appendPairedOverlayMixers(
        chosen: List<String>,
        rawCleanPaths: List<String>,
        activeBoard: String?,
        preserveOverlayPairs: Boolean,
    ): List<String> {
        if (!preserveOverlayPairs || chosen.isEmpty()) return chosen
        val chosenDirs = chosen.mapTo(HashSet()) { it.substringBeforeLast('/', "") }
        val extras = rawCleanPaths.filter { path ->
            path !in chosen && isOverlayMixerPath(path) && run {
                val dir = path.substringBeforeLast('/', "")
                if (dir in chosenDirs) return@run true
                val base = path.substringAfterLast('/').lowercase()
                activeBoard == null || FOREIGN_BOARD_TOKENS.none { token ->
                    token != activeBoard && (base.contains("_$token.") || base.contains("_${token}_") || base.contains("-$token."))
                }
            }
        }
        return (chosen + extras).distinct()
    }

    private fun resolvePalDomain(
        domain: ConfigDomain,
        rawPaths: List<String>,
        prefix: String,
        cardVariants: List<String>,
        skuDirs: List<String>,
        codecHint: String,
        preBanned: List<String>,
        allowOdmOverride: Boolean,
        xmlByPath: Map<String, String>,
        alsaControls: List<AlsaControlInfo>,
        preserveOverlayPairs: Boolean,
    ): ActiveConfigDomainReport {
        if (rawPaths.isEmpty()) {
            return ActiveConfigDomainReport(
                domain = domain,
                activePaths = emptyList(),
                skippedPaths = preBanned.sorted(),
                proofSource = ConfigProofSource.FALLBACK_ALL,
            )
        }

        val byLower = rawPaths.associateBy { it.lowercase() }
        val activeBoard = cardVariants.firstOrNull { v -> v in FOREIGN_BOARD_TOKENS }
            ?: cardVariants.flatMap { it.split('_', '-') }.firstOrNull { it in FOREIGN_BOARD_TOKENS }
        val hasKernelCtl = alsaControls.any { it.fromKernelIoctl } && xmlByPath.isNotEmpty()
        val kernelCtlNames = if (hasKernelCtl) alsaControls.mapTo(HashSet()) { it.name } else emptySet()

        fun finalize(chosen: List<String>, source: ConfigProofSource, detail: String): ActiveConfigDomainReport {
            val withOverlays = appendPairedOverlayMixers(chosen, rawPaths, activeBoard, preserveOverlayPairs)
            return buildDomain(domain, withOverlays, rawPaths, preBanned, source, detail)
        }

        // Priority 1: /odm/etc override (only if libar-pal.so doesn't explicitly omit /odm/etc)
        if (allowOdmOverride) {
            val odmHit = cardVariants.firstNotNullOfOrNull { v -> byLower["/odm/etc/${prefix}_$v.xml"] }
                ?: byLower["/odm/etc/$prefix.xml"]
            if (odmHit != null) {
                val chosen = mutableListOf(odmHit)
                var detail = "ODM override"
                if (hasKernelCtl && domain == ConfigDomain.MIXER_PATHS) {
                    val odmXml = xmlByPath[odmHit]
                    if (odmXml != null) {
                        val odmHits = countKernelMixerHits(odmXml, kernelCtlNames)
                        val altBest = rawPaths
                            .filter { it != odmHit && !isOverlayMixerPath(it) }
                            .mapNotNull { p ->
                                val xml = xmlByPath[p] ?: return@mapNotNull null
                                p to countKernelMixerHits(xml, kernelCtlNames)
                            }
                            .maxByOrNull { it.second }
                        if (altBest != null && altBest.second > odmHits && altBest.second >= (odmHits * 1.1).toInt() + 1) {
                            chosen += altBest.first
                            detail = "ODM($odmHits) + ${altBest.first.substringAfterLast('/')}(${altBest.second})"
                        }
                    }
                }
                return finalize(chosen, ConfigProofSource.PAL_ODM_OVERRIDE, detail)
            }
        }

        // Priority 2: exact card variant match in skuDirs, /vendor/etc, /my_product/etc, or anywhere
        val searchBases = skuDirs + listOf("/vendor/etc", "/my_product/etc")
        for (variant in cardVariants) {
            val exactName = "${prefix}_$variant.xml"
            for (base in searchBases) {
                byLower["$base/$exactName".lowercase()]?.let { hit ->
                    return finalize(listOf(hit), ConfigProofSource.PAL_CARD_VARIANT, "card=$variant")
                }
            }
            rawPaths.firstOrNull { it.substringAfterLast('/').equals(exactName, ignoreCase = true) }?.let { hit ->
                return finalize(listOf(hit), ConfigProofSource.PAL_CARD_VARIANT, "card=$variant")
            }
        }

        // Priority 2.5: live kernel controlC0 overlap when no ODM/card-variant matched
        if (hasKernelCtl && domain == ConfigDomain.MIXER_PATHS) {
            val scored = rawPaths
                .filterNot(::isOverlayMixerPath)
                .mapNotNull { p ->
                    val xml = xmlByPath[p] ?: return@mapNotNull null
                    p to countKernelMixerHits(xml, kernelCtlNames)
                }
            val bestHits = scored.maxOfOrNull { it.second } ?: 0
            if (bestHits > 0) {
                val threshold = (bestHits * 0.95).toInt()
                val topContenders = scored.filter { it.second >= threshold }.map { it.first }
                return finalize(topContenders, ConfigProofSource.LIVE_KERNEL_MATCH, "$bestHits kernel ctls")
            }
        }

        // Priority 3: plain AOSP/SKU filename or codec-hinted mixer_paths
        for (base in searchBases) {
            byLower["$base/$prefix.xml".lowercase()]?.let { hit ->
                return finalize(listOf(hit), ConfigProofSource.AOSP_SEARCH_ORDER, base)
            }
        }
        val cleanCodec = codecHint.trim().lowercase()
        if (cleanCodec.isNotEmpty() && prefix == "mixer_paths") {
            val codecHit = rawPaths.firstOrNull {
                it.substringAfterLast('/').lowercase().contains(cleanCodec)
            }
            if (codecHit != null) {
                return finalize(listOf(codecHit), ConfigProofSource.AOSP_SEARCH_ORDER, "codec=$cleanCodec")
            }
        }

        // Fallback: prune clearly foreign board variants if card identifies one
        val filtered = if (activeBoard != null) {
            val kept = rawPaths.filterNot { path ->
                val base = path.substringAfterLast('/').lowercase()
                FOREIGN_BOARD_TOKENS.any { token ->
                    token != activeBoard && (base.contains("_$token.") || base.contains("_${token}_") || base.contains("-$token."))
                }
            }
            if (kept.isNotEmpty()) kept else rawPaths
        } else {
            rawPaths
        }

        return finalize(filtered, ConfigProofSource.FALLBACK_ALL, "fallback")
    }

    private fun resolveAcdbDomain(
        rawAcdbPaths: List<String>,
        liveHalOpenAcdbPaths: List<String>,
        calfileProps: List<String>,
        cardVariants: List<String>,
        hardwareSku: String,
        boardPlatform: String,
        deviceCodename: String,
        hwPlatform: String,
        allowOdmOverride: Boolean,
    ): ActiveConfigDomainReport {
        if (rawAcdbPaths.isEmpty()) {
            return ActiveConfigDomainReport(
                domain = ConfigDomain.ACDB_CALIBRATION,
                proofSource = ConfigProofSource.FALLBACK_ALL,
            )
        }

        val normalizedRaw = rawAcdbPaths.map(::normalizePath).distinct()
        val byAlias = HashMap<String, String>(normalizedRaw.size * 2)
        for (p in normalizedRaw) {
            byAlias[p.lowercase()] = p
            byAlias[stripSystemPartitionPrefix(p).lowercase()] = p
        }

        fun matchInventoryPaths(candidates: List<String>): List<String> {
            val matched = LinkedHashSet<String>()
            for (raw in candidates) {
                val clean = normalizePath(raw.trim()).substringBefore(" (deleted)")
                if (!clean.endsWith(".acdb", ignoreCase = true)) continue
                val direct = byAlias[clean.lowercase()] ?: byAlias[stripSystemPartitionPrefix(clean).lowercase()]
                if (direct != null) {
                    matched += direct
                }
            }
            if (matched.isEmpty()) return emptyList()
            return expandLegacyAcdbSiblingSet(matched.toList(), normalizedRaw)
        }

        // Priority 1: Live open file descriptors / memory maps of Audio HAL process (100% Ground Truth)
        val liveMatched = matchInventoryPaths(liveHalOpenAcdbPaths)
        if (liveMatched.isNotEmpty()) {
            val detail = liveMatched.joinToString(", ") { it.substringAfterLast('/') }
            return buildDomain(
                domain = ConfigDomain.ACDB_CALIBRATION,
                chosen = liveMatched,
                rawCleanPaths = normalizedRaw,
                preBanned = emptyList(),
                source = ConfigProofSource.LIVE_HAL_OPEN_FD,
                detail = detail,
            )
        }

        val preBanned = normalizedRaw.filter(::isFactoryOrDiagAcdbPath)
        val cleanPaths = normalizedRaw.filterNot(::isFactoryOrDiagAcdbPath)
        if (cleanPaths.isEmpty()) {
            return buildDomain(
                domain = ConfigDomain.ACDB_CALIBRATION,
                chosen = normalizedRaw,
                rawCleanPaths = normalizedRaw,
                preBanned = emptyList(),
                source = ConfigProofSource.FALLBACK_ALL,
                detail = "all factory/diag",
            )
        }

        // Priority 2: Explicit Qualcomm calfile0..N system properties
        val propMatched = matchInventoryPaths(calfileProps).filterNot(::isFactoryOrDiagAcdbPath)
        if (propMatched.isNotEmpty()) {
            return buildDomain(
                domain = ConfigDomain.ACDB_CALIBRATION,
                chosen = propMatched,
                rawCleanPaths = cleanPaths,
                preBanned = preBanned,
                source = ConfigProofSource.CALFILE_SYSTEM_PROP,
                detail = "calfile props (${propMatched.size})",
            )
        }

        val hwBoardToken = normalizeHwPlatformToken(hwPlatform)
        val activeBoard = hwBoardToken
            ?: cardVariants.firstOrNull { v -> v in FOREIGN_BOARD_TOKENS }
            ?: cardVariants.flatMap { it.split('_', '-') }.firstOrNull { it in FOREIGN_BOARD_TOKENS }
        val cardRequestsApq = cardVariants.any { it.contains("apq") }
        val hintTokens = buildSet {
            deviceCodename.trim().lowercase().takeIf { it.isNotEmpty() && it != "unknown" }?.let(::add)
            hardwareSku.trim().lowercase().takeIf { it.isNotEmpty() }?.let(::add)
            boardPlatform.trim().lowercase().takeIf { it.isNotEmpty() }?.let(::add)
            hwPlatform.trim().lowercase().takeIf { it.isNotEmpty() && it != "unknown" }?.let(::add)
            cardVariants.forEach { add(it.lowercase()) }
        }

        val legacyCalFiles = cleanPaths.filter { AudioPathCategorizer.LEGACY_ACDB_REGEX.matches(it) }
        val legacyDirs = legacyCalFiles.mapTo(HashSet()) { it.substringBeforeLast('/', "") }
        val audioReachCalFiles = cleanPaths.filter { p ->
            val dir = p.substringBeforeLast('/', "")
            !AudioPathCategorizer.LEGACY_ACDB_REGEX.matches(p) &&
                dir !in legacyDirs &&
                !p.substringAfterLast('/').equals("adsp_avs_config.acdb", ignoreCase = true)
        }

        // Priority 3A: AudioReach single/project ACDB database resolution
        if (audioReachCalFiles.isNotEmpty()) {
            if (allowOdmOverride) {
                val odmFiles = audioReachCalFiles.filter { stripSystemPartitionPrefix(it).startsWith("/odm/") }
                if (odmFiles.size == 1) {
                    return buildDomain(
                        domain = ConfigDomain.ACDB_CALIBRATION,
                        chosen = odmFiles,
                        rawCleanPaths = cleanPaths,
                        preBanned = preBanned,
                        source = ConfigProofSource.PAL_ODM_OVERRIDE,
                        detail = odmFiles.first().removePrefix("/odm/etc/acdbdata/"),
                    )
                } else if (odmFiles.size > 1) {
                    val bestOdm = pickBestAudioReachCandidates(odmFiles, cardVariants, activeBoard, cardRequestsApq, hintTokens)
                    return buildDomain(
                        domain = ConfigDomain.ACDB_CALIBRATION,
                        chosen = bestOdm,
                        rawCleanPaths = cleanPaths,
                        preBanned = preBanned,
                        source = ConfigProofSource.PAL_ODM_OVERRIDE,
                        detail = "ODM (${bestOdm.first().substringAfterLast('/')})",
                    )
                }
            }

            val best = pickBestAudioReachCandidates(audioReachCalFiles, cardVariants, activeBoard, cardRequestsApq, hintTokens)
            val source = when {
                best.size == 1 && cardVariants.isNotEmpty() -> ConfigProofSource.PAL_CARD_VARIANT
                best.size < audioReachCalFiles.size -> ConfigProofSource.AOSP_SEARCH_ORDER
                else -> ConfigProofSource.FALLBACK_ALL
            }
            return buildDomain(
                domain = ConfigDomain.ACDB_CALIBRATION,
                chosen = best,
                rawCleanPaths = cleanPaths,
                preBanned = preBanned,
                source = source,
                detail = best.first().substringAfterLast('/'),
            )
        }

        // Priority 3B: Legacy QCMSNDDB multi-file directory resolution (Speaker_cal, Headset_cal, Global_cal, ...)
        if (legacyCalFiles.isNotEmpty()) {
            val byDir = legacyCalFiles.groupBy { it.substringBeforeLast('/', "") }
            val bestDir = byDir.keys.maxWithOrNull(
                compareBy<String>(
                    { acdbPartitionPriority(it, allowOdmOverride) },
                    { scoreLegacyDirMatch(it, byDir[it].orEmpty(), activeBoard, cardVariants, hintTokens) },
                    { byDir[it]?.size ?: 0 },
                ),
            )
            if (bestDir != null) {
                val chosen = expandLegacyAcdbSiblingSet(byDir[bestDir].orEmpty(), cleanPaths)
                val isOdm = allowOdmOverride && stripSystemPartitionPrefix(bestDir).startsWith("/odm/")
                val src = when {
                    isOdm -> ConfigProofSource.PAL_ODM_OVERRIDE
                    byDir.size > 1 && activeBoard != null -> ConfigProofSource.PAL_CARD_VARIANT
                    else -> ConfigProofSource.AOSP_SEARCH_ORDER
                }
                return buildDomain(
                    domain = ConfigDomain.ACDB_CALIBRATION,
                    chosen = chosen,
                    rawCleanPaths = cleanPaths,
                    preBanned = preBanned,
                    source = src,
                    detail = bestDir,
                )
            }
        }

        return buildDomain(
            domain = ConfigDomain.ACDB_CALIBRATION,
            chosen = cleanPaths,
            rawCleanPaths = cleanPaths,
            preBanned = preBanned,
            source = ConfigProofSource.FALLBACK_ALL,
            detail = "fallback",
        )
    }

    private val APQ_TOKEN_REGEX = Regex("""(?:^|[/._-])apq(?:[/._-]|$)""")
    private val IDP_UPD_TOKEN_REGEX = Regex("""(?:^|[/._-])idp_upd(?:[/._-]|$)""")

    private fun containsDelimitedToken(haystack: String, token: String, allowSpace: Boolean = false): Boolean {
        if (token.isEmpty()) return false
        var start = 0
        while (true) {
            val idx = haystack.indexOf(token, start)
            if (idx < 0) return false
            val beforeOk = idx == 0 || isTokenDelimiter(haystack[idx - 1], allowSpace)
            val afterIdx = idx + token.length
            val afterOk = afterIdx == haystack.length || isTokenDelimiter(haystack[afterIdx], allowSpace)
            if (beforeOk && afterOk) return true
            start = idx + 1
        }
    }

    private fun isTokenDelimiter(c: Char, allowSpace: Boolean): Boolean =
        c == '/' || c == '.' || c == '_' || c == '-' || (allowSpace && c.isWhitespace())

    private fun pickBestAudioReachCandidates(
        candidates: List<String>,
        cardVariants: List<String>,
        activeBoard: String?,
        cardRequestsApq: Boolean,
        hintTokens: Set<String>,
    ): List<String> {
        val boardFiltered = candidates.filter { path ->
            val low = path.lowercase()
            val foreignHit = activeBoard != null && FOREIGN_BOARD_TOKENS.any { token ->
                token != activeBoard && containsDelimitedToken(low, token)
            }
            val unwantedApq = !cardRequestsApq && APQ_TOKEN_REGEX.containsMatchIn(low)
            val unwantedUpd = !cardVariants.any { it.contains("upd") } &&
                IDP_UPD_TOKEN_REGEX.containsMatchIn(low)
            !foreignHit && !unwantedApq && !unwantedUpd
        }.ifEmpty { candidates }

        val scored = boardFiltered.map { path ->
            val low = path.lowercase()
            var score = acdbPartitionPriority(path, allowOdm = true) * 100
            for (v in cardVariants) {
                if (low.contains("/$v/") || low.contains("_$v/") || low.contains("${v}_")) score += 50
            }
            if (activeBoard != null && containsDelimitedToken(low, activeBoard)) {
                score += 40
            }
            for (hint in hintTokens) {
                if (hint.length >= 3 && low.contains(hint)) score += 15
            }
            if (path.substringAfterLast('/').equals("acdb_cal.acdb", ignoreCase = true)) score += 5
            path to score
        }
        val maxScore = scored.maxOfOrNull { it.second } ?: return boardFiltered
        return scored.filter { it.second == maxScore }.map { it.first }
    }

    private fun normalizeHwPlatformToken(raw: String): String? {
        val clean = raw.trim().lowercase()
        if (clean.isEmpty() || clean == "unknown") return null
        val direct = clean.substringBefore('-').substringBefore('_').substringBefore(' ')
        if (direct in FOREIGN_BOARD_TOKENS) return direct
        return FOREIGN_BOARD_TOKENS.firstOrNull { token ->
            containsDelimitedToken(clean, token, allowSpace = true)
        }
    }

    private fun scoreLegacyDirMatch(
        dir: String,
        files: List<String>,
        activeBoard: String?,
        cardVariants: List<String>,
        hintTokens: Set<String>,
    ): Int {
        val low = (dir + "/" + files.firstOrNull()?.substringAfterLast('/').orEmpty()).lowercase()
        var score = 0
        if (activeBoard != null) {
            if (containsDelimitedToken(low, activeBoard)) score += 50
            if (FOREIGN_BOARD_TOKENS.any { t -> t != activeBoard && containsDelimitedToken(low, t) }) {
                score -= 50
            }
        }
        for (v in cardVariants) {
            if (low.contains(v)) score += 25
        }
        for (h in hintTokens) {
            if (h.length >= 3 && low.contains(h)) score += 10
        }
        return score
    }

    private fun expandLegacyAcdbSiblingSet(seed: List<String>, pool: List<String>): List<String> {
        val out = LinkedHashSet(seed)
        val legacySeeds = seed.filter { AudioPathCategorizer.LEGACY_ACDB_REGEX.matches(it) }
        if (legacySeeds.isNotEmpty()) {
            val dirs = legacySeeds.mapTo(HashSet()) { it.substringBeforeLast('/', "") }
            val parentDirs = dirs.mapTo(HashSet()) { it.substringBeforeLast('/', "") }
            for (p in pool) {
                val dir = p.substringBeforeLast('/', "")
                if (dir in dirs && p.endsWith(".acdb", ignoreCase = true)) {
                    out += p
                } else if (dir in parentDirs && p.substringAfterLast('/').equals("adsp_avs_config.acdb", ignoreCase = true)) {
                    out += p
                }
            }
        }
        return out.toList()
    }

    private fun acdbPartitionPriority(path: String, allowOdm: Boolean): Int {
        val clean = stripSystemPartitionPrefix(path)
        return when {
            allowOdm && clean.startsWith("/odm/") -> 6
            clean.startsWith("/my_product/") || clean.startsWith("/my_stock/") || clean.startsWith("/mi_ext/") -> 5
            clean.startsWith("/vendor/") -> 4
            clean.startsWith("/product/") || clean.startsWith("/system_ext/") -> 3
            else -> 1
        }
    }

    private fun stripSystemPartitionPrefix(path: String): String =
        when {
            path.startsWith("/system/vendor/") -> path.removePrefix("/system")
            path.startsWith("/system/odm/") -> path.removePrefix("/system")
            path.startsWith("/system/product/") -> path.removePrefix("/system")
            path.startsWith("/system/system_ext/") -> path.removePrefix("/system")
            else -> path
        }

    private fun buildDomain(
        domain: ConfigDomain,
        chosen: List<String>,
        rawCleanPaths: List<String>,
        preBanned: List<String>,
        source: ConfigProofSource,
        detail: String,
    ): ActiveConfigDomainReport {
        val chosenSorted = chosen.distinct().sorted()
        val skipped = (preBanned + rawCleanPaths.filterNot { it in chosenSorted }).distinct().sorted()
        return ActiveConfigDomainReport(
            domain = domain,
            activePaths = chosenSorted,
            skippedPaths = skipped,
            proofSource = source,
            proofDetail = detail,
        )
    }

    private fun normalizePath(path: String): String =
        path.replace('\\', '/').replace(Regex("/+"), "/")
}
