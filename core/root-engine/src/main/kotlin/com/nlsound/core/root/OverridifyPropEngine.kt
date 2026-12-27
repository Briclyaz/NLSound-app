package com.nlsound.core.root

import com.nlsound.core.audio.AudioPropRadarEntry
import com.nlsound.core.audio.AudioPropRadarReport
import com.nlsound.core.audio.DolbyPropSafetyEvaluator
import com.nlsound.core.audio.PropBinaryHit
import com.nlsound.core.audio.PropHookSource
import com.nlsound.core.audio.PropScanProgress
import com.nlsound.core.audio.PropScanStage
import com.nlsound.core.audio.PropTruthEntry
import com.nlsound.core.audio.PropTruthReport
import com.nlsound.core.audio.PropValueOrigin
import com.nlsound.core.audio.PropVerdictKind
import com.nlsound.core.audio.SystemPropCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Production Ground-Truth property verification engine powered by upstream `liboverridify_scan.so`
 * (`--tsv --targets-file`). Zero silent fallbacks: if the native binary is missing or fails, returns
 * an explicit [PropTruthReport] with `isComplete = false` and diagnostic `errorMessage`.
 */
object OverridifyPropEngine {

    private const val SCAN_TIMEOUT_SEC = 60L

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    @Serializable
    private data class CachedRawScan(
        val cacheKey: String,
        val scannerVersion: String,
        val buildFingerprint: String,
        val scannedElfCount: Int,
        val scannedDexCount: Int,
        val scannedRcCount: Int,
        val scanDurationMs: Long,
        val rawHits: Map<String, List<PropBinaryHit>>,
        val propFilePaths: List<String>,
        val rcSetprops: Map<String, String>,
    )

    private val dolbyPropNameRegex = Regex(
        "^(ro|persist|vendor|sys|debug)\\.[a-z0-9_.-]*(?:^|\\.|_)(dolby|dax|dap|dlb)[a-z0-9_.-]*$",
    )
    private val excludedDolbyPrefixes = listOf("init.svc.", "init.svc_debug_pid.", "ro.boottime.", "cache_key.")
    private val videoPropMarkers = listOf(
        "dolby_vision", "dolbyvision", "dolbyv.", ".c2", "dumpyuv",
        "downscale", "overlayts", "c2fence", "swidk", "sync.output",
        "decoder.dump", "encoder.dump", "colormanager.dolby",
    )
    private val audioRadarKeyRegex = Regex(
        "(audio|dolby|dax|dap|dlb|aac_drc|aaudio|spatializer|resampler|bluetooth|btstack|a2dp|misound|dirac|dts|waves|holosound|oreality|besloudness)",
        RegexOption.IGNORE_CASE,
    )

    fun parseTsvOutput(lines: Sequence<String>): Map<String, MutableList<PropBinaryHit>> {
        val out = LinkedHashMap<String, MutableList<PropBinaryHit>>()
        for (raw in lines) {
            if (raw.isBlank()) continue
            val parts = raw.split('\t')
            if (parts.size < 5) continue
            val kind = parts[0].trim()
            val prop = parts[1].trim()
            val verdictRaw = parts[2].trim()
            val rawDef = parts[3].trim()
            val fullPath = parts[4].trim()
            if (prop.isEmpty() || fullPath.isEmpty()) continue

            val source = when (kind) {
                "DEX" -> PropHookSource.DEX_BYTECODE
                "RC" -> PropHookSource.INIT_RC
                else -> PropHookSource.ELF_NATIVE
            }
            val verdict = when (verdictRaw) {
                "DEFAULT_BOOL" -> PropVerdictKind.DEFAULT_BOOL
                "DEFAULT_INT" -> PropVerdictKind.DEFAULT_INT
                "DEFAULT_STR" -> PropVerdictKind.DEFAULT_STR
                "DYNAMIC_DEFAULT" -> PropVerdictKind.DYNAMIC_DEFAULT
                "DYNAMIC_SETTER" -> PropVerdictKind.DYNAMIC_SETTER
                "INIT_RC_TRIGGER" -> PropVerdictKind.INIT_RC_TRIGGER
                else -> continue
            }
            val defVal = when (verdict) {
                PropVerdictKind.DEFAULT_STR -> rawDef
                else -> rawDef.takeIf { it.isNotEmpty() }
            }
            val hit = PropBinaryHit(
                binaryPath = fullPath,
                binaryName = fullPath.substringAfterLast('/'),
                hookSource = source,
                verdict = verdict,
                compiledDefault = defVal,
            )
            out.getOrPut(prop) { mutableListOf() }.add(hit)
        }
        return out
    }

