package com.nlsound.core.root

import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.os.Process
import android.system.Os
import com.nlsound.core.audio.AudioPathCategorizer
import com.nlsound.core.audio.DolbyEffectUuids
import com.nlsound.core.audio.sha256Hex
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.HalBinaryTruthCatalog
import com.nlsound.core.audio.HalBinaryTruthReport
import com.nlsound.core.audio.KernelPcmProbeEntry
import com.nlsound.core.audio.PcmTruthAnalyzer
import com.nlsound.core.audio.TinymixParser
import com.nlsound.core.audio.UsbDacStreamDescriptor
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-Kotlin UID-0 root operations executed inside [NLSoundRootService].
 * Eliminates legacy bash `find`/`awk`/`sed`/`grep` pipelines while unifying NLSound system
 * overlays and Dolby Atmos DAX3 persistence inside `/data/adb/modules/nlsound_engine`.
 */
object PureKotlinRootOps {

    private val oemPeekCounter = AtomicInteger(0)
    @Volatile private var cachedDolbyOemStock: Triple<String, Long, ByteArray>? = null

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val lenientJson = Json { ignoreUnknownKeys = true }
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())

    private val PARTITION_PRIORITY = listOf(
        // Known AOSP partitions sorted by firmware priority; OEM partitions discovered
        // dynamically by DevicePartitionDiscovery follow in alphabetical order (no OEM
        // partition names hardcoded here — discovery is the single source of truth).
        "/odm", "/vendor", "/product", "/system_ext", "/system",
    )

    private fun discoverPartitionSubdirs(relativeSubdirs: List<String>): List<String> {
        val roots = DevicePartitionDiscovery.discoverFirmwareRoots()
            .map { it.absolutePath }
            .sortedWith(compareBy({ path ->
                val idx = PARTITION_PRIORITY.indexOf(path)
                if (idx >= 0) idx else PARTITION_PRIORITY.size
            }, { it }))
        val out = LinkedHashSet<String>()
        for (root in roots) {
            for (rel in relativeSubdirs) {
                out += "$root/$rel"
            }
        }
        return out.toList()
    }

    private fun audioScanRoots(): List<String> =
        discoverPartitionSubdirs(listOf("etc", "firmware"))

    private fun dolbyXmlSearchDirs(): List<String> =
        discoverPartitionSubdirs(listOf("etc/dolby", "vendor/etc/dolby"))

    private val codecDriverKeywords = listOf(
        "wcd", "ak4", "es9", "cs43", "cs42", "rt56", "rt55", "mt63", "max989", "s2m", "aud3",
    )

    private val smartPaDriverKeywords = listOf(
        "wsa88", "tfa98", "tfa99", "tas25", "tas27", "cs35l", "aw88", "aw87", "max983", "fs18", "fs19", "sia81", "sipa", "cirrus",
    )

    private val nonChipInfraTokens = listOf(
        "_clk", "-clk", "clock", "macro", "vreg", "supply", "gpio", "pinctrl",
        "reset", "irq", "stub", "dummy", "ctrl", "gdsc", "pll", "phy", "bridge", "domain",
    )

    // --- Pure-Kotlin Hardware & Config Discovery ---

    private data class FsScanBundle(
        val discovered: List<String>,
        val substreams: List<String>,
        val highPerf: List<String>,
        val codecs: Set<String>,
        val smartPas: Set<String>,
        val audioEffectsCanonicalPaths: Map<String, String>,
    )

    private data class RomEnvProbeBundle(
        val audioPolicyConfigSource: String?,
        val isAidlEffectHal: Boolean?,
        val effectsConfigSearchDirs: List<String>,
        val soundCardLongName: String,
        val hwPlatform: String,
    )

    @kotlinx.serialization.Serializable
    private data class RomAudioEnvCacheEntry(
        val schemaVersion: Int = 1,
        val fingerprint: String = "",
        val audioPolicyConfigSource: String? = null,
        val audioPolicySha256: String = "",
        val isAidlEffectHal: Boolean? = null,
        val effectHalSig: String = "",
        val effectsConfigSearchDirs: List<String> = emptyList(),
        val effectsConfigLibSig: String = "",
    )

    internal fun sha256FileHex(file: File): String? {
        if (!file.isFile || !file.canRead()) return null
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            FileInputStream(file).use { fis ->
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().toHexString()
        }.getOrNull()
    }

    private fun computeFilesShaSignature(files: List<File>): String =
        files.sortedBy { it.absolutePath }.joinToString("|") { f ->
            "${f.absolutePath}:${f.length()}:${sha256FileHex(f).orEmpty()}"
        }

    fun scanHardwareFiles(pcmProbeBinaryPath: String? = null): PureRootHardwareScanPayload {
        // Fast <1 ms read of /proc/asound/cards up front so ALSA ioctl probe can run in parallel.
        val cards = mutableListOf<String>()
        val cardCodecs = LinkedHashSet<String>()
        val cardSmartPas = LinkedHashSet<String>()
        val cardsFile = File("/proc/asound/cards")
        if (cardsFile.isFile) {
            runCatching {
                cardsFile.readLines().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && trimmed[0].isDigit()) {
                        cards += trimmed
                        classifyDriverToken(trimmed, cardCodecs, cardSmartPas)
                    }
                }
            }
        }
        val primaryCardId = cards.firstOrNull()?.substringBefore(' ')?.trim()?.toIntOrNull() ?: 0

        val pool = Executors.newFixedThreadPool(4)
        try {
            val fsFuture = pool.submit(Callable {
                val discovered = LinkedHashSet<String>()
                val visitedDirs = HashSet<String>()
                for (rootPath in audioScanRoots()) {
                    val root = File(rootPath)
                    if (!root.isDirectory) continue
                    walkAudioDir(root, depth = 0, maxDepth = 5, visitedDirs = visitedDirs, out = discovered)
                }
                val persistAudioDir = File("/mnt/vendor/persist/audio")
                if (persistAudioDir.isDirectory) {
                    walkAudioDir(persistAudioDir, depth = 0, maxDepth = 2, visitedDirs = visitedDirs, out = discovered)
                }

                val substreams = mutableListOf<String>()
                val highPerf = mutableListOf<String>()
                val sysModules = File("/sys/module")
                if (sysModules.isDirectory) {
                    sysModules.listFiles()?.forEach { mod ->
                        if (!mod.isDirectory) return@forEach
                        val params = File(mod, "parameters")
                        if (!params.isDirectory) return@forEach
                        val sub = File(params, "maximum_substreams")
                        if (sub.isFile) substreams += sub.absolutePath
                        val subAlt = File(params, "substreams")
                        if (subAlt.isFile) substreams += subAlt.absolutePath
                        val hp = File(params, "high_perf_mode")
                        if (hp.isFile) highPerf += hp.absolutePath
                        val imp = File(params, "impedance_detect_en")
                        if (imp.isFile) highPerf += imp.absolutePath
                    }
                }

                val codecs = LinkedHashSet<String>()
                val smartPas = LinkedHashSet<String>()
                scanKernelBusNames(File("/sys/bus/i2c/devices"), codecs, smartPas)
                scanKernelBusNames(File("/sys/bus/soundwire/devices"), codecs, smartPas)
                scanKernelBusNames(File("/sys/bus/spi/devices"), codecs, smartPas)
                scanKernelBusNames(File("/sys/bus/platform/devices"), codecs, smartPas)

                for (asocPath in listOf("/sys/kernel/debug/asoc/components", "/sys/kernel/debug/asoc/dais")) {
                    val f = File(asocPath)
                    if (!f.isFile) continue
                    runCatching {
                        f.readLines().forEach { line ->
                            val t = line.trim()
                            if (t.isNotEmpty()) classifyDriverToken(t, codecs, smartPas)
                        }
                    }
                }

                val asoundRoot = File("/proc/asound")
                if (asoundRoot.isDirectory) {
                    asoundRoot.listFiles { d -> d.isDirectory && d.name.startsWith("card") }?.forEach { cardDir ->
                        cardDir.listFiles { f -> f.isFile && f.name.startsWith("codec") }?.forEach { codecFile ->
                            runCatching {
                                codecFile.bufferedReader().use { reader ->
                                    repeat(6) {
                                        val l = reader.readLine() ?: return@repeat
                                        classifyDriverToken(l, codecs, smartPas)
                                    }
                                }
                            }
                        }
                    }
                }

                FsScanBundle(
                    discovered = discovered.sorted(),
                    substreams = substreams.sorted(),
                    highPerf = highPerf.sorted(),
                    codecs = codecs,
                    smartPas = smartPas,
                    audioEffectsCanonicalPaths = resolveAudioEffectsCanonicalPaths(discovered),
                )
            })

            val halFuture = pool.submit(Callable {
                Triple(
                    probeKernelPcmDevices(pcmProbeBinaryPath),
                    readUsbDacDescriptors(),
                    probeHalBinaryTruth(),
                )
            })

            val romEnvFuture = pool.submit(Callable {
                val (policySrc, isAidl, searchDirs) = probeRomAudioEnvCached()
                RomEnvProbeBundle(
                    audioPolicyConfigSource = policySrc,
                    isAidlEffectHal = isAidl,
                    effectsConfigSearchDirs = searchDirs,
                    soundCardLongName = resolveSoundCardLongName(primaryCardId, cards),
                    hwPlatform = readSocHwPlatform(),
                )
            })

            val liveProcFuture = pool.submit(Callable {
                probeKernelAlsaControls(pcmProbeBinaryPath, primaryCardId) to probeLiveHalOpenAcdbPaths()
            })

            val fs = fsFuture.get()
            val (kernelPcmProbes, usbDacDescriptors, halBinaryTruth) = halFuture.get()
            val romEnv = romEnvFuture.get()
            val (kernelAlsaControls, liveHalOpenAcdbPaths) = liveProcFuture.get()

            val mergedCodecs = LinkedHashSet<String>(fs.codecs).apply { addAll(cardCodecs) }
            val mergedSmartPas = LinkedHashSet<String>(fs.smartPas).apply { addAll(cardSmartPas) }

            return PureRootHardwareScanPayload(
                discoveredPaths = fs.discovered,
                substreamsSysfs = fs.substreams,
                highPerfSysfs = fs.highPerf,
                detectedCodecs = mergedCodecs.toList(),
                detectedSmartPas = mergedSmartPas.toList(),
                soundCards = cards,
                kernelPcmProbes = kernelPcmProbes,
                usbDacDescriptors = usbDacDescriptors,
                halSupportsPlaybackFloat = halBinaryTruth.halSupportsPlaybackFloat,
                palReadsOdmEtc = halBinaryTruth.palReadsOdmEtc,
                halBinaryTruth = halBinaryTruth,
                audioPolicyConfigSource = romEnv.audioPolicyConfigSource,
                soundCardLongName = romEnv.soundCardLongName,
                kernelAlsaControls = kernelAlsaControls,
                isAidlEffectHal = romEnv.isAidlEffectHal,
                effectsConfigSearchDirs = romEnv.effectsConfigSearchDirs,
                audioEffectsCanonicalPaths = fs.audioEffectsCanonicalPaths,
                liveHalOpenAcdbPaths = liveHalOpenAcdbPaths,
                hwPlatform = romEnv.hwPlatform,
            )
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * Caches ROM-level audio environment probes (`audioPolicyConfigSource`, `isAidlEffectHal`,
     * `effectsConfigSearchDirs`) keyed by `Build.FINGERPRINT` AND cryptographic SHA-256 of the
     * underlying binaries/policy file so Magisk/KSU replacements immediately invalidate the cache.
     */
    private fun probeRomAudioEnvCached(): Triple<String?, Boolean?, List<String>> {
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val cacheFile = File(RootPaths.STATE_DIR, "rom_audio_env_cache_v1.json")

        val effectsConfigLibs = listOf(
            "/vendor/lib64/libeffectsconfig.so",
            "/system/lib64/libeffectsconfig.so",
            "/vendor/lib/libeffectsconfig.so",
            "/system/lib/libeffectsconfig.so",
        ).map(::File).filter { it.isFile && it.canRead() && it.length() in 1024L..(2L * 1024 * 1024) }
        val effectsConfigLibSig = computeFilesShaSignature(effectsConfigLibs)

        val hidlEffectLibs = listOf("/vendor/lib64/hw", "/vendor/lib/hw")
            .map(::File)
            .filter { it.isDirectory }
            .flatMap { dir ->
                dir.listFiles()?.filter {
                    it.isFile && it.name.lowercase().startsWith("android.hardware.audio.effect@") && it.name.endsWith(".so")
                }.orEmpty()
            }
        val effectHalSig = computeFilesShaSignature(hidlEffectLibs)

        val cached = runCatching {
            if (cacheFile.isFile) {
                lenientJson.decodeFromString(RomAudioEnvCacheEntry.serializer(), cacheFile.readText())
            } else {
                null
            }
        }.getOrNull()?.takeIf { it.schemaVersion == 1 && it.fingerprint == fingerprint }

        var dirty = cached == null

        val cachedPolicy = cached?.audioPolicyConfigSource?.takeIf { path ->
            val f = File(path)
            f.isFile && cached.audioPolicySha256.isNotEmpty() && sha256FileHex(f) == cached.audioPolicySha256
        }
        val policySource = cachedPolicy ?: run {
            dirty = true
            readAudioPolicyConfigSource()
        }
        val policySha = policySource?.let { sha256FileHex(File(it)).orEmpty() }.orEmpty()

        val isAidl = if (cached != null && cached.isAidlEffectHal != null && cached.effectHalSig == effectHalSig) {
            cached.isAidlEffectHal
        } else {
            dirty = true
            probeIsAidlEffectHal()
        }

        val searchDirs = if (cached != null && cached.effectsConfigLibSig == effectsConfigLibSig &&
            (cached.effectsConfigSearchDirs.isNotEmpty() || effectsConfigLibs.isEmpty())
        ) {
            cached.effectsConfigSearchDirs
        } else {
            dirty = true
            probeEffectsConfigSearchDirs()
        }

        if (dirty) {
            val _ = runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(
                    lenientJson.encodeToString(
                        RomAudioEnvCacheEntry.serializer(),
                        RomAudioEnvCacheEntry(
                            schemaVersion = 1,
                            fingerprint = fingerprint,
                            audioPolicyConfigSource = policySource,
                            audioPolicySha256 = policySha,
                            isAidlEffectHal = isAidl,
                            effectHalSig = effectHalSig,
                            effectsConfigSearchDirs = searchDirs,
                            effectsConfigLibSig = effectsConfigLibSig,
                        ),
                    ),
                )
            }
        }
        return Triple(policySource, isAidl, searchDirs)
    }

    private fun readSocHwPlatform(): String {
        for (path in listOf("/sys/devices/soc0/hw_platform", "/sys/devices/system/soc/soc0/hw_platform")) {
            val f = File(path)
            if (f.isFile) {
                val value = runCatching { f.readText().trim() }.getOrDefault("")
                if (value.isNotEmpty() && !value.equals("unknown", ignoreCase = true)) {
                    return value
                }
            }
        }
        return ""
    }

    /**
     * Inspects open file descriptors and memory maps of live Audio HAL / AGM / audioserver processes
     * to discover the exact `.acdb` database files currently held open by the running HAL.
     */
    private fun probeLiveHalOpenAcdbPaths(): List<String> {
        return runCatching {
            val found = LinkedHashSet<String>()
            val procDir = File("/proc")
            val pidDirs = procDir.listFiles { f -> f.isDirectory && f.name.all(Char::isDigit) } ?: return emptyList()
            for (pidDir in pidDirs) {
                val cmdline = runCatching { File(pidDir, "cmdline").readText() }.getOrDefault("")
                if (cmdline.isEmpty()) continue
                val cmdLow = cmdline.lowercase()
                val isAudioProc = cmdLow.contains("hardware.audio") ||
                    cmdLow.contains("audiohal") ||
                    cmdLow.contains("agmipc") ||
                    cmdLow.contains("audioserver")
                if (!isAudioProc) continue

                val fdDir = File(pidDir, "fd")
                fdDir.listFiles()?.forEach { fdLink ->
                    val target = runCatching { Os.readlink(fdLink.absolutePath) }.getOrNull()
                        ?.substringBefore(" (deleted)")
                        ?.trim()
                        .orEmpty()
                    if (target.endsWith(".acdb", ignoreCase = true) && target.startsWith("/")) {
                        found += target
                    }
                }

                runCatching {
                    File(pidDir, "maps").forEachLine { line ->
                        val slashIdx = line.indexOf('/')
                        if (slashIdx >= 0) {
                            val mapped = line.substring(slashIdx).substringBefore(" (deleted)").trim()
                            if (mapped.endsWith(".acdb", ignoreCase = true)) {
                                found += mapped
                            }
                        }
                    }
                }
            }
            found.sorted()
        }.getOrDefault(emptyList())
    }

    fun listAlsaSoundCards(): List<AlsaCardInfo> {
        val cardsFile = File("/proc/asound/cards")
        if (!cardsFile.isFile || !cardsFile.canRead()) return emptyList()
        val headerRegex = Regex("""^\s*(\d+)\s+\[([^\]]+)\]:\s*(.+)$""")
        val out = mutableListOf<AlsaCardInfo>()
        runCatching {
            val lines = cardsFile.readLines()
            for (i in lines.indices) {
                val m = headerRegex.matchEntire(lines[i]) ?: continue
                val id = m.groupValues[1].toIntOrNull() ?: continue
                val shortName = m.groupValues[2].trim()
                val longLine = lines.getOrNull(i + 1)?.trim().orEmpty().takeIf { !headerRegex.matches(it) }.orEmpty()
                val isUsb = File("/proc/asound/card$id/usbid").isFile
                out += AlsaCardInfo(
                    cardId = id,
                    shortName = shortName,
                    longName = longLine.ifBlank { m.groupValues[3].trim() },
                    isUsb = isUsb,
                )
            }
        }
        return out.sortedBy { it.cardId }
    }

    private data class ProcessCaptureResult(
        val exitCode: Int,
        val stdout: String,
    )

    /**
     * Runs a subprocess while draining stdout (and stderr when not merged) concurrently
     * so large outputs (>64 KB Linux pipe buffer, e.g. `alsa_ctl --ctl` or `dumpsys media.audio_policy`)
     * never deadlock on `waitFor`.
     */
    private fun runProcessCaptureStdout(
        cmd: List<String>,
        timeoutSeconds: Long = 5L,
        redirectErrorStream: Boolean = false,
    ): ProcessCaptureResult? {
        return runCatching {
            val proc = ProcessBuilder(cmd)
                .redirectErrorStream(redirectErrorStream)
                .start()
            val outBuf = StringBuilder()
            val outThread = Thread {
                runCatching {
                    proc.inputStream.bufferedReader().use { reader ->
                        val chunk = CharArray(8192)
                        while (true) {
                            val n = reader.read(chunk)
                            if (n < 0) break
                            outBuf.append(chunk, 0, n)
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val errThread = if (!redirectErrorStream) {
                Thread {
                    runCatching {
                        proc.errorStream.use { stream ->
                            val buf = ByteArray(4096)
                            while (stream.read(buf) >= 0) {
                                // Drain stderr so child never blocks on stderr pipe.
                            }
                        }
                    }
                }.apply { isDaemon = true; start() }
            } else {
                null
            }

            val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                outThread.join(500)
                errThread?.join(500)
                return@runCatching null
            }
            outThread.join(1500)
            errThread?.join(500)
            ProcessCaptureResult(proc.exitValue(), outBuf.toString())
        }.getOrNull()
    }

    fun writeKernelAlsaControl(
        probeBinaryPath: String?,
        cardId: Int,
        controlId: Int,
        controlName: String,
        value: String,
        fallbackTinymixPath: String?,
    ): AlsaControlWriteResult {
        val trimmedVal = value.trim()
        if (trimmedVal.isEmpty()) {
            return AlsaControlWriteResult(ok = false, errorMessage = "Empty value")
        }
        val valTokens = trimmedVal.split(Regex("\\s+")).filter { it.isNotEmpty() }
        var lastError = ""

        if (!probeBinaryPath.isNullOrBlank()) {
            val bin = File(probeBinaryPath)
            if (bin.isFile) {
                val cmd = mutableListOf(bin.absolutePath, "--set", "--card", cardId.toString())
                if (controlId > 0) {
                    cmd += "--id"
                    cmd += controlId.toString()
                }
                if (controlName.isNotBlank()) {
                    cmd += "--name"
                    cmd += controlName
                }
                cmd += valTokens
                val probeRes = runCatching {
                    val captured = runProcessCaptureStdout(cmd, timeoutSeconds = 5L, redirectErrorStream = false)
                        ?: return@runCatching AlsaControlWriteResult(ok = false, errorMessage = "TIMEOUT")
                    val line = captured.stdout.lineSequence().firstOrNull()?.trim().orEmpty()
                    if (line.startsWith("OK\t")) {
                        val parts = line.split('\t')
                        return@runCatching AlsaControlWriteResult(
                            ok = true,
                            verifiedValue = parts.getOrNull(2).orEmpty().ifBlank { trimmedVal },
                        )
                    }
                    val err = line.removePrefix("ERR\t").ifBlank { "EXIT:${captured.exitCode}" }
                    AlsaControlWriteResult(ok = false, errorMessage = err)
                }.getOrElse { AlsaControlWriteResult(ok = false, errorMessage = it.message ?: "PROBE_ERROR") }

                if (probeRes.ok) return probeRes
                lastError = probeRes.errorMessage
                if (lastError != "UNSUPPORTED_TYPE" && lastError != "NOT_FOUND" && !lastError.startsWith("OPEN:")) {
                    return probeRes
                }
            }
        }

        // Fallback to system tinymix
        val tmBin = fallbackTinymixPath?.takeIf { it.startsWith("/") && File(it).isFile }
        if (tmBin != null && controlName.isNotBlank()) {
            return runCatching {
                val cmd = mutableListOf(tmBin, "-D", cardId.toString(), "set", controlName)
                cmd += valTokens
                val captured = runProcessCaptureStdout(cmd, timeoutSeconds = 5L, redirectErrorStream = true)
                    ?: return@runCatching AlsaControlWriteResult(ok = false, errorMessage = "TINYMIX_TIMEOUT")
                if (captured.exitCode == 0) {
                    AlsaControlWriteResult(ok = true, verifiedValue = trimmedVal)
                } else {
                    val out = captured.stdout.trim().take(120)
                    AlsaControlWriteResult(ok = false, errorMessage = out.ifBlank { lastError.ifBlank { "TINYMIX_FAILED" } })
                }
            }.getOrElse { AlsaControlWriteResult(ok = false, errorMessage = it.message ?: lastError) }
        }

        return AlsaControlWriteResult(ok = false, errorMessage = lastError.ifBlank { "NO_ALSA_BACKEND" })
    }

    fun probeKernelAlsaControls(probeBinaryPath: String?, cardId: Int = 0): List<AlsaControlInfo> {
        if (probeBinaryPath.isNullOrBlank()) return emptyList()
        val bin = File(probeBinaryPath)
        if (!bin.isFile) return emptyList()
        val captured = runProcessCaptureStdout(
            cmd = listOf(bin.absolutePath, "--ctl", "--card", cardId.toString()),
            timeoutSeconds = 8L,
            redirectErrorStream = false,
        ) ?: return emptyList()
        if (captured.exitCode != 0 || captured.stdout.isBlank()) return emptyList()
        return TinymixParser.parseKernelCtlTsv(captured.stdout.lines())
    }

    private fun readAudioPolicyConfigSource(): String? {
        val captured = runProcessCaptureStdout(
            cmd = listOf("dumpsys", "media.audio_policy"),
            timeoutSeconds = 5L,
            redirectErrorStream = false,
        ) ?: return null
        val match = Regex("""^\s*Config source:\s*(/\S+)""", RegexOption.MULTILINE).find(captured.stdout)
        val path = match?.groupValues?.get(1)?.trim() ?: return null
        return path.takeIf { File(it).isFile }
    }

    /**
     * Detects whether Android's live Audio Effect HAL is AIDL (`audio_effects_config.xml`)
     * or HIDL (`audio_effects.xml`). Returns null when inconclusive (fail-open).
     */
    private fun probeIsAidlEffectHal(): Boolean? {
        val check = runProcessCaptureStdout(
            cmd = listOf("service", "check", "android.hardware.audio.effect.IFactory/default"),
            timeoutSeconds = 2L,
            redirectErrorStream = true,
        )
        if (check != null) {
            val out = check.stdout.lowercase()
            if (out.contains("found") && !out.contains("not found")) return true
            if (out.contains("not found")) {
                val hasHidlEffect = listOf("/vendor/lib64/hw", "/vendor/lib/hw").any { dir ->
                    File(dir).listFiles()?.any {
                        val n = it.name.lowercase()
                        n.startsWith("android.hardware.audio.effect@") && n.endsWith(".so")
                    } == true
                }
                if (hasHidlEffect) return false
            }
        }
        return null
    }

    /**
     * Scans live `libeffectsconfig.so` binaries to prove which config search directories
     * are actually compiled into this ROM's `audio_get_configuration_paths()`.
     */
    private fun probeEffectsConfigSearchDirs(): List<String> {
        val libs = listOf(
            "/vendor/lib64/libeffectsconfig.so",
            "/system/lib64/libeffectsconfig.so",
            "/vendor/lib/libeffectsconfig.so",
            "/system/lib/libeffectsconfig.so",
        ).map(::File).filter { it.isFile && it.canRead() && it.length() in 1024L..(2L * 1024 * 1024) }
        if (libs.isEmpty()) return emptyList()

        val tokens = listOf(
            "/my_product/etc",
            "/odm/etc/audio",
            "/odm/etc",
            "/vendor/etc/audio/sku_",
            "/vendor/etc/audio",
            "/vendor/etc",
            "/system/etc",
        )
        val found = LinkedHashSet<String>()
        for (lib in libs) {
            val bytes = runCatching { lib.readBytes() }.getOrNull() ?: continue
            for (tok in tokens) {
                if (tok in found) continue
                val matched = if (tok.endsWith("_")) {
                    indexOfBytes(bytes, tok.toByteArray(Charsets.US_ASCII)) >= 0
                } else {
                    containsExactPathToken(bytes, tok)
                }
                if (matched) found += tok
            }
        }
        return found.toList()
    }

    private fun containsExactPathToken(haystack: ByteArray, token: String): Boolean {
        val needle = token.toByteArray(Charsets.US_ASCII)
        if (needle.isEmpty() || haystack.size < needle.size) return false
        val first = needle[0]
        val limit = haystack.size - needle.size
        var i = 0
        while (i <= limit) {
            if (haystack[i] == first) {
                var j = 1
                while (j < needle.size && haystack[i + j] == needle[j]) j++
                if (j == needle.size) {
                    val nextIdx = i + needle.size
                    if (nextIdx >= haystack.size) return true
                    val b = haystack[nextIdx].toInt() and 0xFF
                    val isPathContinuation = b == '/'.code || b == '_'.code ||
                        (b in 'a'.code..'z'.code) || (b in 'A'.code..'Z'.code) || (b in '0'.code..'9'.code)
                    if (!isPathContinuation) return true
                }
            }
            i++
        }
        return false
    }

    private fun resolveAudioEffectsCanonicalPaths(discovered: Collection<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (path in discovered) {
            val name = path.substringAfterLast('/').lowercase()
            if (!name.startsWith("audio_effects") || !name.endsWith(".xml")) continue
            val canonical = runCatching { File(path).canonicalPath }.getOrNull() ?: continue
            if (canonical.isNotBlank()) {
                out[path] = canonical
            }
        }
        return out
    }

    private fun resolveSoundCardLongName(cardId: Int, cards: List<String>): String {
        val header = cards.firstOrNull { it.startsWith("$cardId ") } ?: cards.firstOrNull().orEmpty()
        val afterDash = header.substringAfter(" - ", "").trim()
        if (afterDash.isNotEmpty()) return afterDash
        val afterColon = header.substringAfter(":", "").trim()
        if (afterColon.isNotEmpty()) return afterColon
        return runCatching { File("/proc/asound/card$cardId/id").readText().trim() }.getOrDefault("")
    }

    private fun probeKernelPcmDevices(probeBinaryPath: String?): List<KernelPcmProbeEntry> {
        val cacheFile = File(RootPaths.STATE_DIR, "pcm_probe_cache.json")
        val cacheJson = lenientJson
        val freshProbes = run {
            if (!probeBinaryPath.isNullOrBlank()) {
                val bin = File(probeBinaryPath)
                if (bin.isFile) {
                    val captured = runProcessCaptureStdout(
                        cmd = listOf(bin.absolutePath),
                        timeoutSeconds = 5L,
                        redirectErrorStream = false,
                    )
                    if (captured != null && captured.exitCode == 0) {
                        val parsed = PcmTruthAnalyzer.parseProbeTsv(captured.stdout.lines())
                        if (parsed.isNotEmpty()) return@run parsed
                    }
                }
            }
            // Fallback to /system/bin/tinypcminfo
            val pcmFile = File("/proc/asound/pcm")
            if (!pcmFile.isFile) return@run emptyList()
            val tinypcminfo = listOf("/system/bin/tinypcminfo", "/vendor/bin/tinypcminfo")
                .firstOrNull { File(it).isFile } ?: return@run emptyList()
            val out = mutableListOf<KernelPcmProbeEntry>()
            val lineRegex = Regex("""^(\d+)-(\d+):\s*([^:]+):""")
            runCatching {
                for (line in pcmFile.readLines()) {
                    if (!line.contains("playback")) continue
                    val m = lineRegex.find(line) ?: continue
                    val card = m.groupValues[1].toIntOrNull() ?: continue
                    val dev = m.groupValues[2].toIntOrNull() ?: continue
                    val name = m.groupValues[3].trim()
                    val captured = runProcessCaptureStdout(
                        cmd = listOf(tinypcminfo, "-D", card.toString(), "-d", dev.toString()),
                        timeoutSeconds = 2L,
                        redirectErrorStream = true,
                    ) ?: continue
                    out += PcmTruthAnalyzer.parseTinypcminfoFallback(card, dev, name, captured.stdout.lines())
                }
            }
            out
        }

        val cachedMap: Map<String, KernelPcmProbeEntry> = runCatching {
            if (cacheFile.isFile) {
                cacheJson.decodeFromString(ListSerializer(KernelPcmProbeEntry.serializer()), cacheFile.readText())
                    .filter { it.isOk }
                    .associateBy { it.pcmDeviceId }
            } else {
                emptyMap()
            }
        }.getOrDefault(emptyMap())

        val merged = freshProbes.map { entry ->
            if (entry.isBusy) cachedMap[entry.pcmDeviceId] ?: entry else entry
        }
        val toCache = (cachedMap.values.associateBy { it.pcmDeviceId } +
            merged.filter { it.isOk }.associateBy { it.pcmDeviceId }).values.toList()
        if (toCache.isNotEmpty()) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(cacheJson.encodeToString(ListSerializer(KernelPcmProbeEntry.serializer()), toCache))
            }
        }
        return merged.ifEmpty { cachedMap.values.toList() }
    }

    private fun readUsbDacDescriptors(): List<UsbDacStreamDescriptor> {
        val asound = File("/proc/asound")
        if (!asound.isDirectory) return emptyList()
        val cardsText = runCatching { File(asound, "cards").readText() }.getOrDefault("")
        val cardNames = LinkedHashMap<Int, String>()
        Regex("""^\s*(\d+)\s+\[[^\]]*]:\s*(.+)$""", RegexOption.MULTILINE).findAll(cardsText).forEach { m ->
            val id = m.groupValues[1].toIntOrNull() ?: return@forEach
            cardNames[id] = m.groupValues[2].trim()
        }
        val out = mutableListOf<UsbDacStreamDescriptor>()
        asound.listFiles { f -> f.isDirectory && f.name.startsWith("card") }?.forEach { cardDir ->
            val cardId = cardDir.name.removePrefix("card").toIntOrNull() ?: return@forEach
            if (cardId == 0) return@forEach
            cardDir.listFiles { f -> f.isFile && f.name.startsWith("stream") }?.forEach { streamFile ->
                val text = runCatching { streamFile.readText() }.getOrNull() ?: return@forEach
                PcmTruthAnalyzer.parseUsbStreamDescriptors(
                    cardId = cardId,
                    cardName = cardNames[cardId].orEmpty().ifBlank { "USB Audio #$cardId" },
                    streamText = text,
                )?.let(out::add)
            }
        }
        return out
    }

    @kotlinx.serialization.Serializable
    private data class HalBinaryTruthCacheEntry(
        val schemaVersion: Int = HalBinaryTruthCatalog.SCHEMA_VERSION,
        val fingerprint: String = "",
        val filesSignature: String = "",
        val report: HalBinaryTruthReport = HalBinaryTruthReport(),
    )

    private fun probeHalBinaryTruth(): HalBinaryTruthReport {
        val searchDirs = listOf(
            "/vendor/lib64",
            "/vendor/lib64/hw",
            "/vendor/lib",
            "/vendor/lib/hw",
            "/odm/lib64",
            "/odm/lib64/hw",
            "/odm/lib",
            "/odm/lib/hw",
            "/system/lib64",
            "/system/lib",
            "/system_ext/lib64",
        )
        val minBytes = 4L * 1024L
        val maxBytes = 16L * 1024L * 1024L

        val targetFiles = LinkedHashMap<String, File>()
        for (dirPath in searchDirs) {
            val dir = File(dirPath)
            if (!dir.isDirectory || !dir.canRead()) continue
            val inHwDir = dirPath.endsWith("/hw")
            val files = dir.listFiles() ?: continue
            for (file in files) {
                if (!file.isFile || !file.canRead()) continue
                val len = file.length()
                if (len < minBytes || len > maxBytes) continue
                val nameLower = file.name.lowercase()
                if (!isTargetAudioHalLib(nameLower, inHwDir)) continue
                val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                targetFiles.putIfAbsent(canonical, file)
            }
        }
        if (targetFiles.isEmpty()) return HalBinaryTruthReport()

        val sortedFiles = targetFiles.values.sortedBy { it.absolutePath }
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val filesSignature = computeFilesShaSignature(sortedFiles)
        val cacheFile = File(RootPaths.STATE_DIR, "hal_binary_truth_cache.json")
        val cacheJson = lenientJson

        runCatching {
            if (cacheFile.isFile) {
                val cached = cacheJson.decodeFromString(HalBinaryTruthCacheEntry.serializer(), cacheFile.readText())
                if (cached.schemaVersion == HalBinaryTruthCatalog.SCHEMA_VERSION &&
                    cached.fingerprint == fingerprint &&
                    cached.filesSignature == filesSignature &&
                    cached.report.isComplete
                ) {
                    return cached.report
                }
            }
        }

        val scannedNames = mutableListOf<String>()
        val aliveKeys = LinkedHashSet<String>()
        val remainingKeys = HalBinaryTruthCatalog.PROBE_KEYS.toMutableSet()
        remainingKeys.remove("PAL_AUDIO_FMT_PCM_FLOAT")
        remainingKeys.remove("/odm/etc")
        var palSupportsFloat: Boolean? = null
        var palReadsOdmEtc: Boolean? = null

        val palFloatBytes = "PAL_AUDIO_FMT_PCM_FLOAT".toByteArray(Charsets.US_ASCII)
        val odmEtcBytes = "/odm/etc".toByteArray(Charsets.US_ASCII)

        for (file in sortedFiles) {
            val isPalLib = file.name.lowercase().startsWith("libar-pal")
            val needKeys = remainingKeys.isNotEmpty()
            val needPalCheck = isPalLib && (palSupportsFloat != true || palReadsOdmEtc != true)
            if (!needKeys && !needPalCheck) {
                scannedNames += file.name
                continue
            }
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: continue
            scannedNames += file.name
            if (needKeys) {
                val hits = HalBinaryTruthCatalog.scanBytesForKeys(bytes, remainingKeys)
                aliveKeys += hits
                remainingKeys -= hits
            }
            if (isPalLib) {
                if (palSupportsFloat != true) {
                    palSupportsFloat = indexOfBytes(bytes, palFloatBytes) >= 0
                }
                if (palReadsOdmEtc != true) {
                    palReadsOdmEtc = indexOfBytes(bytes, odmEtcBytes) >= 0
                }
                if (palSupportsFloat == true) aliveKeys += "PAL_AUDIO_FMT_PCM_FLOAT"
                if (palReadsOdmEtc == true) aliveKeys += "/odm/etc"
            }
        }

        val uniqueNames = scannedNames.distinct().sorted()
        val report = HalBinaryTruthReport(
            isComplete = uniqueNames.isNotEmpty(),
            architecture = HalBinaryTruthCatalog.classifyArchitecture(uniqueNames),
            scannedLibraries = uniqueNames,
            aliveKeys = aliveKeys,
            halSupportsPlaybackFloat = palSupportsFloat,
            palReadsOdmEtc = palReadsOdmEtc,
        )
        if (report.isComplete) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(
                    cacheJson.encodeToString(
                        HalBinaryTruthCacheEntry.serializer(),
                        HalBinaryTruthCacheEntry(
                            schemaVersion = HalBinaryTruthCatalog.SCHEMA_VERSION,
                            fingerprint = fingerprint,
                            filesSignature = filesSignature,
                            report = report,
                        ),
                    ),
                )
            }
        }
        return report
    }

    private fun isTargetAudioHalLib(nameLower: String, inHwDir: Boolean): Boolean {
        if (!nameLower.endsWith(".so")) return false
        val excluded = listOf(
            "omx", "c2", "video", "camera", "bt", "bluetooth", "dolby", "dax",
            "swcodec", "mediaextractor", "stagefright", "mediadrm", "soundtrigger",
            "spkrprot", "visualizer", "bundle", "reverb", "downmix", "loudness",
            "dynamics", "haptic", "vibrator", "android.hardware.audio@",
            "android.hardware.audio.common", "android.hardware.audio.effect",
            "a2dp", "r_submix",
        )
        if (excluded.any { nameLower.contains(it) }) return false
        val prefixes = listOf(
            "libar-pal", "libagm", "audio.primary.", "libaudiocorehal",
            "libaudiopolicymanager", "libaudiopolicycomponents", "libaudiopolicyengine",
            "libaudioroute", "libaudioparsers", "libaudiocomponentengine",
            "libaudioparamparser", "libbessound", "libaurisys", "libabox", "libaudiohal",
        )
        if (prefixes.any { nameLower.startsWith(it) }) return true
        return inHwDir && nameLower.contains("audio")
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        val last = haystack.size - needle.size
        val first = needle[0]
        outer@ for (i in 0..last) {
            if (haystack[i] != first) continue
            for (j in 1 until needle.size) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun walkAudioDir(
        dir: File,
        depth: Int,
        maxDepth: Int,
        visitedDirs: MutableSet<String>,
        out: MutableSet<String>,
    ) {
        if (depth > maxDepth) return
        val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        if (!visitedDirs.add(canonical)) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                val n = child.name.lowercase()
                // Skip irrelevant deep non-audio directories for blazing fast scans
                if (n == "camera" || n == "sensors" || n == "wifi" || n == "bluetooth" || n == "seccomp_policy" || n == "vintf") {
                    continue
                }
                walkAudioDir(child, depth + 1, maxDepth, visitedDirs, out)
            } else if (child.isFile) {
                val p = child.absolutePath
                if (isRelevantAudioConfig(p)) {
                    out += p
                }
            }
        }
    }

    private fun isRelevantAudioConfig(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase()
        val ext = name.substringAfterLast('.', "")
        if (ext !in setOf("xml", "conf", "acdb", "cnt", "bin", "wmfw")) return false
        return AudioPathCategorizer.isAudioCandidateName(name, path.lowercase())
    }

    /**
     * Collects live SmartPA hardware topology, firmware paths, procfs/sysfs telemetry,
     * and SmartPA-related ALSA controls by reusing `libalsa_pcm_probe.so --ctl`.
     */
    fun probeSmartPaRuntime(
        pcmProbeBinaryPath: String?,
        cardId: Int = 0,
        discoveredPaths: List<String> = emptyList(),
    ): com.nlsound.core.smartpa.model.AmpProbeInput {
        val alsaControls = probeKernelAlsaControls(pcmProbeBinaryPath, cardId)
            .filter { com.nlsound.core.smartpa.adapter.GenericLiveAlsaAmpAdapter.isSmartPaControlName(it.name) }
            .map { ctl ->
                val tlvDesc = when {
                    ctl.tlvMinCentibel != null && ctl.tlvStepCentibel != null ->
                        "SCALE:${ctl.tlvMinCentibel}:${ctl.tlvStepCentibel}:${if (ctl.tlvMuteAtMin) 1 else 0}"
                    ctl.tlvMinCentibel != null && ctl.tlvMaxCentibel != null ->
                        "MINMAX:${ctl.tlvMinCentibel}:${ctl.tlvMaxCentibel}:${if (ctl.tlvMuteAtMin) 1 else 0}"
                    else -> ""
                }
                com.nlsound.core.smartpa.model.AmpAlsaControlSnapshot(
                    numId = ctl.id,
                    name = ctl.name,
                    type = ctl.type.name,
                    count = ctl.valueCount,
                    accessMask = ctl.accessFlags,
                    value = ctl.currentValue,
                    min = ctl.minInt?.toLong(),
                    max = ctl.maxInt?.toLong(),
                    enumItems = ctl.enumOptions,
                    tlv = tlvDesc,
                )
            }

        val chipRecords = mutableListOf<com.nlsound.core.smartpa.model.AmpChipProbeRecord>()
        val tfaKeys = listOf("version", "fw-state", "dsp-state", "cali_info", "R", "FRES", "TEMP", "r_impedance", "re25", "range")
        val procRoot = File("/proc")
        procRoot.listFiles { f -> f.isDirectory && f.name.startsWith("tfa98xx-") }
            ?.sortedBy { it.name }
            ?.forEach { dir ->
                val addr = "0x" + dir.name.substringAfter("tfa98xx-")
                val entries = LinkedHashMap<String, String>()
                for (key in tfaKeys) {
                    val f = File(dir, key)
                    if (f.isFile && f.canRead()) {
                        val txt = runCatching { f.readText().trim().replace('\n', ' ') }.getOrDefault("")
                        if (txt.isNotEmpty()) entries[key] = txt
                    }
                }
                chipRecords += com.nlsound.core.smartpa.model.AmpChipProbeRecord(
                    busType = com.nlsound.core.smartpa.model.AmpBusType.I2C,
                    busAddress = addr,
                    driverName = "tfa98xx",
                    compatible = "nxp,tfa98xx",
                    procEntries = entries,
                )
            }

        if (chipRecords.isEmpty()) {
            for (dbgPath in listOf("/sys/kernel/debug", "/d")) {
                val dbgRoot = File(dbgPath)
                if (!dbgRoot.isDirectory) continue
                dbgRoot.listFiles { f -> f.isDirectory && f.name.startsWith("tfa98xx-") }
                    ?.sortedBy { it.name }
                    ?.forEach { dir ->
                        val addr = "0x" + dir.name.substringAfter("tfa98xx-")
                        val entries = LinkedHashMap<String, String>()
                        for (key in tfaKeys) {
                            val f = File(dir, key)
                            if (f.isFile && f.canRead()) {
                                val txt = runCatching { f.readText().trim().replace('\n', ' ') }.getOrDefault("")
                                if (txt.isNotEmpty()) entries[key] = txt
                            }
                        }
                        chipRecords += com.nlsound.core.smartpa.model.AmpChipProbeRecord(
                            busType = com.nlsound.core.smartpa.model.AmpBusType.I2C,
                            busAddress = addr,
                            driverName = "tfa98xx",
                            compatible = "nxp,tfa98xx",
                            procEntries = entries,
                        )
                    }
                if (chipRecords.isNotEmpty()) break
            }
        }

        if (chipRecords.isEmpty()) {
            val cirrusSysfsKeys = listOf(
                "r0", "re", "cal_r", "resistance", "impedance",
                "temperature", "ambient", "f0", "cal_status",
                "version", "fw_version", "speaker_id", "dsp_status",
            )
            val busDirs = listOf(
                File("/sys/bus/i2c/devices") to com.nlsound.core.smartpa.model.AmpBusType.I2C,
                File("/sys/bus/spi/devices") to com.nlsound.core.smartpa.model.AmpBusType.SPI,
                File("/sys/bus/soundwire/devices") to com.nlsound.core.smartpa.model.AmpBusType.SOUNDWIRE,
            )
            for ((busDir, busType) in busDirs) {
                if (busType != com.nlsound.core.smartpa.model.AmpBusType.I2C && chipRecords.isNotEmpty()) break
                busDir.listFiles()?.sortedBy { it.name }?.forEach { dev ->
                    if (!dev.isDirectory) return@forEach
                    val nameText = runCatching { File(dev, "name").readText().trim() }.getOrDefault("")
                    val compatText = runCatching {
                        val cf = File(dev, "of_node/compatible")
                        if (cf.isFile) cf.readBytes().toString(Charsets.UTF_8).replace('\u0000', ' ').trim() else ""
                    }.getOrDefault("")
                    val tok = "$nameText $compatText".lowercase()
                    val isAwinic = tok.contains("aw88") || tok.contains("aw87")
                    val isTfa = tok.contains("tfa98") || tok.contains("tfa99")
                    val isCirrus = tok.contains("cs35l") || tok.contains("cs40l") || tok.contains("cirrus")
                    if (!isAwinic && !isTfa && !isCirrus) return@forEach
                    val keys = when {
                        isTfa -> tfaKeys
                        isCirrus -> cirrusSysfsKeys
                        else -> listOf("re_show", "f0_show", "re_range", "dsp_re", "q", "te", "monitor", "fade_step", "vmax", "drv_ver", "dev_info")
                    }
                    val entries = LinkedHashMap<String, String>()
                    for (key in keys) {
                        val f = File(dev, key)
                        if (!f.isFile || !f.canRead()) continue
                        val rawLen = f.length()
                        if (rawLen <= 0L || rawLen > 4096L) continue
                        val rawBytes = runCatching { f.readBytes() }.getOrNull() ?: continue
                        if (rawBytes.any { it == 0.toByte() }) continue
                        val txt = rawBytes.toString(Charsets.UTF_8).trim().replace('\n', ' ')
                        if (txt.isNotEmpty()) entries[key] = txt
                    }
                    if (isAwinic && entries["re_show"].isNullOrBlank()) {
                        for (fallbackPath in listOf(
                            "/sys/class/smartpa/re_show",
                            "/mnt/vendor/persist/factory/audio/aw_cali.bin",
                            "/mnt/vendor/persist/audio/aw_cali.bin",
                            "/persist/factory/audio/aw_cali.bin",
                        )) {
                            val ff = File(fallbackPath)
                            if (ff.isFile && ff.canRead()) {
                                val txt = runCatching { ff.readText().trim().replace('\n', ' ') }.getOrDefault("")
                                if (txt.isNotEmpty()) {
                                    entries["re_show"] = txt
                                    break
                                }
                            }
                        }
                    }
                    if (isAwinic && entries["re_range"].isNullOrBlank()) {
                        val rf = File("/sys/class/smartpa/re_range")
                        if (rf.isFile && rf.canRead()) {
                            val txt = runCatching { rf.readText().trim().replace('\n', ' ') }.getOrDefault("")
                            if (txt.isNotEmpty()) entries["re_range"] = txt
                        }
                    }
                    val normAddr = if (isTfa && dev.name.contains('-')) {
                        "0x" + dev.name.substringAfter('-').trimStart('0').ifEmpty { "0" }
                    } else {
                        dev.name
                    }
                    if (isTfa && entries.isEmpty()) {
                        val hexPart = normAddr.removePrefix("0x")
                        for (dbgPath in listOf("/sys/kernel/debug/tfa98xx-$hexPart", "/d/tfa98xx-$hexPart")) {
                            val dbgDir = File(dbgPath)
                            if (!dbgDir.isDirectory) continue
                            for (key in tfaKeys) {
                                val f = File(dbgDir, key)
                                if (f.isFile && f.canRead()) {
                                    val txt = runCatching { f.readText().trim().replace('\n', ' ') }.getOrDefault("")
                                    if (txt.isNotEmpty()) entries[key] = txt
                                }
                            }
                            if (entries.isNotEmpty()) break
                        }
                    }
                    if (isCirrus && entries.isEmpty()) {
                        for (dbgRootPath in listOf("/sys/kernel/debug", "/d", "/sys/class/cirrus")) {
                            val dbgRoot = File(dbgRootPath)
                            if (!dbgRoot.isDirectory) continue
                            val matchDir = dbgRoot.listFiles { f ->
                                f.isDirectory && f.name.lowercase().let { n ->
                                    (n.contains("cs35l") || n.contains("cs40l")) &&
                                        (n.contains(dev.name.lowercase()) || dev.name.contains(n))
                                }
                            }?.firstOrNull() ?: continue
                            for (key in cirrusSysfsKeys) {
                                val f = File(matchDir, key)
                                if (!f.isFile || !f.canRead()) continue
                                val rawLen = f.length()
                                if (rawLen <= 0L || rawLen > 4096L) continue
                                val rawBytes = runCatching { f.readBytes() }.getOrNull() ?: continue
                                if (rawBytes.any { it == 0.toByte() }) continue
                                val txt = rawBytes.toString(Charsets.UTF_8).trim().replace('\n', ' ')
                                if (txt.isNotEmpty()) entries[key] = txt
                            }
                            if (entries.isNotEmpty()) break
                        }
                    }
                    if (isCirrus && entries.isEmpty()) {
                        for (calDirPath in listOf("/efs/cirrus", "/mnt/vendor/persist/audio")) {
                            val calDir = File(calDirPath)
                            if (!calDir.isDirectory) continue
                            val calFiles = calDir.listFiles { f ->
                                f.isFile && f.canRead() && f.name.lowercase().let { n ->
                                    if (calDirPath == "/efs/cirrus") {
                                        n in setOf("rdc", "isc", "temp", "cal_r", "resistance")
                                    } else {
                                        (n.contains("cs35l") && n.contains("cal")) || n.contains("crus_cal")
                                    }
                                }
                            }?.sortedBy { it.name }.orEmpty()
                            for (cf in calFiles) {
                                val rawLen = cf.length()
                                if (rawLen <= 0L || rawLen > 4096L) continue
                                val rawBytes = runCatching { cf.readBytes() }.getOrNull() ?: continue
                                if (rawBytes.any { it == 0.toByte() }) continue
                                val txt = rawBytes.toString(Charsets.UTF_8).trim().replace('\n', ' ')
                                if (txt.isNotEmpty()) entries[cf.name] = txt
                            }
                            if (entries.isNotEmpty()) break
                        }
                    }
                    chipRecords += com.nlsound.core.smartpa.model.AmpChipProbeRecord(
                        busType = busType,
                        busAddress = normAddr,
                        driverName = nameText.ifBlank {
                            when {
                                isTfa -> "tfa98xx"
                                isCirrus -> "cs35l41"
                                else -> "aw882xx"
                            }
                        },
                        compatible = compatText,
                        procEntries = entries,
                    )
                }
            }
        }

        if (chipRecords.isEmpty()) {
            val smartPas = LinkedHashSet<String>()
            val codecs = LinkedHashSet<String>()
            scanKernelBusNames(File("/sys/bus/i2c/devices"), codecs, smartPas)
            scanKernelBusNames(File("/sys/bus/soundwire/devices"), codecs, smartPas)
            scanKernelBusNames(File("/sys/bus/spi/devices"), codecs, smartPas)
            scanKernelBusNames(File("/sys/bus/platform/devices"), codecs, smartPas)
            smartPas.forEach { name ->
                chipRecords += com.nlsound.core.smartpa.model.AmpChipProbeRecord(
                    busType = com.nlsound.core.smartpa.model.AmpBusType.UNKNOWN,
                    driverName = name,
                )
            }
        }

        val fwPaths = if (discoveredPaths.isNotEmpty()) {
            discoveredPaths.filter {
                val n = it.substringAfterLast('/').lowercase()
                AudioPathCategorizer.isSmartPaFirmwareFile(n, it.lowercase())
            }.distinct().sorted()
        } else {
            val found = LinkedHashSet<String>()
            val visited = HashSet<String>()
            for (rootPath in audioScanRoots() + listOf("/mnt/vendor/persist/audio")) {
                val root = File(rootPath)
                if (!root.isDirectory) continue
                walkAudioDir(root, depth = 0, maxDepth = 4, visitedDirs = visited, out = found)
            }
            found.filter {
                val n = it.substringAfterLast('/').lowercase()
                AudioPathCategorizer.isSmartPaFirmwareFile(n, it.lowercase())
            }.distinct().sorted()
        }

        return com.nlsound.core.smartpa.model.AmpProbeInput(
            cardId = cardId,
            detectedChips = chipRecords,
            firmwarePaths = fwPaths,
            alsaControls = alsaControls,
        )
    }

    private fun scanKernelBusNames(
        busDir: File,
        codecs: MutableSet<String>,
        smartPas: MutableSet<String>,
    ) {
        if (!busDir.isDirectory) return
        val devices = busDir.listFiles() ?: return
        for (dev in devices) {
            if (!dev.isDirectory) continue
            val nameText = runCatching { File(dev, "name").readText().trim() }.getOrDefault("")
            if (nameText.isNotEmpty()) classifyDriverToken(nameText, codecs, smartPas)
            val modalias = runCatching { File(dev, "modalias").readText().trim() }.getOrDefault("")
            if (modalias.isNotEmpty()) {
                if (modalias.startsWith("of:", ignoreCase = true)) {
                    // Linux OF modalias: "of:N<name>T<type>C<compat1>C<compat2>"
                    val afterPrefix = modalias.substring(3)
                    val compatSegments = afterPrefix.split('C').drop(1)
                    if (compatSegments.isNotEmpty()) {
                        compatSegments.forEach { seg ->
                            val clean = seg.trim()
                            if (clean.isNotEmpty()) classifyDriverToken(clean, codecs, smartPas)
                        }
                    } else {
                        val nodeName = afterPrefix.removePrefix("N").substringBefore('T').trim()
                        if (nodeName.isNotEmpty()) classifyDriverToken(nodeName, codecs, smartPas)
                    }
                } else {
                    classifyDriverToken(modalias, codecs, smartPas)
                }
            }
            val compatibleFile = File(dev, "of_node/compatible")
            if (compatibleFile.isFile) {
                runCatching {
                    compatibleFile.readBytes()
                        .toString(Charsets.UTF_8)
                        .split('\u0000')
                        .forEach { compat ->
                            val c = compat.trim()
                            if (c.isNotEmpty()) classifyDriverToken(c, codecs, smartPas)
                        }
                }
            }
            classifyDriverToken(dev.name, codecs, smartPas)
        }
    }

    private fun classifyDriverToken(
        raw: String,
        codecs: MutableSet<String>,
        smartPas: MutableSet<String>,
    ) {
        val low = raw.lowercase()
        if (nonChipInfraTokens.any { low.contains(it) }) return
        for (kw in smartPaDriverKeywords) {
            if (low.contains(kw)) {
                val clean = extractChipToken(raw, kw)
                if (clean.isNotEmpty()) smartPas += clean
            }
        }
        for (kw in codecDriverKeywords) {
            if (low.contains(kw)) {
                val clean = extractChipToken(raw, kw)
                if (clean.isNotEmpty()) codecs += clean
            }
        }
    }

    private fun extractChipToken(raw: String, keyword: String): String {
        val idx = raw.indexOf(keyword, ignoreCase = true)
        if (idx < 0) return ""
        var start = idx
        while (start > 0 && isChipTokenChar(raw[start - 1])) start--
        var end = idx + keyword.length
        while (end < raw.length && isChipTokenChar(raw[end])) end++
        val token = raw.substring(start, end).trim('_', '-')
        return if (token.isEmpty()) "" else token.uppercase().take(28)
    }

    private fun isChipTokenChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-'

    // --- Pure-Kotlin Active ALSA & USB Stream Inspection ---

    private val SYSTEM_BINARY_PREFIXES = listOf(
        "/system/", "/vendor/", "/odm/", "/system_ext/", "/product/", "/apex/", "/sbin/",
    )

    /**
     * OEM partition mount prefixes (e.g. `/my_stock/`, `/mi_ext/`, `/vgc/`) discovered from `/`
     * via [DevicePartitionDiscovery] instead of a hardcoded vendor whitelist.
     */
    private val oemBinaryPrefixes: List<String>
        get() = DevicePartitionDiscovery.discoverFirmwareRoots()
            .map { "${it.absolutePath.trimEnd('/')}/" }
            .filterNot { it in SYSTEM_BINARY_PREFIXES }

    private val SYSTEM_AUDIO_OWNER_TOKENS = listOf(
        "audioserver", "hardware.audio", "audio.service", "vendor.audio",
        "vendor.qti.hardware.audio", "vendor.qti.hardware.agm", "vendor.qti.hardware.pal",
        "agmservice", "palservice", "audioadsprpcd", "audio-hal", "audiohal",
        "mediacodec", "mediaserver", "android.hardware.audio", "android.uid.system",
        "com.android.bluetooth",
    )

    internal fun parseUidFromProcStatus(statusText: String): Int? =
        Regex("""(?m)^Uid:\s*(\d+)""").find(statusText)?.groupValues?.get(1)?.toIntOrNull()

    internal fun isSubstreamStatusActive(statusText: String): Boolean {
        if (statusText.trim().equals("closed", ignoreCase = true)) return false
        val state = Regex("""(?m)^\s*state\s*:\s*([A-Z_]+)""", RegexOption.IGNORE_CASE)
            .find(statusText)?.groupValues?.get(1)?.uppercase()
            ?: return true
        return state == "RUNNING" || state == "DRAINING"
    }

    internal fun isDirectBypassOwner(cmdline: String, uid: Int?, exePath: String? = null): Boolean {
        val cleanCmd = cmdline.trim()
        if (cleanCmd.isEmpty()) return false
        // Zero-hardcode UID rule: system/root/vendor HAL daemons always have appId < 10000
        if (uid != null && (uid % 100_000) < 10_000) return false
        val binaryPrefixes = SYSTEM_BINARY_PREFIXES + oemBinaryPrefixes
        // System binary path rule (never reject Zygote-forked /system/bin/app_process* user apps)
        if (binaryPrefixes.any { cleanCmd.startsWith(it) }) return false
        if (!exePath.isNullOrBlank() &&
            !exePath.contains("/app_process") &&
            binaryPrefixes.any { exePath.startsWith(it) }
        ) {
            return false
        }
        // Fallback token list when UID is unavailable
        if (SYSTEM_AUDIO_OWNER_TOKENS.any { cleanCmd.contains(it, ignoreCase = true) }) return false
        return true
    }

    private fun readSubstreamOwner(subDir: File, preReadStatusText: String? = null): Triple<Int?, String, Boolean> {
        val statusText = preReadStatusText ?: runCatching { File(subDir, "status").readText() }.getOrDefault("")
        val pid = Regex("""owner_pid\s*:\s*(\d+)""").find(statusText)?.groupValues?.get(1)?.toIntOrNull()
            ?: return Triple(null, "", false)
        val cmdline = runCatching {
            File("/proc/$pid/cmdline").readText().substringBefore('\u0000').trim()
        }.getOrDefault("")
        val uid = runCatching {
            parseUidFromProcStatus(File("/proc/$pid/status").readText())
        }.getOrNull()
        val exePath = runCatching { Os.readlink("/proc/$pid/exe") }.getOrNull()
        val isBypass = isDirectBypassOwner(cmdline, uid, exePath)
        return Triple(pid, cmdline, isBypass)
    }

    internal data class ParsedUsbStreamInfo(
        val format: String,
        val rateHz: String,
        val channels: String,
    )

    private data class PcmHwParams(
        val format: String,
        val rate: String,
        val channels: String,
    )

    private data class UsbAltsetBlock(
        val iface: Int?,
        val altset: Int,
        val lines: MutableList<String> = mutableListOf(),
    )

    internal fun parseUsbPlaybackStream(streamText: String): ParsedUsbStreamInfo? {
        val playbackHeader = Regex("""(?m)^Playback:\s*$""", RegexOption.IGNORE_CASE).find(streamText)
            ?: return null
        val afterPlayback = streamText.substring(playbackHeader.range.last + 1)
        val nextSection = Regex("""(?m)^[A-Za-z][A-Za-z0-9 _-]*:\s*$""").find(afterPlayback)
        val playbackBody = if (nextSection != null) {
            afterPlayback.substring(0, nextSection.range.first)
        } else {
            afterPlayback
        }

        val firstDesc = Regex("""(?m)^\s*Interface\s+\d+\b""", RegexOption.IGNORE_CASE).find(playbackBody)
        val statusBlock = if (firstDesc != null) playbackBody.substring(0, firstDesc.range.first) else playbackBody
        if (!Regex("""Status:\s*Running\b""", RegexOption.IGNORE_CASE).containsMatchIn(statusBlock)) {
            return null
        }

        val activeIface = Regex("""Interface\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(statusBlock)?.groupValues?.get(1)?.toIntOrNull()
        val activeAltset = Regex("""Altset\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(statusBlock)?.groupValues?.get(1)?.toIntOrNull()
        val momentaryFreq = Regex("""Momentary\s+freq\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(statusBlock)?.groupValues?.get(1).orEmpty()

        val descriptorText = if (firstDesc != null) playbackBody.substring(firstDesc.range.first) else ""
        val ifaceLineRegex = Regex("""^\s*Interface\s+(\d+)\b""", RegexOption.IGNORE_CASE)
        val altsetLineRegex = Regex("""^\s*Altset\s+(\d+)\b""", RegexOption.IGNORE_CASE)

        val blocks = mutableListOf<UsbAltsetBlock>()
        var currentIface: Int? = null
        var currentBlock: UsbAltsetBlock? = null
        for (line in descriptorText.lines()) {
            val ifaceMatch = ifaceLineRegex.find(line)
            if (ifaceMatch != null) {
                currentIface = ifaceMatch.groupValues[1].toIntOrNull()
                currentBlock = null
                continue
            }
            val altsetMatch = altsetLineRegex.find(line)
            if (altsetMatch != null) {
                val altsetNum = altsetMatch.groupValues[1].toIntOrNull()
                if (altsetNum != null) {
                    currentBlock = UsbAltsetBlock(iface = currentIface, altset = altsetNum)
                    blocks += currentBlock
                    continue
                }
            }
            currentBlock?.lines?.add(line)
        }

        val matchedBlock = if (activeAltset != null) {
            blocks.firstOrNull { (activeIface == null || it.iface == null || it.iface == activeIface) && it.altset == activeAltset }
        } else if (blocks.size == 1) {
            blocks.first()
        } else {
            null
        }

        val blockText = matchedBlock?.lines?.joinToString("\n").orEmpty()
        val fmt = Regex("""(?m)^\s*Format:\s*([^\n]+)""", RegexOption.IGNORE_CASE)
            .find(blockText)?.groupValues?.get(1)?.trim().orEmpty()
        val ch = Regex("""(?m)^\s*Channels:\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(blockText)?.groupValues?.get(1)?.trim().orEmpty()
        val ratesFirst = Regex("""(?m)^\s*Rates:\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(blockText)?.groupValues?.get(1)?.trim().orEmpty()

        return ParsedUsbStreamInfo(
            format = fmt,
            rateHz = momentaryFreq.ifBlank { ratesFirst },
            channels = ch,
        )
    }

    private fun readPcmHwParams(subDir: File): PcmHwParams? {
        val hwParams = File(subDir, "hw_params")
        if (!hwParams.isFile) return null
        val text = runCatching { hwParams.readText().trim() }.getOrDefault("")
        if (text.isEmpty() || text.equals("closed", ignoreCase = true)) return null
        val fmt = Regex("""format:\s*([^\n]+)""").find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val rate = Regex("""rate:\s*([0-9]+)""").find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val ch = Regex("""channels:\s*([0-9]+)""").find(text)?.groupValues?.get(1)?.trim().orEmpty()
        return PcmHwParams(format = fmt, rate = rate, channels = ch)
    }

    fun readActiveAlsaStreams(): PureRootAlsaStreamsPayload {
        val streams = mutableListOf<PureRootAlsaStreamEntry>()
        val asound = File("/proc/asound")
        if (!asound.isDirectory) return PureRootAlsaStreamsPayload(emptyList())

        val cardDirs = asound.listFiles { f -> f.isDirectory && f.name.startsWith("card") }
            ?.sortedBy { it.name }
            .orEmpty()

        for (cardDir in cardDirs) {
            val cardId = runCatching { File(cardDir, "id").readText().trim() }.getOrDefault(cardDir.name)
            var usbEmittedForCard = false

            // USB DAC streams (/proc/asound/cardX/stream*)
            cardDir.listFiles { f -> f.isFile && f.name.startsWith("stream") }?.forEach { streamFile ->
                val text = runCatching { streamFile.readText() }.getOrDefault("")
                val parsed = parseUsbPlaybackStream(text) ?: return@forEach
                val subDirsWithStatus = cardDir.listFiles { f -> f.isDirectory && f.name.startsWith("pcm") && f.name.endsWith("p") }
                    ?.flatMap { pcm -> pcm.listFiles { s -> s.isDirectory && s.name.startsWith("sub") }?.toList().orEmpty() }
                    ?.map { sub -> sub to runCatching { File(sub, "status").readText() }.getOrDefault("") }
                    .orEmpty()
                val activeSubs = subDirsWithStatus.filter { (_, statusText) -> isSubstreamStatusActive(statusText) }
                val activeHw = activeSubs.firstNotNullOfOrNull { (sub, _) -> readPcmHwParams(sub) }
                val owner = activeSubs
                    .map { (sub, statusText) -> readSubstreamOwner(sub, statusText) }
                    .firstOrNull { it.first != null }
                    ?: subDirsWithStatus
                        .map { (sub, statusText) -> readSubstreamOwner(sub, statusText) }
                        .firstOrNull { it.first != null }
                    ?: Triple(null, "", false)

                val fmt = parsed.format.ifBlank { activeHw?.format.orEmpty() }
                val rate = activeHw?.rate?.takeIf { it.isNotBlank() } ?: parsed.rateHz
                val ch = parsed.channels.ifBlank { activeHw?.channels.orEmpty() }

                streams += PureRootAlsaStreamEntry(
                    source = "USB DAC",
                    cardName = cardId,
                    format = fmt.ifBlank { "-" },
                    sampleRate = if (rate.isNotBlank()) "$rate Hz" else "-",
                    channels = if (ch.isNotBlank()) "${ch}ch" else "-",
                    ownerPid = owner.first,
                    ownerProcess = owner.second,
                    isDirectBypass = owner.third,
                )
                usbEmittedForCard = true
            }

            // Standard PCM hw_params (/proc/asound/cardX/pcm*p/sub*/hw_params)
            if (!usbEmittedForCard) {
                cardDir.listFiles { f -> f.isDirectory && f.name.startsWith("pcm") && f.name.endsWith("p") }?.forEach { pcmDir ->
                    pcmDir.listFiles { f -> f.isDirectory && f.name.startsWith("sub") }?.forEach { subDir ->
                        val hw = readPcmHwParams(subDir) ?: return@forEach
                        val statusText = runCatching { File(subDir, "status").readText() }.getOrDefault("")
                        if (statusText.isNotBlank() && !isSubstreamStatusActive(statusText)) return@forEach
                        val (ownerPid, ownerProc, isBypass) = readSubstreamOwner(subDir, statusText)
                        streams += PureRootAlsaStreamEntry(
                            source = "ALSA ${pcmDir.name}",
                            cardName = cardId,
                            format = hw.format.ifBlank { "-" },
                            sampleRate = if (hw.rate.isNotBlank()) "${hw.rate} Hz" else "-",
                            channels = if (hw.channels.isNotBlank()) "${hw.channels}ch" else "-",
                            ownerPid = ownerPid,
                            ownerProcess = ownerProc,
                            isDirectBypass = isBypass,
                        )
                    }
                }
            }
        }
        return PureRootAlsaStreamsPayload(streams)
    }

    // --- Conflicting Module Detection & 1-Tap Disable ---

    private data class ScannedModuleInfo(
        val dir: File,
        val moduleId: String,
        val name: String,
        val isLegacyNlsound: Boolean,
        val isStandaloneDaxTune: Boolean,
        val isAml: Boolean,
        val touchesAudioFiles: Boolean,
    )

    private fun scanActiveModules(
        includeAml: Boolean = false,
        includeResourceManager: Boolean = false,
    ): List<ScannedModuleInfo> {
        val root = File(RootPaths.MODULES_ROOT)
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter {
                it.isDirectory &&
                    it.name != RootPaths.COMPANION_MODULE_ID &&
                    !File(it, "disable").exists() &&
                    !File(it, "remove").exists()
            }
            .orEmpty()
            .map { mod ->
                val id = mod.name
                val propName = parseModulePropName(File(mod, "module.prop")) ?: id
                val isLegacyNl = id.equals(RootPaths.LEGACY_NLSOUND_MODULE_ID, ignoreCase = true) ||
                    propName.contains("nlsound", ignoreCase = true)
                val isStandaloneDax = id.equals(RootPaths.STANDALONE_DAXTUNE_MODULE_ID, ignoreCase = true)
                val isAml = id.equals(RootPaths.AML_MODULE_ID, ignoreCase = true) ||
                    propName.contains("audio modification library", ignoreCase = true)
                val touchesAudio = isLegacyNl || isStandaloneDax || (includeAml && isAml) ||
                    mod.walkTopDown().maxDepth(5).any { f ->
                        if (!f.isFile) return@any false
                        val n = f.name.lowercase()
                        n.contains("mixer_paths") ||
                            n.contains("audio_policy") ||
                            n.contains("audio_module_config") ||
                            n.contains("audio_effects") ||
                            (includeResourceManager && n.contains("resourcemanager")) ||
                            n.contains("dax-default") ||
                            n.contains("dax_default") ||
                            n.endsWith(".acdb")
                    }
                ScannedModuleInfo(
                    dir = mod,
                    moduleId = id,
                    name = propName,
                    isLegacyNlsound = isLegacyNl,
                    isStandaloneDaxTune = isStandaloneDax,
                    isAml = isAml,
                    touchesAudioFiles = touchesAudio,
                )
            }
    }

    fun detectConflictingModules(): List<ConflictingModuleInfo> =
        scanActiveModules()
            .filter { it.touchesAudioFiles }
            .map { mod ->
                ConflictingModuleInfo(
                    moduleId = mod.moduleId,
                    name = mod.name,
                    isLegacyNlsound = mod.isLegacyNlsound,
                    isStandaloneDaxTune = mod.isStandaloneDaxTune,
                    touchesAudioFiles = true,
                )
            }
            .sortedWith(
                compareByDescending<ConflictingModuleInfo> { it.isLegacyNlsound || it.isStandaloneDaxTune }
                    .thenBy { it.moduleId },
            )

    fun disableConflictingModule(moduleId: String): Boolean {
        if (moduleId.isBlank() || moduleId.contains('/') || moduleId.contains("..")) return false
        if (moduleId == RootPaths.COMPANION_MODULE_ID) return false
        val modDir = File(RootPaths.MODULES_ROOT, moduleId)
        if (!modDir.isDirectory) return false
        return runCatching {
            File(modDir, "disable").writeText("")
            true
        }.getOrDefault(false)
    }

    private fun parseModulePropName(propFile: File): String? {
        if (!propFile.isFile) return null
        return runCatching {
            propFile.readLines()
                .firstOrNull { it.trim().startsWith("name=") }
                ?.substringAfter("=")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    // --- Unified Merged `system.prop` Management ---

    fun readPropStore(filePath: String): LinkedHashMap<String, String> {
        val file = File(filePath)
        if (!file.isFile) return LinkedHashMap()
        return runCatching {
            val map = json.decodeFromString(mapSerializer, file.readText())
            LinkedHashMap(map)
        }.getOrDefault(LinkedHashMap())
    }

    fun saveAndRebuildMergedSystemProp(
        updatedSystemProps: Map<String, String>? = null,
        updatedDolbyProps: Map<String, String>? = null,
    ) {
        val stateDir = File(RootPaths.STATE_DIR).apply { mkdirs() }
        val modDir = File(RootPaths.COMPANION_DIR).apply { mkdirs() }

        val sysProps = if (updatedSystemProps != null) {
            File(RootPaths.SYSTEM_PROPS_STORE_FILE).writeText(json.encodeToString(mapSerializer, updatedSystemProps))
            LinkedHashMap(updatedSystemProps)
        } else {
            readPropStore(RootPaths.SYSTEM_PROPS_STORE_FILE)
        }

        val dolbyProps = if (updatedDolbyProps != null) {
            File(RootPaths.DOLBY_PROPS_STORE_FILE).writeText(json.encodeToString(mapSerializer, updatedDolbyProps))
            LinkedHashMap(updatedDolbyProps)
        } else {
            readPropStore(RootPaths.DOLBY_PROPS_STORE_FILE)
        }

        val merged = LinkedHashMap<String, String>()
        merged.putAll(sysProps)
        merged.putAll(dolbyProps)

        val propFile = File(RootPaths.SYSTEM_PROP_FILE)
        if (merged.isEmpty()) {
            propFile.writeText("# Stock (no active NLSound / Dolby properties)\n")
        } else {
            val body = buildString {
                appendLine("# Managed by NLSound 2.0 (Unified System Audio + Dolby Atmos)")
                if (sysProps.isNotEmpty()) {
                    appendLine("# --- System Audio Engine ---")
                    sysProps.forEach { (k, v) -> appendLine("$k=$v") }
                }
                if (dolbyProps.isNotEmpty()) {
                    appendLine("# --- Dolby Atmos Engine ---")
                    dolbyProps.forEach { (k, v) -> appendLine("$k=$v") }
                }
            }
            propFile.writeText(body)
        }
        runCatching { Os.chmod(propFile.absolutePath, 0b110100100) } // 0644
        if (stateDir.exists()) {
            runCatching { Os.chmod(RootPaths.SYSTEM_PROPS_STORE_FILE, 0b110000000) }
            runCatching { Os.chmod(RootPaths.DOLBY_PROPS_STORE_FILE, 0b110000000) }
        }
        if (modDir.exists()) {
            runCatching { Os.chmod(modDir.absolutePath, 0b111101101) }
        }
    }

    // --- Unified `post-fs-data.sh` Builder (4-tier MountStrategy + Bootloop Guard + Dolby) ---

    private fun readPersistedMountEnv(): com.nlsound.core.audio.MountEnvironment {
        val raw = runCatching { File(RootPaths.MOUNT_MODE_CONF_FILE).readText() }.getOrNull()
        return raw?.let { com.nlsound.core.audio.MountEnvironment.parseShellConfig(it) }
            ?: com.nlsound.core.audio.MountEnvironment(strategy = com.nlsound.core.audio.MountStrategy.BIND_FALLBACK)
    }

    fun buildUnifiedPostFsDataScript(
        mountEnvOverride: com.nlsound.core.audio.MountEnvironment? = null,
    ): String {
        val mountEnv = mountEnvOverride ?: readPersistedMountEnv()
        val dolbyTarget = runCatching { File(RootPaths.DOLBY_TARGET_PATH_FILE).readText().trim() }.getOrDefault("")
        val dolbySha = runCatching { File(RootPaths.DOLBY_COMMIT_SHA_FILE).readText().trim() }.getOrDefault("")
        val dolbyIsExtra = if (dolbyTarget.isNotEmpty()) {
            com.nlsound.core.audio.AudioPatchFunctions.normalizeOverlayPath(dolbyTarget, mountEnv).second
        } else {
            false
        }

        val mountSection = when (mountEnv.strategy) {
            com.nlsound.core.audio.MountStrategy.NOMOUNT_VFS -> {
                val nmBin = mountEnv.nmBinaryPath.orEmpty()
                val nmDel = if (mountEnv.nmUsesRuleSubcommand) "rule del" else "del"
                val nmAdd = if (mountEnv.nmUsesRuleSubcommand) "rule add" else "add"
                val dolbyVfs = if (dolbyTarget.isNotEmpty() && dolbySha.isNotEmpty()) {
                    val canonDolby = com.nlsound.core.audio.AudioPatchFunctions.canonicalTargetPath(dolbyTarget)
                    """
                    # --- Dolby DAX XML via NoMount VFS (0% bind mount) ---
                    DAX_TARGET="$canonDolby"
                    DAX_PAYLOAD="${'$'}MODDIR/.dolby_payload.xml"
                    if [ -f "${'$'}DAX_PAYLOAD" ] && [ -e "${'$'}DAX_TARGET" ] && [ -n "${'$'}NM_BIN" ] && [ -x "${'$'}NM_BIN" ]; then
                      nl_apply_meta "${'$'}DAX_TARGET" "${'$'}DAX_PAYLOAD" "${'$'}(nl_fallback_ctx "${'$'}DAX_TARGET")"
                      "${'$'}NM_BIN" $nmDel "${'$'}DAX_TARGET" 2>/dev/null || true
                      "${'$'}NM_BIN" $nmAdd "${'$'}DAX_TARGET" "${'$'}DAX_PAYLOAD" 2>/dev/null || true
                    fi
                    """.trimIndent()
                } else {
                    "# No active Dolby DAX XML overlay"
                }
                """
                # --- Tier 1: NoMount VFS path redirection from ${'$'}MODDIR/system (0% bind mount) ---
                NM_BIN="$nmBin"
                SYS_DIR="${'$'}MODDIR/system"
                if [ -n "${'$'}NM_BIN" ] && [ -x "${'$'}NM_BIN" ] && [ -d "${'$'}SYS_DIR" ]; then
                  find "${'$'}SYS_DIR" -type f 2>/dev/null | while IFS= read -r src; do
                    rel="/${'$'}{src#${'$'}SYS_DIR/}"
                    case "${'$'}rel" in
                      /etc/*|/bin/*|/xbin/*|/lib/*|/lib64/*|/framework/*|/app/*|/priv-app/*|/fonts/*|/media/*|/usr/*|/apex/*|/data-app/*)
                        target="/system${'$'}rel" ;;
                      *)
                        if [ -e "${'$'}rel" ]; then
                          target="${'$'}rel"
                        elif [ -e "/system${'$'}rel" ]; then
                          target="/system${'$'}rel"
                        else
                          target=""
                        fi
                        ;;
                    esac
                    if [ -n "${'$'}target" ] && [ -e "${'$'}target" ]; then
                      nl_apply_meta "${'$'}target" "${'$'}src" "${'$'}(nl_fallback_ctx "${'$'}target")"
                      "${'$'}NM_BIN" $nmDel "${'$'}target" 2>/dev/null || true
                      "${'$'}NM_BIN" $nmAdd "${'$'}target" "${'$'}src" 2>/dev/null || true
                    fi
                  done
                fi

                $dolbyVfs
                """.trimIndent()
            }

            com.nlsound.core.audio.MountStrategy.METAMODULE -> {
                val metaName = mountEnv.metamoduleName ?: mountEnv.metamoduleId ?: "metamodule"
                """
                # --- Tier 2: Metamodule ($metaName) handles all overlays under ${'$'}MODDIR/system (0% bind mount) ---
                """.trimIndent()
            }

            com.nlsound.core.audio.MountStrategy.MAGISK_NATIVE -> {
                val dolbyExtraSection = if (dolbyTarget.isNotEmpty() && dolbySha.isNotEmpty() && dolbyIsExtra) {
                    """
                    # --- Dolby DAX XML on standalone OEM partition (bind fallback) ---
                    DAX_TARGET="$dolbyTarget"
                    DAX_PAYLOAD="${'$'}MODDIR/.dolby_payload.xml"
                    DAX_EXPECTED="$dolbySha"
                    if [ -f "${'$'}DAX_PAYLOAD" ] && [ -f "${'$'}DAX_TARGET" ]; then
                      DAX_CUR=${'$'}(sha256sum "${'$'}DAX_TARGET" 2>/dev/null | cut -d' ' -f1)
                      if [ "${'$'}DAX_CUR" != "${'$'}DAX_EXPECTED" ]; then
                        nl_apply_meta "${'$'}DAX_TARGET" "${'$'}DAX_PAYLOAD" "${'$'}(nl_fallback_ctx "${'$'}DAX_TARGET")"
                        mount -o bind "${'$'}DAX_PAYLOAD" "${'$'}DAX_TARGET" 2>/dev/null
                      fi
                    fi
                    """.trimIndent()
                } else {
                    "# Standard partitions (and Dolby XML when under /system or symlinked partitions) are mounted natively by Magisk"
                }
                """
                # --- Tier 3: Native Magisk mounts ${'$'}MODDIR/system; bind-mount ONLY standalone OEM extra_partitions ---
                EXTRA="${'$'}MODDIR/extra_partitions"
                if [ -d "${'$'}EXTRA" ]; then
                  find "${'$'}EXTRA" -type f 2>/dev/null | while IFS= read -r src; do
                    target="/${'$'}{src#${'$'}EXTRA/}"
                    if [ -f "${'$'}target" ]; then
                      if ! cmp -s "${'$'}src" "${'$'}target"; then
                        nl_apply_meta "${'$'}target" "${'$'}src" "${'$'}(nl_fallback_ctx "${'$'}target")"
                        mount -o bind "${'$'}src" "${'$'}target" 2>/dev/null
                      fi
                    fi
                  done
                fi

                $dolbyExtraSection
                """.trimIndent()
            }

            com.nlsound.core.audio.MountStrategy.BIND_FALLBACK -> {
                val susfsBin = mountEnv.susfsBinaryPath.orEmpty()
                val susfsHook = if (susfsBin.isNotEmpty()) {
                    """if [ -x "${'$'}SUSFS_BIN" ]; then "${'$'}SUSFS_BIN" add_try_umount "${'$'}target" 1 2>/dev/null || "${'$'}SUSFS_BIN" add_try_umount "${'$'}target" 2>/dev/null || true; fi"""
                } else {
                    ""
                }
                val dolbySusfsHook = if (susfsBin.isNotEmpty()) {
                    """if [ -x "${'$'}SUSFS_BIN" ]; then "${'$'}SUSFS_BIN" add_try_umount "${'$'}DAX_TARGET" 1 2>/dev/null || "${'$'}SUSFS_BIN" add_try_umount "${'$'}DAX_TARGET" 2>/dev/null || true; fi"""
                } else {
                    ""
                }
                val dolbyFallback = if (dolbyTarget.isNotEmpty() && dolbySha.isNotEmpty()) {
                    """
                    # --- Adaptive Dolby DAX XML bind fallback ---
                    DAX_TARGET="$dolbyTarget"
                    DAX_PAYLOAD="${'$'}MODDIR/.dolby_payload.xml"
                    DAX_EXPECTED="$dolbySha"
                    if [ -f "${'$'}DAX_PAYLOAD" ] && [ -f "${'$'}DAX_TARGET" ]; then
                      DAX_CUR=${'$'}(sha256sum "${'$'}DAX_TARGET" 2>/dev/null | cut -d' ' -f1)
                      if [ "${'$'}DAX_CUR" != "${'$'}DAX_EXPECTED" ]; then
                        nl_apply_meta "${'$'}DAX_TARGET" "${'$'}DAX_PAYLOAD" "${'$'}(nl_fallback_ctx "${'$'}DAX_TARGET")"
                        if mount -o bind "${'$'}DAX_PAYLOAD" "${'$'}DAX_TARGET" 2>/dev/null; then
                          ${dolbySusfsHook.ifBlank { ":" }}
                        fi
                      fi
                    fi
                    """.trimIndent()
                } else {
                    "# No active Dolby DAX XML overlay"
                }
                """
                # --- Tier 4: Reserve bind-mount fallback (no metamodule detected) ---
                SUSFS_BIN="$susfsBin"
                EXTRA="${'$'}MODDIR/extra_partitions"
                if [ -d "${'$'}EXTRA" ]; then
                  find "${'$'}EXTRA" -type f 2>/dev/null | while IFS= read -r src; do
                    target="/${'$'}{src#${'$'}EXTRA/}"
                    if [ -f "${'$'}target" ]; then
                      if ! cmp -s "${'$'}src" "${'$'}target"; then
                        nl_apply_meta "${'$'}target" "${'$'}src" "${'$'}(nl_fallback_ctx "${'$'}target")"
                        if mount -o bind "${'$'}src" "${'$'}target" 2>/dev/null; then
                          ${susfsHook.ifBlank { ":" }}
                        fi
                      fi
                    fi
                  done
                fi

                $dolbyFallback
                """.trimIndent()
            }
        }

        return """
            #!/system/bin/sh
            MODDIR="${'$'}{0%/*}"
            STATE_DIR="${RootPaths.STATE_DIR}"
            MOUNT_CONF="${RootPaths.MOUNT_MODE_CONF_FILE}"
            ATTEMPTS_FILE="${RootPaths.BOOT_ATTEMPTS_FILE}"
            WATCHDOG_FILE="${RootPaths.WATCHDOG_REPORT_FILE}"

            mkdir -p "${'$'}STATE_DIR"
            [ -f "${'$'}MOUNT_CONF" ] && . "${'$'}MOUNT_CONF"

            # --- Shared Bootloop Guard (protects both System Audio & Dolby overlays) ---
            ATTEMPTS=0
            if [ -f "${'$'}ATTEMPTS_FILE" ]; then
              ATTEMPTS=${'$'}(cat "${'$'}ATTEMPTS_FILE" 2>/dev/null)
            fi
            case "${'$'}ATTEMPTS" in
              ''|*[!0-9]*) ATTEMPTS=0 ;;
            esac

            if [ "${'$'}ATTEMPTS" -ge 2 ]; then
              touch "${'$'}MODDIR/disable"
              echo "BOOT_TIMEOUT_OR_BOOTLOOP (attempts=${'$'}ATTEMPTS, ts=${'$'}(date +%s))" > "${'$'}WATCHDOG_FILE"
              echo "0" > "${'$'}ATTEMPTS_FILE"
              exit 0
            fi

            echo "${'$'}((ATTEMPTS + 1))" > "${'$'}ATTEMPTS_FILE"

            # --- SELinux live fallback ---
            ${SelinuxContextHelper.liveSepolicyShellBlock().prependIndent("            ").trimStart()}

            ${SelinuxContextHelper.shellFunctions().prependIndent("            ").trimStart()}

            ${mountSection.prependIndent("            ").trimStart()}
        """.trimIndent() + "\n"
    }

    // --- Unified Dolby Atmos Operations (Adapted from DaxTune) ---

    fun probeDolbyEnvironment(
        liveDapVersion: String = "",
        effectAttachError: String = "",
    ): DolbyDeviceEnvironment {
        val uid = Os.getuid()
        val pid = Process.myPid()
        val selinux = runCatching {
            File("/proc/self/attr/current").readText().trim('\u0000', '\n', ' ')
        }.getOrDefault("unknown")

        val oemPropVersion = getSystemProperty("ro.vendor.dolby.dax.version")
            .ifBlank { getSystemProperty("vendor.audio.dolby.dax.version") }

        val detectedHal = detectHalService()
        val activeXmlPath = findActiveDaxXml() ?: ""
        val spatializerPath = findSpatializerXml() ?: ""

        val dbFile = File(RootPaths.DOLBY_SQLITE_DB_PATH)
        val dbSizeKb = if (dbFile.exists()) dbFile.length() / 1024L else 0L
        val dbMeta = readSqliteMetadata(dbFile)

        val (xmlFmtParsed, xmlToolVersion) = readXmlHeaderVersions(activeXmlPath)
        val xmlFormatVersion = xmlFmtParsed.ifBlank { dbMeta.xmlVersion }
        val loadedLibs = findLoadedDolbyLibraries()
        val diskLibsPresent = hasDolbyLibsOnDisk()
        val hasAnyDolbyComponent = activeXmlPath.isNotEmpty() ||
            loadedLibs.paths.isNotEmpty() ||
            diskLibsPresent ||
            effectAttachError.isBlank()
        val halInfo = detectedHal.ifBlank {
            if (hasAnyDolbyComponent) "AudioEffect DAP (UUID ${DolbyEffectUuids.EFFECT_UUID_DAP_PREFIX})" else ""
        }
        val customBinaryModId = detectCustomDolbyBinaryMod(loadedLibs)
        val resolvedDapCore = liveDapVersion.ifBlank { extractDapCoreVersionFromLoadedLib(loadedLibs) }
        val dapCoreClean = formatDapCoreVersion(resolvedDapCore)
        val runtimeDaxVersion = buildList {
            if (dapCoreClean.isNotBlank()) add(dapCoreClean)
            if (xmlFormatVersion.isNotBlank()) add("XML $xmlFormatVersion")
        }.joinToString(" · ").ifBlank { oemPropVersion }

        val externalMod = if (activeXmlPath.isNotEmpty()) {
            detectExternalModInfo(activeXmlPath)
        } else {
            ExternalModInfo()
        }

        val goldenExists = File(RootPaths.DOLBY_GOLDEN_META_FILE).exists()
        val dolbyOverlayInstalled = File(RootPaths.DOLBY_PAYLOAD_FILE).isFile &&
            !File(RootPaths.COMPANION_DIR, "disable").exists()

        val health = evaluateDolbyHealth(
            activeXmlPath = activeXmlPath,
            loadedLibs = loadedLibs.paths,
            diskLibsPresent = diskLibsPresent,
            halInfo = halInfo,
            dmsPid = findDolbyDmsPid(),
            liveDapVersion = liveDapVersion,
            effectAttachError = effectAttachError,
            sqliteDbExists = dbFile.exists(),
            dapEnabled = dbMeta.dapEnabled,
            externalMod = externalMod,
        )

        val resolvedDapEnabled = if (dbFile.exists()) dbMeta.dapEnabled else effectAttachError.isBlank()

        return DolbyDeviceEnvironment(
            rootUid = uid,
            rootPid = pid,
            selinuxContext = selinux,
            daxVersion = runtimeDaxVersion,
            halInfo = halInfo,
            activeXmlPath = activeXmlPath,
            spatializerXmlPath = spatializerPath,
            sqliteDbPath = if (dbFile.exists()) RootPaths.DOLBY_SQLITE_DB_PATH else "",
            sqliteDbSizeKb = dbSizeKb,
            sqliteSignatureMd5 = dbMeta.signatureMd5,
            activeProfileId = dbMeta.profileId,
            dapEnabled = resolvedDapEnabled,
            externalMod = externalMod,
            goldenBackupExists = goldenExists,
            dolbyOverlayInstalled = dolbyOverlayInstalled,
            dapCoreVersion = resolvedDapCore,
            xmlFormatVersion = xmlFormatVersion,
            xmlToolVersion = xmlToolVersion,
            oemPropVersion = oemPropVersion,
            customBinaryModId = customBinaryModId,
            activeTuningsByPort = dbMeta.activeTuningsByPort,
            health = health,
        )
    }

    private fun hasDolbyLibsOnDisk(): Boolean {
        val dirs = discoverPartitionSubdirs(listOf("lib64/soundfx", "lib/soundfx", "lib64"))
        return dirs.any { dirPath ->
            val dir = File(dirPath)
            dir.isDirectory && dir.listFiles()?.any { f ->
                val n = f.name.lowercase()
                (
                    n.startsWith("libswdap") ||
                        n.startsWith("libhwdap") ||
                        n.startsWith("libdlbdap") ||
                        n.startsWith("libdlbdsservice") ||
                        n.startsWith("libdax")
                    ) && n.endsWith(".so")
            } == true
        }
    }

    private fun checkAudioEffectsXmlHasDap(): Boolean {
        val discovered = mutableListOf<File>()
        val roots = discoverPartitionSubdirs(listOf("etc"))
        for (rootPath in roots) {
            val rootDir = File(rootPath)
            if (!rootDir.isDirectory) continue
            runCatching {
                rootDir.walkTopDown().maxDepth(4).forEach { f ->
                    if (!f.isFile) return@forEach
                    val name = f.name.lowercase()
                    if (name.contains("audio_effects") && (name.endsWith(".xml") || name.endsWith(".conf"))) {
                        discovered += f
                    }
                }
            }
        }
        if (discovered.isEmpty()) return true
        return discovered.any { file ->
            val text = runCatching { file.readText() }.getOrDefault("")
            text.contains(DolbyEffectUuids.EFFECT_UUID_DAP_STR, ignoreCase = true) ||
                text.contains("libswdap", ignoreCase = true) ||
                text.contains("libhwdap", ignoreCase = true) ||
                text.contains("libdlbdap", ignoreCase = true) ||
                text.contains("dap_offload", ignoreCase = true) ||
                text.contains("dap_sw", ignoreCase = true) ||
                text.contains("dap_hw", ignoreCase = true) ||
                text.contains("""name="dap"""", ignoreCase = true)
        }
    }

    private fun findDisabledDolbyPackages(): List<String> {
        val out = runShell("pm list packages -d 2>/dev/null")
        if (out.isBlank()) return emptyList()
        return out.lines().mapNotNull { line ->
            val pkg = line.trim().removePrefix("package:").trim()
            if (pkg.isEmpty()) return@mapNotNull null
            val low = pkg.lowercase()
            if (low.contains("dolby") || low.contains("daxappui") || low.contains("daxservice")) pkg else null
        }.distinct().sorted()
    }

    private fun evaluateDolbyHealth(
        activeXmlPath: String,
        loadedLibs: Set<String>,
        diskLibsPresent: Boolean,
        halInfo: String,
        dmsPid: Int?,
        liveDapVersion: String,
        effectAttachError: String,
        sqliteDbExists: Boolean,
        dapEnabled: Boolean,
        externalMod: ExternalModInfo,
    ): DolbyHealthReport {
        val xmlFound = activeXmlPath.isNotBlank()
        val libsFound = loadedLibs.isNotEmpty() || diskLibsPresent
        val halRunning = dmsPid != null || halInfo.startsWith("HIDL:") || halInfo.startsWith("AIDL:")
        val effectAttached = effectAttachError.isBlank()
        // Ground truth: if AudioEffect already attached to AudioFlinger, DAP is definitely registered in active effects config
        val effectsHasDap = effectAttached || checkAudioEffectsXmlHasDap()
        val disabledPkgs = if (effectAttached && xmlFound && halRunning) emptyList() else findDisabledDolbyPackages()

        val issues = mutableListOf<DolbyHealthIssue>()

        val hasActiveOrConfiguredDolby = xmlFound || halRunning || effectAttached ||
            loadedLibs.isNotEmpty() || (diskLibsPresent && effectsHasDap)
        if (!hasActiveOrConfiguredDolby) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.NO_XML_AND_NO_LIBS,
                severity = DolbyHealthSeverity.ABSENT,
                details = effectAttachError,
            )
            return DolbyHealthReport(
                severity = DolbyHealthSeverity.ABSENT,
                xmlFound = false,
                libsFound = false,
                halRunning = false,
                audioEffectAttached = false,
                audioEffectError = effectAttachError,
                effectsXmlHasDap = effectsHasDap,
                blockingProps = emptyList(),
                bypassProps = emptyList(),
                disabledDolbyPackages = disabledPkgs,
                issues = issues,
            )
        }

        if (!effectsHasDap) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.EFFECTS_XML_STRIPPED,
                severity = DolbyHealthSeverity.BROKEN,
                details = "audio_effects.xml missing DAP UUID ${DolbyEffectUuids.EFFECT_UUID_DAP_PREFIX} / libswdap",
            )
        }
        // Only treat disabled Dolby packages as BROKEN when AudioEffect actually failed to attach
        // (OPLUS/OPPO/OnePlus/Realme/Vivo ROMs often keep legacy daxappui stubs disabled while native Dolby works via OReality/Settings)
        if (disabledPkgs.isNotEmpty() && !effectAttached) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.DOLBY_PACKAGE_DISABLED,
                severity = DolbyHealthSeverity.BROKEN,
                details = disabledPkgs.joinToString(", "),
            )
        }
        if (!effectAttached) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.EFFECT_NOT_LOADED_IN_AUDIOFLINGER,
                severity = DolbyHealthSeverity.BROKEN,
                details = effectAttachError.ifBlank { "AudioEffect UUID ${DolbyEffectUuids.EFFECT_UUID_DAP_PREFIX} unavailable" },
            )
        }
        // Only flag missing DMS HAL when AudioEffect is also not attached (Samsung/some OPLUS/Moto ROMs run DAP without vendor.dolby.hardware.dms)
        if (!halRunning && !effectAttached && (xmlFound || libsFound)) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.HAL_SERVICE_NOT_RUNNING,
                severity = DolbyHealthSeverity.BROKEN,
                details = halInfo,
            )
        }
        if (externalMod.conflictWithOverlay) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.EXTERNAL_MOD_CONFLICT,
                severity = DolbyHealthSeverity.DEGRADED,
                details = externalMod.moduleId.ifBlank { externalMod.sourceType.name },
            )
        }
        // Only report user bypass when SQLite DB actually exists and reports State=false (avoids false BYPASSED on ROMs without dax_sqlite3.db)
        if (sqliteDbExists && !dapEnabled && effectAttached && issues.none { it.severity == DolbyHealthSeverity.BROKEN }) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.DOLBY_BYPASSED_BY_USER,
                severity = DolbyHealthSeverity.BYPASSED,
            )
        }

        val overall = when {
            issues.any { it.severity == DolbyHealthSeverity.BROKEN } -> DolbyHealthSeverity.BROKEN
            issues.any { it.severity == DolbyHealthSeverity.DEGRADED } -> DolbyHealthSeverity.DEGRADED
            issues.any { it.severity == DolbyHealthSeverity.BYPASSED } -> DolbyHealthSeverity.BYPASSED
            else -> DolbyHealthSeverity.OK
        }

        return DolbyHealthReport(
            severity = overall,
            xmlFound = xmlFound,
            libsFound = libsFound,
            halRunning = halRunning,
            audioEffectAttached = effectAttached,
            audioEffectError = effectAttachError,
            effectsXmlHasDap = effectsHasDap,
            blockingProps = emptyList(),
            bypassProps = emptyList(),
            disabledDolbyPackages = disabledPkgs,
            issues = issues,
        )
    }

    fun loadDolbyXmlLayersToIpc(activeXmlPath: String, ipcDir: File): Pair<String, String> {
        ipcDir.mkdirs()
        val activeFile = File(activeXmlPath)
        val activeOut = File(ipcDir, "active_dax.xml")
        val oemOut = File(ipcDir, "oem_stock_dax.xml")

        val moduleEnabled = File(RootPaths.COMPANION_DIR, "module.prop").exists() &&
            !File(RootPaths.COMPANION_DIR, "disable").exists() &&
            !File(RootPaths.COMPANION_DIR, "remove").exists()
        val payloadFile = File(RootPaths.DOLBY_PAYLOAD_FILE)
        val activeBytes = if (moduleEnabled && payloadFile.isFile && payloadFile.length() > 0L) {
            payloadFile.readBytes()
        } else {
            runCatching { activeFile.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
                ?: runCatching {
                    val proc = ProcessBuilder("sh", "-c", "cat ${shellQuote(activeXmlPath)}").start()
                    val bytes = proc.inputStream.readBytes()
                    proc.waitFor(10, TimeUnit.SECONDS)
                    bytes.takeIf { it.isNotEmpty() }
                }.getOrNull()
                ?: error("Empty or unreadable Dolby XML: $activeXmlPath")
        }
        activeOut.writeBytes(activeBytes)
        makeWorldReadableInAppDir(activeOut)

        val cachedOem = cachedDolbyOemStock
        val oemBytes = if (
            cachedOem != null &&
            cachedOem.first == activeXmlPath &&
            System.currentTimeMillis() - cachedOem.second < 30_000L
        ) {
            cachedOem.third
        } else {
            runCatching { readTrueOemStockBytes(activeXmlPath) }.getOrNull()?.also {
                cachedDolbyOemStock = Triple(activeXmlPath, System.currentTimeMillis(), it)
            }
        }
        if (oemBytes != null && oemBytes.isNotEmpty()) {
            oemOut.writeBytes(oemBytes)
            makeWorldReadableInAppDir(oemOut)
        } else {
            oemOut.delete()
        }

        runCatching { ensureDolbyGoldenBackup(activeXmlPath, activeBytes, oemBytes) }
        return activeOut.absolutePath to (if (oemOut.exists()) oemOut.absolutePath else "")
    }

    fun ensureDolbyGoldenBackup(activeXmlPath: String, activeBytes: ByteArray, oemBytes: ByteArray?) {
        val backupDir = File(RootPaths.DOLBY_GOLDEN_DIR)
        val metaFile = File(backupDir, "golden_metadata.txt")
        if (metaFile.exists()) return
        backupDir.mkdirs()

        File(backupDir, "golden_active.xml").writeBytes(activeBytes)
        if (oemBytes != null && oemBytes.isNotEmpty()) {
            File(backupDir, "golden_oem_stock.xml").writeBytes(oemBytes)
        }
        val dbFile = File(RootPaths.DOLBY_SQLITE_DB_PATH)
        if (dbFile.exists()) {
            runCatching { dbFile.copyTo(File(backupDir, "golden_dax_sqlite3.db"), overwrite = false) }
        }
        val selinux = runShell("ls -Z ${shellQuote(activeXmlPath)} 2>/dev/null").trim()
        val meta = buildString {
            appendLine("active_xml_path=$activeXmlPath")
            appendLine("active_sha256=${activeBytes.sha256Hex()}")
            appendLine("oem_stock_sha256=${oemBytes?.sha256Hex() ?: "unavailable"}")
            appendLine("selinux_ls=$selinux")
            appendLine("timestamp_ms=${System.currentTimeMillis()}")
        }
        metaFile.writeText(meta)
    }

    fun commitDolbySystemlessXml(
        targetXmlPath: String,
        stagedXmlFile: File,
        appVersionName: String,
        appVersionCode: Int,
    ): Pair<Boolean, String> {
        return try {
            val content = stagedXmlFile.readBytes()
            val commitSha = content.sha256Hex()
            val modRoot = File(RootPaths.COMPANION_DIR).apply { mkdirs() }
            File(RootPaths.STATE_DIR).mkdirs()

            File(modRoot, "disable").delete()
            File(modRoot, "remove").delete()
            File(RootPaths.BOOT_ATTEMPTS_FILE).writeText("0")

            File(RootPaths.DOLBY_TARGET_PATH_FILE).writeText("$targetXmlPath\n")
            File(RootPaths.DOLBY_COMMIT_SHA_FILE).writeText("$commitSha\n")
            val bootId = readBootId()
            if (bootId.isNotEmpty()) File(RootPaths.DOLBY_COMMIT_BOOT_ID_FILE).writeText("$bootId\n")

            val mountEnv = readPersistedMountEnv()
            if (mountEnv.strategy == com.nlsound.core.audio.MountStrategy.NOMOUNT_VFS) {
                File(modRoot, "skip_mount").writeText("")
                File(modRoot, "skip_mountify").writeText("")
            } else {
                File(modRoot, "skip_mount").delete()
                File(modRoot, "skip_mountify").delete()
            }

            val (normalizedRel, _) = com.nlsound.core.audio.AudioPatchFunctions.normalizeOverlayPath(targetXmlPath, mountEnv)
            val overlayTarget = File(modRoot, normalizedRel.removePrefix("/"))
            overlayTarget.parentFile?.mkdirs()
            overlayTarget.writeBytes(content)

            // Clean only trees that do NOT belong to the active strategy (+ prune any legacy vfs_payload).
            File(modRoot, "vfs_payload").deleteRecursively()
            when (mountEnv.strategy) {
                com.nlsound.core.audio.MountStrategy.NOMOUNT_VFS,
                com.nlsound.core.audio.MountStrategy.METAMODULE,
                -> {
                    File(modRoot, "extra_partitions").deleteRecursively()
                }
                com.nlsound.core.audio.MountStrategy.MAGISK_NATIVE -> Unit
                com.nlsound.core.audio.MountStrategy.BIND_FALLBACK -> {
                    File(modRoot, "system").deleteRecursively()
                }
            }

            // Canonical payload for adaptive post-fs-data.sh fallback / NoMount VFS
            val payloadFile = File(RootPaths.DOLBY_PAYLOAD_FILE)
            payloadFile.writeBytes(content)

            runShell(
                """
                ${SelinuxContextHelper.buildClonePermissionsAndContextCommand(targetXmlPath, overlayTarget.absolutePath, payloadFile.absolutePath)}
                ${SelinuxContextHelper.buildRelabelOverlayTreeCommand(modRoot.absolutePath)}
                """.trimIndent(),
            )

            if (mountEnv.strategy == com.nlsound.core.audio.MountStrategy.NOMOUNT_VFS && !mountEnv.nmBinaryPath.isNullOrBlank()) {
                val canonTarget = com.nlsound.core.audio.AudioPatchFunctions.canonicalTargetPath(targetXmlPath)
                val qNm = shellQuote(mountEnv.nmBinaryPath!!)
                val qv = shellQuote(canonTarget)
                val qr = shellQuote(overlayTarget.absolutePath)
                if (mountEnv.nmUsesRuleSubcommand) {
                    runShell("$qNm rule del $qv 2>/dev/null || true; $qNm rule add $qv $qr 2>/dev/null || true")
                } else {
                    runShell("$qNm del $qv 2>/dev/null || true; $qNm add $qv $qr 2>/dev/null || true")
                }
            }

            if (mountEnv.usesZeroBindMounts) {
                val part = com.nlsound.core.audio.AudioPatchFunctions.splitPartitionPath(targetXmlPath).first
                if (com.nlsound.core.audio.AudioPatchFunctions.isStandaloneOemPartition(part, mountEnv)) {
                    val sysPartDir = File(modRoot, "system/$part")
                    if (sysPartDir.isDirectory) {
                        runShell("ln -sfn ${shellQuote("system/$part")} ${shellQuote(File(modRoot, part).absolutePath)} 2>/dev/null || true")
                    }
                }
            }

            ensureCompanionCoreFiles(modRoot, appVersionName, appVersionCode)

            val postFs = File(modRoot, "post-fs-data.sh")
            postFs.writeText(buildUnifiedPostFsDataScript(mountEnv))
            runShell("chmod 0755 ${shellQuote(postFs.absolutePath)}")

            true to "nlsound_engine updated (DAX SHA256=${commitSha.take(12)})"
        } catch (t: Throwable) {
            false to "Dolby commit failed: ${t.message}"
        }
    }

    fun clearDolbyOverlayOnly(): Pair<Boolean, String> {
        return try {
            val mountEnv = readPersistedMountEnv()
            val targetPath = runCatching { File(RootPaths.DOLBY_TARGET_PATH_FILE).readText().trim() }.getOrDefault("")
            if (targetPath.isNotEmpty()) {
                val canonTarget = com.nlsound.core.audio.AudioPatchFunctions.canonicalTargetPath(targetPath)
                for (strategy in com.nlsound.core.audio.MountStrategy.entries) {
                    val rel = com.nlsound.core.audio.AudioPatchFunctions
                        .normalizeOverlayPath(targetPath, mountEnv.copy(strategy = strategy))
                        .first
                        .removePrefix("/")
                    File(RootPaths.COMPANION_DIR, rel).delete()
                }
                val relPath = targetPath.removePrefix("/")
                val systemRelPath = if (relPath.startsWith("system/")) relPath else "system/$relPath"
                File(RootPaths.COMPANION_DIR, systemRelPath).delete()
                if (mountEnv.strategy == com.nlsound.core.audio.MountStrategy.NOMOUNT_VFS && !mountEnv.nmBinaryPath.isNullOrBlank()) {
                    val qNm = shellQuote(mountEnv.nmBinaryPath!!)
                    val qv = shellQuote(canonTarget)
                    if (mountEnv.nmUsesRuleSubcommand) {
                        runShell("$qNm rule del $qv 2>/dev/null || true")
                    } else {
                        runShell("$qNm del $qv 2>/dev/null || true")
                    }
                } else if (!mountEnv.usesZeroBindMounts) {
                    runShell("umount -l ${shellQuote(targetPath)} 2>/dev/null || true")
                }
            }
            File(RootPaths.DOLBY_PAYLOAD_FILE).delete()
            File(RootPaths.DOLBY_TARGET_PATH_FILE).delete()
            File(RootPaths.DOLBY_COMMIT_SHA_FILE).delete()
            File(RootPaths.DOLBY_COMMIT_BOOT_ID_FILE).delete()

            // Clear Dolby-specific persisted props while keeping NLSound system props intact
            saveAndRebuildMergedSystemProp(updatedDolbyProps = emptyMap())

            // Remove dangling root OEM partition symlinks if their target under system/ was pruned
            runShell(
                """
                for _ln in ${shellQuote(RootPaths.COMPANION_DIR)}/*; do
                  [ -L "${'$'}_ln" ] || continue
                  _t=${'$'}(readlink "${'$'}_ln" 2>/dev/null)
                  case "${'$'}_t" in
                    system/*)
                      [ -d "${RootPaths.COMPANION_DIR}/${'$'}_t" ] || rm -f "${'$'}_ln" 2>/dev/null || true
                      ;;
                  esac
                done
                """.trimIndent(),
            )

            val postFs = File(RootPaths.COMPANION_DIR, "post-fs-data.sh")
            if (postFs.exists()) {
                postFs.writeText(buildUnifiedPostFsDataScript(mountEnv))
                runShell("chmod 0755 ${shellQuote(postFs.absolutePath)}")
            }
            true to "Dolby Atmos overlay cleared"
        } catch (t: Throwable) {
            false to "Clear Dolby overlay failed: ${t.message}"
        }
    }

    fun readLiveSqliteState(): LiveSqliteState {
        val meta = readSqliteMetadata(File(RootPaths.DOLBY_SQLITE_DB_PATH))
        return LiveSqliteState(
            profileId = meta.profileId,
            dapEnabled = meta.dapEnabled,
            activeTuningsByPort = meta.activeTuningsByPort,
        )
    }

    fun captureTeeSnapshot(): TeeVerificationResult {
        return try {
            runShell("logcat -c 2>/dev/null || true")
            runShell("setprop vendor.dolby.dap.param.tee 2")
            Thread.sleep(450)
            val raw = runShell("logcat -d -s DlbDlbBufferAdapter:V -t 80 2>/dev/null")
            val lines = raw.lines().filter { it.isNotBlank() }
            val parsed = linkedMapOf<String, String>()
            val paramRegex = Regex("""dumpParams\(([^=\s]+)\s*=\s*(.+?)\)\s*$""")
            for (line in lines) {
                val m = paramRegex.find(line)
                if (m != null) parsed[m.groupValues[1]] = m.groupValues[2]
            }
            TeeVerificationResult(success = true, lines = lines, parsedParams = parsed)
        } catch (t: Throwable) {
            TeeVerificationResult(success = false, lines = emptyList(), parsedParams = emptyMap(), error = t.message ?: "error")
        } finally {
            runCatching { runShell("setprop vendor.dolby.dap.param.tee 0") }
        }
    }

    fun scanAudioPropTruth(
        scannerBinPath: String,
        forceRescan: Boolean = false,
        cacheOnly: Boolean = false,
        onProgress: ((com.nlsound.core.audio.PropScanProgress) -> Unit)? = null,
    ): com.nlsound.core.audio.PropTruthReport {
        val liveProps = linkedMapOf<String, String>()
        val raw = runShell("getprop")
        val lineRegex = Regex("""^\[([^\]]+)\]: \[(.*)\]$""")
        for (line in raw.lines()) {
            val m = lineRegex.matchEntire(line.trim()) ?: continue
            liveProps[m.groupValues[1]] = m.groupValues[2]
        }
        val fp = liveProps["ro.build.fingerprint"].orEmpty()
        return OverridifyPropEngine.scanOrLoadCached(
            scannerBinPath = scannerBinPath,
            buildFingerprint = fp,
            liveProps = liveProps,
            forceRescan = forceRescan,
            cacheOnly = cacheOnly,
            onProgress = onProgress,
        )
    }

    fun scanDolbyProperties(scannerBinPath: String): Pair<List<DolbySystemProperty>, String?> {
        val liveProps = linkedMapOf<String, String>()
        val raw = runShell("getprop")
        val lineRegex = Regex("""^\[([^\]]+)\]: \[(.*)\]$""")
        for (line in raw.lines()) {
            val m = lineRegex.matchEntire(line.trim()) ?: continue
            liveProps[m.groupValues[1]] = m.groupValues[2]
        }
        val persistedProps = readPropStore(RootPaths.DOLBY_PROPS_STORE_FILE)
        val truth = OverridifyPropEngine.scanOrLoadCached(
            scannerBinPath = scannerBinPath,
            buildFingerprint = liveProps["ro.build.fingerprint"].orEmpty(),
            liveProps = liveProps,
            forceRescan = false,
        )
        if (!truth.isComplete) {
            return emptyList<DolbySystemProperty>() to (truth.errorMessage ?: "Overridify prop scan failed")
        }
        return OverridifyPropEngine.projectDolbyProperties(truth, liveProps, persistedProps) to null
    }

    fun setDolbyProperty(
        key: String,
        value: String,
        persistToModule: Boolean,
        appVersionName: String,
        appVersionCode: Int,
    ): Pair<Boolean, String> {
        val cleanKey = key.trim()
        val cleanVal = value.trim()
        if (!cleanKey.matches(Regex("^[a-zA-Z0-9._-]{4,92}$"))) {
            return false to "Invalid property key: $cleanKey"
        }
        if (cleanVal.any { it == '\n' || it == '\r' || it == '\u0000' || it == '\'' || it == '"' || it == '`' || it == '$' }) {
            return false to "Unsupported characters in property value"
        }

        val hasResetprop = runShell("command -v resetprop 2>/dev/null").trim().isNotEmpty()
        val isRo = cleanKey.startsWith("ro.")
        val liveCmd = when {
            cleanVal.isEmpty() && hasResetprop -> "resetprop --delete ${shellQuote(cleanKey)} 2>&1"
            cleanVal.isEmpty() -> "setprop ${shellQuote(cleanKey)} '' 2>&1"
            isRo && hasResetprop -> "resetprop ${shellQuote(cleanKey)} ${shellQuote(cleanVal)} 2>&1"
            !isRo -> "setprop ${shellQuote(cleanKey)} ${shellQuote(cleanVal)} 2>&1"
            else -> ""
        }

        val liveNote = if (liveCmd.isNotEmpty()) {
            val out = runShell(liveCmd).trim()
            if (out.isNotEmpty()) " ($out)" else ""
        } else {
            " (ro.* requires reboot)"
        }

        if (persistToModule) {
            val modRoot = File(RootPaths.COMPANION_DIR).apply { mkdirs() }
            ensureCompanionCoreFiles(modRoot, appVersionName, appVersionCode)
            val dolbyMap = readPropStore(RootPaths.DOLBY_PROPS_STORE_FILE)
            if (cleanVal.isEmpty()) dolbyMap.remove(cleanKey) else dolbyMap[cleanKey] = cleanVal
            saveAndRebuildMergedSystemProp(updatedDolbyProps = dolbyMap)
        }

        val persistMsg = if (persistToModule) " + system.prop" else ""
        return true to "$cleanKey=$cleanVal$persistMsg$liveNote"
    }

    private fun ensureCompanionCoreFiles(modRoot: File, appVersionName: String, appVersionCode: Int) {
        val propFile = File(modRoot, "module.prop")
        if (!propFile.exists()) {
            propFile.writeText(
                UnifiedCompanionModuleManager(
                    appVersionName = appVersionName,
                    appVersionCode = appVersionCode,
                ).buildModuleProp(activeChangesCount = 0, hasDolbyOverlay = true),
            )
            runCatching { Os.chmod(propFile.absolutePath, 0b110100100) }
        }
        val sepolicy = File(modRoot, "sepolicy.rule")
        if (!sepolicy.exists()) {
            sepolicy.writeText(UnifiedCompanionModuleManager.sepolicyRule())
            runCatching { Os.chmod(sepolicy.absolutePath, 0b110100100) }
        }
    }

    // --- 4-Signal External Mod Detector & True OEM Stock Peek ---

    private fun detectExternalModInfo(activeXmlPath: String): ExternalModInfo {
        val activeFile = File(activeXmlPath)
        val activeBytes = runCatching { activeFile.readBytes() }.getOrNull()
        val activeSha = activeBytes?.sha256Hex() ?: ""
        val oemBytes = readTrueOemStockBytes(activeXmlPath)
        val oemSha = oemBytes?.sha256Hex() ?: ""
        val lastCommittedSha = runCatching { File(RootPaths.DOLBY_COMMIT_SHA_FILE).readText().trim() }.getOrDefault("")
        val lastCommitBootId = runCatching { File(RootPaths.DOLBY_COMMIT_BOOT_ID_FILE).readText().trim() }.getOrDefault("")
        val currentBootId = readBootId()
        val committedThisBoot = currentBootId.isNotEmpty() && lastCommitBootId == currentBootId
        val overlayActive = File(RootPaths.DOLBY_PAYLOAD_FILE).isFile &&
            !File(RootPaths.COMPANION_DIR, "disable").exists()
        val conflict = overlayActive &&
            !committedThisBoot &&
            lastCommittedSha.isNotEmpty() &&
            activeSha.isNotEmpty() &&
            activeSha != lastCommittedSha

        val dmsPid = findDolbyDmsPid()
        val mountInfoPath = if (dmsPid != null) "/proc/$dmsPid/mountinfo" else "/proc/1/mountinfo"
        val mountLines = runCatching { File(mountInfoPath).readLines() }
            .getOrElse { runCatching { File("/proc/1/mountinfo").readLines() }.getOrDefault(emptyList()) }

        for (line in mountLines) {
            val parts = line.split(" ")
            if (parts.size < 5) continue
            val mountPoint = parts[4]
            if (mountPoint == activeXmlPath) {
                val rootField = parts[3]
                val modId = extractModuleIdFromPath(rootField)
                val srcType = if (modId == RootPaths.COMPANION_MODULE_ID) {
                    ConfigSourceType.NLSOUND_OVERLAY
                } else {
                    ConfigSourceType.BIND_MOUNT
                }
                return ExternalModInfo(srcType, modId, rootField, activeSha, oemSha, conflict, lastCommittedSha)
            }
            if (activeXmlPath.startsWith("$mountPoint/") && line.contains(" - overlay ")) {
                val modMatch = findModuleBySha256(activeSha)
                val modId = modMatch?.first ?: "overlayfs"
                val srcType = if (modId == RootPaths.COMPANION_MODULE_ID) {
                    ConfigSourceType.NLSOUND_OVERLAY
                } else {
                    ConfigSourceType.OVERLAYFS
                }
                return ExternalModInfo(srcType, modId, modMatch?.second ?: mountPoint, activeSha, oemSha, conflict, lastCommittedSha)
            }
        }

        val devMismatch = runCatching {
            val parent = activeFile.parentFile ?: return@runCatching false
            Os.stat(activeXmlPath).st_dev != Os.stat(parent.absolutePath).st_dev
        }.getOrDefault(false)

        val modMatch = if (activeSha.isNotEmpty()) findModuleBySha256(activeSha) else null
        if (modMatch != null) {
            val srcType = if (modMatch.first == RootPaths.COMPANION_MODULE_ID) {
                ConfigSourceType.NLSOUND_OVERLAY
            } else {
                ConfigSourceType.NOMOUNT_OR_HIDDEN
            }
            return ExternalModInfo(srcType, modMatch.first, modMatch.second, activeSha, oemSha, conflict, lastCommittedSha)
        }
        if (devMismatch || (oemSha.isNotEmpty() && activeSha.isNotEmpty() && oemSha != activeSha)) {
            return ExternalModInfo(ConfigSourceType.NOMOUNT_OR_HIDDEN, "unknown_mod", activeXmlPath, activeSha, oemSha, conflict, lastCommittedSha)
        }

        return ExternalModInfo(ConfigSourceType.OEM_STOCK, "", activeXmlPath, activeSha, oemSha, conflict, lastCommittedSha)
    }

    /**
     * Reads true pristine OEM stock bytes for [activeXmlPath]:
     * 1. Inspects `/proc/1/mountinfo` (fallback `/proc/mounts`) to check if the target file or any
     *    ancestor mount is shadowed by an active `overlay`, `tmpfs`, or module `bind` mount.
     * 2. If unshadowed, reads the live file directly (zero mount overhead).
     * 3. If shadowed:
     *    a) Checks Magisk's untouched mirror (`/debug_ramdisk/.magisk/mirror`, `/sbin/.magisk/mirror`) if available.
     *    b) If the partition root itself is NOT shadowed by `overlay`/`tmpfs`, uses a fast non-recursive
     *       `mount -o bind,ro "$partition" "$peekDir"` to bypass child sub-mounts (e.g. `/vendor/etc`).
     *    c) Otherwise resolves the raw block device (`/dev/block/mapper/<part><slot>`, `/dev/block/by-name/<part><slot>`),
     *       mounts a temporary read-only mirror, copies the pristine file, and immediately unmounts.
     */
    fun readTrueOemStockBytes(activeXmlPath: String): ByteArray? {
        val cleanPath = activeXmlPath.replace(Regex("/+"), "/")
        val (partName, relPath) = com.nlsound.core.audio.AudioPatchFunctions.splitPartitionPath(cleanPath)
        if (partName.isEmpty() || relPath.isEmpty()) return null
        val partition = "/$partName"

        val mountLines = runCatching {
            val mi = File("/proc/1/mountinfo")
            if (mi.canRead()) mi.readLines() else File("/proc/mounts").readLines()
        }.getOrDefault(emptyList())

        var pathShadowed = false
        var rootShadowed = false
        for (line in mountLines) {
            val isMountInfo = line.contains(" - ")
            val mountPoint: String
            val fsType: String
            val rootOrDev: String
            if (isMountInfo) {
                val beforeSep = line.substringBefore(" - ")
                val afterSep = line.substringAfter(" - ")
                val preParts = beforeSep.split(' ')
                val postParts = afterSep.split(' ')
                if (preParts.size < 5 || postParts.isEmpty()) continue
                rootOrDev = preParts[3]
                mountPoint = preParts[4]
                fsType = postParts[0]
            } else {
                val parts = line.split(' ')
                if (parts.size < 3) continue
                rootOrDev = parts[0]
                mountPoint = parts[1]
                fsType = parts[2]
            }

            val isOverlayOrShadow = fsType == "overlay" ||
                fsType == "tmpfs" ||
                rootOrDev.contains("/adb/modules/") ||
                rootOrDev.contains("mountify", ignoreCase = true) ||
                rootOrDev.contains("magisk", ignoreCase = true)

            if (!isOverlayOrShadow) continue
            if (mountPoint == cleanPath || cleanPath.startsWith("$mountPoint/")) {
                pathShadowed = true
                if (mountPoint == partition) {
                    rootShadowed = true
                }
            }
        }

        // Fast path: no active overlay/bind shadow on this target
        if (!pathShadowed) {
            val direct = runCatching { File(cleanPath).takeIf { it.isFile }?.readBytes() }.getOrNull()
            if (direct != null && direct.isNotEmpty()) return direct
        }

        // Fallback 1: Magisk mirror (if present and readable)
        for (mirrorBase in listOf("/debug_ramdisk/.magisk/mirror", "/sbin/.magisk/mirror")) {
            val mirrorFile = File("$mirrorBase$cleanPath")
            if (mirrorFile.isFile) {
                val bytes = runCatching { mirrorFile.readBytes() }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) return bytes
            }
        }

        val peekDir = "/data/local/tmp/.nlsound_oem_peek_${Process.myPid()}_${oemPeekCounter.incrementAndGet()}"
        val slot = getSystemProperty("ro.boot.slot_suffix").trim()

        // Fallback 2: non-recursive `mount -o bind,ro` when the partition root itself isn't overlayed
        if (!rootShadowed) {
            val viaBind = runCatching {
                val script = """
                    mkdir -p "$peekDir" 2>/dev/null || exit 1
                    if mount -o bind,ro "$partition" "$peekDir" 2>/dev/null; then
                        cat "$peekDir/$relPath" 2>/dev/null
                        rc=${'$'}?
                        umount "$peekDir" 2>/dev/null
                        rmdir "$peekDir" 2>/dev/null
                        exit ${'$'}rc
                    else
                        rmdir "$peekDir" 2>/dev/null
                        exit 1
                    fi
                """.trimIndent()
                val proc = ProcessBuilder("sh", "-c", script).start()
                val bytes = proc.inputStream.readBytes()
                val code = proc.waitFor()
                if (code == 0 && bytes.isNotEmpty()) bytes else null
            }.getOrNull()
            if (viaBind != null) return viaBind
        }

        // Fallback 3: temporary read-only mount of the underlying raw block device
        val blockCandidates = buildList {
            if (slot.isNotEmpty()) {
                add("/dev/block/mapper/$partName$slot")
                add("/dev/block/by-name/$partName$slot")
            }
            add("/dev/block/mapper/$partName")
            add("/dev/block/by-name/$partName")
            if (partName == "system") {
                if (slot.isNotEmpty()) {
                    add("/dev/block/mapper/system_root$slot")
                    add("/dev/block/by-name/system_root$slot")
                }
                add("/dev/block/mapper/system_root")
            }
        }
        val relVariants = if (partName == "system") listOf("system/$relPath", relPath) else listOf(relPath)

        for (blk in blockCandidates) {
            if (!File(blk).exists()) continue
            val viaBlock = runCatching {
                val catAttempts = relVariants.joinToString(" || ") { rv ->
                    "[ -f \"$peekDir/$rv\" ] && cat \"$peekDir/$rv\" 2>/dev/null"
                }
                val script = """
                    mkdir -p "$peekDir" 2>/dev/null || exit 1
                    if mount -o ro ${shellQuote(blk)} "$peekDir" 2>/dev/null; then
                        ( $catAttempts )
                        rc=${'$'}?
                        umount "$peekDir" 2>/dev/null
                        rmdir "$peekDir" 2>/dev/null
                        exit ${'$'}rc
                    else
                        rmdir "$peekDir" 2>/dev/null
                        exit 1
                    fi
                """.trimIndent()
                val proc = ProcessBuilder("sh", "-c", script).start()
                val bytes = proc.inputStream.readBytes()
                val code = proc.waitFor()
                if (code == 0 && bytes.isNotEmpty()) bytes else null
            }.getOrNull()
            if (viaBlock != null) return viaBlock
        }

        return null
    }

    private fun findModuleBySha256(targetSha: String): Pair<String, String>? {
        val root = File(RootPaths.MODULES_ROOT)
        if (!root.isDirectory) return null
        val modules = root.listFiles()?.filter { it.isDirectory && !File(it, "disable").exists() }.orEmpty()
        for (mod in modules) {
            val xmls = mod.walkTopDown().maxDepth(6).filter {
                it.isFile && it.name.endsWith(".xml", ignoreCase = true) &&
                    (it.name.contains("dax", true) || it.name.contains("dolby", true))
            }
            for (f in xmls) {
                val sha = runCatching { f.readBytes().sha256Hex() }.getOrNull() ?: continue
                if (sha == targetSha) return mod.name to f.absolutePath
            }
        }
        return null
    }

    private fun findDolbyDmsPid(): Int? {
        val procDir = File("/proc")
        val pids = procDir.listFiles()?.filter { it.isDirectory && it.name.all(Char::isDigit) }.orEmpty()
        for (p in pids) {
            val cmd = runCatching { File(p, "cmdline").readText() }.getOrDefault("")
            if (cmd.contains("dolby") && cmd.contains("dms")) return p.name.toIntOrNull()
        }
        return null
    }

    private fun extractModuleIdFromPath(path: String): String {
        val marker = RootPaths.MODULES_PATH_MARKER
        val idx = path.indexOf(marker)
        if (idx < 0) return "unknown"
        return path.substring(idx + marker.length).substringBefore("/")
    }

    private fun detectHalService(): String {
        val hidl = runShell("lshal 2>/dev/null | grep -iE 'dolby.*dms' | head -n 1").trim()
        if (hidl.isNotEmpty()) {
            val token = hidl.split(Regex("\\s+")).firstOrNull { it.contains("::") } ?: hidl
            return "HIDL: $token"
        }
        val aidl = runShell("service list 2>/dev/null | grep -iE 'dolby.*dms' | head -n 1").trim()
        if (aidl.isNotEmpty()) return "AIDL: $aidl"
        return ""
    }

    private fun findActiveDaxXml(): String? {
        for (dirPath in dolbyXmlSearchDirs()) {
            val dir = File(dirPath)
            if (!dir.isDirectory) continue
            val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".xml", ignoreCase = true) }.orEmpty()
            val match = files.firstOrNull {
                val n = it.name.lowercase()
                n.contains("dax") && n.contains("default") && !n.contains("spatializer")
            } ?: files.firstOrNull { it.name.equals("dax-default.xml", ignoreCase = true) }
            if (match != null) return match.absolutePath
        }
        return null
    }

    private fun findSpatializerXml(): String? {
        for (dirPath in dolbyXmlSearchDirs()) {
            val dir = File(dirPath)
            if (!dir.isDirectory) continue
            val match = dir.listFiles()?.firstOrNull {
                it.isFile && it.name.lowercase().contains("spatializer") && it.name.endsWith(".xml", true)
            }
            if (match != null) return match.absolutePath
        }
        return null
    }

    private data class SqliteMeta(
        val signatureMd5: String,
        val profileId: Int,
        val dapEnabled: Boolean,
        val xmlVersion: String = "",
        val activeTuningsByPort: Map<String, String> = emptyMap(),
    )

    private fun readSqliteMetadata(dbFile: File): SqliteMeta {
        if (!dbFile.exists()) return SqliteMeta("", -1, false)
        return runCatching {
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            db.use {
                val map = mutableMapOf<String, String>()
                it.rawQuery("SELECT key, value FROM configuration", null).use { c ->
                    while (c.moveToNext()) map[c.getString(0)] = c.getString(1) ?: ""
                }
                val deviceToTuning = mutableMapOf<Pair<String, String>, String>()
                runCatching {
                    it.rawQuery("SELECT port, device, tuning FROM device_tunings", null).use { c ->
                        while (c.moveToNext()) {
                            val port = c.getString(0) ?: continue
                            val device = c.getString(1) ?: continue
                            val tuning = c.getString(2) ?: continue
                            deviceToTuning[port.lowercase() to device.lowercase()] = tuning
                        }
                    }
                }
                val activeByPort = linkedMapOf<String, String>()
                for (port in listOf("internal_speaker", "headphone", "bluetooth", "usb", "hdmi", "miracast")) {
                    val activeDevId = map[port]?.trim().orEmpty()
                    if (activeDevId.isEmpty()) continue
                    val resolved = deviceToTuning[port to activeDevId.lowercase()]
                        ?: deviceToTuning.entries.firstOrNull { (k, _) -> k.second == activeDevId.lowercase() }?.value
                        ?: activeDevId
                    activeByPort[port] = resolved
                }
                SqliteMeta(
                    signatureMd5 = map["signature"].orEmpty(),
                    profileId = map["Profile"]?.toIntOrNull() ?: -1,
                    dapEnabled = map["State"].equals("true", ignoreCase = true) || map["State"] == "1",
                    xmlVersion = map["version"].orEmpty(),
                    activeTuningsByPort = activeByPort,
                )
            }
        }.getOrDefault(SqliteMeta("", -1, false))
    }

    private fun formatDapCoreVersion(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val m = Regex("^(DAP\\d+)v([A-Za-z])(.*)$").find(s)
        if (m != null) return "${m.groupValues[1]} ${m.groupValues[2]}${m.groupValues[3]}".trim()
        val mNum = Regex("^(DAP\\d+)v(\\d.*)$").find(s)
        if (mNum != null) return "${mNum.groupValues[1]} v${mNum.groupValues[2]}".trim()
        return s
    }

    private fun readXmlHeaderVersions(xmlPath: String): Pair<String, String> {
        if (xmlPath.isBlank()) return "" to ""
        return runCatching {
            val file = File(xmlPath)
            if (!file.isFile) return "" to ""
            val buf = ByteArray(4096)
            val n = file.inputStream().use { it.read(buf) }
            if (n <= 0) return "" to ""
            val head = String(buf, 0, n, Charsets.UTF_8)
            fun parseTag(tag: String): String {
                val attrs = Regex("<$tag\\b([^>]*)>").find(head)?.groupValues?.get(1) ?: return ""
                val maj = Regex("major\\s*=\\s*\"([^\"]+)\"").find(attrs)?.groupValues?.get(1) ?: return ""
                val min = Regex("minor\\s*=\\s*\"([^\"]+)\"").find(attrs)?.groupValues?.get(1) ?: "0"
                val mnt = Regex("maintenance\\s*=\\s*\"([^\"]+)\"").find(attrs)?.groupValues?.get(1) ?: "0"
                return "$maj.$min.$mnt"
            }
            parseTag("format_version") to parseTag("tool_version")
        }.getOrDefault("" to "")
    }

    private data class LoadedDolbyLibs(val paths: Set<String>, val samplePid: Int?)

    private fun findLoadedDolbyLibraries(): LoadedDolbyLibs {
        return runCatching {
            val loadedLibs = linkedSetOf<String>()
            val pids = File("/proc").listFiles()?.filter { it.isDirectory && it.name.all(Char::isDigit) }.orEmpty()
            var targetMountPid: Int? = null
            for (p in pids) {
                val cmd = runCatching { File(p, "cmdline").readText() }.getOrDefault("")
                if (!cmd.contains("audio") && !cmd.contains("dolby")) continue
                val lines = runCatching { File(p, "maps").readLines() }.getOrDefault(emptyList())
                for (line in lines) {
                    val idx = line.indexOf('/')
                    if (idx < 0) continue
                    val path = line.substring(idx).trim()
                    val name = path.substringAfterLast('/')
                    if ((name.startsWith("libswdap") || name.startsWith("libdlbdsservice")) && name.endsWith(".so")) {
                        loadedLibs += path
                        if (targetMountPid == null) targetMountPid = p.name.toIntOrNull()
                    }
                }
            }
            LoadedDolbyLibs(loadedLibs, targetMountPid)
        }.getOrDefault(LoadedDolbyLibs(emptySet(), null))
    }

    private fun extractDapCoreVersionFromLoadedLib(loaded: LoadedDolbyLibs): String {
        val swdapPath = loaded.paths.firstOrNull { it.substringAfterLast('/').startsWith("libswdap") } ?: return ""
        return runCatching {
            val latin = String(File(swdapPath).readBytes(), Charsets.ISO_8859_1)
            val prefix = when {
                latin.contains("DAP3v\u0000") -> "DAP3v"
                latin.contains("DAP2v\u0000") -> "DAP2v"
                else -> "DAP2v"
            }
            Regex("\u0000(MOBILE v\\d+\\.\\d+(?:\\.\\d+)?)\u0000").find(latin)?.let {
                return "$prefix${it.groupValues[1]}"
            }
            Regex("\u0000(DAP\\d+v[A-Za-z0-9._ -]{2,20})\u0000").find(latin)?.groupValues?.get(1)?.trim().orEmpty()
        }.getOrDefault("")
    }

    private fun detectCustomDolbyBinaryMod(loaded: LoadedDolbyLibs): String {
        return runCatching {
            val loadedLibs = loaded.paths
            if (loadedLibs.isEmpty()) return ""
            val mountLines = runCatching {
                File(if (loaded.samplePid != null) "/proc/${loaded.samplePid}/mountinfo" else "/proc/1/mountinfo").readLines()
            }.getOrDefault(emptyList())
            for (libPath in loadedLibs) {
                for (ml in mountLines) {
                    val parts = ml.split(" ")
                    if (parts.size < 5) continue
                    if (parts[4] == libPath) {
                        val modId = extractModuleIdFromPath(parts[3])
                        if (modId != "unknown" && modId != RootPaths.COMPANION_MODULE_ID) return modId
                    }
                }
            }
            val modules = File(RootPaths.MODULES_ROOT).listFiles()
                ?.filter { it.isDirectory && it.name != RootPaths.COMPANION_MODULE_ID && !File(it, "disable").exists() }
                .orEmpty()
            for (libPath in loadedLibs) {
                val activeFile = File(libPath)
                if (!activeFile.isFile) continue
                val activeLen = activeFile.length()
                val activeName = activeFile.name
                var activeSha: String? = null
                for (mod in modules) {
                    val candidates = mod.walkTopDown().maxDepth(6).filter {
                        it.isFile && it.name == activeName && it.length() == activeLen
                    }
                    for (cand in candidates) {
                        if (activeSha == null) activeSha = runCatching { activeFile.readBytes().sha256Hex() }.getOrNull()
                        val candSha = runCatching { cand.readBytes().sha256Hex() }.getOrNull()
                        if (activeSha != null && activeSha == candSha) return mod.name
                    }
                }
            }
            ""
        }.getOrDefault("")
    }

    // --- Integrity Guard UID-0 Probe ---

    fun collectIntegrityProbe(
        targetPaths: List<String>,
        managedPropKeys: List<String>,
        checkOemStock: Boolean,
    ): IntegrityProbeSnapshot {
        val currentBootId = readBootId()
        val currentRomFp = getSystemProperty("ro.build.fingerprint")
        val bootAlert = runCatching { File(RootPaths.INTEGRITY_BOOT_ALERT_FILE).readText().trim() }.getOrDefault("")

        val scannedModules = scanActiveModules(
            includeAml = true,
            includeResourceManager = true,
        )
        val activeModuleDirs = scannedModules.map { it.dir }
        val activeModules = scannedModules.map { mod ->
            val modProps = LinkedHashMap<String, String>()
            val propFile = File(mod.dir, "system.prop")
            if (propFile.isFile) {
                runCatching {
                    propFile.readLines().forEach { raw ->
                        val line = raw.trim()
                        if (line.isEmpty() || line.startsWith("#")) return@forEach
                        val eq = line.indexOf('=')
                        if (eq <= 0) return@forEach
                        val k = line.substring(0, eq).trim()
                        val v = line.substring(eq + 1).trim()
                        if (k.isNotEmpty()) modProps[k] = v
                    }
                }
            }
            IntegrityModuleSummary(
                moduleId = mod.moduleId,
                name = mod.name,
                isLegacyNlsound = mod.isLegacyNlsound,
                isStandaloneDaxTune = mod.isStandaloneDaxTune,
                isAml = mod.isAml,
                touchesAudioFiles = mod.touchesAudioFiles,
                overriddenPropKeys = modProps,
            )
        }
        val nameById = activeModules.associate { it.moduleId to it.name }

        val mountLines = runCatching { File("/proc/1/mountinfo").readLines() }.getOrDefault(emptyList())
        val attributions = LinkedHashMap<String, TargetAttributionInfo>()

        for (targetPath in targetPaths) {
            val file = File(targetPath)
            val liveBytes = runCatching { if (file.isFile) file.readBytes() else null }.getOrNull()
            val liveSha = liveBytes?.sha256Hex().orEmpty()
            val oemSha = if (checkOemStock) {
                readTrueOemStockBytes(targetPath)?.sha256Hex().orEmpty()
            } else {
                ""
            }

            var sourceType = "OEM_STOCK"
            var culpritId = ""

            for (line in mountLines) {
                val parts = line.split(" ")
                if (parts.size < 5) continue
                val mountPoint = parts[4]
                if (mountPoint == targetPath) {
                    val modId = extractModuleIdFromPath(parts[3])
                    sourceType = if (modId == RootPaths.COMPANION_MODULE_ID) "NLSOUND_OVERLAY" else "BIND_MOUNT"
                    culpritId = if (modId == "unknown") "" else modId
                    break
                }
                if (targetPath.startsWith("$mountPoint/") && line.contains(" - overlay ")) {
                    sourceType = "OVERLAYFS"
                    if (liveSha.isNotEmpty()) {
                        culpritId = findAnyModuleMatchingFileSha(activeModuleDirs, file.name, liveSha) ?: ""
                    }
                    break
                }
            }

            if (culpritId.isEmpty() && liveSha.isNotEmpty()) {
                val matched = findAnyModuleMatchingFileSha(activeModuleDirs, file.name, liveSha)
                if (matched != null) {
                    culpritId = matched
                    if (sourceType == "OEM_STOCK") sourceType = "MODULE_OVERLAY"
                }
            }

            attributions[targetPath] = TargetAttributionInfo(
                targetPath = targetPath,
                liveSha256 = liveSha,
                oemStockSha256 = oemSha,
                sourceType = sourceType,
                culpritModuleId = culpritId,
                culpritModuleName = nameById[culpritId].orEmpty(),
            )
        }

        val liveProps = LinkedHashMap<String, String>()
        for (key in managedPropKeys) {
            liveProps[key] = getSystemProperty(key)
        }

        return IntegrityProbeSnapshot(
            currentBootId = currentBootId,
            currentRomFingerprint = currentRomFp,
            activeModules = activeModules,
            targetAttributions = attributions,
            liveProps = liveProps,
            bootAlertSummary = bootAlert,
        )
    }

    private fun findAnyModuleMatchingFileSha(
        moduleDirs: List<File>,
        fileName: String,
        targetSha: String,
    ): String? {
        for (mod in moduleDirs) {
            val match = mod.walkTopDown().maxDepth(6).firstOrNull { f ->
                f.isFile && f.name == fileName &&
                    runCatching { f.readBytes().sha256Hex() == targetSha }.getOrDefault(false)
            }
            if (match != null) return mod.name
        }
        return null
    }

    private fun readBootId(): String =
        runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }.getOrDefault("")

    private fun getSystemProperty(key: String): String =
        runShell("getprop ${shellQuote(key)}").trim()

    fun makeWorldReadableInAppDir(file: File) {
        runCatching {
            file.parentFile?.let { parent ->
                val st = Os.stat(parent.absolutePath)
                Os.chown(file.absolutePath, st.st_uid, st.st_gid)
            }
        }
        runCatching { Os.chmod(file.absolutePath, 0b110100100) } // 0644
    }

    /**
     * Verifies an `.acdb` calibration container inside an isolated `libacdb_probe.so --verify`
     * child process (structural C bounds checks + vendor `libar-acdb.so` `acdb_init`/`acdb_ioctl`
     * validation on AudioReach devices), protecting [NLSoundRootService] from any vendor library crash.
     */
    fun verifyAcdbContainer(
        acdbProbeBinaryPath: String?,
        targetAcdbPath: String,
        structuralOnly: Boolean = false,
        requireVendorLib: Boolean = false,
    ): com.nlsound.core.audio.acdb.AcdbVerificationReport {
        val targetFile = File(targetAcdbPath)
        if (!targetFile.isFile) {
            return com.nlsound.core.audio.acdb.AcdbVerificationReport(
                ok = false,
                error = "ACDB file does not exist: $targetAcdbPath",
            )
        }

        val probeFile = acdbProbeBinaryPath?.takeIf { it.isNotBlank() }?.let(::File)
        if (probeFile != null && probeFile.isFile) {
            val cmd = mutableListOf(probeFile.absolutePath, "--verify", targetFile.absolutePath)
            if (structuralOnly) cmd += "--structural-only"
            if (requireVendorLib) cmd += "--require-vendor"

            val execResult = runCatching {
                val proc = ProcessBuilder(cmd).redirectErrorStream(false).start()
                val outBuf = StringBuilder()
                val outThread = Thread {
                    val _ = runCatching {
                        proc.inputStream.bufferedReader().use { reader ->
                            val chunk = CharArray(8192)
                            while (true) {
                                val n = reader.read(chunk)
                                if (n < 0) break
                                outBuf.append(chunk, 0, n)
                            }
                        }
                    }
                }.apply { isDaemon = true; start() }
                val errThread = Thread {
                    val _ = runCatching {
                        proc.errorStream.use { stream ->
                            val buf = ByteArray(4096)
                            while (stream.read(buf) >= 0) {
                                // Drain stderr
                            }
                        }
                    }
                }.apply { isDaemon = true; start() }

                val finished = proc.waitFor(12L, TimeUnit.SECONDS)
                if (!finished) {
                    proc.destroyForcibly()
                    outThread.join(500)
                    errThread.join(500)
                    null
                } else {
                    outThread.join(1500)
                    errThread.join(500)
                    ProcessCaptureResult(proc.exitValue(), outBuf.toString())
                }
            }

            if (execResult.isFailure) {
                if (requireVendorLib) {
                    return com.nlsound.core.audio.acdb.AcdbVerificationReport(
                        ok = false,
                        engine = probeFile.name,
                        error = "acdb_probe failed to launch: ${execResult.exceptionOrNull()?.message ?: "exec error"}",
                    )
                }
                // Fall back to pure-Kotlin verifier when native binary cannot exec (e.g. noexec mount / ABI mismatch)
            } else {
                val captured = execResult.getOrNull()
                    ?: return com.nlsound.core.audio.acdb.AcdbVerificationReport(
                        ok = false,
                        engine = probeFile.name,
                        error = "acdb_probe timed out after 12s",
                    )

                val parsed = com.nlsound.core.audio.acdb.AcdbPureKotlinVerifier.parseNativeProbeJson(captured.stdout)
                if (parsed != null) {
                    return parsed
                }
                if (requireVendorLib) {
                    return com.nlsound.core.audio.acdb.AcdbVerificationReport(
                        ok = false,
                        engine = probeFile.name,
                        error = "acdb_probe exited with code ${captured.exitCode} without valid JSON report",
                    )
                }
                // Fall back to pure-Kotlin verifier if native binary crashed on startup/linker without JSON output
            }
        }

        return runCatching {
            val bytes = targetFile.readBytes()
            val base = com.nlsound.core.audio.acdb.AcdbPureKotlinVerifier.verifyBytes(bytes, targetAcdbPath)
            if (requireVendorLib && base.generation == com.nlsound.core.audio.acdb.AcdbGeneration.AUDIO_REACH.name) {
                base.copy(ok = false, error = "Native acdb_probe binary unavailable for vendor libar-acdb.so check")
            } else {
                base
            }
        }.getOrElse { err ->
            com.nlsound.core.audio.acdb.AcdbVerificationReport(
                ok = false,
                error = err.message ?: "Failed to read ACDB file for verification",
            )
        }
    }

    fun runShell(cmd: String): String {
        return runCatching {
            val proc = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor(10, TimeUnit.SECONDS)
            out
        }.getOrDefault("")
    }
}
