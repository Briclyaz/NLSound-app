package com.nlsound.core.root

import java.io.File
import java.io.FileInputStream

/**
 * Exhaustive, zero-hardcode target collector for `liboverridify_scan.so`.
 * Uses [DevicePartitionDiscovery] exclusion-based root traversal plus live `/proc/<pid>/maps`
 * for active audio/Bluetooth/Dolby processes so exotic OEM partitions and non-standard library
 * names are never missed.
 */
object OverridifyTargetCollector {

    data class ScanTargets(
        val elfPaths: List<String>,
        val dexPaths: List<String>,
        val rcPaths: List<String>,
        val propFilePaths: List<String>,
    )

    private const val MIN_ELF_BYTES = 1024L
    private const val MAX_ELF_BYTES = 32L * 1024L * 1024L

    private val ELF_SUBDIRS = listOf(
        "bin", "bin/hw", "lib64", "lib",
        "system/bin", "system/lib64", "system/lib",
        "product/bin", "product/bin/hw", "product/lib64",
    )

    private val FRAMEWORK_SUBDIRS = listOf("framework", "system/framework")
    private val APP_SUBDIRS = listOf("app", "priv-app")

    private val AUDIO_APK_KEYWORDS = listOf(
        "bluetooth", "audio", "dolby", "dax", "sound",
        "dirac", "dts", "waves", "musicfx", "misound", "spatial",
    )

    private val PROC_NAME_KEYWORDS = listOf(
        "audioserver", "hardware.audio", "audio-hal", "dolby", "dax",
        "bluetooth", "mediaserver", "media.swcodec", "media.extractor",
    )

    fun collect(liveProps: Map<String, String> = emptyMap()): ScanTargets {
        val (fwRoots, apexRoots) = DevicePartitionDiscovery.discoverAllRoots()
        val allRoots = fwRoots + apexRoots

        val elfPaths = LinkedHashSet<String>()
        val dexPaths = LinkedHashSet<String>()
        val rcPaths = LinkedHashSet<String>()
        val propFiles = LinkedHashSet<String>()

        // 1. ELF scan roots
        for (root in allRoots) {
            for (sub in ELF_SUBDIRS) {
                val dir = File(root, sub)
                if (!dir.isDirectory) continue
                val inBin = sub.endsWith("bin") || sub.endsWith("bin/hw")
                dir.walkTopDown()
                    .maxDepth(3)
                    .filter { f ->
                        if (!f.isFile || DevicePartitionDiscovery.isSymlink(f)) return@filter false
                        val len = f.length()
                        if (len < MIN_ELF_BYTES || len > MAX_ELF_BYTES) return@filter false
                        (f.name.endsWith(".so") || inBin) && hasElfMagic(f)
                    }
                    .forEach { elfPaths += it.absolutePath }
            }

            // JNI libs in app/priv-app (e.g., libbluetooth_jni.so)
            for (appSub in APP_SUBDIRS) {
                val appDir = File(root, appSub)
                if (!appDir.isDirectory) continue
                val children = appDir.listFiles() ?: continue
                for (pkgDir in children) {
                    if (!pkgDir.isDirectory) continue
                    val pkgLow = pkgDir.name.lowercase()
                    val isApex = root.absolutePath.startsWith("/apex/")
                    val relevantApp = isApex || AUDIO_APK_KEYWORDS.any { pkgLow.contains(it) }
                    if (!relevantApp) continue

                    pkgDir.walkTopDown()
                        .maxDepth(3)
                        .filter { f ->
                            if (!f.isFile || DevicePartitionDiscovery.isSymlink(f)) return@filter false
                            when {
                                f.name.endsWith(".apk") -> true
                                f.name.endsWith(".so") && f.length() in MIN_ELF_BYTES..MAX_ELF_BYTES -> hasElfMagic(f)
                                else -> false
                            }
                        }
                        .forEach { f ->
                            if (f.name.endsWith(".apk")) dexPaths += f.absolutePath
                            else elfPaths += f.absolutePath
                        }
                }
            }

            // Framework JARs
            for (fwSub in FRAMEWORK_SUBDIRS) {
                val fwDir = File(root, fwSub)
                if (!fwDir.isDirectory) continue
                fwDir.walkTopDown()
                    .maxDepth(2)
                    .filter { f -> f.isFile && !DevicePartitionDiscovery.isSymlink(f) && f.name.endsWith(".jar") }
                    .forEach { dexPaths += it.absolutePath }
            }
        }

        // 2. Live /proc/<pid>/maps safeguard for active audio/BT/Dolby processes
        collectFromLiveProcMaps(elfPaths)

        // 3. Init .rc files (/init*.rc + fwRoots + apexRoots)
        File("/").listFiles()?.forEach { f ->
            if (f.isFile && f.name.startsWith("init") && f.name.endsWith(".rc")) {
                rcPaths += f.absolutePath
            }
        }
        for (root in allRoots) {
            if (!root.isDirectory) continue
            root.walkTopDown()
                .maxDepth(4)
                .filter { f -> f.isFile && !DevicePartitionDiscovery.isSymlink(f) && f.name.endsWith(".rc") }
                .forEach { rcPaths += it.absolutePath }
        }

        // 4. *.prop files across all fwRoots (+ active RSC / cust.prop)
        for (root in fwRoots) {
            root.walkTopDown()
                .maxDepth(5)
                .filter { f ->
                    if (!f.isFile || DevicePartitionDiscovery.isSymlink(f)) return@filter false
                    val n = f.name
                    val p = f.absolutePath
                    val isProp = n.endsWith(".prop") || n.endsWith("default.prop") || n.endsWith("prop.default")
                    isProp && !p.contains("/cust/") && !p.contains("/etc/rsc/")
                }
                .forEach { propFiles += it.absolutePath }
        }
        for (key in listOf("ro.vendor.vnd.current_rsc_path", "ro.sys.current_rsc_path")) {
            val rscPath = liveProps[key]?.trim().orEmpty()
            if (rscPath.isNotEmpty()) {
                val rscDir = File(rscPath)
                if (rscDir.isDirectory) {
                    rscDir.listFiles()?.filter { it.isFile && it.name.endsWith(".prop") }
                        ?.forEach { propFiles += it.absolutePath }
                }
            }
        }
        val custReg = liveProps["ro.miui.region"]?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() }
            ?: liveProps["persist.sys.country"]?.trim()?.lowercase().orEmpty()
        if (custReg.isNotEmpty()) {
            for (cd in listOf("/system_ext/cust", "/product/cust", "/cust")) {
                val f = File("$cd/$custReg/cust.prop")
                if (f.isFile) propFiles += f.absolutePath
            }
        }