    private fun hitPriority(hit: PropBinaryHit): Int = when (hit.verdict) {
        PropVerdictKind.DEFAULT_BOOL,
        PropVerdictKind.DEFAULT_INT,
        -> 0
        PropVerdictKind.DEFAULT_STR -> if (!hit.compiledDefault.isNullOrEmpty()) 0 else 1
        PropVerdictKind.DYNAMIC_DEFAULT -> 2
        PropVerdictKind.DYNAMIC_SETTER -> 3
        PropVerdictKind.INIT_RC_TRIGGER -> 4
        PropVerdictKind.NOT_FOUND_IN_BINARY -> 5
    }

    internal data class NativeProgress(val phase: String, val done: Int, val total: Int)

    internal fun parseProgressLine(line: String): NativeProgress? {
        if (!line.startsWith("PROG\t")) return null
        val parts = line.split('\t')
        if (parts.size < 4) return null
        val phase = parts[1].trim()
        val done = parts[2].trim().toIntOrNull() ?: return null
        val total = parts[3].trim().toIntOrNull() ?: return null
        if (phase.isEmpty() || total <= 0) return null
        return NativeProgress(phase, done.coerceIn(0, total), total)
    }

    fun scanOrLoadCached(
        scannerBinPath: String,
        buildFingerprint: String,
        liveProps: Map<String, String>,
        forceRescan: Boolean = false,
        cacheOnly: Boolean = false,
        cacheFile: File = File(RootPaths.PROP_TRUTH_CACHE_FILE),
        onProgress: ((PropScanProgress) -> Unit)? = null,
    ): PropTruthReport {
        val binFile = File(scannerBinPath)
        if (!binFile.isFile || !binFile.canExecute()) {
            return PropTruthReport(
                buildFingerprint = buildFingerprint,
                isComplete = false,
                errorMessage = "Native scanner unavailable or not executable: $scannerBinPath",
            )
        }

        val versionRes = runProcess(listOf(scannerBinPath, "-v"), timeoutSec = 10L)
        if (versionRes.exitCode != 0 || versionRes.stdout.isBlank()) {
            return PropTruthReport(
                buildFingerprint = buildFingerprint,
                isComplete = false,
                errorMessage = "Scanner -v failed (exit=${versionRes.exitCode}): ${versionRes.stderr.ifBlank { versionRes.stdout }}",
            )
        }
        val scannerVersion = versionRes.stdout.trim().lineSequence().firstOrNull().orEmpty()

        val cacheKey = computeCacheKey(buildFingerprint, scannerVersion)

        val cached: CachedRawScan? = if (!forceRescan && cacheFile.isFile) {
            runCatching {
                val parsed = json.decodeFromString(CachedRawScan.serializer(), cacheFile.readText())
                if (parsed.cacheKey == cacheKey) parsed else null
            }.getOrNull()
        } else {
            null
        }

        val rawScan = if (cached != null) {
            cached
        } else if (cacheOnly) {
            return PropTruthReport(
                scannerVersion = scannerVersion,
                buildFingerprint = buildFingerprint,
                isComplete = false,
                errorMessage = "CACHE_MISS",
            )
        } else {
            val startMs = System.currentTimeMillis()
            onProgress?.invoke(PropScanProgress(PropScanStage.COLLECT, 0.02f))
            val targets = OverridifyTargetCollector.collect(liveProps)
            onProgress?.invoke(PropScanProgress(PropScanStage.COLLECT, 0.08f, targets.elfPaths.size + targets.dexPaths.size, targets.elfPaths.size + targets.dexPaths.size))
            val tmpDir = File(RootPaths.STATE_DIR, "tmp").apply { mkdirs() }
            val elfList = File(tmpDir, "elf_targets.txt")
            val dexList = File(tmpDir, "dex_targets.txt")

            try {
                elfList.writeText(targets.elfPaths.joinToString("\n"))
                dexList.writeText(targets.dexPaths.joinToString("\n"))

                val elfRes = if (targets.elfPaths.isNotEmpty()) {
                    runProcess(
                        listOf(scannerBinPath, "--progress", "--tsv", "--targets-file", elfList.absolutePath, "."),
                        SCAN_TIMEOUT_SEC,
                    ) { line ->
                        val p = parseProgressLine(line) ?: return@runProcess
                        val ratio = (p.done.toFloat() / p.total.toFloat()).coerceIn(0f, 1f)
                        when (p.phase) {
                            "XSO" -> onProgress?.invoke(PropScanProgress(PropScanStage.INDEXING, 0.08f + 0.14f * ratio, p.done, p.total))
                            "ELF" -> onProgress?.invoke(PropScanProgress(PropScanStage.SCANNING_ELF, 0.22f + 0.62f * ratio, p.done, p.total))
                        }
                    }
                } else {
                    ProcessResult(0, "", "")
                }
                if (elfRes.exitCode != 0) {
                    return PropTruthReport(
                        scannerVersion = scannerVersion,
                        buildFingerprint = buildFingerprint,
                        isComplete = false,
                        errorMessage = "ELF scan failed (exit=${elfRes.exitCode}): ${elfRes.stderr.take(300)}",
                    )
                }

                val dexRes = if (targets.dexPaths.isNotEmpty()) {
                    runProcess(
                        listOf(scannerBinPath, "--progress", "--tsv", "--targets-file", dexList.absolutePath, "--dex"),
                        SCAN_TIMEOUT_SEC,
                    ) { line ->
                        val p = parseProgressLine(line) ?: return@runProcess
                        if (p.phase == "DEX") {
                            val ratio = (p.done.toFloat() / p.total.toFloat()).coerceIn(0f, 1f)
                            onProgress?.invoke(PropScanProgress(PropScanStage.SCANNING_DEX, 0.84f + 0.12f * ratio, p.done, p.total))
                        }
                    }
                } else {
                    ProcessResult(0, "", "")
                }
                if (dexRes.exitCode != 0) {
                    return PropTruthReport(
                        scannerVersion = scannerVersion,
                        buildFingerprint = buildFingerprint,
                        isComplete = false,
                        errorMessage = "DEX scan failed (exit=${dexRes.exitCode}): ${dexRes.stderr.take(300)}",
                    )
                }

                onProgress?.invoke(PropScanProgress(PropScanStage.FINALIZING, 0.96f))

                val mergedHits = LinkedHashMap<String, MutableList<PropBinaryHit>>()
                for ((k, list) in parseTsvOutput(elfRes.stdout.lineSequence())) {
                    mergedHits.getOrPut(k) { mutableListOf() }.addAll(list)
                }
                for ((k, list) in parseTsvOutput(dexRes.stdout.lineSequence())) {
                    mergedHits.getOrPut(k) { mutableListOf() }.addAll(list)
                }

                val rcResult = PropOriginResolver.parseRcFiles(targets.rcPaths)
                for ((k, paths) in rcResult.aliveTriggers) {
                    val bucket = mergedHits.getOrPut(k) { mutableListOf() }
                    for (p in paths) {
                        bucket += PropBinaryHit(
                            binaryPath = p,
                            binaryName = p.substringAfterLast('/'),
                            hookSource = PropHookSource.INIT_RC,
                            verdict = PropVerdictKind.INIT_RC_TRIGGER,
                        )
                    }
                }

                val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val fresh = CachedRawScan(
                    cacheKey = cacheKey,
                    scannerVersion = scannerVersion,
                    buildFingerprint = buildFingerprint,
                    scannedElfCount = targets.elfPaths.size,
                    scannedDexCount = targets.dexPaths.size,
                    scannedRcCount = targets.rcPaths.size,
                    scanDurationMs = durationMs,
                    rawHits = mergedHits.mapValues { (_, hits) ->
                        hits.distinctBy { "${it.binaryPath}|${it.hookSource}|${it.verdict}|${it.compiledDefault}" }
                            .sortedBy { hitPriority(it) }
                    },
                    propFilePaths = targets.propFilePaths,
                    rcSetprops = rcResult.setpropSources,
                )

                runCatching {
                    cacheFile.parentFile?.mkdirs()
                    val tmpCache = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                    tmpCache.writeText(json.encodeToString(CachedRawScan.serializer(), fresh))
                    tmpCache.renameTo(cacheFile)
                }
                onProgress?.invoke(PropScanProgress(PropScanStage.FINALIZING, 1.0f))
                fresh
            } finally {
                runCatching { elfList.delete() }
                runCatching { dexList.delete() }
            }
        }

        // Compute live origin attribution for relevant keys (catalog + live audio/Dolby/BT props)
        val originKeys = LinkedHashSet<String>()
        originKeys.addAll(SystemPropCatalog.allCandidateKeys())
        originKeys.addAll(DolbyPropSafetyEvaluator.trackedKeys)
        originKeys.addAll(com.nlsound.core.audio.acdb.tuner.AcdbMicHardwareTruth.TRACKED_PROP_KEYS)
        for (k in liveProps.keys) {
            if (isDolbyAudioPropName(k) || audioRadarKeyRegex.containsMatchIn(k)) {
                originKeys += k
            }
        }
        val compiledDefaults = rawScan.rawHits.mapValues { (_, hits) ->
            hits.firstOrNull { it.compiledDefault != null }?.compiledDefault
        }
        val origins = PropOriginResolver.resolveOrigins(
            keys = originKeys,
            propFilePaths = rawScan.propFilePaths,
            rcSetprops = rawScan.rcSetprops,
            liveProps = liveProps,
            compiledDefaults = compiledDefaults,
        )

        val entries = LinkedHashMap<String, PropTruthEntry>(rawScan.rawHits.size)
        for ((key, hits) in rawScan.rawHits) {
            val best = hits.minByOrNull { hitPriority(it) }
            val orig = origins[key]
            val bestDefault = best?.compiledDefault
                ?: hits.firstOrNull { !it.compiledDefault.isNullOrEmpty() }?.compiledDefault
            entries[key] = PropTruthEntry(
                key = key,
                isAlive = hits.isNotEmpty(),
                hits = hits,
                primaryVerdict = best?.verdict ?: PropVerdictKind.NOT_FOUND_IN_BINARY,
                compiledDefault = bestDefault,
                liveValue = liveProps[key]?.trim()?.takeIf { it.isNotEmpty() },
                valueOrigin = orig?.first ?: PropValueOrigin.UNKNOWN,
                originDetail = orig?.second.orEmpty(),
            )
        }

        return PropTruthReport(
            scannerVersion = rawScan.scannerVersion,
            buildFingerprint = rawScan.buildFingerprint,
            isComplete = true,
            scannedElfCount = rawScan.scannedElfCount,
            scannedDexCount = rawScan.scannedDexCount,
            scannedRcCount = rawScan.scannedRcCount,
            scanDurationMs = rawScan.scanDurationMs,
            entries = entries,
            allAlivePropKeysCount = entries.size,
        )
    }

