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
            .filter { f -> !f.name.contains('@') && f.isDirectory }
            .sortedBy { it.absolutePath }
    }

    fun discoverAllRoots(): Pair<List<File>, List<File>> =
        discoverFirmwareRoots() to discoverApexRoots()

    internal fun isSymlink(file: File): Boolean = runCatching {
        OsConstants.S_ISLNK(Os.lstat(file.absolutePath).st_mode)
    }.getOrDefault(false)
}