        return ScanTargets(
            elfPaths = elfPaths.toList().sorted(),
            dexPaths = dexPaths.toList().sorted(),
            rcPaths = rcPaths.toList().sorted(),
            propFilePaths = propFiles.toList().sorted(),
        )
    }

    private fun collectFromLiveProcMaps(out: MutableSet<String>) {
        val procDirs = File("/proc").listFiles { f -> f.isDirectory && f.name.all(Char::isDigit) } ?: return
        for (proc in procDirs) {
            val cmdline = runCatching {
                File(proc, "cmdline").readBytes().toString(Charsets.UTF_8).replace('\u0000', ' ').trim()
            }.getOrDefault("")
            if (cmdline.isEmpty()) continue
            val lowCmd = cmdline.lowercase()
            if (PROC_NAME_KEYWORDS.none { lowCmd.contains(it) }) continue

            val mapsText = runCatching { File(proc, "maps").readText() }.getOrNull() ?: continue
            for (line in mapsText.lineSequence()) {
                val pathStart = line.indexOf('/')
                if (pathStart < 0) continue
                val rawPath = line.substring(pathStart).substringBefore(" (deleted)").trim()
                if (!rawPath.endsWith(".so") && !rawPath.contains("/bin/")) continue
                if (rawPath.startsWith("/data/app/") || rawPath.startsWith("/dev/") || rawPath.startsWith("/memfd:")) continue
                val f = File(rawPath)
                if (f.isFile && f.length() in MIN_ELF_BYTES..MAX_ELF_BYTES && hasElfMagic(f)) {
                    out += rawPath
                }
            }
        }
    }

    private fun hasElfMagic(file: File): Boolean = runCatching {
        FileInputStream(file).use { fis ->
            val magic = ByteArray(4)
            fis.read(magic) == 4 &&
                magic[0] == 0x7F.toByte() &&
                magic[1] == 'E'.code.toByte() &&
                magic[2] == 'L'.code.toByte() &&
                magic[3] == 'F'.code.toByte()
        }
    }.getOrDefault(false)
}