    fun projectDolbyProperties(
        truth: PropTruthReport,
        liveProps: Map<String, String>,
        persistedProps: Map<String, String>,
    ): List<DolbySystemProperty> {
        val result = mutableListOf<DolbySystemProperty>()
        val discovered = linkedSetOf<String>()

        for ((name, entry) in truth.entries) {
            if (!isDolbyAudioPropName(name) || !entry.isAlive) continue
            discovered += name
            val curVal = liveProps[name].orEmpty()
            val persVal = persistedProps[name].orEmpty()
            val bins = entry.hits.map { it.binaryName }.distinct().sorted()
            val (kind, rangeHint, defaultVal, note) = resolveDolbyMeta(name, curVal, entry.compiledDefault, verified = true)
            result += DolbySystemProperty(
                name = name,
                currentValue = curVal,
                persistedValue = persVal,
                status = PropVerificationStatus.VERIFIED_CODE_REF,
                subsystem = classifyDolbySubsystem(name, bins),
                valueKind = kind,
                rangeHint = rangeHint,
                defaultValue = defaultVal,
                verifiedBinaries = bins,
                isReadOnly = name.startsWith("ro."),
                note = note,
            )
        }

        val allLiveDolby = (liveProps.keys + persistedProps.keys)
            .filter { isDolbyAudioPropName(it) && it !in discovered }
            .sorted()

        for (name in allLiveDolby) {
            val curVal = liveProps[name].orEmpty()
            val (kind, rangeHint, defaultVal, note) = resolveDolbyMeta(name, curVal, null, verified = false)
            result += DolbySystemProperty(
                name = name,
                currentValue = curVal,
                persistedValue = persistedProps[name].orEmpty(),
                status = PropVerificationStatus.UNVERIFIED_PLACEBO,
                subsystem = classifyDolbySubsystem(name, emptyList()),
                valueKind = kind,
                rangeHint = rangeHint,
                defaultValue = defaultVal,
                verifiedBinaries = emptyList(),
                isReadOnly = name.startsWith("ro."),
                note = note,
            )
        }

        return result.sortedWith(
            compareBy<DolbySystemProperty>({ it.status.ordinal }, { it.subsystem.ordinal }, { it.name }),
        )
    }

