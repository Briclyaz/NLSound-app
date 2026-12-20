package com.nlsound.core.root

import android.system.OsConstants
import java.io.File

/**
 * Exclusion-based, zero-hardcode target collector for `liboverridify_scan.so`.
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

    private data class InodeKey(val dev: Long, val ino: Long)

    private const val MIN_ELF_BYTES = 1024L
    private const val MAX_ELF_BYTES = 32L * 1024L * 1024L

    // Scanner is ELFCLASS64-only; skip 32-bit lib/ and system/lib/.
    private val ELF_SUBDIRS = listOf(
        "bin", "bin/hw", "lib64",
        "system/bin", "system/lib64",
        "product/bin", "product/bin/hw", "product/lib64",
    )

    private val EXCLUDED_LIB64_SUBDIRS = setOf(
        "camera", "egl", "vulkan", "gpu", "opencl",
        "aiboost", "aiframe", "rfsa", "qnn", "snpe", "neuralnetworks", "npu",
        "drm", "mediadrm", "mediacas", "bionic", "bootstrap",
    )

    private val EXCLUDED_RC_PROP_SUBDIRS = setOf(
        "lib", "lib64", "bin", "xbin", "app", "priv-app", "framework",
        "fonts", "media", "firmware", "overlay", "rfs", "dsp", "camera",
        "wallpaper", "preload", "usr", "tts", "apex", "data-app", "del-app",
        "reserve", "regionSwitch", "SimSwitchFirstTime",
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
        val seenElfInodes = HashSet<InodeKey>()
        val dexPaths = LinkedHashSet<String>()
        val seenDexInodes = HashSet<InodeKey>()
        val rcPaths = LinkedHashSet<String>()
        val seenRcInodes = HashSet<InodeKey>()
        val propFiles = LinkedHashSet<String>()
        val seenPropInodes = HashSet<InodeKey>()

        // 1. ELF64 scan roots (magic check delegated to 8-threaded native C scanner)
        for (root in allRoots) {
            val isApex = root.absolutePath.startsWith("/apex/")
            for (sub in ELF_SUBDIRS) {
                val dir = File(root, sub)
                val dst = DevicePartitionDiscovery.lstatOrNull(dir.absolutePath) ?: continue
                if (OsConstants.S_ISLNK(dst.st_mode) || !OsConstants.S_ISDIR(dst.st_mode)) continue
                val inBin = sub.endsWith("bin") || sub.endsWith("bin/hw")
                val excludedDirs = if (sub.endsWith("lib64")) EXCLUDED_LIB64_SUBDIRS else emptySet()
                walkNoSymlinks(dir, maxDepth = 3, excludedDirNames = excludedDirs) { f, name ->
                    if (!inBin && !name.endsWith(".so")) return@walkNoSymlinks
                    val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: return@walkNoSymlinks
                    if (!OsConstants.S_ISREG(st.st_mode)) return@walkNoSymlinks
                    if (st.st_size < MIN_ELF_BYTES || st.st_size > MAX_ELF_BYTES) return@walkNoSymlinks
                    if (seenElfInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                        elfPaths += f.absolutePath
                    }
                }
            }

            // JNI libs & APKs in app/priv-app
            for (appSub in APP_SUBDIRS) {
                val appDir = File(root, appSub)
                val ast = DevicePartitionDiscovery.lstatOrNull(appDir.absolutePath) ?: continue
                if (OsConstants.S_ISLNK(ast.st_mode) || !OsConstants.S_ISDIR(ast.st_mode)) continue
                val children = appDir.listFiles() ?: continue
                for (pkgDir in children) {
                    val pkgLow = pkgDir.name.lowercase()
                    val relevantApp = isApex || AUDIO_APK_KEYWORDS.any { pkgLow.contains(it) }
                    if (!relevantApp) continue
                    val pst = DevicePartitionDiscovery.lstatOrNull(pkgDir.absolutePath) ?: continue
                    if (OsConstants.S_ISLNK(pst.st_mode) || !OsConstants.S_ISDIR(pst.st_mode)) continue

                    walkNoSymlinks(pkgDir, maxDepth = 3, excludedDirNames = emptySet()) { f, name ->
                        when {
                            name.endsWith(".apk") -> {
                                val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: return@walkNoSymlinks
                                if (OsConstants.S_ISREG(st.st_mode) && seenDexInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                                    dexPaths += f.absolutePath
                                }
                            }
                            name.endsWith(".so") -> {
                                val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: return@walkNoSymlinks
                                if (OsConstants.S_ISREG(st.st_mode) &&
                                    st.st_size in MIN_ELF_BYTES..MAX_ELF_BYTES &&
                                    seenElfInodes.add(InodeKey(st.st_dev, st.st_ino))
                                ) {
                                    elfPaths += f.absolutePath
                                }
                            }
                        }
                    }
                }
            }

            // Framework JARs
            for (fwSub in FRAMEWORK_SUBDIRS) {
                val fwDir = File(root, fwSub)
                val fst = DevicePartitionDiscovery.lstatOrNull(fwDir.absolutePath) ?: continue
                if (OsConstants.S_ISLNK(fst.st_mode) || !OsConstants.S_ISDIR(fst.st_mode)) continue
                walkNoSymlinks(fwDir, maxDepth = 2, excludedDirNames = emptySet()) { f, name ->
                    if (!name.endsWith(".jar")) return@walkNoSymlinks
                    val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: return@walkNoSymlinks
                    if (OsConstants.S_ISREG(st.st_mode) && seenDexInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                        dexPaths += f.absolutePath
                    }
                }
            }
        }

        // 2. Live /proc/<pid>/maps safeguard for active audio/BT/Dolby processes
        collectFromLiveProcMaps(elfPaths, seenElfInodes)

        // 3. Init .rc files at /
        File("/").listFiles()?.forEach { f ->
            val name = f.name
            if (!name.startsWith("init") || !name.endsWith(".rc")) return@forEach
            val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: return@forEach
            if (OsConstants.S_ISREG(st.st_mode) && seenRcInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                rcPaths += f.absolutePath
            }
        }

        // 4. Merged single pruned pass for .rc (depth 4) and .prop (depth 5, fwRoots only)
        val fwRootSet = fwRoots.mapTo(HashSet()) { it.absolutePath }
        for (root in allRoots) {
            val isFw = root.absolutePath in fwRootSet
            val maxDepth = if (isFw) 5 else 4
            walkNoSymlinks(root, maxDepth = maxDepth, excludedDirNames = EXCLUDED_RC_PROP_SUBDIRS) { f, name ->
                when {
                    name.endsWith(".rc") -> {
                        val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: return@walkNoSymlinks
                        if (OsConstants.S_ISREG(st.st_mode) && seenRcInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                            rcPaths += f.absolutePath
                        }
                    }
                    isFw && (name.endsWith(".prop") || name.endsWith("default.prop") || name.endsWith("prop.default")) -> {
                        val p = f.absolutePath
                        if (p.contains("/cust/") || p.contains("/etc/rsc/")) return@walkNoSymlinks
                        val st = DevicePartitionDiscovery.lstatOrNull(p) ?: return@walkNoSymlinks
                        if (OsConstants.S_ISREG(st.st_mode) && seenPropInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                            propFiles += p
                        }
                    }
                }
            }
        }

        // Active RSC / cust.prop
        for (key in listOf("ro.vendor.vnd.current_rsc_path", "ro.sys.current_rsc_path")) {
            val rscPath = liveProps[key]?.trim().orEmpty()
            if (rscPath.isNotEmpty()) {
                val rscDir = File(rscPath)
                if (rscDir.isDirectory) {
                    rscDir.listFiles()?.forEach { f ->
                        if (!f.name.endsWith(".prop")) return@forEach
                        val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: return@forEach
                        if (OsConstants.S_ISREG(st.st_mode) && seenPropInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                            propFiles += f.absolutePath
                        }
                    }
                }
            }
        }
        val custReg = liveProps["ro.miui.region"]?.trim()?.lowercase()
            ?.takeIf { it.isNotEmpty() }
            ?: liveProps["persist.sys.country"]?.trim()?.lowercase().orEmpty()
        if (custReg.isNotEmpty()) {
            for (cd in listOf("/system_ext/cust", "/product/cust", "/cust")) {
                val f = File("$cd/$custReg/cust.prop")
                val st = DevicePartitionDiscovery.lstatOrNull(f.absolutePath) ?: continue
                if (OsConstants.S_ISREG(st.st_mode) && seenPropInodes.add(InodeKey(st.st_dev, st.st_ino))) {
                    propFiles += f.absolutePath
                }
            }
        }

        return ScanTargets(
            elfPaths = elfPaths.toList().sorted(),
            dexPaths = dexPaths.toList().sorted(),
            rcPaths = rcPaths.toList().sorted(),
            propFilePaths = propFiles.toList().sorted(),
        )
    }

    private fun walkNoSymlinks(
        root: File,
        maxDepth: Int,
        excludedDirNames: Set<String>,
        onFile: (File, String) -> Unit,
    ) {
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.addLast(root to 0)
        while (stack.isNotEmpty()) {
            val (dir, depth) = stack.removeLast()
            val names = dir.list() ?: continue
            for (name in names) {
                val child = File(dir, name)
                if (depth + 1 < maxDepth && name !in excludedDirNames) {
                    val st = DevicePartitionDiscovery.lstatOrNull(child.absolutePath) ?: continue
                    if (OsConstants.S_ISLNK(st.st_mode)) continue
                    if (OsConstants.S_ISDIR(st.st_mode)) {
                        stack.addLast(child to (depth + 1))
                        continue
                    }
                    if (OsConstants.S_ISREG(st.st_mode)) {
                        onFile(child, name)
                    }
                } else {
                    onFile(child, name)
                }
            }
        }
    }

    private fun collectFromLiveProcMaps(out: MutableSet<String>, seenInodes: MutableSet<InodeKey>) {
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
                val st = DevicePartitionDiscovery.lstatOrNull(rawPath) ?: continue
                if (OsConstants.S_ISREG(st.st_mode) &&
                    st.st_size in MIN_ELF_BYTES..MAX_ELF_BYTES &&
                    seenInodes.add(InodeKey(st.st_dev, st.st_ino))
                ) {
                    out += rawPath
                }
            }
        }
    }
}
