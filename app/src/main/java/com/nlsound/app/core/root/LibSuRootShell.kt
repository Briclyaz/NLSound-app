package com.nlsound.app.core.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Base64
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import com.topjohnwu.superuser.nio.FileSystemManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

class LibSuRootShell(
    private val context: Context,
) : RootShell {

    override val isReadOnlyDemo: Boolean = false

    @Volatile
    private var fsManager: FileSystemManager? = null

    private val nativeTinymix: String
        get() = File(context.applicationInfo.nativeLibraryDir, "libtinymix_ext.so").absolutePath

    override val tinymixPath: String
        get() {
            val deployed = "/data/adb/modules/nlsound_engine/system/bin/tinymix_ext"
            return if (File(nativeTinymix).exists()) nativeTinymix else deployed
        }

    suspend fun bindServiceIfAvailable() {
        if (fsManager != null) return
        val connected = withTimeoutOrNull(3000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val intent = Intent(context, NLSoundRootService::class.java)
                    val conn = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                            if (service != null) {
                                fsManager = FileSystemManager.getRemote(service)
                            }
                            if (cont.isActive) cont.resume(fsManager != null)
                        }

                        override fun onServiceDisconnected(name: ComponentName?) {
                            fsManager = null
                        }
                    }
                    try {
                        RootService.bind(intent, conn)
                    } catch (_: Throwable) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
            }
        }
        if (connected != true) {
            fsManager = null
        }
    }

    private fun pathPrefix(): String {
        val libDir = context.applicationInfo.nativeLibraryDir
        return "export PATH=\"/data/adb/ap/bin:/data/adb/ksu/bin:/data/adb/magisk:/data/adb/modules/nlsound_engine/system/bin:$libDir:/system/bin:/vendor/bin:\$PATH\""
    }

    override suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val res = Shell.cmd(pathPrefix(), command).to(out, err).exec()
        ShellResult(exitCode = res.code, stdout = out, stderr = err)
    }

    override suspend fun execLines(commands: List<String>): ShellResult = withContext(Dispatchers.IO) {
        if (commands.isEmpty()) return@withContext ShellResult(0, emptyList())
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val all = buildList {
            add(pathPrefix())
            addAll(commands)
        }
        val res = Shell.cmd(*all.toTypedArray()).to(out, err).exec()
        ShellResult(exitCode = res.code, stdout = out, stderr = err)
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val fs = fsManager
        if (fs != null) {
            try {
                return@withContext fs.getFile(path).exists()
            } catch (_: Throwable) {
            }
        }
        exec("[ -e ${shellQuote(path)} ]").isSuccess
    }

    override suspend fun isDirectory(path: String): Boolean = withContext(Dispatchers.IO) {
        val fs = fsManager
        if (fs != null) {
            try {
                return@withContext fs.getFile(path).isDirectory
            } catch (_: Throwable) {
            }
        }
        exec("[ -d ${shellQuote(path)} ]").isSuccess
    }

    override suspend fun readText(path: String): String? = withContext(Dispatchers.IO) {
        readBytes(path)?.toString(Charsets.UTF_8)
    }

    override suspend fun readBytes(path: String): ByteArray? = withContext(Dispatchers.IO) {
        val fs = fsManager
        if (fs != null) {
            try {
                val f = fs.getFile(path)
                if (!f.exists() || f.isDirectory) return@withContext null
                return@withContext f.newInputStream().use { it.readBytes() }
            } catch (_: Throwable) {
            }
        }
        val res = exec("base64 ${shellQuote(path)} 2>/dev/null")
        if (!res.isSuccess || res.stdout.isEmpty()) return@withContext null
        val joined = res.stdout.joinToString("")
        try {
            Base64.decode(joined, Base64.DEFAULT)
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun writeText(path: String, content: String, modeOctal: String): Boolean {
        return writeBytes(path, content.toByteArray(Charsets.UTF_8), modeOctal)
    }

    override suspend fun writeBytes(path: String, bytes: ByteArray, modeOctal: String): Boolean =
        withContext(Dispatchers.IO) {
            val parent = File(path).parent
            if (parent != null) mkdirs(parent)

            val fs = fsManager
            if (fs != null) {
                try {
                    val tmpPath = "$path.nls.tmp"
                    val tmpFile = fs.getFile(tmpPath)
                    tmpFile.newOutputStream().use { it.write(bytes) }
                    val moved = exec(
                        "mv -f ${shellQuote(tmpPath)} ${shellQuote(path)} && " +
                            "chmod $modeOctal ${shellQuote(path)} && chown 0:0 ${shellQuote(path)}"
                    ).isSuccess
                    if (moved) return@withContext true
                } catch (_: Throwable) {
                }
            }

            // Atomic write via app cache temp file to avoid command line arg limits
            val localTmp = File.createTempFile("nls_stage_", ".bin", context.cacheDir)
            try {
                localTmp.writeBytes(bytes)
                val qTmp = shellQuote(localTmp.absolutePath)
                val qDst = shellQuote(path)
                exec(
                    "cp -f $qTmp $qDst && chmod $modeOctal $qDst && chown 0:0 $qDst"
                ).isSuccess
            } finally {
                localTmp.delete()
            }
        }

    override suspend fun mkdirs(path: String): Boolean = withContext(Dispatchers.IO) {
        val fs = fsManager
        if (fs != null) {
            try {
                val f = fs.getFile(path)
                if (f.exists() || f.mkdirs()) return@withContext true
            } catch (_: Throwable) {
            }
        }
        exec("mkdir -p ${shellQuote(path)}").isSuccess
    }

    override suspend fun deleteRecursive(path: String): Boolean = withContext(Dispatchers.IO) {
        exec("rm -rf ${shellQuote(path)}").isSuccess
    }

    override suspend fun copyFile(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        val parent = File(dst).parent
        if (parent != null) mkdirs(parent)
        exec("cp -af ${shellQuote(src)} ${shellQuote(dst)}").isSuccess
    }

    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String): Boolean =
        withContext(Dispatchers.IO) {
            exec(
                "chcon --reference=${shellQuote(referencePath)} ${shellQuote(targetPath)} 2>/dev/null || " +
                    "chcon u:object_r:vendor_configs_file:s0 ${shellQuote(targetPath)} 2>/dev/null"
            ).isSuccess
        }

    override suspend fun getProp(key: String): String = withContext(Dispatchers.IO) {
        exec("getprop ${shellQuote(key)}").stdout.firstOrNull()?.trim().orEmpty()
    }

    override suspend fun setPersistProp(key: String, value: String): Boolean =
        withContext(Dispatchers.IO) {
            exec(
                "(command -v resetprop >/dev/null 2>&1 && resetprop -p ${shellQuote(key)} ${shellQuote(value)}) || " +
                    "setprop ${shellQuote(key)} ${shellQuote(value)}"
            ).isSuccess
        }

    override suspend fun deleteProp(key: String): Boolean = withContext(Dispatchers.IO) {
        exec(
            "(command -v resetprop >/dev/null 2>&1 && resetprop -p --delete ${shellQuote(key)}) || " +
                "(command -v resetprop >/dev/null 2>&1 && resetprop --delete ${shellQuote(key)}) || true"
        ).isSuccess
    }
}