    fun buildAudioPropRadar(
        truth: PropTruthReport,
        liveProps: Map<String, String>,
        moduleProps: Map<String, String> = emptyMap(),
    ): AudioPropRadarReport {
        val managed = mutableListOf<AudioPropRadarEntry>()
        val liveAudio = mutableListOf<AudioPropRadarEntry>()
        val placebo = mutableListOf<AudioPropRadarEntry>()

        val managedKeys = SystemPropCatalog.allCandidateKeys()
        for (key in managedKeys.sorted()) {
            val entry = truth.lookup(key) ?: PropTruthEntry(key = key, isAlive = false)
            managed += AudioPropRadarEntry(
                key = key,
                currentValue = liveProps[key].orEmpty(),
                truth = entry,
                managedGroup = SystemPropCatalog.groupForKey(key),
            )
        }

        val allAudioKeys = (liveProps.keys + moduleProps.keys)
            .filter { k ->
                k !in managedKeys &&
                    excludedDolbyPrefixes.none { k.startsWith(it) } &&
                    videoPropMarkers.none { k.lowercase().contains(it) } &&
                    audioRadarKeyRegex.containsMatchIn(k)
            }
            .sorted()

        for (key in allAudioKeys) {
            val cur = liveProps[key] ?: moduleProps[key].orEmpty()
            val entry = truth.lookup(key)
            if (entry != null && entry.isAlive) {
                liveAudio += AudioPropRadarEntry(key = key, currentValue = cur, truth = entry)
            } else {
                placebo += AudioPropRadarEntry(
                    key = key,
                    currentValue = cur,
                    truth = PropTruthEntry(
                        key = key,
                        isAlive = false,
                        valueOrigin = if (key in moduleProps) PropValueOrigin.EXTERNAL_MODULE else PropValueOrigin.UNKNOWN,
                        originDetail = moduleProps[key].orEmpty(),
                    ),
                )
            }
        }

        return AudioPropRadarReport(
            scannerVersion = truth.scannerVersion,
            isComplete = truth.isComplete,
            errorMessage = truth.errorMessage,
            scannedElfCount = truth.scannedElfCount,
            scannedDexCount = truth.scannedDexCount,
            scanDurationMs = truth.scanDurationMs,
            managedProps = managed,
            liveAudioSystemProps = liveAudio,
            placeboOrOrphanProps = placebo,
        )
    }

