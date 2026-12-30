package com.nlsound.core.root

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Build
import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.ActiveConfigGraphResolver
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AmpVendor
import com.nlsound.core.audio.AudioCapabilityExtractor
import com.nlsound.core.audio.AudioFlingerParser
import com.nlsound.core.audio.AudioFlingerReport
import com.nlsound.core.audio.AudioPatchFunctions
import com.nlsound.core.audio.AudioPathCategorizer
import com.nlsound.core.audio.BluetoothAudioStatus
import com.nlsound.core.audio.ChipInfo
import com.nlsound.core.audio.CodecVendor
import com.nlsound.core.audio.ConfigAlignmentCheck
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.DolbyDapProbeResult
import com.nlsound.core.audio.DolbySampleRateProbe
import com.nlsound.core.audio.EffectChainStatus
import com.nlsound.core.audio.HardwareNameFormatter
import com.nlsound.core.audio.RomFamily
import com.nlsound.core.audio.TinymixParser
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TweakComplianceAuditor
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.VolumeTruthAnalyzer
import com.nlsound.core.audio.sha256Hex
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.coroutines.resume

/**
 * Production UID-0 [RootBackend] powered by:
 * - [NLSoundRootClient] -> [NLSoundRootService] (pure-Kotlin hardware scan, direct binary file I/O,
 *   conflict detection, and 100% of Dolby Atmos DAX3 + live AudioEffect transport), and
 * - `libsu` [Shell] for system utilities (`tinymix`, `dumpsys`, `getprop`, `resetprop`, `pm`, `mount`).
 */
