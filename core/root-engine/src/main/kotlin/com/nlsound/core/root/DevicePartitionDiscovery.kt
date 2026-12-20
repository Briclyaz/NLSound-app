package com.nlsound.core.root

import android.system.Os
import android.system.OsConstants
import java.io.File

/**
 * Exclusion-based Android root partition discovery matching Overridify's Ground-Truth strategy:
 * walks `/` directly and skips only directories guaranteed not to hold firmware binaries,
 * automatically discovering every OEM partition (`/my_stock`, `/vgc`, `/my_heytap`, `/mi_ext`,
 * `/cust`, `/prism`, `/optics`, `/vendor_dlkm`, etc.) without hardcoded partition whitelists.
 */
object DevicePartitionDiscovery {

    private val EXCLUDED_ROOT_DIRS = setOf(
        "proc", "sys", "dev", "data", "data_mirror", "storage", "sdcard", "mnt",
        "apex", "config", "metadata", "lost+found", "tmp", "linkerconfig",
        "bugreports", "debug_ramdisk", "bootstrap-apex", "acct", "cache", "d",
        "etc", "bin", "sbin", "lib", "lib64",
        "system_dlkm", "vendor_dlkm", "odm_dlkm",
        "postinstall", "second_stage_resources", "special_preload",
    )

    private val EXCLUDED_NON_AUDIO_AOSP_APEXES = setOf(
        "com.android.adbd", "com.android.adservices", "com.android.appsearch",
        "com.android.art", "com.android.cellbroadcast", "com.android.compos",
        "com.android.conscrypt", "com.android.crashrecovery", "com.android.devicelock",
        "com.android.extservices", "com.android.healthfitness", "com.android.i18n",
        "com.android.ipsec", "com.android.neuralnetworks", "com.android.nfcservices",
        "com.android.ondevicepersonalization", "com.android.os.statsd",
        "com.android.permission", "com.android.profiling", "com.android.resolv",
        "com.android.rkpd", "com.android.runtime", "com.android.scheduling",
        "com.android.sdkext", "com.android.telephony", "com.android.tethering",
        "com.android.tzdata", "com.android.uprobestats", "com.android.uwb",
        "com.android.virt", "com.android.wifi",
    )

    fun discoverFirmwareRoots(): List<File> {
        val entries = File("/").listFiles() ?: return emptyList()
        return entries
            .filter { f ->
                val name = f.name
                if (name in EXCLUDED_ROOT_DIRS) return@filter false
                f.isDirectory && !isSymlink(f)
            }
            .sortedBy { it.absolutePath }
    }

    fun discoverApexRoots(): List<File> {
        val apexDir = File("/apex")
        if (!apexDir.isDirectory) return emptyList()
        val entries = apexDir.listFiles() ?: return emptyList()
        return entries
            .filter { f ->
                val name = f.name
                if (name.contains('@') || name in EXCLUDED_NON_AUDIO_AOSP_APEXES) return@filter false
                if (name.startsWith("com.android.hardware.") &&
                    !name.contains("audio") &&
                    !name.contains("sound") &&
                    !name.contains("bluetooth")
                ) {
                    return@filter false
                }
                f.isDirectory
            }
            .sortedBy { it.absolutePath }
    }

    fun discoverAllRoots(): Pair<List<File>, List<File>> =
        discoverFirmwareRoots() to discoverApexRoots()

    internal fun lstatOrNull(path: String): android.system.StructStat? = runCatching {
        Os.lstat(path)
    }.getOrNull()

    internal fun isSymlink(file: File): Boolean = runCatching {
        OsConstants.S_ISLNK(Os.lstat(file.absolutePath).st_mode)
    }.getOrDefault(false)
}