    internal fun isDolbyAudioPropName(name: String): Boolean {
        if (name.length < 8 || name.length > 92) return false
        if (excludedDolbyPrefixes.any { name.startsWith(it) }) return false
        if (name.contains("..") || name.endsWith(".so") || name.endsWith(".")) return false
        val lower = name.lowercase()
        if (videoPropMarkers.any { lower.contains(it) }) return false
        return dolbyPropNameRegex.matches(name)
    }

    private fun classifyDolbySubsystem(name: String, bins: List<String>): PropSubsystem {
        val lower = name.lowercase()
        val binStr = bins.joinToString(",").lowercase()
        return when {
            lower.startsWith("ro.vendor.dolby.") &&
                (lower.endsWith("brand") || lower.endsWith("manufacturer") || lower.endsWith("model") || lower.endsWith("device")) ->
                PropSubsystem.SYSTEM_ID
            lower.contains(".dap.") || lower.contains(".dax.") || lower.contains(".mi.") ||
                lower.contains("loglevel") || lower.contains("audio.dolby") ||
                binStr.contains("swdap") || binStr.contains("dapparam") || binStr.contains("spatializer") ->
                PropSubsystem.AUDIO_DAP
            else -> PropSubsystem.UNKNOWN
        }
    }

    private data class DolbyMetaQuad(
        val kind: PropValueKind,
        val rangeHint: String,
        val defaultValue: String,
        val note: String,
    )

