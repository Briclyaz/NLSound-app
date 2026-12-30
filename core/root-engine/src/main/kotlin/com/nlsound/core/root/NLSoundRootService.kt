package com.nlsound.core.root

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.system.Os
import com.topjohnwu.superuser.ipc.RootService
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Single unified UID-0 RootService for NLSound 2.0.
 * Multiplexes ALL privileged operations — pure-Kotlin hardware/ALSA scanning, direct binary file I/O,
 * conflict module management, AND all Dolby Atmos DAX3 operations + live AudioEffect transport —
 * over a single zero-AIDL Messenger IPC channel.
 */
class NLSoundRootService : RootService() {

    private lateinit var workerThread: HandlerThread
    private lateinit var interactiveExecutor: ExecutorService
    private lateinit var telemetryExecutor: ExecutorService
    private lateinit var readPoolExecutor: ExecutorService
    private lateinit var messenger: Messenger
    private val effectTransport = DapAudioEffectTransport()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun onCreate() {
        super.onCreate()
        workerThread = HandlerThread("NLSoundRootDispatch").apply { start() }
        interactiveExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "NLSoundRootInteractive").apply { isDaemon = true }
        }
        telemetryExecutor = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "NLSoundRootTelemetry").apply { isDaemon = true }
        }
        readPoolExecutor = Executors.newFixedThreadPool(3) { r ->
            Thread(r, "NLSoundRootReadPool").apply { isDaemon = true }
        }
        messenger = Messenger(object : Handler(workerThread.looper) {
            override fun handleMessage(msg: Message) {
                val replyTo = msg.replyTo
                val what = msg.what
                val reqId = msg.arg1
                val reqData = Bundle(msg.data)
                val targetExecutor = when {
                    isReadOnlyCommand(what) -> readPoolExecutor
                    isTelemetryCommand(what) -> telemetryExecutor
                    else -> interactiveExecutor
                }
                targetExecutor.execute {
                    val replyBundle = try {
                        handleCommand(what, reqData, replyTo, reqId)
                    } catch (t: Throwable) {
                        Bundle().apply {
                            putBoolean(KEY_OK, false)
                            putString(KEY_MESSAGE, "${t.javaClass.simpleName}: ${t.message}")
                        }
                    }
                    if (replyTo != null) {
                        val reply = Message.obtain(null, what, reqId, 0).apply {
                            data = replyBundle
                        }
                        runCatching { replyTo.send(reply) }
                    }
                }
            }
        })
    }

    private fun isReadOnlyCommand(what: Int): Boolean = when (what) {
        MSG_FILE_READ,
        MSG_FILE_READ_BATCH,
        MSG_FILE_STAT,
        MSG_FILE_LIST,
        MSG_READ_OEM_STOCK,
        -> true
        else -> false
    }

    private fun isTelemetryCommand(what: Int): Boolean = when (what) {
        MSG_SCAN_HARDWARE_FILES,
        MSG_READ_ALSA_STREAMS,
        MSG_READ_ALSA_CONTROLS,
        MSG_DETECT_CONFLICTS,
        MSG_COLLECT_INTEGRITY_PROBE,
        MSG_SCAN_AUDIO_PROP_TRUTH,
        -> true
        else -> false
    }

    private fun handleCommand(
        what: Int,
        req: Bundle,
        replyTo: Messenger? = null,
        reqId: Int = 0,
    ): Bundle {
        return when (what) {
            // --- Pure-Kotlin Hardware & Diagnostics Commands ---
            MSG_SCAN_HARDWARE_FILES -> {
                val ipcFile = File(req.getString(KEY_IPC_FILE, ""))
                val pcmProbeBin = req.getString(KEY_PCM_PROBE_BIN, null)
                val payload = PureKotlinRootOps.scanHardwareFiles(pcmProbeBin)
                ipcFile.parentFile?.mkdirs()
                ipcFile.writeText(json.encodeToString(PureRootHardwareScanPayload.serializer(), payload))
                PureKotlinRootOps.makeWorldReadableInAppDir(ipcFile)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_IPC_FILE, ipcFile.absolutePath)
                }
            }

            MSG_READ_ALSA_STREAMS -> {
                val payload = PureKotlinRootOps.readActiveAlsaStreams()
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_JSON_PAYLOAD, json.encodeToString(PureRootAlsaStreamsPayload.serializer(), payload))
                }
            }

            MSG_READ_ALSA_CONTROLS -> {
                val ipcFile = File(req.getString(KEY_IPC_FILE, ""))
                val pcmProbeBin = req.getString(KEY_PCM_PROBE_BIN, null)
                val cardId = req.getInt(KEY_ALSA_CARD_ID, 0)
                val controls = PureKotlinRootOps.probeKernelAlsaControls(pcmProbeBin, cardId)
                ipcFile.parentFile?.mkdirs()
                ipcFile.writeText(
                    json.encodeToString(
                        kotlinx.serialization.builtins.ListSerializer(com.nlsound.core.audio.AlsaControlInfo.serializer()),
                        controls,
                    ),
                )
                PureKotlinRootOps.makeWorldReadableInAppDir(ipcFile)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_IPC_FILE, ipcFile.absolutePath)
                }
            }

            MSG_WRITE_ALSA_CONTROL -> {
                val pcmProbeBin = req.getString(KEY_PCM_PROBE_BIN, null)
                val fallbackTinymix = req.getString(KEY_TINYMIX_BIN, null)
                val cardId = req.getInt(KEY_ALSA_CARD_ID, 0)
                val controlId = req.getInt(KEY_ALSA_CONTROL_ID, -1)
                val controlName = req.getString(KEY_ALSA_CONTROL_NAME, "").orEmpty()
                val value = req.getString(KEY_VALUE, "").orEmpty()
                val res = PureKotlinRootOps.writeKernelAlsaControl(
                    probeBinaryPath = pcmProbeBin,
                    cardId = cardId,
                    controlId = controlId,
                    controlName = controlName,
                    value = value,
                    fallbackTinymixPath = fallbackTinymix,
                )
                Bundle().apply {
                    putBoolean(KEY_OK, res.ok)
                    putString(KEY_JSON_PAYLOAD, json.encodeToString(AlsaControlWriteResult.serializer(), res))
                }
            }

            MSG_LIST_ALSA_CARDS -> {
                val cards = PureKotlinRootOps.listAlsaSoundCards()
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_JSON_PAYLOAD, json.encodeToString(kotlinx.serialization.builtins.ListSerializer(AlsaCardInfo.serializer()), cards))
                }
            }

            MSG_DETECT_CONFLICTS -> {
                val list = PureKotlinRootOps.detectConflictingModules()
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putStringArrayList(KEY_MOD_IDS, ArrayList(list.map { it.moduleId }))
                    putStringArrayList(KEY_MOD_NAMES, ArrayList(list.map { it.name }))
                    putIntegerArrayList(KEY_MOD_FLAGS, ArrayList(list.map {
                        (if (it.isLegacyNlsound) 1 else 0) or (if (it.isStandaloneDaxTune) 2 else 0)
                    }))
                }
            }

            MSG_DISABLE_CONFLICT_MOD -> {
                val modId = req.getString(KEY_MOD_ID, "")
                val ok = PureKotlinRootOps.disableConflictingModule(modId)
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, if (ok) "Disabled $modId" else "Failed to disable $modId")
                }
            }

            // --- Direct Binary File I/O (replaces base64 shell hacks completely) ---
            MSG_FILE_READ -> {
                val target = File(req.getString(KEY_PATH, ""))
                val ipcOut = File(req.getString(KEY_IPC_FILE, ""))
                if (!target.isFile) {
                    Bundle().apply { putBoolean(KEY_OK, false) }
                } else {
                    ipcOut.parentFile?.mkdirs()
                    target.inputStream().use { input ->
                        ipcOut.outputStream().use { output -> input.copyTo(output) }
                    }
                    PureKotlinRootOps.makeWorldReadableInAppDir(ipcOut)
                    Bundle().apply {
                        putBoolean(KEY_OK, true)
                        putString(KEY_IPC_FILE, ipcOut.absolutePath)
                    }
                }
            }

            MSG_FILE_READ_BATCH -> {
                val paths = req.getStringArrayList(KEY_TARGET_PATHS).orEmpty().distinct()
                val ipcOut = File(req.getString(KEY_IPC_FILE, ""))
                val maxBytes = 4L * 1024L * 1024L
                val result = LinkedHashMap<String, String>(paths.size)
                for (p in paths) {
                    val f = File(p)
                    if (f.isFile && f.length() <= maxBytes) {
                        runCatching { f.readText(Charsets.UTF_8) }.getOrNull()?.let { result[p] = it }
                    }
                }
                ipcOut.parentFile?.mkdirs()
                ipcOut.writeText(
                    json.encodeToString(
                        kotlinx.serialization.builtins.MapSerializer(
                            String.serializer(),
                            String.serializer(),
                        ),
                        result,
                    ),
                )
                PureKotlinRootOps.makeWorldReadableInAppDir(ipcOut)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_IPC_FILE, ipcOut.absolutePath)
                }
            }

            MSG_FILE_WRITE -> {
                val target = File(req.getString(KEY_PATH, ""))
                val ipcIn = File(req.getString(KEY_IPC_FILE, ""))
                val modeOctal = req.getString(KEY_MODE, "0644")
                ensureReadableDirs(target.parentFile)
                ipcIn.inputStream().use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                val modeInt = modeOctal.toIntOrNull(8) ?: 0b110100100
                runCatching { Os.chmod(target.absolutePath, modeInt) }
                Bundle().apply { putBoolean(KEY_OK, true) }
            }

            MSG_FILE_STAT -> {
                val target = File(req.getString(KEY_PATH, ""))
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putBoolean(KEY_EXISTS, target.exists())
                    putBoolean(KEY_IS_DIR, target.isDirectory)
                }
            }

            MSG_FILE_MKDIRS -> {
                val target = File(req.getString(KEY_PATH, ""))
                val ok = ensureReadableDirs(target)
                Bundle().apply { putBoolean(KEY_OK, ok) }
            }

            MSG_FILE_DELETE -> {
                val target = File(req.getString(KEY_PATH, ""))
                val ok = !target.exists() || target.deleteRecursively()
                Bundle().apply { putBoolean(KEY_OK, ok) }
            }

            MSG_FILE_LIST -> {
                val target = File(req.getString(KEY_PATH, ""))
                val names = target.listFiles()?.map { it.name }?.sorted().orEmpty()
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putStringArrayList(KEY_LIST_ITEMS, ArrayList(names))
                }
            }

            MSG_SAVE_MERGED_SYSTEM_PROPS -> {
                val keys = req.getStringArrayList(KEY_PROP_NAMES).orEmpty()
                val vals = req.getStringArrayList(KEY_PROP_VALUES).orEmpty()
                val map = LinkedHashMap<String, String>()
                for (i in 0 until minOf(keys.size, vals.size)) map[keys[i]] = vals[i]
                PureKotlinRootOps.saveAndRebuildMergedSystemProp(updatedSystemProps = map)
                Bundle().apply { putBoolean(KEY_OK, true) }
            }

            MSG_BUILD_UNIFIED_POST_FS -> {
                val script = PureKotlinRootOps.buildUnifiedPostFsDataScript()
                val postFs = File(RootPaths.COMPANION_DIR, "post-fs-data.sh")
                postFs.parentFile?.mkdirs()
                postFs.writeText(script)
                runCatching { Os.chmod(postFs.absolutePath, 0b111101101) }
                Bundle().apply { putBoolean(KEY_OK, true) }
            }

            MSG_COLLECT_INTEGRITY_PROBE -> {
                val ipcOut = File(req.getString(KEY_IPC_FILE, ""))
                val targets = req.getStringArrayList(KEY_TARGET_PATHS).orEmpty()
                val propKeys = req.getStringArrayList(KEY_PROP_NAMES).orEmpty()
                val checkOem = req.getBoolean(KEY_CHECK_OEM_STOCK, false)
                val snapshot = PureKotlinRootOps.collectIntegrityProbe(targets, propKeys, checkOem)
                ipcOut.parentFile?.mkdirs()
                ipcOut.writeText(json.encodeToString(IntegrityProbeSnapshot.serializer(), snapshot))
                PureKotlinRootOps.makeWorldReadableInAppDir(ipcOut)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_IPC_FILE, ipcOut.absolutePath)
                }
            }

            MSG_READ_OEM_STOCK -> {
                val path = req.getString(KEY_PATH, "")
                val ipcOut = File(req.getString(KEY_IPC_FILE, ""))
                val bytes = PureKotlinRootOps.readTrueOemStockBytes(path)
                if (bytes == null) {
                    Bundle().apply { putBoolean(KEY_OK, false) }
                } else {
                    ipcOut.parentFile?.mkdirs()
                    ipcOut.writeBytes(bytes)
                    PureKotlinRootOps.makeWorldReadableInAppDir(ipcOut)
                    Bundle().apply {
                        putBoolean(KEY_OK, true)
                        putString(KEY_IPC_FILE, ipcOut.absolutePath)
                    }
                }
            }

            MSG_VERIFY_ACDB_CONTAINER -> {
                val path = req.getString(KEY_PATH, "")
                val acdbProbeBin = req.getString(KEY_ACDB_PROBE_BIN, null)
                val structuralOnly = req.getBoolean(KEY_STRUCTURAL_ONLY, false)
                val requireVendor = req.getBoolean(KEY_REQUIRE_VENDOR_LIB, false)
                val report = PureKotlinRootOps.verifyAcdbContainer(
                    acdbProbeBinaryPath = acdbProbeBin,
                    targetAcdbPath = path,
                    structuralOnly = structuralOnly,
                    requireVendorLib = requireVendor,
                )
                Bundle().apply {
                    putBoolean(KEY_OK, report.ok)
                    putString(
                        KEY_JSON_PAYLOAD,
                        json.encodeToString(com.nlsound.core.audio.acdb.AcdbVerificationReport.serializer(), report),
                    )
                    if (!report.ok && report.error.isNotBlank()) {
                        putString(KEY_MESSAGE, report.error)
                    }
                }
            }

            MSG_PROBE_SMARTPA_RUNTIME -> {
                val cardId = req.getInt(KEY_ALSA_CARD_ID, 0)
                val pcmProbeBin = req.getString(KEY_PCM_PROBE_BIN, null)
                val input = PureKotlinRootOps.probeSmartPaRuntime(
                    pcmProbeBinaryPath = pcmProbeBin,
                    cardId = cardId,
                )
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(
                        KEY_JSON_PAYLOAD,
                        json.encodeToString(com.nlsound.core.smartpa.model.AmpProbeInput.serializer(), input),
                    )
                }
            }

            // --- Dolby Atmos DAX3 Commands ---
            MSG_PROBE_DOLBY -> {
                val (liveDapVer, effectErr) = effectTransport.probeEffectStatus()
                val env = PureKotlinRootOps.probeDolbyEnvironment(liveDapVer, effectErr)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putInt(KEY_UID, env.rootUid)
                    putInt(KEY_PID, env.rootPid)
                    putString(KEY_SELINUX, env.selinuxContext)
                    putString(KEY_DAX_VERSION, env.daxVersion)
                    putString(KEY_DAP_CORE_VERSION, env.dapCoreVersion)
                    putString(KEY_XML_FORMAT_VERSION, env.xmlFormatVersion)
                    putString(KEY_XML_TOOL_VERSION, env.xmlToolVersion)
                    putString(KEY_OEM_PROP_VERSION, env.oemPropVersion)
                    putString(KEY_CUSTOM_BIN_MOD, env.customBinaryModId)
                    putString(KEY_HAL_INFO, env.halInfo)
                    putString(KEY_XML_PATH, env.activeXmlPath)
                    putString(KEY_SPATIALIZER_PATH, env.spatializerXmlPath)
                    putString(KEY_DB_PATH, env.sqliteDbPath)
                    putLong(KEY_DB_SIZE_KB, env.sqliteDbSizeKb)
                    putString(KEY_DB_MD5, env.sqliteSignatureMd5)
                    putInt(KEY_ACTIVE_PROFILE, env.activeProfileId)
                    putBoolean(KEY_DAP_ENABLED, env.dapEnabled)
                    putString(KEY_SOURCE_TYPE, env.externalMod.sourceType.name)
                    putString(KEY_MOD_ID, env.externalMod.moduleId)
                    putString(KEY_MOD_SOURCE_PATH, env.externalMod.sourcePath)
                    putString(KEY_ACTIVE_SHA256, env.externalMod.activeSha256)
                    putString(KEY_OEM_SHA256, env.externalMod.oemStockSha256)
                    putBoolean(KEY_CONFLICT, env.externalMod.conflictWithOverlay)
                    putString(KEY_LAST_COMMIT_SHA, env.externalMod.lastCommittedSha256)
                    putBoolean(KEY_GOLDEN_EXISTS, env.goldenBackupExists)
                    putBoolean(KEY_MODULE_INSTALLED, env.dolbyOverlayInstalled)
                    putStringArrayList(KEY_TUNING_PORTS, ArrayList(env.activeTuningsByPort.keys))
                    putStringArrayList(KEY_TUNING_NAMES, ArrayList(env.activeTuningsByPort.values))
                    putString(KEY_HEALTH_JSON, json.encodeToString(DolbyHealthReport.serializer(), env.health))
                }
            }

            MSG_LOAD_DOLBY_XML_LAYERS -> {
                val xmlPath = req.getString(KEY_XML_PATH, "")
                val ipcDir = File(req.getString(KEY_IPC_DIR, ""))
                val (activeOut, oemOut) = PureKotlinRootOps.loadDolbyXmlLayersToIpc(xmlPath, ipcDir)
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putString(KEY_ACTIVE_IPC_FILE, activeOut)
                    putString(KEY_OEM_IPC_FILE, oemOut)
                }
            }

            MSG_DOLBY_LIVE_APPLY -> {
                val packet = req.getByteArray(KEY_PACKET) ?: ByteArray(0)
                val res = effectTransport.sendParamPacket(packet)
                Bundle().apply {
                    putBoolean(KEY_OK, res.success)
                    putInt(KEY_STATUS_CODE, res.statusCode)
                    putString(KEY_MESSAGE, res.message)
                }
            }

            MSG_DOLBY_SET_BYPASS -> {
                val bypass = req.getBoolean(KEY_BYPASS_FLAG, false)
                val res = effectTransport.setBypass(bypass)
                Bundle().apply {
                    putBoolean(KEY_OK, res.success)
                    putInt(KEY_STATUS_CODE, res.statusCode)
                    putString(KEY_MESSAGE, res.message)
                }
            }

            MSG_DOLBY_SET_SYSTEM_PROFILE -> {
                val profileId = req.getInt(KEY_PROFILE_ID, -1)
                val profileName = req.getString(KEY_PROFILE_NAME, "")
                val oplusDone = req.getBoolean(KEY_OPLUS_ALREADY_CALLED, false)
                val dapRes = if (profileId >= 0) effectTransport.setDapProfile(profileId) else null
                val fallback = if (!oplusDone) {
                    SystemDolbyProfileBridge.setSystemProfileRootFallback(profileId, profileName)
                } else {
                    (dapRes?.success == true) to (dapRes?.message ?: "OK")
                }
                val ok = (dapRes?.success == true) || fallback.first
                val msg = listOfNotNull(
                    dapRes?.message?.takeIf { it.isNotBlank() },
                    fallback.second.takeIf { it.isNotBlank() && it != dapRes?.message },
                ).joinToString("; ")
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_DOLBY_READ_LIVE_SQLITE -> {
                val state = PureKotlinRootOps.readLiveSqliteState()
                Bundle().apply {
                    putBoolean(KEY_OK, true)
                    putInt(KEY_ACTIVE_PROFILE, state.profileId)
                    putBoolean(KEY_DAP_ENABLED, state.dapEnabled)
                    putStringArrayList(KEY_TUNING_PORTS, ArrayList(state.activeTuningsByPort.keys))
                    putStringArrayList(KEY_TUNING_NAMES, ArrayList(state.activeTuningsByPort.values))
                }
            }

            MSG_DOLBY_COMMIT_SYSTEMLESS -> {
                val targetXml = req.getString(KEY_XML_PATH, "")
                val stagedFile = File(req.getString(KEY_STAGED_FILE, ""))
                val (selfVerName, selfVerCode) = resolveSelfVersion()
                val verName = req.getString(KEY_APP_VER_NAME, selfVerName)
                val verCode = req.getInt(KEY_APP_VER_CODE, selfVerCode)
                val (ok, msg) = PureKotlinRootOps.commitDolbySystemlessXml(targetXml, stagedFile, verName, verCode)
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_DOLBY_CLEAR_OVERLAY -> {
                effectTransport.release()
                val (ok, msg) = PureKotlinRootOps.clearDolbyOverlayOnly()
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            MSG_DOLBY_TEE_VERIFY -> {
                val res = PureKotlinRootOps.captureTeeSnapshot()
                Bundle().apply {
                    putBoolean(KEY_OK, res.success)
                    putStringArrayList(KEY_TEE_LINES, ArrayList(res.lines))
                    putStringArrayList(KEY_TEE_KEYS, ArrayList(res.parsedParams.keys))
                    putStringArrayList(KEY_TEE_VALS, ArrayList(res.parsedParams.values))
                    putString(KEY_MESSAGE, res.error)
                }
            }

            MSG_SCAN_AUDIO_PROP_TRUTH -> {
                val ipcFile = File(req.getString(KEY_IPC_FILE, ""))
                val scannerBin = req.getString(KEY_SCANNER_BIN, "")
                val forceRescan = req.getBoolean(KEY_FORCE_RESCAN, false)
                val cacheOnly = req.getBoolean(KEY_CACHE_ONLY, false)
                var lastSentNs = 0L
                var lastStage: com.nlsound.core.audio.PropScanStage? = null
                val report = PureKotlinRootOps.scanAudioPropTruth(
                    scannerBinPath = scannerBin,
                    forceRescan = forceRescan,
                    cacheOnly = cacheOnly,
                    onProgress = if (replyTo != null) { p ->
                        val now = System.nanoTime()
                        if (p.stage != lastStage || p.fraction >= 0.999f || (now - lastSentNs) >= 50_000_000L) {
                            lastSentNs = now
                            lastStage = p.stage
                            val pMsg = Message.obtain(null, MSG_SCAN_AUDIO_PROP_TRUTH_PROGRESS, reqId, 0).apply {
                                data = Bundle().apply {
                                    putFloat(KEY_PROGRESS_FRACTION, p.fraction)
                                    putString(KEY_PROGRESS_STAGE, p.stage.name)
                                    putInt(KEY_PROGRESS_DONE, p.done)
                                    putInt(KEY_PROGRESS_TOTAL, p.total)
                                }
                            }
                            runCatching { replyTo.send(pMsg) }
                        }
                    } else null,
                )
                ipcFile.parentFile?.mkdirs()
                ipcFile.writeText(json.encodeToString(com.nlsound.core.audio.PropTruthReport.serializer(), report))
                PureKotlinRootOps.makeWorldReadableInAppDir(ipcFile)
                Bundle().apply {
                    putBoolean(KEY_OK, report.isComplete)
                    putString(KEY_IPC_FILE, ipcFile.absolutePath)
                    if (!report.isComplete) putString(KEY_MESSAGE, report.errorMessage ?: "Prop truth scan failed")
                }
            }

            MSG_DOLBY_SCAN_PROPS -> {
                val scannerBin = req.getString(KEY_SCANNER_BIN, "")
                val (props, err) = PureKotlinRootOps.scanDolbyProperties(scannerBin)
                Bundle().apply {
                    putBoolean(KEY_OK, err == null)
                    if (err != null) putString(KEY_MESSAGE, err)
                    putStringArrayList(KEY_PROP_NAMES, ArrayList(props.map { it.name }))
                    putStringArrayList(KEY_PROP_VALUES, ArrayList(props.map { it.currentValue }))
                    putStringArrayList(KEY_PROP_PERSISTED, ArrayList(props.map { it.persistedValue }))
                    putStringArrayList(KEY_PROP_STATUSES, ArrayList(props.map { it.status.name }))
                    putStringArrayList(KEY_PROP_SUBSYSTEMS, ArrayList(props.map { it.subsystem.name }))
                    putStringArrayList(KEY_PROP_KINDS, ArrayList(props.map { it.valueKind.name }))
                    putStringArrayList(KEY_PROP_RANGES, ArrayList(props.map { it.rangeHint }))
                    putStringArrayList(KEY_PROP_DEFAULTS, ArrayList(props.map { it.defaultValue }))
                    putStringArrayList(KEY_PROP_BINARIES, ArrayList(props.map { it.verifiedBinaries.joinToString(",") }))
                    putStringArrayList(KEY_PROP_NOTES, ArrayList(props.map { it.note }))
                }
            }

            MSG_DOLBY_SET_PROP -> {
                val key = req.getString(KEY_PROP_KEY, "")
                val value = req.getString(KEY_PROP_VAL, "")
                val persist = req.getBoolean(KEY_PROP_PERSIST_FLAG, false)
                val (selfVerName, selfVerCode) = resolveSelfVersion()
                val verName = req.getString(KEY_APP_VER_NAME, selfVerName)
                val verCode = req.getInt(KEY_APP_VER_CODE, selfVerCode)
                val (ok, msg) = PureKotlinRootOps.setDolbyProperty(key, value, persist, verName, verCode)
                Bundle().apply {
                    putBoolean(KEY_OK, ok)
                    putString(KEY_MESSAGE, msg)
                }
            }

            else -> Bundle().apply {
                putBoolean(KEY_OK, false)
                putString(KEY_MESSAGE, "Unknown command $what")
            }
        }
    }

    private fun ensureReadableDirs(dir: File?): Boolean {
        if (dir == null) return false
        if (dir.isDirectory) return true
        val missing = mutableListOf<File>()
        var cur: File? = dir
        while (cur != null && !cur.exists()) {
            missing += cur
            cur = cur.parentFile
        }
        val ok = dir.mkdirs() || dir.isDirectory
        if (ok) {
            for (created in missing.asReversed()) {
                runCatching { Os.chmod(created.absolutePath, 0b111101101) } // 0755
            }
        }
        return ok
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onDestroy() {
        effectTransport.release()
        if (::interactiveExecutor.isInitialized) interactiveExecutor.shutdownNow()
        if (::telemetryExecutor.isInitialized) telemetryExecutor.shutdownNow()
        if (::readPoolExecutor.isInitialized) readPoolExecutor.shutdownNow()
        if (::workerThread.isInitialized) workerThread.quitSafely()
        super.onDestroy()
    }

    private fun resolveSelfVersion(): Pair<String, Int> = runCatching {
        val info = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        (info.versionName ?: "") to info.longVersionCode.toInt()
    }.getOrDefault("" to 0)

    companion object {
        // System & file commands
        const val MSG_SCAN_HARDWARE_FILES = 100
        const val MSG_READ_ALSA_STREAMS = 101
        const val MSG_DETECT_CONFLICTS = 102
        const val MSG_DISABLE_CONFLICT_MOD = 103
        const val MSG_FILE_READ = 110
        const val MSG_FILE_WRITE = 111
        const val MSG_FILE_STAT = 112
        const val MSG_FILE_MKDIRS = 113
        const val MSG_FILE_DELETE = 114
        const val MSG_FILE_LIST = 115
        const val MSG_FILE_READ_BATCH = 116
        const val MSG_SAVE_MERGED_SYSTEM_PROPS = 120
        const val MSG_BUILD_UNIFIED_POST_FS = 121
        const val MSG_COLLECT_INTEGRITY_PROBE = 122
        const val MSG_READ_OEM_STOCK = 123
        const val MSG_SCAN_AUDIO_PROP_TRUTH = 124
        const val MSG_SCAN_AUDIO_PROP_TRUTH_PROGRESS = 125
        const val MSG_VERIFY_ACDB_CONTAINER = 126
        const val MSG_PROBE_SMARTPA_RUNTIME = 127

        const val KEY_PROGRESS_FRACTION = "progress_fraction"
        const val KEY_PROGRESS_STAGE = "progress_stage"
        const val KEY_PROGRESS_DONE = "progress_done"
        const val KEY_PROGRESS_TOTAL = "progress_total"

        // Dolby DAX3 commands
        const val MSG_PROBE_DOLBY = 200
        const val MSG_LOAD_DOLBY_XML_LAYERS = 201
        const val MSG_DOLBY_LIVE_APPLY = 202
        const val MSG_DOLBY_SET_BYPASS = 203
        const val MSG_DOLBY_SET_SYSTEM_PROFILE = 204
        const val MSG_DOLBY_READ_LIVE_SQLITE = 205
        const val MSG_DOLBY_COMMIT_SYSTEMLESS = 206
        const val MSG_DOLBY_CLEAR_OVERLAY = 208
        const val MSG_DOLBY_TEE_VERIFY = 209
        const val MSG_DOLBY_SCAN_PROPS = 210
        const val MSG_DOLBY_SET_PROP = 211
        const val MSG_READ_ALSA_CONTROLS = 212
        const val MSG_WRITE_ALSA_CONTROL = 213
        const val MSG_LIST_ALSA_CARDS = 214

        // Bundle keys
        const val KEY_OK = "ok"
        const val KEY_MESSAGE = "message"
        const val KEY_STATUS_CODE = "status_code"
        const val KEY_PATH = "path"
        const val KEY_MODE = "mode"
        const val KEY_IPC_FILE = "ipc_file"
        const val KEY_IPC_DIR = "ipc_dir"
        const val KEY_JSON_PAYLOAD = "json_payload"
        const val KEY_EXISTS = "exists"
        const val KEY_IS_DIR = "is_dir"
        const val KEY_LIST_ITEMS = "list_items"
        const val KEY_MOD_IDS = "mod_ids"
        const val KEY_MOD_NAMES = "mod_names"
        const val KEY_MOD_FLAGS = "mod_flags"
        const val KEY_APP_VER_NAME = "app_ver_name"
        const val KEY_APP_VER_CODE = "app_ver_code"

        const val KEY_OPLUS_ALREADY_CALLED = "oplus_already_called"
        const val KEY_TUNING_PORTS = "tuning_ports"
        const val KEY_TUNING_NAMES = "tuning_names"
        const val KEY_UID = "uid"
        const val KEY_PID = "pid"
        const val KEY_SELINUX = "selinux"
        const val KEY_DAX_VERSION = "dax_version"
        const val KEY_DAP_CORE_VERSION = "dap_core_version"
        const val KEY_XML_FORMAT_VERSION = "xml_format_version"
        const val KEY_XML_TOOL_VERSION = "xml_tool_version"
        const val KEY_OEM_PROP_VERSION = "oem_prop_version"
        const val KEY_CUSTOM_BIN_MOD = "custom_bin_mod"
        const val KEY_HAL_INFO = "hal_info"
        const val KEY_XML_PATH = "xml_path"
        const val KEY_SPATIALIZER_PATH = "spatializer_path"
        const val KEY_DB_PATH = "db_path"
        const val KEY_DB_SIZE_KB = "db_size_kb"
        const val KEY_DB_MD5 = "db_md5"
        const val KEY_ACTIVE_PROFILE = "active_profile"
        const val KEY_DAP_ENABLED = "dap_enabled"
        const val KEY_SOURCE_TYPE = "source_type"
        const val KEY_MOD_ID = "mod_id"
        const val KEY_MOD_SOURCE_PATH = "mod_source_path"
        const val KEY_ACTIVE_SHA256 = "active_sha256"
        const val KEY_OEM_SHA256 = "oem_sha256"
        const val KEY_CONFLICT = "conflict"
        const val KEY_LAST_COMMIT_SHA = "last_commit_sha"
        const val KEY_GOLDEN_EXISTS = "golden_exists"
        const val KEY_MODULE_INSTALLED = "module_installed"
        const val KEY_ACTIVE_IPC_FILE = "active_ipc_file"
        const val KEY_OEM_IPC_FILE = "oem_ipc_file"
        const val KEY_PACKET = "packet"
        const val KEY_STAGED_FILE = "staged_file"
        const val KEY_TEE_LINES = "tee_lines"
        const val KEY_TEE_KEYS = "tee_keys"
        const val KEY_TEE_VALS = "tee_vals"
        const val KEY_PROP_NAMES = "prop_names"
        const val KEY_PROP_VALUES = "prop_values"
        const val KEY_PROP_PERSISTED = "prop_persisted"
        const val KEY_PROP_STATUSES = "prop_statuses"
        const val KEY_PROP_SUBSYSTEMS = "prop_subsystems"
        const val KEY_PROP_KINDS = "prop_kinds"
        const val KEY_PROP_RANGES = "prop_ranges"
        const val KEY_PROP_DEFAULTS = "prop_defaults"
        const val KEY_PROP_BINARIES = "prop_binaries"
        const val KEY_PROP_NOTES = "prop_notes"
        const val KEY_PROP_KEY = "prop_key"
        const val KEY_PROP_VAL = "prop_val"
        const val KEY_PROP_PERSIST_FLAG = "prop_persist_flag"
        const val KEY_BYPASS_FLAG = "bypass_flag"
        const val KEY_PROFILE_ID = "profile_id"
        const val KEY_PROFILE_NAME = "profile_name"
        const val KEY_HEALTH_JSON = "health_json"
        const val KEY_TARGET_PATHS = "target_paths"
        const val KEY_CHECK_OEM_STOCK = "check_oem_stock"
        const val KEY_SCANNER_BIN = "scanner_bin"
        const val KEY_PCM_PROBE_BIN = "pcm_probe_bin"
        const val KEY_ACDB_PROBE_BIN = "acdb_probe_bin"
        const val KEY_STRUCTURAL_ONLY = "structural_only"
        const val KEY_REQUIRE_VENDOR_LIB = "require_vendor_lib"
        const val KEY_ALSA_CARD_ID = "alsa_card_id"
        const val KEY_ALSA_CONTROL_ID = "alsa_control_id"
        const val KEY_ALSA_CONTROL_NAME = "alsa_control_name"
        const val KEY_TINYMIX_BIN = "tinymix_bin"
        const val KEY_VALUE = "value"
        const val KEY_FORCE_RESCAN = "force_rescan"
        const val KEY_CACHE_ONLY = "cache_only"
    }
}
