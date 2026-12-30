package com.nlsound.core.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.topjohnwu.superuser.ipc.RootService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Coroutine-native IPC client bound to the single UID-0 [NLSoundRootService].
 * Multiplexes concurrent requests safely by integer requestId and uses app-private IPC staging
 * files for binary/XML/JSON payloads without Binder TransactionTooLarge limits.
 */
class NLSoundRootClient(private val context: Context) {

    private var remoteMessenger: Messenger? = null
    private var connection: ServiceConnection? = null
    private var bindingInProgress = false
    private var bindAttempts = 0
    private var bindWatchdog: Runnable? = null
    private val nextId = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, (Result<Bundle>) -> Unit>()
    private val progressListeners = ConcurrentHashMap<Int, (com.nlsound.core.audio.PropScanProgress) -> Unit>()
    private val queued = mutableListOf<Triple<Int, Int, Bundle>>()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val ipcDir: File = File(context.cacheDir, "nlsound_root_ipc")
    private val mainHandler = Handler(Looper.getMainLooper())

    private val replyMessenger = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what == NLSoundRootService.MSG_SCAN_AUDIO_PROP_TRUTH_PROGRESS) {
                val listener = progressListeners[msg.arg1] ?: return
                val b = msg.data
                val stageName = b.getString(NLSoundRootService.KEY_PROGRESS_STAGE)
                val stage = runCatching {
                    if (stageName != null) com.nlsound.core.audio.PropScanStage.valueOf(stageName)
                    else com.nlsound.core.audio.PropScanStage.SCANNING_ELF
                }.getOrDefault(com.nlsound.core.audio.PropScanStage.SCANNING_ELF)
                listener(
                    com.nlsound.core.audio.PropScanProgress(
                        stage = stage,
                        fraction = b.getFloat(NLSoundRootService.KEY_PROGRESS_FRACTION, 0f),
                        done = b.getInt(NLSoundRootService.KEY_PROGRESS_DONE, 0),
                        total = b.getInt(NLSoundRootService.KEY_PROGRESS_TOTAL, 0),
                    ),
                )
                return
            }
            progressListeners.remove(msg.arg1)
            val cb = pending.remove(msg.arg1) ?: return
            cb(Result.success(msg.data))
        }
    })

    private fun defaultTimeoutFor(what: Int): Long = when (what) {
        NLSoundRootService.MSG_SCAN_HARDWARE_FILES,
        NLSoundRootService.MSG_SCAN_AUDIO_PROP_TRUTH,
        NLSoundRootService.MSG_DOLBY_SCAN_PROPS,
        NLSoundRootService.MSG_COLLECT_INTEGRITY_PROBE,
        NLSoundRootService.MSG_DOLBY_COMMIT_SYSTEMLESS,
        -> LONG_IPC_TIMEOUT_MS
        else -> DEFAULT_IPC_TIMEOUT_MS
    }

    private fun cancelBindWatchdogOnMain() {
        bindWatchdog?.let { mainHandler.removeCallbacks(it) }
        bindWatchdog = null
    }

    private fun failAllInFlightOnMain(cause: Throwable) {
        cancelBindWatchdogOnMain()
        remoteMessenger = null
        bindingInProgress = false
        val droppedQueued = queued.toList()
        queued.clear()
        droppedQueued.forEach { (_, id, _) ->
            progressListeners.remove(id)
            pending.remove(id)?.invoke(Result.failure(cause))
        }
        val remainingIds = pending.keys.toList()
        remainingIds.forEach { id ->
            progressListeners.remove(id)
            pending.remove(id)?.invoke(Result.failure(cause))
        }
    }

    private fun startBindOnMain() {
        if (bindingInProgress || remoteMessenger != null) return
        bindingInProgress = true
        bindAttempts += 1
        val attempt = bindAttempts

        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (connection !== this || service == null) return
                cancelBindWatchdogOnMain()
                bindAttempts = 0
                val m = Messenger(service)
                remoteMessenger = m
                bindingInProgress = false
                val toSend = queued.toList()
                queued.clear()
                for ((w, id, b) in toSend) {
                    if (pending.containsKey(id)) dispatch(m, w, id, b)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (connection !== this) return
                connection = null
                failAllInFlightOnMain(IllegalStateException("NLSoundRootService disconnected"))
            }

            override fun onBindingDied(name: ComponentName?) {
                if (connection !== this) return
                runCatching { RootService.unbind(this) }
                connection = null
                failAllInFlightOnMain(IllegalStateException("NLSoundRootService binding died"))
            }

            override fun onNullBinding(name: ComponentName?) {
                if (connection !== this) return
                runCatching { RootService.unbind(this) }
                connection = null
                failAllInFlightOnMain(IllegalStateException("NLSoundRootService returned null binding"))
            }
        }
        connection = conn

        val watchdog = Runnable {
            if (connection !== conn || remoteMessenger != null) return@Runnable
            runCatching { RootService.unbind(conn) }
            connection = null
            bindingInProgress = false
            bindWatchdog = null
            if (attempt < MAX_BIND_ATTEMPTS && queued.isNotEmpty()) {
                startBindOnMain()
            } else {
                failAllInFlightOnMain(TimeoutException("NLSoundRootService bind timed out after $attempt attempt(s)"))
            }
        }
        bindWatchdog = watchdog
        mainHandler.postDelayed(watchdog, BIND_TIMEOUT_MS)

        try {
            RootService.bind(Intent(context, NLSoundRootService::class.java), conn)
        } catch (t: Throwable) {
            if (connection === conn) connection = null
            failAllInFlightOnMain(t)
        }
    }

    private suspend fun sendRequest(
        what: Int,
        payload: Bundle = Bundle(),
        timeoutMs: Long = defaultTimeoutFor(what),
        onProgress: ((com.nlsound.core.audio.PropScanProgress) -> Unit)? = null,
    ): Result<Bundle> {
        val reqId = nextId.getAndIncrement()
        val res = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Result<Bundle>> { cont ->
                val callback: (Result<Bundle>) -> Unit = { result ->
                    if (cont.isActive) cont.resume(result)
                }
                pending[reqId] = callback
                if (onProgress != null) progressListeners[reqId] = onProgress
                cont.invokeOnCancellation {
                    progressListeners.remove(reqId)
                    pending.remove(reqId)
                    mainHandler.post { queued.removeAll { it.second == reqId } }
                }

                mainHandler.post {
                    if (!pending.containsKey(reqId)) return@post
                    val remote = remoteMessenger
                    if (remote != null) {
                        dispatch(remote, what, reqId, payload)
                        return@post
                    }
                    queued += Triple(what, reqId, payload)
                    if (!bindingInProgress) {
                        bindAttempts = 0
                        startBindOnMain()
                    }
                }
            }
        }
        if (res == null) {
            progressListeners.remove(reqId)
            pending.remove(reqId)
            mainHandler.post { queued.removeAll { it.second == reqId } }
            return Result.failure(TimeoutException("Root IPC request $what timed out after ${timeoutMs}ms"))
        }
        return res
    }

    private fun dispatch(remote: Messenger, what: Int, reqId: Int, payload: Bundle) {
        val msg = Message.obtain(null, what, reqId, 0).apply {
            data = payload
            replyTo = replyMessenger
        }
        try {
            remote.send(msg)
        } catch (t: Throwable) {
            remoteMessenger = null
            progressListeners.remove(reqId)
            pending.remove(reqId)?.invoke(Result.failure(t))
        }
    }

    private companion object {
        const val BIND_TIMEOUT_MS = 6_000L
        const val MAX_BIND_ATTEMPTS = 2
        const val DEFAULT_IPC_TIMEOUT_MS = 15_000L
        const val LONG_IPC_TIMEOUT_MS = 90_000L
    }

    // --- System & Pure-Kotlin File I/O ---

    suspend fun scanHardwareFiles(pcmProbeBin: String? = null): Result<PureRootHardwareScanPayload> = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val ipcFile = File(ipcDir, "hw_scan_${nextId.getAndIncrement()}.json")
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_IPC_FILE, ipcFile.absolutePath)
            if (!pcmProbeBin.isNullOrBlank()) {
                putString(NLSoundRootService.KEY_PCM_PROBE_BIN, pcmProbeBin)
            }
        }
        try {
            sendRequest(NLSoundRootService.MSG_SCAN_HARDWARE_FILES, req).mapCatching { b ->
                if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) {
                    error(b.getString(NLSoundRootService.KEY_MESSAGE, "Hardware scan failed"))
                }
                json.decodeFromString(PureRootHardwareScanPayload.serializer(), ipcFile.readText())
            }
        } finally {
            ipcFile.delete()
        }
    }

    suspend fun readAlsaStreams(): Result<PureRootAlsaStreamsPayload> =
        sendRequest(NLSoundRootService.MSG_READ_ALSA_STREAMS).mapCatching { b ->
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) error("ALSA stream read failed")
            val raw = b.getString(NLSoundRootService.KEY_JSON_PAYLOAD, "{}")
            json.decodeFromString(PureRootAlsaStreamsPayload.serializer(), raw)
        }

    suspend fun readKernelAlsaControls(
        pcmProbeBin: String?,
        cardId: Int = 0,
    ): Result<List<com.nlsound.core.audio.AlsaControlInfo>> = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val ipcFile = File(ipcDir, "alsa_ctl_${nextId.getAndIncrement()}.json")
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_IPC_FILE, ipcFile.absolutePath)
            putInt(NLSoundRootService.KEY_ALSA_CARD_ID, cardId)
            if (!pcmProbeBin.isNullOrBlank()) {
                putString(NLSoundRootService.KEY_PCM_PROBE_BIN, pcmProbeBin)
            }
        }
        try {
            sendRequest(NLSoundRootService.MSG_READ_ALSA_CONTROLS, req).mapCatching { b ->
                if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) {
                    error(b.getString(NLSoundRootService.KEY_MESSAGE, "Kernel ALSA control probe failed"))
                }
                json.decodeFromString(
                    kotlinx.serialization.builtins.ListSerializer(com.nlsound.core.audio.AlsaControlInfo.serializer()),
                    ipcFile.readText(),
                )
            }
        } finally {
            ipcFile.delete()
        }
    }

    suspend fun listAlsaSoundCards(): Result<List<AlsaCardInfo>> =
        sendRequest(NLSoundRootService.MSG_LIST_ALSA_CARDS).mapCatching { b ->
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) error("ALSA card list failed")
            val raw = b.getString(NLSoundRootService.KEY_JSON_PAYLOAD, "[]")
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(AlsaCardInfo.serializer()), raw)
        }

    suspend fun writeKernelAlsaControl(
        pcmProbeBin: String?,
        fallbackTinymixBin: String?,
        cardId: Int,
        controlId: Int,
        controlName: String,
        value: String,
    ): Result<AlsaControlWriteResult> {
        val req = Bundle().apply {
            putInt(NLSoundRootService.KEY_ALSA_CARD_ID, cardId)
            putInt(NLSoundRootService.KEY_ALSA_CONTROL_ID, controlId)
            putString(NLSoundRootService.KEY_ALSA_CONTROL_NAME, controlName)
            putString(NLSoundRootService.KEY_VALUE, value)
            if (!pcmProbeBin.isNullOrBlank()) putString(NLSoundRootService.KEY_PCM_PROBE_BIN, pcmProbeBin)
            if (!fallbackTinymixBin.isNullOrBlank()) putString(NLSoundRootService.KEY_TINYMIX_BIN, fallbackTinymixBin)
        }
        return sendRequest(NLSoundRootService.MSG_WRITE_ALSA_CONTROL, req).mapCatching { b ->
            val raw = b.getString(NLSoundRootService.KEY_JSON_PAYLOAD, "{}")
            json.decodeFromString(AlsaControlWriteResult.serializer(), raw)
        }
    }

    suspend fun detectConflictingModules(): List<ConflictingModuleInfo> {
        val b = sendRequest(NLSoundRootService.MSG_DETECT_CONFLICTS).getOrNull() ?: return emptyList()
        if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) return emptyList()
        val ids = b.getStringArrayList(NLSoundRootService.KEY_MOD_IDS).orEmpty()
        val names = b.getStringArrayList(NLSoundRootService.KEY_MOD_NAMES).orEmpty()
        val flags = b.getIntegerArrayList(NLSoundRootService.KEY_MOD_FLAGS).orEmpty()
        return List(ids.size) { i ->
            val fl = flags.getOrElse(i) { 0 }
            ConflictingModuleInfo(
                moduleId = ids[i],
                name = names.getOrElse(i) { ids[i] },
                isLegacyNlsound = (fl and 1) != 0,
                isStandaloneDaxTune = (fl and 2) != 0,
                touchesAudioFiles = true,
            )
        }
    }

    suspend fun disableConflictingModule(moduleId: String): Boolean {
        val req = Bundle().apply { putString(NLSoundRootService.KEY_MOD_ID, moduleId) }
        return sendRequest(NLSoundRootService.MSG_DISABLE_CONFLICT_MOD, req)
            .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
    }

    suspend fun readBytes(path: String): ByteArray? = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val ipcOut = File(ipcDir, "rd_${nextId.getAndIncrement()}.bin")
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_PATH, path)
            putString(NLSoundRootService.KEY_IPC_FILE, ipcOut.absolutePath)
        }
        try {
            val ok = sendRequest(NLSoundRootService.MSG_FILE_READ, req)
                .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
            if (ok && ipcOut.isFile) ipcOut.readBytes() else null
        } finally {
            ipcOut.delete()
        }
    }

    suspend fun readTextsBatch(paths: List<String>): Map<String, String> = withContext(Dispatchers.IO) {
        val unique = paths.distinct()
        if (unique.isEmpty()) return@withContext emptyMap()
        ipcDir.mkdirs()
        val ipcOut = File(ipcDir, "rdb_${nextId.getAndIncrement()}.json")
        val req = Bundle().apply {
            putStringArrayList(NLSoundRootService.KEY_TARGET_PATHS, ArrayList(unique))
            putString(NLSoundRootService.KEY_IPC_FILE, ipcOut.absolutePath)
        }
        try {
            val ok = sendRequest(NLSoundRootService.MSG_FILE_READ_BATCH, req)
                .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
            if (ok && ipcOut.isFile) {
                runCatching {
                    json.decodeFromString(
                        kotlinx.serialization.builtins.MapSerializer(
                            String.serializer(),
                            String.serializer(),
                        ),
                        ipcOut.readText(),
                    )
                }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }
        } finally {
            ipcOut.delete()
        }
    }

    suspend fun writeBytes(path: String, bytes: ByteArray, mode: String): Boolean = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val ipcIn = File(ipcDir, "wr_${nextId.getAndIncrement()}.bin")
        try {
            ipcIn.writeBytes(bytes)
            val req = Bundle().apply {
                putString(NLSoundRootService.KEY_PATH, path)
                putString(NLSoundRootService.KEY_IPC_FILE, ipcIn.absolutePath)
                putString(NLSoundRootService.KEY_MODE, mode)
            }
            sendRequest(NLSoundRootService.MSG_FILE_WRITE, req)
                .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
        } finally {
            ipcIn.delete()
        }
    }

    suspend fun stat(path: String): Pair<Boolean, Boolean> {
        val req = Bundle().apply { putString(NLSoundRootService.KEY_PATH, path) }
        val b = sendRequest(NLSoundRootService.MSG_FILE_STAT, req).getOrNull() ?: return false to false
        return b.getBoolean(NLSoundRootService.KEY_EXISTS, false) to b.getBoolean(NLSoundRootService.KEY_IS_DIR, false)
    }

    suspend fun mkdirs(path: String): Boolean {
        val req = Bundle().apply { putString(NLSoundRootService.KEY_PATH, path) }
        return sendRequest(NLSoundRootService.MSG_FILE_MKDIRS, req)
            .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
    }

    suspend fun deleteRecursive(path: String): Boolean {
        val req = Bundle().apply { putString(NLSoundRootService.KEY_PATH, path) }
        return sendRequest(NLSoundRootService.MSG_FILE_DELETE, req)
            .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
    }

    suspend fun listDir(path: String): List<String> {
        val req = Bundle().apply { putString(NLSoundRootService.KEY_PATH, path) }
        return sendRequest(NLSoundRootService.MSG_FILE_LIST, req)
            .getOrNull()?.getStringArrayList(NLSoundRootService.KEY_LIST_ITEMS).orEmpty()
    }

    suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean {
        val req = Bundle().apply {
            putStringArrayList(NLSoundRootService.KEY_PROP_NAMES, ArrayList(systemProps.keys))
            putStringArrayList(NLSoundRootService.KEY_PROP_VALUES, ArrayList(systemProps.values))
        }
        return sendRequest(NLSoundRootService.MSG_SAVE_MERGED_SYSTEM_PROPS, req)
            .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
    }

    suspend fun rebuildUnifiedPostFsData(): Boolean =
        sendRequest(NLSoundRootService.MSG_BUILD_UNIFIED_POST_FS)
            .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true

    suspend fun collectIntegrityProbe(
        targetPaths: List<String>,
        managedPropKeys: List<String>,
        checkOemStock: Boolean,
    ): Result<IntegrityProbeSnapshot> = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val ipcOut = File(ipcDir, "integrity_probe_${nextId.getAndIncrement()}.json")
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_IPC_FILE, ipcOut.absolutePath)
            putStringArrayList(NLSoundRootService.KEY_TARGET_PATHS, ArrayList(targetPaths))
            putStringArrayList(NLSoundRootService.KEY_PROP_NAMES, ArrayList(managedPropKeys))
            putBoolean(NLSoundRootService.KEY_CHECK_OEM_STOCK, checkOemStock)
        }
        try {
            sendRequest(NLSoundRootService.MSG_COLLECT_INTEGRITY_PROBE, req).mapCatching { b ->
                if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) {
                    error(b.getString(NLSoundRootService.KEY_MESSAGE, "Integrity probe failed"))
                }
                json.decodeFromString(IntegrityProbeSnapshot.serializer(), ipcOut.readText())
            }
        } finally {
            ipcOut.delete()
        }
    }

    suspend fun readTrueOemStockBytes(systemPath: String): ByteArray? = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val ipcOut = File(ipcDir, "oem_stock_${nextId.getAndIncrement()}.bin")
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_PATH, systemPath)
            putString(NLSoundRootService.KEY_IPC_FILE, ipcOut.absolutePath)
        }
        try {
            val ok = sendRequest(NLSoundRootService.MSG_READ_OEM_STOCK, req)
                .getOrNull()?.getBoolean(NLSoundRootService.KEY_OK, false) == true
            if (ok && ipcOut.isFile) ipcOut.readBytes() else null
        } finally {
            ipcOut.delete()
        }
    }

    suspend fun verifyAcdbFile(
        acdbProbeBin: String?,
        targetAcdbPath: String,
        structuralOnly: Boolean = false,
        requireVendorLib: Boolean = false,
    ): Result<com.nlsound.core.audio.acdb.AcdbVerificationReport> {
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_PATH, targetAcdbPath)
            if (!acdbProbeBin.isNullOrBlank()) {
                putString(NLSoundRootService.KEY_ACDB_PROBE_BIN, acdbProbeBin)
            }
            putBoolean(NLSoundRootService.KEY_STRUCTURAL_ONLY, structuralOnly)
            putBoolean(NLSoundRootService.KEY_REQUIRE_VENDOR_LIB, requireVendorLib)
        }
        return sendRequest(NLSoundRootService.MSG_VERIFY_ACDB_CONTAINER, req).mapCatching { b ->
            val raw = b.getString(NLSoundRootService.KEY_JSON_PAYLOAD, "")
            if (raw.isNotBlank()) {
                json.decodeFromString(com.nlsound.core.audio.acdb.AcdbVerificationReport.serializer(), raw)
            } else {
                com.nlsound.core.audio.acdb.AcdbVerificationReport(
                    ok = b.getBoolean(NLSoundRootService.KEY_OK, false),
                    error = b.getString(NLSoundRootService.KEY_MESSAGE, "Empty verification payload"),
                )
            }
        }
    }

    suspend fun probeSmartPaRuntime(
        pcmProbeBin: String?,
        cardId: Int = 0,
    ): Result<com.nlsound.core.smartpa.model.AmpProbeInput> {
        val req = Bundle().apply {
            putInt(NLSoundRootService.KEY_ALSA_CARD_ID, cardId)
            if (!pcmProbeBin.isNullOrBlank()) {
                putString(NLSoundRootService.KEY_PCM_PROBE_BIN, pcmProbeBin)
            }
        }
        return sendRequest(NLSoundRootService.MSG_PROBE_SMARTPA_RUNTIME, req).mapCatching { b ->
            val raw = b.getString(NLSoundRootService.KEY_JSON_PAYLOAD, "")
            if (raw.isNotBlank()) {
                json.decodeFromString(com.nlsound.core.smartpa.model.AmpProbeInput.serializer(), raw)
            } else {
                com.nlsound.core.smartpa.model.AmpProbeInput(cardId = cardId)
            }
        }
    }

    suspend fun verifyAcdbBytes(
        acdbProbeBin: String?,
        acdbBytes: ByteArray,
        structuralOnly: Boolean = false,
        requireVendorLib: Boolean = false,
    ): Result<com.nlsound.core.audio.acdb.AcdbVerificationReport> = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        // Must end with `.acdb` so Qualcomm's AcdbInitLoadAcdbFile accepts the path directly.
        val stagedAcdb = File(ipcDir, "acdb_verify_${nextId.getAndIncrement()}.acdb")
        try {
            stagedAcdb.writeBytes(acdbBytes)
            verifyAcdbFile(
                acdbProbeBin = acdbProbeBin,
                targetAcdbPath = stagedAcdb.absolutePath,
                structuralOnly = structuralOnly,
                requireVendorLib = requireVendorLib,
            )
        } finally {
            stagedAcdb.delete()
        }
    }

    // --- Dolby Atmos DAX3 Operations ---

    suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> =
        sendRequest(NLSoundRootService.MSG_PROBE_DOLBY).mapCatching { b ->
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) {
                error(b.getString(NLSoundRootService.KEY_MESSAGE, "Dolby probe failed"))
            }
            val srcType = runCatching {
                ConfigSourceType.valueOf(b.getString(NLSoundRootService.KEY_SOURCE_TYPE, "OEM_STOCK"))
            }.getOrDefault(ConfigSourceType.OEM_STOCK)
            DolbyDeviceEnvironment(
                rootUid = b.getInt(NLSoundRootService.KEY_UID, -1),
                rootPid = b.getInt(NLSoundRootService.KEY_PID, -1),
                selinuxContext = b.getString(NLSoundRootService.KEY_SELINUX, "unknown"),
                daxVersion = b.getString(NLSoundRootService.KEY_DAX_VERSION, ""),
                halInfo = b.getString(NLSoundRootService.KEY_HAL_INFO, ""),
                activeXmlPath = b.getString(NLSoundRootService.KEY_XML_PATH, ""),
                spatializerXmlPath = b.getString(NLSoundRootService.KEY_SPATIALIZER_PATH, ""),
                sqliteDbPath = b.getString(NLSoundRootService.KEY_DB_PATH, ""),
                sqliteDbSizeKb = b.getLong(NLSoundRootService.KEY_DB_SIZE_KB, 0L),
                sqliteSignatureMd5 = b.getString(NLSoundRootService.KEY_DB_MD5, ""),
                activeProfileId = b.getInt(NLSoundRootService.KEY_ACTIVE_PROFILE, -1),
                dapEnabled = b.getBoolean(NLSoundRootService.KEY_DAP_ENABLED, false),
                externalMod = ExternalModInfo(
                    sourceType = srcType,
                    moduleId = b.getString(NLSoundRootService.KEY_MOD_ID, ""),
                    sourcePath = b.getString(NLSoundRootService.KEY_MOD_SOURCE_PATH, ""),
                    activeSha256 = b.getString(NLSoundRootService.KEY_ACTIVE_SHA256, ""),
                    oemStockSha256 = b.getString(NLSoundRootService.KEY_OEM_SHA256, ""),
                    conflictWithOverlay = b.getBoolean(NLSoundRootService.KEY_CONFLICT, false),
                    lastCommittedSha256 = b.getString(NLSoundRootService.KEY_LAST_COMMIT_SHA, ""),
                ),
                goldenBackupExists = b.getBoolean(NLSoundRootService.KEY_GOLDEN_EXISTS, false),
                dolbyOverlayInstalled = b.getBoolean(NLSoundRootService.KEY_MODULE_INSTALLED, false),
                dapCoreVersion = b.getString(NLSoundRootService.KEY_DAP_CORE_VERSION, ""),
                xmlFormatVersion = b.getString(NLSoundRootService.KEY_XML_FORMAT_VERSION, ""),
                xmlToolVersion = b.getString(NLSoundRootService.KEY_XML_TOOL_VERSION, ""),
                oemPropVersion = b.getString(NLSoundRootService.KEY_OEM_PROP_VERSION, ""),
                customBinaryModId = b.getString(NLSoundRootService.KEY_CUSTOM_BIN_MOD, ""),
                activeTuningsByPort = parseTuningPortMap(b),
                health = b.getString(NLSoundRootService.KEY_HEALTH_JSON, "").takeIf { it.isNotBlank() }?.let { raw ->
                    runCatching { json.decodeFromString(DolbyHealthReport.serializer(), raw) }.getOrNull()
                } ?: DolbyHealthReport(),
            )
        }

    suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_XML_PATH, activeXmlPath)
            putString(NLSoundRootService.KEY_IPC_DIR, ipcDir.absolutePath)
        }
        sendRequest(NLSoundRootService.MSG_LOAD_DOLBY_XML_LAYERS, req).mapCatching { b ->
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) {
                error(b.getString(NLSoundRootService.KEY_MESSAGE, "Load XML failed"))
            }
            val activeFile = File(b.getString(NLSoundRootService.KEY_ACTIVE_IPC_FILE, ""))
            val oemPath = b.getString(NLSoundRootService.KEY_OEM_IPC_FILE, "")
            val oemText = if (oemPath.isNotEmpty() && File(oemPath).exists()) File(oemPath).readText() else null
            XmlLayersResult(activeXml = activeFile.readText(), oemStockXml = oemText)
        }
    }

    suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult> {
        val req = Bundle().apply { putByteArray(NLSoundRootService.KEY_PACKET, packet) }
        return sendRequest(NLSoundRootService.MSG_DOLBY_LIVE_APPLY, req).map { b ->
            LiveApplyResult(
                success = b.getBoolean(NLSoundRootService.KEY_OK, false),
                statusCode = b.getInt(NLSoundRootService.KEY_STATUS_CODE, -1),
                message = b.getString(NLSoundRootService.KEY_MESSAGE, ""),
            )
        }
    }

    suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult> {
        val req = Bundle().apply { putBoolean(NLSoundRootService.KEY_BYPASS_FLAG, bypass) }
        return sendRequest(NLSoundRootService.MSG_DOLBY_SET_BYPASS, req).map { b ->
            LiveApplyResult(
                success = b.getBoolean(NLSoundRootService.KEY_OK, false),
                statusCode = b.getInt(NLSoundRootService.KEY_STATUS_CODE, -1),
                message = b.getString(NLSoundRootService.KEY_MESSAGE, ""),
            )
        }
    }

    suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String> = withContext(Dispatchers.IO) {
        val direct = SystemDolbyProfileBridge.tryOplusBinderSwitch(context, profileId, profileName)
        val oplusOk = direct != null && direct.first
        if (oplusOk) runCatching { Thread.sleep(45L) }
        val req = Bundle().apply {
            putInt(NLSoundRootService.KEY_PROFILE_ID, profileId)
            putString(NLSoundRootService.KEY_PROFILE_NAME, profileName)
            putBoolean(NLSoundRootService.KEY_OPLUS_ALREADY_CALLED, oplusOk)
        }
        sendRequest(NLSoundRootService.MSG_DOLBY_SET_SYSTEM_PROFILE, req).mapCatching { b ->
            val rootMsg = b.getString(NLSoundRootService.KEY_MESSAGE, "")
            val rootOk = b.getBoolean(NLSoundRootService.KEY_OK, false)
            if (!oplusOk && !rootOk) error(rootMsg.ifBlank { direct?.second ?: "Profile switch failed" })
            listOfNotNull(direct?.second?.takeIf { oplusOk }, rootMsg.takeIf { it.isNotBlank() }).joinToString(" · ")
        }
    }

    suspend fun readDolbyLiveState(): Result<LiveSqliteState> =
        sendRequest(NLSoundRootService.MSG_DOLBY_READ_LIVE_SQLITE).mapCatching { b ->
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) {
                error(b.getString(NLSoundRootService.KEY_MESSAGE, "SQLite read failed"))
            }
            LiveSqliteState(
                profileId = b.getInt(NLSoundRootService.KEY_ACTIVE_PROFILE, -1),
                dapEnabled = b.getBoolean(NLSoundRootService.KEY_DAP_ENABLED, true),
                activeTuningsByPort = parseTuningPortMap(b),
            )
        }

    suspend fun commitDolbySystemlessXml(
        targetXmlPath: String,
        patchedXml: String,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val staged = File(ipcDir, "staged_dax_commit.xml").apply { writeText(patchedXml) }
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_XML_PATH, targetXmlPath)
            putString(NLSoundRootService.KEY_STAGED_FILE, staged.absolutePath)
            putString(NLSoundRootService.KEY_APP_VER_NAME, appVersionName)
            putInt(NLSoundRootService.KEY_APP_VER_CODE, appVersionCode)
        }
        sendRequest(NLSoundRootService.MSG_DOLBY_COMMIT_SYSTEMLESS, req).mapCatching { b ->
            val msg = b.getString(NLSoundRootService.KEY_MESSAGE, "")
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) error(msg)
            msg
        }
    }

    suspend fun clearDolbyOverlayOnly(): Result<String> =
        sendRequest(NLSoundRootService.MSG_DOLBY_CLEAR_OVERLAY).mapCatching { b ->
            val msg = b.getString(NLSoundRootService.KEY_MESSAGE, "")
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) error(msg)
            msg
        }

    suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult> =
        sendRequest(NLSoundRootService.MSG_DOLBY_TEE_VERIFY).map { b ->
            val keys = b.getStringArrayList(NLSoundRootService.KEY_TEE_KEYS).orEmpty()
            val vals = b.getStringArrayList(NLSoundRootService.KEY_TEE_VALS).orEmpty()
            val parsed = linkedMapOf<String, String>()
            for (i in 0 until minOf(keys.size, vals.size)) parsed[keys[i]] = vals[i]
            TeeVerificationResult(
                success = b.getBoolean(NLSoundRootService.KEY_OK, false),
                lines = b.getStringArrayList(NLSoundRootService.KEY_TEE_LINES).orEmpty(),
                parsedParams = parsed,
                error = b.getString(NLSoundRootService.KEY_MESSAGE, ""),
            )
        }

    suspend fun scanAudioPropTruth(
        scannerBinPath: String,
        forceRescan: Boolean = false,
        cacheOnly: Boolean = false,
        onProgress: ((com.nlsound.core.audio.PropScanProgress) -> Unit)? = null,
    ): Result<com.nlsound.core.audio.PropTruthReport> = withContext(Dispatchers.IO) {
        ipcDir.mkdirs()
        val outFile = File(ipcDir, "prop_truth_${nextId.getAndIncrement()}.json")
        try {
            sendRequest(
                NLSoundRootService.MSG_SCAN_AUDIO_PROP_TRUTH,
                Bundle().apply {
                    putString(NLSoundRootService.KEY_IPC_FILE, outFile.absolutePath)
                    putString(NLSoundRootService.KEY_SCANNER_BIN, scannerBinPath)
                    putBoolean(NLSoundRootService.KEY_FORCE_RESCAN, forceRescan)
                    putBoolean(NLSoundRootService.KEY_CACHE_ONLY, cacheOnly)
                },
                onProgress = onProgress,
            ).mapCatching { b ->
                if (outFile.isFile && outFile.length() > 0L) {
                    json.decodeFromString(com.nlsound.core.audio.PropTruthReport.serializer(), outFile.readText())
                } else {
                    com.nlsound.core.audio.PropTruthReport(
                        isComplete = false,
                        errorMessage = b.getString(NLSoundRootService.KEY_MESSAGE, "Prop truth scan failed"),
                    )
                }
            }
        } finally {
            outFile.delete()
        }
    }

    suspend fun scanDolbyProperties(scannerBinPath: String): Result<List<DolbySystemProperty>> =
        sendRequest(
            NLSoundRootService.MSG_DOLBY_SCAN_PROPS,
            Bundle().apply { putString(NLSoundRootService.KEY_SCANNER_BIN, scannerBinPath) },
        ).mapCatching { b ->
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) {
                error(b.getString(NLSoundRootService.KEY_MESSAGE, "Property scan failed"))
            }
            val names = b.getStringArrayList(NLSoundRootService.KEY_PROP_NAMES).orEmpty()
            val values = b.getStringArrayList(NLSoundRootService.KEY_PROP_VALUES).orEmpty()
            val persisted = b.getStringArrayList(NLSoundRootService.KEY_PROP_PERSISTED).orEmpty()
            val statuses = b.getStringArrayList(NLSoundRootService.KEY_PROP_STATUSES).orEmpty()
            val subsystems = b.getStringArrayList(NLSoundRootService.KEY_PROP_SUBSYSTEMS).orEmpty()
            val kinds = b.getStringArrayList(NLSoundRootService.KEY_PROP_KINDS).orEmpty()
            val ranges = b.getStringArrayList(NLSoundRootService.KEY_PROP_RANGES).orEmpty()
            val defaults = b.getStringArrayList(NLSoundRootService.KEY_PROP_DEFAULTS).orEmpty()
            val binaries = b.getStringArrayList(NLSoundRootService.KEY_PROP_BINARIES).orEmpty()
            val notes = b.getStringArrayList(NLSoundRootService.KEY_PROP_NOTES).orEmpty()

            List(names.size) { i ->
                val name = names[i]
                DolbySystemProperty(
                    name = name,
                    currentValue = values.getOrElse(i) { "" },
                    persistedValue = persisted.getOrElse(i) { "" },
                    status = runCatching {
                        PropVerificationStatus.valueOf(statuses.getOrElse(i) { "UNVERIFIED_PLACEBO" })
                    }.getOrDefault(PropVerificationStatus.UNVERIFIED_PLACEBO),
                    subsystem = runCatching {
                        PropSubsystem.valueOf(subsystems.getOrElse(i) { "UNKNOWN" })
                    }.getOrDefault(PropSubsystem.UNKNOWN),
                    valueKind = runCatching {
                        PropValueKind.valueOf(kinds.getOrElse(i) { "STRING" })
                    }.getOrDefault(PropValueKind.STRING),
                    rangeHint = ranges.getOrElse(i) { "" },
                    defaultValue = defaults.getOrElse(i) { "" },
                    verifiedBinaries = binaries.getOrElse(i) { "" }.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                    isReadOnly = name.startsWith("ro."),
                    note = notes.getOrElse(i) { "" },
                )
            }
        }

    suspend fun setDolbyProperty(
        key: String,
        value: String,
        persistToModule: Boolean,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> {
        val req = Bundle().apply {
            putString(NLSoundRootService.KEY_PROP_KEY, key)
            putString(NLSoundRootService.KEY_PROP_VAL, value)
            putBoolean(NLSoundRootService.KEY_PROP_PERSIST_FLAG, persistToModule)
            putString(NLSoundRootService.KEY_APP_VER_NAME, appVersionName)
            putInt(NLSoundRootService.KEY_APP_VER_CODE, appVersionCode)
        }
        return sendRequest(NLSoundRootService.MSG_DOLBY_SET_PROP, req).mapCatching { b ->
            val msg = b.getString(NLSoundRootService.KEY_MESSAGE, "")
            if (!b.getBoolean(NLSoundRootService.KEY_OK, false)) error(msg)
            msg
        }
    }

    private fun parseTuningPortMap(b: Bundle): Map<String, String> {
        val ports = b.getStringArrayList(NLSoundRootService.KEY_TUNING_PORTS).orEmpty()
        val names = b.getStringArrayList(NLSoundRootService.KEY_TUNING_NAMES).orEmpty()
        val out = linkedMapOf<String, String>()
        for (i in 0 until minOf(ports.size, names.size)) out[ports[i]] = names[i]
        return out
    }

    fun release() {
        mainHandler.post {
            val conn = connection
            connection = null
            bindAttempts = 0
            if (conn != null) {
                runCatching { RootService.unbind(conn) }
            }
            failAllInFlightOnMain(CancellationException("NLSoundRootClient released"))
        }
    }
}