    private fun resolveDolbyMeta(
        name: String,
        currentValue: String,
        compiledDefault: String?,
        verified: Boolean,
    ): DolbyMetaQuad {
        if (verified) {
            return when (name) {
                "vendor.dolby.dap.param.tee" -> DolbyMetaQuad(PropValueKind.INT_RANGE, "0–3", compiledDefault ?: "0", "note_tee")
                "vendor.dolby.mi.metadata.log" -> DolbyMetaQuad(PropValueKind.BOOL_ZERO_ONE, "0–1", compiledDefault ?: "0", "note_mi_log")
                "vendor.dolby.debug.dap_pcm_dump" -> DolbyMetaQuad(PropValueKind.BOOL_ZERO_ONE, "0–1", compiledDefault ?: "0", "note_pcm_dump")
                "persist.vendor.dolby.loglevel" -> DolbyMetaQuad(PropValueKind.INT_RANGE, "0–6", compiledDefault ?: "2", "note_loglevel")
                "ro.vendor.dolby.brand", "ro.vendor.dolby.manufacturer",
                "ro.vendor.dolby.model", "ro.vendor.dolby.device",
                -> DolbyMetaQuad(PropValueKind.STRING, "", compiledDefault.orEmpty(), "note_oem_id")
                else -> {
                    val lowerVal = (compiledDefault ?: currentValue).lowercase()
                    val kind = when {
                        lowerVal == "true" || lowerVal == "false" -> PropValueKind.BOOL_TRUE_FALSE
                        name.contains("enable") || name.contains("dump") || name.contains(".log") -> PropValueKind.BOOL_ZERO_ONE
                        else -> PropValueKind.STRING
                    }
                    DolbyMetaQuad(kind, if (kind == PropValueKind.BOOL_ZERO_ONE) "0–1" else "", compiledDefault.orEmpty(), "")
                }
            }
        }
        val note = when {
            name == "ro.vendor.dolby.dax.version" -> "note_factory_info"
            name.contains("platform.support.dolby") -> "note_amlogic"
            name.contains("dolby.ds2.") || name.endsWith("dolby.ds.state") -> "note_legacy_ds2"
            name.contains("fade_switch") -> "note_legacy_fade"
            name.contains("profile.default") -> "note_legacy_profile"
            name.contains("dax.support") || name.contains("control.support") ||
                name.contains("dax.version") || name.contains("dolby.eq.half") ||
                name.contains("surround.enable") -> "note_legacy_dax2"
            else -> "note_unused_generic"
        }
        return DolbyMetaQuad(PropValueKind.STRING, "", "", note)
    }