class RealRootBackend(
    private val context: Context,
) : RootBackend {

    private val client = NLSoundRootClient(context)
    private val configJson = Json { ignoreUnknownKeys = true }
    @Volatile
    private var cachedMountEnv: com.nlsound.core.audio.MountEnvironment? = null
    @Volatile
    private var cachedAlsaControlsCardId: Int = -1
    @Volatile
    private var cachedAlsaControlsAtMs: Long = 0L
    @Volatile
    private var cachedAlsaControls: List<AlsaControlInfo> = emptyList()

    override val tinymixPath: String by lazy { resolveTinymixBinary() }
    override val overridifyScannerPath: String by lazy {
        File(context.applicationInfo.nativeLibraryDir, "liboverridify_scan.so").absolutePath
    }
    private val pcmProbeBinaryPath: String by lazy {
        File(context.applicationInfo.nativeLibraryDir, "libalsa_pcm_probe.so").absolutePath
    }
    override val acdbProbePath: String by lazy {
        File(context.applicationInfo.nativeLibraryDir, "libacdb_probe.so").absolutePath
    }
    @Volatile
    private var lastDetectedCardId: Int = 0

    private fun resolveTinymixBinary(): String {
        val nativeLib = File(context.applicationInfo.nativeLibraryDir, "libtinymix_ext.so")
        if (nativeLib.isFile && nativeLib.canExecute()) return nativeLib.absolutePath
        val companion = File("${RootPaths.COMPANION_DIR}/bin/tinymix_ext")
        if (companion.isFile) return companion.absolutePath
        return "tinymix"
    }

    override suspend fun detectRootStatus(): RootStatus = withContext(Dispatchers.IO) {
        val cached = Shell.getCachedShell()
        if (cached != null && (!cached.isRoot || !cached.isAlive)) {
            val _ = runCatching { cached.close() }
        }

        val shell = withTimeoutOrNull(20_000L) {
            suspendCancellableCoroutine<Shell?> { cont ->
                try {
                    Shell.getShell(Shell.EXECUTOR) { resolved ->
                        if (cont.isActive) cont.resume(resolved)
                    }
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
        val hasRoot = if (shell != null && shell.isRoot) {
            true
        } else {
            // Close non-root or timed-out cached shell so a subsequent retry can request fresh root grant.
            val _ = runCatching { shell?.close() }
            val _ = runCatching { Shell.getCachedShell()?.let { if (!it.isRoot || !it.isAlive) it.close() } }
            false
        }
        if (!hasRoot) {
            return@withContext RootStatus(isRootGranted = false, managerType = RootManagerType.NONE)
        }

        val (mgrType, mgrVer) = withTimeoutOrNull(6_000L) { detectRootManager() }
            ?: (RootManagerType.SU_GENERIC to "")

        // Fast shell probe for companion module & watchdog (never blocks CHECKING_ROOT on RootService.bind()).
        val compDir = shellQuote(RootPaths.COMPANION_DIR)
        val watchdogPath = shellQuote(RootPaths.WATCHDOG_REPORT_FILE)
        val probeLines = withTimeoutOrNull(5_000L) {
            exec(
                "[ -f $compDir/module.prop ] && echo PROP=1 || echo PROP=0; " +
                    "[ -f $compDir/disable ] && echo DIS=1 || echo DIS=0; " +
                    "if [ -f $watchdogPath ]; then echo WD_START; cat $watchdogPath 2>/dev/null; echo WD_END; fi",
            ).stdout
        }.orEmpty()

        val compExists = probeLines.any { it.trim() == "PROP=1" }
        val compDisabled = probeLines.any { it.trim() == "DIS=1" }
        val wdStart = probeLines.indexOfFirst { it.trim() == "WD_START" }
        val wdEnd = probeLines.indexOfLast { it.trim() == "WD_END" }
        val watchdog = if (wdStart >= 0 && wdEnd > wdStart) {
            probeLines.subList(wdStart + 1, wdEnd).joinToString("\n").trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val mountEnv = withTimeoutOrNull(6_000L) {
            MountEnvironmentDetector.detect(this@RealRootBackend, mgrType, mgrVer)
        } ?: com.nlsound.core.audio.MountEnvironment(
            strategy = if (mgrType == RootManagerType.MAGISK) {
                com.nlsound.core.audio.MountStrategy.MAGISK_NATIVE
            } else {
                com.nlsound.core.audio.MountStrategy.BIND_FALLBACK
            },
        )
        cachedMountEnv = mountEnv

        RootStatus(
            isRootGranted = true,
            managerType = mgrType,
            managerVersion = mgrVer,
            companionModuleInstalled = compExists,
            companionModuleDisabled = compDisabled,
            watchdogTriggeredReason = watchdog,
            conflictingModules = emptyList(),
            mountEnv = mountEnv,
        )
    }

    override suspend fun detectConflictingModules(): List<ConflictingModuleInfo> =
        withTimeoutOrNull(14_000L) { client.detectConflictingModules() }.orEmpty()

    override suspend fun detectMountEnvironment(): com.nlsound.core.audio.MountEnvironment {
        cachedMountEnv?.let { return it }
        val (mgrType, mgrVer) = withTimeoutOrNull(6_000L) { detectRootManager() }
            ?: (RootManagerType.SU_GENERIC to "")
        val env = withTimeoutOrNull(6_000L) {
            MountEnvironmentDetector.detect(this@RealRootBackend, mgrType, mgrVer)
        } ?: com.nlsound.core.audio.MountEnvironment()
        cachedMountEnv = env
        return env
    }

    private suspend fun detectRootManager(): Pair<RootManagerType, String> {
        val probe = exec(
            "if v=\$(ksud -V 2>/dev/null || /data/adb/ksud -V 2>/dev/null); [ -n \"\$v\" ]; then echo \"KSU|\$v\"; " +
                "elif v=\$(apd -V 2>/dev/null || /data/adb/apd -V 2>/dev/null); [ -n \"\$v\" ]; then echo \"AP|\$v\"; " +
                "elif v=\$(magisk -v 2>/dev/null); [ -n \"\$v\" ]; then echo \"MAGISK|\$v\"; " +
                "else echo \"SU|\$(su -v 2>/dev/null)\"; fi",
        ).stdout.firstOrNull()?.trim().orEmpty()
        val kind = probe.substringBefore('|', "")
        val ver = probe.substringAfter('|', "").trim()
        return when (kind) {
            "KSU" -> RootManagerType.KERNELSU to ver
            "AP" -> RootManagerType.APATCH to ver
            "MAGISK" -> RootManagerType.MAGISK to ver
            else -> when {
                ver.contains("KernelSU", ignoreCase = true) -> RootManagerType.KERNELSU to ver
                ver.contains("APatch", ignoreCase = true) -> RootManagerType.APATCH to ver
                ver.contains("MAGISK", ignoreCase = true) -> RootManagerType.MAGISK to ver
                else -> RootManagerType.SU_GENERIC to ver
            }
        }
    }

    override suspend fun exec(command: String): ShellExecResult = withContext(Dispatchers.IO) {
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val res = Shell.cmd(command).to(out, err).exec()
        ShellExecResult(exitCode = res.code, stdout = out, stderr = err)
    }

    override suspend fun execLines(commands: List<String>): ShellExecResult = withContext(Dispatchers.IO) {
        if (commands.isEmpty()) return@withContext ShellExecResult(0, emptyList(), emptyList())
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val res = Shell.cmd(*commands.toTypedArray()).to(out, err).exec()
        ShellExecResult(exitCode = res.code, stdout = out, stderr = err)
    }

    override suspend fun getProp(key: String): String =
        exec("getprop ${shellQuote(key)}").stdout.firstOrNull()?.trim().orEmpty()

    override suspend fun setPersistProp(key: String, value: String): Boolean {
        val qk = shellQuote(key)
        val qv = shellQuote(value)
        val res = exec("resetprop -n $qk $qv 2>/dev/null || resetprop $qk $qv 2>/dev/null || setprop $qk $qv")
        return res.isSuccess
    }

    override suspend fun deleteProp(key: String): Boolean {
        val qk = shellQuote(key)
        return exec("resetprop --delete $qk 2>/dev/null || setprop $qk '' 2>/dev/null || true").isSuccess
    }

    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String) {
        exec(SelinuxContextHelper.buildCloneContextCommand(referencePath, targetPath))
    }

    override suspend fun disableConflictingModule(moduleId: String): Boolean =
        client.disableConflictingModule(moduleId)

    override suspend fun exists(path: String): Boolean = client.stat(path).first

    override suspend fun isDirectory(path: String): Boolean = client.stat(path).second

    override suspend fun mkdirs(path: String): Boolean = client.mkdirs(path)

    override suspend fun readBytes(path: String): ByteArray? = client.readBytes(path)

    override suspend fun writeBytes(path: String, bytes: ByteArray, mode: String): Boolean =
        client.writeBytes(path, bytes, mode)

    override suspend fun deleteRecursive(path: String): Boolean = client.deleteRecursive(path)

    override suspend fun listDir(path: String): List<String> = client.listDir(path)

    override suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean =
        client.saveSystemPropsAndRebuildMerged(systemProps)

    override suspend fun rebuildUnifiedPostFsData(): Boolean =
        client.rebuildUnifiedPostFsData()

    override suspend fun collectIntegrityProbe(
        targetPaths: List<String>,
        managedPropKeys: List<String>,
        checkOemStock: Boolean,
    ): IntegrityProbeSnapshot =
        client.collectIntegrityProbe(targetPaths, managedPropKeys, checkOemStock)
            .getOrDefault(IntegrityProbeSnapshot())

    override suspend fun readTrueOemStockBytes(systemPath: String): ByteArray? =
        client.readTrueOemStockBytes(systemPath)

    // --- Dynamic Hardware Scanning (100% Pure Kotlin + Real Live Capabilities, Zero Codenames) ---

    override suspend fun scanHardwareProfile(
        remoteAcdbArchiveName: String?,
        allowColdPropScan: Boolean,
    ): DeviceHardwareProfile =
        withContext(Dispatchers.IO) {
            // Run independent root discovery calls in parallel instead of serially.
            val (scanPayload, liveProps, installedEffectsDeferred, existingOriginalsDeferred) = coroutineScope {
                val scanDeferred = async {
                    client.scanHardwareFiles(pcmProbeBinaryPath).getOrDefault(PureRootHardwareScanPayload())
                }
                val propsDeferred = async { readAllLiveProps() }
                val effectsDeferred = async { detectInstalledEffectPackages() }
                val originalsDeferred = async {
                    runCatching { listDir(RootPaths.ORIGINALS_DIR).toSet() }.getOrDefault(emptySet())
                }
                ScanInitQuad(scanDeferred.await(), propsDeferred.await(), effectsDeferred, originalsDeferred)
            }

            fun prop(key: String): String = liveProps[key].orEmpty()

            val boardPlatform = prop("ro.board.platform").ifBlank { getProp("ro.board.platform") }
            val hardwareProp = prop("ro.hardware").ifBlank { getProp("ro.hardware") }
            val brand = Build.BRAND.orEmpty()
            val manufacturer = Build.MANUFACTURER.orEmpty()
            val model = Build.MODEL.orEmpty()
            val device = Build.DEVICE.orEmpty()
            val product = Build.PRODUCT.orEmpty()
            val codenameAliases = listOf(
                prop("ro.product.vendor.device"),
                prop("ro.product.odm.device"),
                prop("ro.product.device"),
                prop("ro.product.system.device"),
                prop("ro.build.product"),
                prop("ro.product.vendor.name"),
                prop("ro.product.odm.name"),
                prop("ro.product.name"),
                product,
            )
                .map { it.trim() }
                .filter {
                    it.isNotEmpty() &&
                        !it.equals(device, ignoreCase = true) &&
                        !it.equals("unknown", ignoreCase = true) &&
                        !it.equals("generic", ignoreCase = true) &&
                        !it.equals("aosp", ignoreCase = true)
                }
                .distinct()
            val romFingerprint = Build.DISPLAY.orEmpty().ifBlank { Build.FINGERPRINT.orEmpty() }
            val miuiVersion = prop("ro.miui.ui.version.name")
            val oplusRom = prop("ro.build.version.oplusrom")
            val mediaVolStepsProp = prop("ro.config.media_vol_steps").toIntOrNull()

            val marketNameCandidates = listOf(
                prop("ro.product.marketname"),
                prop("ro.product.vendor.marketname"),
                prop("ro.product.odm.marketname"),
                prop("ro.product.system.marketname"),
                prop("ro.product.model.marketname"),
                prop("ro.vendor.oplus.market.name"),
                prop("ro.oppo.market.name"),
                prop("ro.vivo.market.name"),
                prop("ro.config.marketing_name"),
                prop("persist.sys.device_name"),
            )
            val resolvedMarketName = HardwareNameFormatter.resolveDeviceDisplayName(
                marketNameCandidates = marketNameCandidates,
                manufacturer = manufacturer,
                brand = brand,
                model = model,
            )

            val rawInventory = AudioPathCategorizer.categorize(
                paths = scanPayload.discoveredPaths,
                deviceCodename = device,
                substreamsSysfs = scanPayload.substreamsSysfs,
                highPerfSysfs = scanPayload.highPerfSysfs,
            )

            val cardId = scanPayload.soundCards.firstOrNull()?.substringBefore(' ')?.trim()?.ifEmpty { "0" } ?: "0"
            lastDetectedCardId = cardId.toIntOrNull() ?: 0
            val alsaControls = scanPayload.kernelAlsaControls.ifEmpty { readLiveAlsaControls() }
            if (alsaControls.isNotEmpty()) {
                cachedAlsaControlsCardId = lastDetectedCardId
                cachedAlsaControlsAtMs = System.currentTimeMillis()
                cachedAlsaControls = alsaControls
            }

            // Local batch text cache so hardware scan avoids 50-150+ serial MSG_FILE_READ round-trips.
            val textCache = HashMap<String, String>()
            suspend fun prefetchTexts(paths: Collection<String>) {
                val missing = paths.filter { it.isNotEmpty() && !textCache.containsKey(it) }.distinct()
                if (missing.isEmpty()) return
                val fetched = client.readTextsBatch(missing)
                if (fetched.isNotEmpty()) textCache.putAll(fetched)
            }
            suspend fun readTextCached(path: String): String? {
                textCache[path]?.let { return it }
                return readText(path)?.also { textCache[path] = it }
            }

            // Build Active Config Graph: pre-read audio policy root & recursive xi:include targets.
            // QTI PAL (`libar-pal.so`) and AOSP vendor SKU audio configs prioritize `ro.boot.product.vendor.sku`
            // (and `ro.vendor.qti.soc_name`) over `ro.boot.hardware.sku` (which on Motorola/OEMs is often the model code)
            // and `ro.board.platform` (which can be a parent SoC family, e.g. `canoe` vs `alor`).
            val vendorSku = prop("ro.boot.product.vendor.sku")
            val qtiSocName = prop("ro.vendor.qti.soc_name")
            val skuHint = prop("ro.boot.hardware.sku")
            val vendorSkuCandidates = listOf(vendorSku, qtiSocName, skuHint)
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .distinct()
            val existingPaths = scanPayload.discoveredPaths.toMutableSet()
            val policyXmlByPath = LinkedHashMap<String, String>()
            val policySeeds = buildList {
                scanPayload.audioPolicyConfigSource?.let(::add)
                addAll(rawInventory.audioPolicies)
            }.distinct()
            val includeSearchDirs = buildList {
                add("/odm/etc")
                add("/my_product/etc")
                vendorSkuCandidates.forEach { add("/vendor/etc/audio/sku_$it") }
                if (boardPlatform.isNotBlank()) add("/vendor/etc/audio/sku_${boardPlatform.lowercase()}")
                add("/vendor/etc")
                add("/system/etc")
            }.distinct()
            var currentLevel = policySeeds.distinct()
            val visitedPolicies = HashSet<String>()
            var depth = 0
            while (currentLevel.isNotEmpty() && depth <= 4) {
                val unvisited = currentLevel.filter { visitedPolicies.add(it) }
                if (unvisited.isEmpty()) break
                prefetchTexts(unvisited)
                val nextLevel = LinkedHashSet<String>()
                for (p in unvisited) {
                    val txt = textCache[p] ?: continue
                    existingPaths += p
                    policyXmlByPath[p] = txt
                    for (href in ActiveConfigGraphResolver.extractXiIncludes(txt)) {
                        val parentDir = p.substringBeforeLast('/', "")
                        val candidates = if (href.startsWith("/")) {
                            listOf(href)
                        } else {
                            buildList {
                                if (parentDir.isNotEmpty()) add("$parentDir/$href")
                                includeSearchDirs.forEach { add("$it/$href") }
                            }
                        }
                        val resolved = candidates.firstOrNull { it in existingPaths || exists(it) } ?: continue
                        existingPaths += resolved
                        if (resolved !in visitedPolicies) nextLevel += resolved
                    }
                }
                currentLevel = nextLevel.toList()
                depth++
            }

            // Pre-read mixer & audio_effects candidates once via batch IPC so resolver cross-checks avoid duplicate reads
            prefetchTexts(rawInventory.mixerPaths.take(16) + rawInventory.audioEffectsXml.take(16))
            val mixerXmlByPath = LinkedHashMap<String, String>()
            rawInventory.mixerPaths.take(16).forEach { p ->
                textCache[p]?.let { mixerXmlByPath[p] = it }
            }
            val audioEffectsXmlByPath = LinkedHashMap<String, String>()
            rawInventory.audioEffectsXml.take(16).forEach { p ->
                textCache[p]?.let { audioEffectsXmlByPath[p] = it }
            }
            val liveEffectUuids = runCatching {
                AudioEffect.queryEffects()
                    ?.flatMap { listOf(it.uuid.toString().lowercase(), it.type.toString().lowercase()) }
                    ?.toSet()
                    .orEmpty()
            }.getOrDefault(emptySet())

            val calfileProps = buildList {
                for (prefix in listOf("ro.vendor.audio.calfile", "persist.vendor.audio.calfile", "persist.sys.audio.calfile")) {
                    for (idx in 0..12) {
                        val v = prop("$prefix$idx").trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
            }.distinct()

            val graphResult = ActiveConfigGraphResolver.resolve(
                rawInventory = rawInventory,
                audioPolicyConfigSource = scanPayload.audioPolicyConfigSource,
                policyXmlByPath = policyXmlByPath,
                existingPaths = existingPaths,
                soundCardName = scanPayload.soundCardLongName,
                boardPlatform = boardPlatform,
                hardwareSku = skuHint,
                codecHint = scanPayload.detectedCodecs.firstOrNull().orEmpty(),
                alsaControls = alsaControls,
                palReadsOdmEtc = scanPayload.palReadsOdmEtc,
                mixerXmlByPath = mixerXmlByPath,
                audioEffectsXmlByPath = audioEffectsXmlByPath,
                liveEffectUuids = liveEffectUuids,
                isAidlEffectHal = scanPayload.isAidlEffectHal,
                effectsConfigSearchDirs = scanPayload.effectsConfigSearchDirs,
                audioEffectsCanonicalPaths = scanPayload.audioEffectsCanonicalPaths,
                liveHalOpenAcdbPaths = scanPayload.liveHalOpenAcdbPaths,
                calfileProps = calfileProps,
                deviceCodename = device,
                hwPlatform = scanPayload.hwPlatform.ifBlank { prop("ro.boot.hwc") },
                vendorSkuCandidates = vendorSkuCandidates,
            )
            val inventory = graphResult.activeInventory
            val configGraph = graphResult.graph

            val installedEffects = installedEffectsDeferred.await()

            // Read ALL discovered audio configs (capped at 24 per category) in ONE batch IPC call.
            val allBatchPaths = buildList {
                addAll(inventory.mixerPaths)
                addAll(inventory.volumeTables.take(8))
                addAll(inventory.audioPolicies.take(24))
                addAll(inventory.resourceManagers.take(24))
                addAll(inventory.platformInfos.take(24))
                addAll(inventory.audioConfigs.take(24))
                addAll(inventory.backendConfs.take(24))
                addAll(inventory.audioEffectsXml)
                addAll(inventory.audioEffectsConf.take(24))
                addAll((inventory.ioPolicies + inventory.outputPolicies).distinct().take(24))
                addAll(inventory.deviceFeatures.take(24))
                addAll(inventory.deviceFeaturesNew.take(24))
                addAll(inventory.audioParamOptions.take(24))
                addAll(inventory.aurisysConfigs.take(24))
                addAll(inventory.audioDevices.take(24))
                addAll((inventory.substreamsSysfs + inventory.highPerfSysfs).distinct())
                add(RootPaths.ACTIVE_CONFIG_FILE)
            }
            prefetchTexts(allBatchPaths)

            val mixerSamples = inventory.mixerPaths.mapNotNull { mixerXmlByPath[it] ?: textCache[it] }
            val volSamples = inventory.volumeTables.take(8).mapNotNull { textCache[it] }
            val policySamples = inventory.audioPolicies.take(24).mapNotNull { textCache[it] }
            val rmSamples = inventory.resourceManagers.take(24).mapNotNull { textCache[it] }
            val platformInfoSamples = inventory.platformInfos.take(24).mapNotNull { textCache[it] }
            val audioConfigSamples = inventory.audioConfigs.take(24).mapNotNull { textCache[it] }
            val backendConfSamples = inventory.backendConfs.take(24).mapNotNull { textCache[it] }
            val audioEffectsSamples = inventory.audioEffectsXml.mapNotNull { audioEffectsXmlByPath[it] ?: textCache[it] }
            val audioEffectsConfSamples = inventory.audioEffectsConf.take(24).mapNotNull { textCache[it] }
            val ioPolicySamples = (inventory.ioPolicies + inventory.outputPolicies).distinct().take(24).mapNotNull { textCache[it] }
            val deviceFeatureSamples = inventory.deviceFeatures.take(24).mapNotNull { textCache[it] }
            val deviceFeatureNewSamples = inventory.deviceFeaturesNew.take(24).mapNotNull { textCache[it] }
            val audioParamOptionsSamples = inventory.audioParamOptions.take(24).mapNotNull { textCache[it] }
            val aurisysConfigSamples = inventory.aurisysConfigs.take(24).mapNotNull { textCache[it] }
            val audioDeviceSamples = inventory.audioDevices.take(24).mapNotNull { textCache[it] }

            val liveSysfsValues = LinkedHashMap<String, String>()
            for (sysPath in (inventory.substreamsSysfs + inventory.highPerfSysfs).distinct()) {
                textCache[sysPath]?.trim()?.let { liveSysfsValues[sysPath] = it }
            }

            val savedActiveConfig = textCache[RootPaths.ACTIVE_CONFIG_FILE]?.let { raw ->
                runCatching { configJson.decodeFromString(TweakConfig.serializer(), raw) }.getOrNull()
            } ?: TweakConfig()

            val liveStreamMusicMaxSteps = runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.takeIf { it > 0 }
            }.getOrNull()
            val steplessVolumeActive = prop("ro.oplus.audio.support.stepless_volume").equals("true", ignoreCase = true)
            val refStreamMaxes = runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching emptyList()
                listOf(
                    AudioManager.STREAM_RING,
                    AudioManager.STREAM_ALARM,
                    AudioManager.STREAM_NOTIFICATION,
                    AudioManager.STREAM_SYSTEM,
                ).mapNotNull { stream -> runCatching { am.getStreamMaxVolume(stream) }.getOrNull()?.takeIf { it > 0 } }
            }.getOrDefault(emptyList())
            val detectedSubStepFactor = VolumeTruthAnalyzer.detectSubStepFactor(
                streamMusicMax = liveStreamMusicMaxSteps,
                referenceStreamMaxes = refStreamMaxes,
                steplessVolumeActive = steplessVolumeActive,
                currentMediaVolStepsProp = mediaVolStepsProp,
            )

            // Read pristine stock originals from BaselineStore when present (batch-prefetched) so stockRx/stockMic/curves never drift
            val baselineStore = BaselineStore()
            val existingOriginals = existingOriginalsDeferred.await()
            val originalPathsToPrefetch = (inventory.mixerPaths + inventory.volumeTables.take(8)).mapNotNull { path ->
                val encoded = path.trimStart('/').replace('/', '_')
                if (encoded in existingOriginals) "${RootPaths.ORIGINALS_DIR}/$encoded" else null
            }
            prefetchTexts(originalPathsToPrefetch)
            val stockMixerSamples = inventory.mixerPaths.mapNotNull { path ->
                val encoded = path.trimStart('/').replace('/', '_')
                if (encoded in existingOriginals) {
                    textCache["${RootPaths.ORIGINALS_DIR}/$encoded"]
                } else {
                    baselineStore.readPristineOriginalBytes(this@RealRootBackend, path, captureIfMissing = false)
                        ?.toString(Charsets.UTF_8)
                } ?: mixerXmlByPath[path] ?: readTextCached(path)
            }
            val stockVolSamples = inventory.volumeTables.take(8).mapNotNull { path ->
                val encoded = path.trimStart('/').replace('/', '_')
                if (encoded in existingOriginals) {
                    textCache["${RootPaths.ORIGINALS_DIR}/$encoded"]
                } else {
                    baselineStore.readPristineOriginalBytes(this@RealRootBackend, path, captureIfMissing = false)
                        ?.toString(Charsets.UTF_8)
                } ?: textCache[path]
            }

            val hasFeatureAudioPro = runCatching {
                context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_AUDIO_PRO)
            }.getOrNull()
            val activeEffectsXmlMap = LinkedHashMap<String, String>()
            for (p in inventory.audioEffectsXml) {
                (audioEffectsXmlByPath[p] ?: readTextCached(p))?.let { activeEffectsXmlMap[p] = it }
            }
            val dolbyProbe = probeDolbySampleRateCached(activeEffectsXmlMap)
            val hasDolbyStack = dolbyProbe.hasSwDap ||
                dolbyProbe.isHardwareOnly ||
                inventory.hasDolbyFiles ||
                installedEffects.any {
                    it.contains("dax", ignoreCase = true) ||
                        it.contains("dolby", ignoreCase = true) ||
                        it.contains("dap", ignoreCase = true)
                } ||
                liveEffectUuids.any { it.equals(DolbySampleRateProbe.DOLBY_DAP_UUID, ignoreCase = true) }
            val enrichedHalTruth = scanPayload.halBinaryTruth.copy(
                hasFeatureAudioPro = hasFeatureAudioPro,
                hasDolbyStack = hasDolbyStack,
                dolbySwDapLibraryPath = dolbyProbe.swLibraryPath,
                dolbySwDapMaxSampleRateHz = dolbyProbe.maxSafeMixerRateHz,
                dolbyIsHardwareOnly = dolbyProbe.isHardwareOnly,
            )

            val capabilities = AudioCapabilityExtractor.extract(
                alsaControls = alsaControls,
                mixerXmlSamples = stockMixerSamples.ifEmpty { mixerSamples },
                volumeTableXmlSamples = stockVolSamples.ifEmpty { volSamples },
                audioPolicyXmlSamples = policySamples,
                resourceManagerXmlSamples = rmSamples,
                currentMediaVolStepsProp = mediaVolStepsProp,
                installedEffectPackages = installedEffects,
                remoteAcdbArchiveName = remoteAcdbArchiveName,
                backendConfXmlSamples = backendConfSamples,
                platformInfoXmlSamples = platformInfoSamples,
                kernelPcmProbes = scanPayload.kernelPcmProbes,
                usbDacDescriptors = scanPayload.usbDacDescriptors,
                halSupportsPlaybackFloat = scanPayload.halSupportsPlaybackFloat,
                configGraph = configGraph,
                liveStreamMusicMaxSteps = liveStreamMusicMaxSteps,
                steplessVolumeActive = steplessVolumeActive,
                detectedSubStepFactor = detectedSubStepFactor,
                halTruth = enrichedHalTruth,
            )

            // Detect real DAC/Codec & SmartPA strictly from kernel sysfs/procfs + ALSA control names + XML configs
            val detectedCodecs = LinkedHashSet<String>(scanPayload.detectedCodecs)
            val detectedSmartPas = LinkedHashSet<String>(scanPayload.detectedSmartPas)
            for (ctrl in alsaControls) {
                val low = ctrl.name.lowercase()
                if (low.contains("tfa98")) detectedSmartPas += "TFA98XX"
                if (low.contains("tas25")) detectedSmartPas += "TAS25XX"
                if (low.contains("tas27")) detectedSmartPas += "TAS27XX"
                if (low.contains("cs35l") || low.contains("cirrus sp")) detectedSmartPas += "CS35LXX"
                if (low.contains("aw882") || low.contains("aw883")) detectedSmartPas += "AW88XXX"
                if (low.contains("max983")) detectedSmartPas += "MAX983XX"
            }

            // Enrich exact codec/amp variants (e.g. wcd9385 instead of generic wcd938x-slave) from mixer/RM XMLs & sound card names
            val exactChipScanText = buildString {
                scanPayload.soundCards.forEach { appendLine(it) }
                inventory.mixerPaths.forEach { appendLine(it) }
                mixerSamples.forEach { appendLine(it.take(8192)) }
                rmSamples.forEach { appendLine(it.take(8192)) }
            }
            Regex("""\b(wcd9\d{3}[a-z]?|es9\d{3}[a-z]?|ak4\d{3}[a-z]?|cs43\d{3}|rt56\d{2})\b""", RegexOption.IGNORE_CASE)
                .findAll(exactChipScanText)
                .forEach { detectedCodecs += it.groupValues[1] }
            Regex("""\b(cs35l\d{2}|tfa98\d{2}|tas2[57]\d{2}|wsa88\d{2}|aw88\d{3}|max983\d{2})\b""", RegexOption.IGNORE_CASE)
                .findAll(exactChipScanText)
                .forEach { detectedSmartPas += it.groupValues[1] }

            val isMtk = boardPlatform.startsWith("mt", ignoreCase = true) ||
                hardwareProp.startsWith("mt", ignoreCase = true)
            val isXiaomi = manufacturer.equals("Xiaomi", ignoreCase = true) ||
                brand.lowercase() in setOf("xiaomi", "redmi", "poco") ||
                miuiVersion.isNotEmpty()
            val isOplus = manufacturer.lowercase() in setOf("oppo", "oneplus", "realme") ||
                brand.lowercase() in setOf("oppo", "oneplus", "realme") ||
                oplusRom.isNotEmpty()
            val isSamsung = manufacturer.equals("Samsung", ignoreCase = true) ||
                brand.equals("samsung", ignoreCase = true)
            val isPixel = manufacturer.equals("Google", ignoreCase = true) ||
                brand.equals("google", ignoreCase = true)

            val romFamily = when {
                isOplus -> RomFamily.OPLUS_BBK
                isXiaomi -> RomFamily.XIAOMI_HYPEROS
                isSamsung -> RomFamily.SAMSUNG_ONEUI
                isPixel -> RomFamily.GOOGLE_PIXEL
                else -> RomFamily.AOSP_GENERIC
            }

            val bestSmartPa = HardwareNameFormatter.selectBestChipModel(detectedSmartPas)
            val ampVendor = when {
                bestSmartPa == null -> AmpVendor.NONE
                bestSmartPa.contains("CS35", true) || bestSmartPa.contains("CIRRUS", true) -> AmpVendor.CIRRUS
                bestSmartPa.contains("TFA", true) -> AmpVendor.TFA
                bestSmartPa.contains("WSA", true) -> AmpVendor.WSA
                bestSmartPa.contains("TAS", true) -> AmpVendor.TAS
                bestSmartPa.contains("AW8", true) -> AmpVendor.AWINIC
                bestSmartPa.contains("MAX98", true) -> AmpVendor.MAXIM
                bestSmartPa.contains("FS18", true) || bestSmartPa.contains("FS19", true) -> AmpVendor.FOURSEMI
                bestSmartPa.contains("SIA8", true) || bestSmartPa.contains("SIPA", true) -> AmpVendor.SILLUMIN
                else -> AmpVendor.NONE
            }
            val ampChip = bestSmartPa?.let { modelClean ->
                ChipInfo(
                    vendorName = HardwareNameFormatter.ampVendorDisplayName(ampVendor, modelClean),
                    chipModel = modelClean,
                    busSource = "",
                )
            }

            val bestCodec = HardwareNameFormatter.selectBestChipModel(detectedCodecs)
            val codecVendor = when {
                bestCodec == null -> CodecVendor.INTEGRATED_SOC
                bestCodec.contains("WCD", true) || bestCodec.contains("WSA", true) -> CodecVendor.QUALCOMM_WCD
                bestCodec.contains("ES9", true) -> CodecVendor.ESS_SABRE
                bestCodec.contains("AK4", true) -> CodecVendor.AKM
                bestCodec.contains("CS4", true) -> CodecVendor.CIRRUS_CODEC
                bestCodec.contains("RT5", true) -> CodecVendor.REALTEK
                bestCodec.contains("MT6", true) -> CodecVendor.MEDIATEK
                bestCodec.contains("MAX98", true) -> CodecVendor.MAXIM
                bestCodec.contains("S2M", true) || bestCodec.contains("AUD3", true) -> CodecVendor.SAMSUNG
                else -> CodecVendor.INTEGRATED_SOC
            }
            val codecChip = bestCodec?.let { modelClean ->
                ChipInfo(
                    vendorName = HardwareNameFormatter.codecVendorDisplayName(codecVendor, modelClean),
                    chipModel = modelClean,
                    busSource = "",
                )
            }

            val cardIdNum = cardId.toIntOrNull() ?: 0
            lastDetectedCardId = cardIdNum

            val isQualcomm = !isMtk && (
                hardwareProp.equals("qcom", ignoreCase = true) ||
                    boardPlatform.startsWith("msm", ignoreCase = true) ||
                    boardPlatform.startsWith("sdm", ignoreCase = true) ||
                    boardPlatform.startsWith("sm", ignoreCase = true) ||
                    boardPlatform.startsWith("apq", ignoreCase = true) ||
                    codecVendor == CodecVendor.QUALCOMM_WCD ||
                    ampVendor == AmpVendor.WSA ||
                    inventory.resourceManagers.isNotEmpty() ||
                    inventory.platformInfos.isNotEmpty() ||
                    inventory.acdbFiles.isNotEmpty() ||
                    liveProps.keys.any {
                        it.startsWith("ro.vendor.qti.") ||
                            it.startsWith("persist.vendor.qcom.") ||
                            it.startsWith("vendor.audio.feature.")
                    }
                )
            val hasBtstackProps = liveProps.keys.any { it.contains("btstack", ignoreCase = true) }

            val baseProfile = DeviceHardwareProfile(
                deviceCodename = device.ifBlank { product.ifBlank { "unknown" } },
                codenameAliases = codenameAliases,
                manufacturer = manufacturer,
                model = model,
                marketName = resolvedMarketName,
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                socPlatform = boardPlatform,
                hardware = hardwareProp.ifBlank { romFingerprint },
                romFamily = romFamily,
                isMtk = isMtk,
                isQualcomm = isQualcomm,
                isXiaomi = isXiaomi,
                isOplus = isOplus,
                hasBtstackProps = hasBtstackProps,
                ampVendor = ampVendor,
                ampChip = ampChip,
                codecVendor = codecVendor,
                codecChip = codecChip,
                activeAlsaCardId = cardId,
                alsaControls = alsaControls,
                inventory = inventory,
                capabilities = capabilities,
            )

            val propTruth = scanAudioPropTruth(forceRescan = false, cacheOnly = !allowColdPropScan)
            val profileWithTruth = if (propTruth.isComplete) {
                baseProfile.copy(propTruth = propTruth)
            } else {
                baseProfile
            }
            val propGroupSupport = com.nlsound.core.audio.SystemPropCatalog.computeGroupSupport(
                hw = profileWithTruth,
                liveProps = liveProps,
            )

            // Live 1:1 compliance audit across ALL discovered XML/conf configs, live props, ALSA & sysfs
            val compliance = TweakComplianceAuditor.audit(
                TweakComplianceAuditor.AuditInputs(
                    hw = profileWithTruth,
                    liveProps = liveProps,
                    mixerXmlSamples = mixerSamples,
                    audioPolicyXmlSamples = policySamples,
                    platformInfoXmlSamples = platformInfoSamples,
                    resourceManagerXmlSamples = rmSamples,
                    audioConfigsXmlSamples = audioConfigSamples,
                    audioEffectsXmlSamples = audioEffectsSamples,
                    audioEffectsConfSamples = audioEffectsConfSamples,
                    ioPolicyConfSamples = ioPolicySamples,
                    deviceFeaturesXmlSamples = deviceFeatureSamples,
                    deviceFeaturesNewXmlSamples = deviceFeatureNewSamples,
                    audioParamOptionsXmlSamples = audioParamOptionsSamples,
                    aurisysConfigXmlSamples = aurisysConfigSamples,
                    audioDeviceXmlSamples = audioDeviceSamples,
                    liveSysfsValues = liveSysfsValues,
                    activeConfig = savedActiveConfig,
                ),
            )

            val (romMaxStepsCap, romMaxStepsProof) = probeRomVolumeStepsCap(propTruth.takeIf { it.isComplete })
            val (finalStepsStatus, finalStepsPropAlive, finalStepsReason) = VolumeTruthAnalyzer.resolveVolumeStepsTruth(
                hasVolumeTables = inventory.hasVolumeTables,
                liveStreamMusicMaxSteps = liveStreamMusicMaxSteps,
                volumeCurveMaxIndex = capabilities.volumeCurveMaxIndex,
                propTruth = propTruth.takeIf { it.isComplete },
                steplessVolumeActive = steplessVolumeActive,
                isMtk = isMtk,
                isXiaomi = isXiaomi,
                romMaxStepsCap = romMaxStepsCap,
            )
            val finalCapabilities = capabilities.copy(
                compliance = compliance,
                propGroupSupport = propGroupSupport,
                volumeTruth = capabilities.volumeTruth.copy(
                    mediaVolStepsPropAlive = finalStepsPropAlive,
                    romMaxStepsCap = romMaxStepsCap,
                    romMaxStepsProof = romMaxStepsProof,
                    stepsStatus = finalStepsStatus,
                    stepsReason = finalStepsReason,
                ),
            )
            profileWithTruth.copy(capabilities = finalCapabilities)
        }

    private data class ScanInitQuad(
        val scanPayload: PureRootHardwareScanPayload,
        val liveProps: Map<String, String>,
        val installedEffectsDeferred: kotlinx.coroutines.Deferred<List<String>>,
        val existingOriginalsDeferred: kotlinx.coroutines.Deferred<Set<String>>,
    )

    @kotlinx.serialization.Serializable
    private data class DolbyProbeCacheEntry(
        val schemaVersion: Int = 1,
        val fingerprint: String = "",
        val effectsXmlSha256: String = "",
        val swLibPath: String? = null,
        val swLibSha256: String = "",
        val result: DolbyDapProbeResult = DolbyDapProbeResult(),
    )

    private suspend fun sha256RemoteFileHex(path: String): String? {
        val line = exec("sha256sum ${shellQuote(path)} 2>/dev/null").stdout.firstOrNull()?.trim().orEmpty()
        val token = line.substringBefore(' ').trim().lowercase()
        return token.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    }

    /**
     * Caches [DolbySampleRateProbe.probe] keyed by ROM fingerprint, SHA-256 of active
     * `audio_effects.xml` contents, AND live SHA-256 of `libswdap*.so` (computed via `sha256sum`
     * on-device without copying multi-MB ELF bytes over Binder IPC).
     */
    private suspend fun probeDolbySampleRateCached(
        activeEffectsXmlMap: Map<String, String>,
    ): DolbyDapProbeResult {
        val fp = Build.FINGERPRINT.orEmpty()
        val xmlSha = buildString {
            activeEffectsXmlMap.entries.sortedBy { it.key }.forEach { (k, v) ->
                append(k).append('=').append(v).append('\u0000')
            }
        }.toByteArray(Charsets.UTF_8).sha256Hex()
        val cacheFile = File(context.cacheDir, "dolby_sr_probe_cache_v1.json")

        val cached = runCatching {
            if (cacheFile.isFile) {
                configJson.decodeFromString(DolbyProbeCacheEntry.serializer(), cacheFile.readText())
            } else {
                null
            }
        }.getOrNull()
        if (cached != null && cached.schemaVersion == 1 && cached.fingerprint == fp && cached.effectsXmlSha256 == xmlSha) {
            val cachedLibPath = cached.swLibPath
            if (cachedLibPath == null) {
                return cached.result
            }
            val liveSha = sha256RemoteFileHex(cachedLibPath)
            if (liveSha != null && liveSha == cached.swLibSha256) {
                return cached.result
            }
        }

        val readShaByPath = HashMap<String, String>()
        val result = DolbySampleRateProbe.probe(activeEffectsXmlMap) { path ->
            val bytes = readBytes(path)
            if (bytes != null && bytes.isNotEmpty()) {
                readShaByPath[path] = bytes.sha256Hex()
            }
            bytes
        }
        val libSha = result.swLibraryPath?.let { readShaByPath[it].orEmpty() }.orEmpty()
        val _ = runCatching {
            cacheFile.writeText(
                configJson.encodeToString(
                    DolbyProbeCacheEntry.serializer(),
                    DolbyProbeCacheEntry(
                        schemaVersion = 1,
                        fingerprint = fp,
                        effectsXmlSha256 = xmlSha,
                        swLibPath = result.swLibraryPath,
                        swLibSha256 = libSha,
                        result = result,
                    ),
                ),
            )
        }
        return result
    }

    @kotlinx.serialization.Serializable
    private data class RomVolStepsCapCache(
        val fingerprint: String,
        val hasPropHit: Boolean,
        val cap: Int? = null,
        val proof: String = "",
    )

    private suspend fun probeRomVolumeStepsCap(propTruth: com.nlsound.core.audio.PropTruthReport?): Pair<Int?, String> =
        withContext(Dispatchers.IO) {
            val fp = Build.FINGERPRINT.orEmpty()
            val hasPropHit = propTruth?.lookup("ro.config.media_vol_steps")?.hits?.isNotEmpty() == true
            val cacheFile = File(context.cacheDir, "rom_vol_steps_cap_v1.json")
            if (cacheFile.isFile) {
                val cached = runCatching {
                    configJson.decodeFromString(RomVolStepsCapCache.serializer(), cacheFile.readText())
                }.getOrNull()
                if (cached != null && cached.fingerprint == fp && (!hasPropHit || cached.hasPropHit)) {
                    return@withContext cached.cap to cached.proof
                }
            }

            val probe = com.nlsound.core.audio.DexVolumeStepsCapProbe
            val maxProbeFileBytes = 64L * 1024L * 1024L
            val candidates = LinkedHashSet<String>()

            // Layer 1: Overridify binary hits for ro.config.media_vol_steps
            propTruth?.lookup("ro.config.media_vol_steps")?.hits?.forEach { hit ->
                val p = hit.binaryPath
                val low = p.lowercase()
                if (low.endsWith(".jar") || low.endsWith(".apk") || low.endsWith(".vdex") || low.endsWith(".dex")) {
                    candidates += p
                }
            }

            // Layer 2: SYSTEMSERVERCLASSPATH (zero vendor names)
            var envClasspath = runCatching { System.getenv("SYSTEMSERVERCLASSPATH").orEmpty() }.getOrDefault("")
            if (envClasspath.isBlank()) {
                envClasspath = exec(
                    "PID=\$(pidof system_server 2>/dev/null | awk '{print \$1}'); " +
                        "[ -n \"\$PID\" ] && tr '\\0' '\\n' < /proc/\$PID/environ 2>/dev/null | " +
                        "grep -E '^SYSTEMSERVERCLASSPATH=' | head -n 1 | cut -d= -f2-",
                ).stdout.firstOrNull().orEmpty()
            }
            val classpathJars = probe.parseSystemServerClasspath(envClasspath)
            candidates.addAll(classpathJars)

            // Layer 3: Fallback glob only if SYSTEMSERVERCLASSPATH yielded nothing
            if (classpathJars.isEmpty()) {
                val frameworkDirs = listOf(
                    "/system/framework",
                    "/system_ext/framework",
                    "/product/framework",
                    "/odm/framework",
                )
                for (dirPath in frameworkDirs) {
                    val dir = java.io.File(dirPath)
                    val entries = if (dir.isDirectory && dir.canRead()) {
                        dir.listFiles()?.map { it.name }.orEmpty()
                    } else {
                        exec("ls -1 '$dirPath' 2>/dev/null").stdout.map { it.trim() }
                    }
                    for (name in entries) {
                        val low = name.lowercase()
                        if (low.endsWith(".jar") && low.contains("service")) {
                            candidates += "$dirPath/$name"
                        }
                    }
                }
            }

            suspend fun readBoundedBytes(path: String): ByteArray? {
                val file = java.io.File(path)
                if (file.isFile && file.canRead()) {
                    if (file.length() > maxProbeFileBytes) return null
                    return runCatching { file.readBytes() }.getOrNull()
                }
                return readBytes(path)?.takeIf { it.size <= maxProbeFileBytes }
            }

            var bestCap: Int? = null
            var bestProof = ""
            for (path in candidates) {
                val low = path.lowercase()
                val (cap, proofName) = runCatching {
                    when {
                        low.endsWith(".dex") -> {
                            val bytes = readBoundedBytes(path) ?: return@runCatching null to ""
                            probe.detectMaxStepsCap(bytes) to java.io.File(path).name
                        }
                        low.endsWith(".vdex") -> {
                            val bytes = readBoundedBytes(path) ?: return@runCatching null to ""
                            probe.detectMaxStepsCapFromVdexBytes(bytes) to java.io.File(path).name
                        }
                        else -> {
                            val file = java.io.File(path)
                            var fileBest: Int? = null
                            var hadDex = false
                            if (file.isFile && file.canRead()) {
                                java.util.zip.ZipFile(file).use { zip ->
                                    val entries = zip.entries()
                                    while (entries.hasMoreElements()) {
                                        val entry = entries.nextElement()
                                        if (!entry.isDirectory && entry.name.endsWith(".dex", ignoreCase = true)) {
                                            hadDex = true
                                            val bytes = zip.getInputStream(entry).use { it.readBytes() }
                                            val c = probe.detectMaxStepsCap(bytes)
                                            if (c != null && (fileBest == null || c < fileBest)) {
                                                fileBest = c
                                            }
                                        }
                                    }
                                }
                            } else {
                                val raw = readBytes(path)?.takeIf { it.size <= maxProbeFileBytes }
                                    ?: return@runCatching null to ""
                                val res = probe.probeJarBytes(raw)
                                fileBest = res.cap
                                hadDex = res.hadDexEntries
                            }
                            if (fileBest != null || hadDex) {
                                fileBest to java.io.File(path).name
                            } else {
                                var vdexBest: Int? = null
                                var vdexName = ""
                                for (vdexPath in probe.companionVdexPathsForJar(path)) {
                                    val vdexBytes = readBoundedBytes(vdexPath) ?: continue
                                    val c = probe.detectMaxStepsCapFromVdexBytes(vdexBytes)
                                    if (c != null) {
                                        vdexBest = c
                                        vdexName = java.io.File(vdexPath).name
                                        break
                                    }
                                }
                                vdexBest to vdexName
                            }
                        }
                    }
                }.getOrDefault(null to "")
                if (cap != null && (bestCap == null || cap < bestCap)) {
                    bestCap = cap
                    bestProof = "$proofName: <= $cap"
                }
            }
            val _ = runCatching {
                cacheFile.writeText(
                    configJson.encodeToString(
                        RomVolStepsCapCache.serializer(),
                        RomVolStepsCapCache(fingerprint = fp, hasPropHit = hasPropHit, cap = bestCap, proof = bestProof),
                    ),
                )
            }
            bestCap to bestProof
        }

    private suspend fun readConfigTexts(paths: List<String>, maxFiles: Int = 24): List<String> {
        if (paths.isEmpty()) return emptyList()
        return paths.take(maxFiles).mapNotNull { readText(it) }
    }

    private suspend fun readAllLiveProps(): Map<String, String> {
        val out = exec("getprop 2>/dev/null").stdout
        if (out.isEmpty()) return emptyMap()
        val map = LinkedHashMap<String, String>(out.size)
        val regex = Regex("""^\[([^\]]+)\]:\s*\[(.*)\]$""")
        for (line in out) {
            val m = regex.matchEntire(line.trim()) ?: continue
            map[m.groupValues[1]] = m.groupValues[2]
        }
        return map
    }

    private suspend fun detectInstalledEffectPackages(): List<String> {
        val out = exec("pm list packages 2>/dev/null").stdout
        if (out.isEmpty()) return emptyList()
        return out.mapNotNull { line ->
            val pkg = line.trim().removePrefix("package:").trim()
            if (pkg.isEmpty()) return@mapNotNull null
            val low = pkg.lowercase()
            if (AudioPatchFunctions.KNOWN_EFFECT_PACKAGE_SIGNATURES.any { low.contains(it) }) pkg else null
        }.distinct().sorted()
    }

    override val alsaProbePath: String
        get() = pcmProbeBinaryPath

    override suspend fun readLiveAlsaControls(): List<AlsaControlInfo> =
        readLiveAlsaControls(lastDetectedCardId)

    override suspend fun readLiveAlsaControls(cardId: Int): List<AlsaControlInfo> {
        val kernel = client.readKernelAlsaControls(pcmProbeBinaryPath, cardId).getOrNull()
        if (!kernel.isNullOrEmpty()) return kernel
        val tm = shellQuote(tinymixPath)
        val res = exec("$tm -D $cardId -t contents 2>/dev/null || $tm -D $cardId contents 2>/dev/null || $tm -t contents 2>/dev/null || $tm contents 2>/dev/null")
        if (res.stdout.isEmpty()) return emptyList()
        return TinymixParser.parseControls(res.stdout)
    }

    override suspend fun listAlsaSoundCards(): List<AlsaCardInfo> =
        client.listAlsaSoundCards().getOrDefault(emptyList())

    override suspend fun writeLiveAlsaControl(
        cardId: Int,
        controlId: Int,
        controlName: String,
        value: String,
    ): AlsaControlWriteResult =
        client.writeKernelAlsaControl(
            pcmProbeBin = pcmProbeBinaryPath,
            fallbackTinymixBin = tinymixPath,
            cardId = cardId,
            controlId = controlId,
            controlName = controlName,
            value = value,
        ).getOrElse { AlsaControlWriteResult(ok = false, errorMessage = it.message ?: "IPC write failed") }

    override suspend fun readActiveStreams(): List<ActiveAudioStream> {
        val payload = client.readAlsaStreams().getOrDefault(PureRootAlsaStreamsPayload())
        return payload.streams.map {
            ActiveAudioStream(
                source = it.source,
                cardName = it.cardName,
                path = "/proc/asound",
                format = it.format,
                sampleRate = it.sampleRate,
                channels = it.channels,
                rawDetails = "${it.cardName} · ${it.format} · ${it.sampleRate} · ${it.channels}",
                ownerPid = it.ownerPid,
                ownerPackage = it.ownerProcess,
                ownerApp = if (it.isDirectBypass && it.ownerProcess.isNotBlank()) resolveAppDisplayLabel(it.ownerProcess) else "",
                isDirectBypass = it.isDirectBypass,
            )
        }
    }

    private fun parseBluetoothStatus(dump: String): BluetoothAudioStatus {
        if (dump.isBlank()) return BluetoothAudioStatus()
        val connected = dump.contains("mActiveDevice", ignoreCase = true) &&
            !dump.contains("mActiveDevice: null", ignoreCase = true)
        val codec = Regex("""codecType=([A-Z0-9_]+)|Current Codec:.*?([A-Z0-9_]+)""").find(dump)?.let {
            it.groupValues[1].ifBlank { it.groupValues[2] }
        }.orEmpty()
        val rate = Regex("""sampleRate=([0-9]+|SAMPLE_RATE_[0-9]+)""").find(dump)?.groupValues?.get(1)
            ?.removePrefix("SAMPLE_RATE_")?.let { "$it Hz" }.orEmpty()
        val bits = Regex("""bitsPerSample=([0-9]+|BITS_PER_SAMPLE_[0-9]+)""").find(dump)?.groupValues?.get(1)
            ?.removePrefix("BITS_PER_SAMPLE_")?.let { "$it-bit" }.orEmpty()
        val chMode = Regex("""channelMode=([A-Z0-9_]+)""").find(dump)?.groupValues?.get(1)
            ?.removePrefix("CHANNEL_MODE_").orEmpty()

        return BluetoothAudioStatus(
            isConnected = connected && codec.isNotBlank(),
            codecName = codec,
            sampleRate = rate,
            bitsPerSample = bits,
            channelMode = chMode,
            rawExcerpt = dump.lines().filter { it.contains("codec", true) || it.contains("A2dp", true) }.take(8).joinToString("\n"),
        )
    }

    override suspend fun readBluetoothStatus(): BluetoothAudioStatus {
        val dump = exec("dumpsys bluetooth_manager 2>/dev/null").outputText
        return parseBluetoothStatus(dump)
    }

    private suspend fun resolvePackageForPid(pid: Int?): String {
        if (pid == null || pid <= 0) return ""
        val bytes = client.readBytes("/proc/$pid/cmdline") ?: return ""
        val raw = bytes.toString(Charsets.UTF_8).substringBefore('\u0000').trim()
        // Strip process suffix like com.spotify.music:service
        return raw.substringBefore(':').trim()
    }

    private fun resolveAppDisplayLabel(packageName: String): String {
        if (packageName.isBlank()) return ""
        return runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().trim()
        }.getOrDefault("").ifBlank {
            HardwareNameFormatter.humanizePackageName(packageName)
        }
    }

    private suspend fun enrichAudioFlingerWithSource(
        baseReport: AudioFlingerReport,
        preloadedDumpsysAudio: String? = null,
    ): AudioFlingerReport {
        val dumpsysAudio = preloadedDumpsysAudio
            ?: exec("dumpsys audio 2>/dev/null | grep -E 'AudioPlaybackConfiguration'").outputText
        val playbackClients = AudioFlingerParser.parseActivePlaybackClients(dumpsysAudio)

        val activePid = baseReport.activeSourcePid
            ?: baseReport.primaryThread?.tracks?.firstOrNull { it.isActive }?.clientPid
            ?: baseReport.threads.asSequence().flatMap { it.tracks.asSequence() }.firstOrNull { it.isActive }?.clientPid
            ?: playbackClients.firstOrNull()?.pid

        val matchedClient = playbackClients.firstOrNull { activePid != null && it.pid == activePid }
            ?: playbackClients.firstOrNull()

        var pkg = matchedClient?.packageName.orEmpty().ifBlank { baseReport.activeSourcePackage }
        if (pkg.isBlank() && activePid != null) {
            pkg = resolvePackageForPid(activePid)
        }
        val appLabel = resolveAppDisplayLabel(pkg)
        val afDefinitelyIdle = baseReport.isAvailable && baseReport.threads.isNotEmpty() && !baseReport.isPlaybackActive
        val isPlaybackActive = baseReport.isPlaybackActive || (!afDefinitelyIdle && playbackClients.isNotEmpty())
        if (!isPlaybackActive) return baseReport

        return baseReport.copy(
            isPlaybackActive = isPlaybackActive,
            activeSourceApp = appLabel.ifBlank { baseReport.activeSourceApp },
            activeSourcePackage = pkg.ifBlank { baseReport.activeSourcePackage },
            activeSourcePid = activePid,
        )
    }

    private data class AudioFlingerTelemetry(
        val report: AudioFlingerReport,
        val alignmentChecks: List<ConfigAlignmentCheck>,
        val streams: List<ActiveAudioStream>,
        val bluetooth: BluetoothAudioStatus,
    )

    private suspend fun collectAudioFlingerTelemetry(activeConfig: TweakConfig): AudioFlingerTelemetry {
        val combined = exec(
            "echo __NL_AF__; dumpsys media.audio_flinger 2>/dev/null; " +
                "echo __NL_AUDIO__; dumpsys audio 2>/dev/null | grep -E 'AudioPlaybackConfiguration'; " +
                "echo __NL_BT__; dumpsys bluetooth_manager 2>/dev/null",
        ).outputText
        val rawAfDump = combined.substringAfter("__NL_AF__\n", "").substringBefore("\n__NL_AUDIO__")
        val rawAudioDump = combined.substringAfter("__NL_AUDIO__\n", "").substringBefore("\n__NL_BT__")
        val rawBtDump = combined.substringAfter("__NL_BT__\n", "")
        val report = enrichAudioFlingerWithSource(AudioFlingerParser.parse(rawAfDump), rawAudioDump)
        return AudioFlingerTelemetry(
            report = report,
            alignmentChecks = AudioFlingerParser.evaluateAlignment(report, activeConfig),
            streams = readActiveStreams(),
            bluetooth = parseBluetoothStatus(rawBtDump),
        )
    }

    private fun AudioFlingerReport.toEffectChainStatus(): EffectChainStatus = EffectChainStatus(
        activeLines = effects.filter { it.isEnabled }.map { "${it.brandLabel} (${it.rawName})" },
        hasActiveEffects = effects.any { it.isEnabled },
    )

    override suspend fun collectLivePipelineDiagnostics(
        activeConfig: TweakConfig,
        previous: DiagnosticsSnapshot,
    ): DiagnosticsSnapshot = withContext(Dispatchers.IO) {
        val telemetry = collectAudioFlingerTelemetry(activeConfig)

        previous.copy(
            timestampMillis = System.currentTimeMillis(),
            streams = telemetry.streams,
            bluetooth = telemetry.bluetooth,
            effects = telemetry.report.toEffectChainStatus(),
            audioFlinger = telemetry.report,
            alignmentChecks = telemetry.alignmentChecks,
        )
    }

    override suspend fun collectDiagnostics(
        expectedRules: List<TinymixRule>,
        activeConfig: TweakConfig,
    ): DiagnosticsSnapshot = withContext(Dispatchers.IO) {
        val cachedCtls = cachedAlsaControls
        val liveControls = if (
            cachedCtls.isNotEmpty() &&
            cachedAlsaControlsCardId == lastDetectedCardId &&
            System.currentTimeMillis() - cachedAlsaControlsAtMs < 5_000L
        ) {
            cachedCtls
        } else {
            readLiveAlsaControls()
        }
        val cardIdStr = lastDetectedCardId.toString()
        val tinymixReport = TinymixParser.compareControls(
            cardId = cardIdStr,
            controls = liveControls,
            expectedRules = expectedRules,
        )
        val rawSnippet = if (liveControls.isNotEmpty()) {
            liveControls.joinToString("\n") { c ->
                val bounds = if (c.minInt != null && c.maxInt != null) " (${c.minInt}..${c.maxInt})" else ""
                val rw = if (c.isMutableByUserspace) "rw" else "ro"
                "${c.id}\t${c.type}\t$rw\t${c.name}\t${c.currentValue}$bounds"
            }
        } else {
            val tm = shellQuote(tinymixPath)
            exec("$tm -t contents 2>/dev/null || $tm contents 2>/dev/null").stdout.joinToString("\n")
        }
        val telemetry = collectAudioFlingerTelemetry(activeConfig)
        val usbMic = exists(RootPaths.USB_MIC_STATE_FILE)

        DiagnosticsSnapshot(
            timestampMillis = System.currentTimeMillis(),
            streams = telemetry.streams,
            bluetooth = telemetry.bluetooth,
            effects = telemetry.report.toEffectChainStatus(),
            audioFlinger = telemetry.report,
            tinymix = tinymixReport,
            alignmentChecks = telemetry.alignmentChecks,
            rawTinymixSnippet = rawSnippet,
            usbMicFixActive = usbMic,
        )
    }

    // --- Dolby Atmos DAX3 Delegation ---

    override suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> =
        client.probeDolbyEnvironment()

    override suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> =
        client.loadDolbyXmlLayers(activeXmlPath)

    override suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult> =
        client.applyDolbyLivePacket(packet)

    override suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult> =
        client.setDolbyBypass(bypass)

    override suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String> =
        client.setDolbySystemProfile(profileId, profileName)

    override suspend fun readDolbyLiveState(): Result<LiveSqliteState> =
        client.readDolbyLiveState()

    override suspend fun commitDolbySystemlessXml(
        targetXmlPath: String,
        patchedXml: String,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> = client.commitDolbySystemlessXml(targetXmlPath, patchedXml, appVersionName, appVersionCode)

    override suspend fun clearDolbyOverlayOnly(): Result<String> =
        client.clearDolbyOverlayOnly()

    override suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult> =
        client.captureDolbyTeeVerification()

    override suspend fun scanAudioPropTruth(
        forceRescan: Boolean,
        cacheOnly: Boolean,
        onProgress: ((com.nlsound.core.audio.PropScanProgress) -> Unit)?,
    ): com.nlsound.core.audio.PropTruthReport =
        client.scanAudioPropTruth(overridifyScannerPath, forceRescan, cacheOnly, onProgress).getOrElse { err ->
            com.nlsound.core.audio.PropTruthReport(
                isComplete = false,
                errorMessage = err.message ?: "IPC scanAudioPropTruth failed",
            )
        }

    override suspend fun collectAudioPropRadar(forceRescan: Boolean): com.nlsound.core.audio.AudioPropRadarReport =
        withContext(Dispatchers.IO) {
            val truth = scanAudioPropTruth(forceRescan)
            val liveProps = readAllLiveProps()
            OverridifyPropEngine.buildAudioPropRadar(truth, liveProps)
        }

    override suspend fun readAllLiveSystemProps(): Map<String, String> =
        withContext(Dispatchers.IO) {
            readAllLiveProps()
        }

    override suspend fun scanDolbyProperties(): Result<List<DolbySystemProperty>> =
        client.scanDolbyProperties(overridifyScannerPath)

    override suspend fun setDolbyProperty(
        key: String,
        value: String,
        persistToModule: Boolean,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> = client.setDolbyProperty(key, value, persistToModule, appVersionName, appVersionCode)

    override suspend fun verifyAcdbFile(
        acdbFilePath: String,
        structuralOnly: Boolean,
        requireVendorLib: Boolean,
    ): com.nlsound.core.audio.acdb.AcdbVerificationReport =
        client.verifyAcdbFile(acdbProbePath, acdbFilePath, structuralOnly, requireVendorLib).getOrElse { err ->
            com.nlsound.core.audio.acdb.AcdbVerificationReport(
                ok = false,
                error = err.message ?: "IPC verifyAcdbFile failed",
            )
        }

    override suspend fun verifyAcdbBytes(
        acdbBytes: ByteArray,
        structuralOnly: Boolean,
        requireVendorLib: Boolean,
    ): com.nlsound.core.audio.acdb.AcdbVerificationReport =
        client.verifyAcdbBytes(acdbProbePath, acdbBytes, structuralOnly, requireVendorLib).getOrElse { err ->
            com.nlsound.core.audio.acdb.AcdbVerificationReport(
                ok = false,
                error = err.message ?: "IPC verifyAcdbBytes failed",
            )
        }

    override suspend fun probeSmartPaRuntime(cardId: Int): com.nlsound.core.smartpa.model.AmpProbeInput =
        client.probeSmartPaRuntime(alsaProbePath, cardId).getOrElse {
            com.nlsound.core.smartpa.model.AmpProbeInput(cardId = cardId)
        }

    override suspend fun applySmartPaLiveOverrides(
        liveControls: List<com.nlsound.core.smartpa.recipe.AmpLiveControlOverride>,
        sysfsOverrides: List<com.nlsound.core.smartpa.recipe.AmpSysfsOverride>,
    ): List<String> {
        val failures = mutableListOf<String>()
        for (lc in liveControls) {
            val res = writeLiveAlsaControl(
                cardId = lc.cardId,
                controlId = -1,
                controlName = lc.controlName,
                value = lc.value,
            )
            if (!res.ok) {
                failures += "ALSA ${lc.controlName}: ${res.errorMessage.ifBlank { "write failed" }}"
            }
        }
        for (so in sysfsOverrides) {
            val quotedPath = "'" + so.path.replace("'", "'\"'\"'") + "'"
            val quotedVal = "'" + so.value.replace("'", "'\"'\"'") + "'"
            val execRes = exec("[ -f $quotedPath ] && echo $quotedVal > $quotedPath")
            if (execRes.exitCode != 0) {
                failures += "sysfs ${so.path}: exit=${execRes.exitCode}"
            }
        }
        return failures
    }

    override fun release() {
        client.release()
    }
}