    private data class ProcessResult(val exitCode: Int, val stdout: String, val stderr: String)

    private fun runProcess(
        cmd: List<String>,
        timeoutSec: Long,
        onStderrLine: ((String) -> Unit)? = null,
    ): ProcessResult {
        return try {
            val proc = ProcessBuilder(cmd).start()
            val outBuf = StringBuilder()
            val errBuf = StringBuilder()
            val outThread = Thread {
                runCatching { proc.inputStream.bufferedReader().forEachLine { outBuf.appendLine(it) } }
            }.apply { isDaemon = true; start() }
            val errThread = Thread {
                runCatching {
                    proc.errorStream.bufferedReader().forEachLine { line ->
                        if (line.startsWith("PROG\t")) {
                            onStderrLine?.invoke(line)
                        } else {
                            errBuf.appendLine(line)
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                outThread.join(1000)
                errThread.join(1000)
                return ProcessResult(-1, outBuf.toString(), "timeout after ${timeoutSec}s")
            }
            outThread.join(2000)
            errThread.join(2000)
            ProcessResult(proc.exitValue(), outBuf.toString(), errBuf.toString())
        } catch (t: Throwable) {
            ProcessResult(-1, "", "${t.javaClass.simpleName}: ${t.message}")
        }
    }

    internal fun computeCacheKey(
        buildFingerprint: String,
        scannerVersion: String,
        servicesJar: File = File("/system/framework/services.jar"),
        apexRoot: File = File("/apex"),
        modulesRoot: File = File(RootPaths.MODULES_ROOT),
    ): String {
        val servicesSig = if (servicesJar.isFile) "${servicesJar.lastModified()}:${servicesJar.length()}" else "0:0"
        val apexInfo = File(apexRoot, "apex-info-list.xml")
        val apexInfoSig = if (apexInfo.isFile) "${apexInfo.lastModified()}:${apexInfo.length()}" else "0:0"
        val apexDirs = runCatching {
            apexRoot.list()?.filter { '@' in it }?.sorted()?.joinToString(",").orEmpty()
        }.getOrDefault("")

        val trackedModuleSubpaths = listOf(
            "system/lib64", "system/lib", "system/bin", "system/framework",
            "vendor/lib64", "vendor/lib", "system_ext/lib64", "product/lib64",
            "system/vendor/lib64", "system/system_ext/lib64", "system/product/lib64",
            "post-fs-data.sh", "service.sh",
        )
        val modulesSig = runCatching {
            modulesRoot.listFiles { f -> f.isDirectory }
                ?.sortedBy { it.name }
                ?.mapNotNull { modDir ->
                    if (modDir.name == RootPaths.COMPANION_MODULE_ID) return@mapNotNull null
                    if (File(modDir, "disable").exists() || File(modDir, "remove").exists()) return@mapNotNull null
                    val matched = trackedModuleSubpaths.mapNotNull { sub ->
                        val f = File(modDir, sub)
                        if (f.exists()) "$sub=${f.lastModified()}" else null
                    }
                    if (matched.isEmpty()) return@mapNotNull null
                    val propFile = File(modDir, "module.prop")
                    val propSig = if (propFile.isFile) "${propFile.lastModified()}:${propFile.length()}" else "0:0"
                    "${modDir.name}:$propSig:${matched.joinToString(",")}"
                }
                ?.joinToString(";")
                .orEmpty()
        }.getOrDefault("")

        return sha256Short("$buildFingerprint|$scannerVersion|$servicesSig|$apexInfoSig|$apexDirs|$modulesSig")
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}
