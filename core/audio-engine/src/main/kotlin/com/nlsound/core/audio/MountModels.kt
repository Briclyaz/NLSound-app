package com.nlsound.core.audio

import kotlinx.serialization.Serializable

/**
 * 4-tier Zero-Hardcode mount fallback chain for NLSound Engine:
 * 1. [NOMOUNT_VFS]   — kernel-level VFS redirection via active NoMount (`nm` CLI): 0% bind mounts, stealth hot-apply for XML.
 * 2. [METAMODULE]    — active metamodule (`/data/adb/metamodule` or `metamodule=true/1` in `module.prop`, e.g. mountify / meta-overlayfs / meta-hybrid / magic_mount_rs): 0% bind mounts, reboot required for file overlays.
 * 3. [MAGISK_NATIVE] — native Magisk (Official / Delta / Kitsune) without a metamodule: standard partitions mounted by Magisk; only non-system OEM partitions use `extra_partitions` bind mount.
 * 4. [BIND_FALLBACK] — KernelSU / APatch / generic su without a metamodule: `extra_partitions` bind mount (+ `ksu_susfs add_try_umount` if present) with an explicit UI warning.
 */
@Serializable
enum class MountStrategy {
    NOMOUNT_VFS,
    METAMODULE,
    MAGISK_NATIVE,
    BIND_FALLBACK,
}

@Serializable
data class MountEnvironment(
    val strategy: MountStrategy = MountStrategy.BIND_FALLBACK,
    val rootType: String = "",
    val metamoduleId: String? = null,
    val metamoduleName: String? = null,
    val nmBinaryPath: String? = null,
    val nmUsesRuleSubcommand: Boolean = true,
    val susfsBinaryPath: String? = null,
    val isKitsuneMagisk: Boolean = false,
    val supportsHotApplyXml: Boolean = false,
    val systemSymlinkedPartitions: Set<String> = DEFAULT_SYSTEM_SYMLINKED_PARTITIONS,
    val vendorOdmSymlink: Boolean = false,
) {
    /**
     * Whether live bind-mounting XML files is allowed during apply/repair.
     * Strictly disabled on [NOMOUNT_VFS] (uses `nm` CLI instead) and [METAMODULE] (0% bind mounts).
     */
    val allowsLiveBindMount: Boolean
        get() = strategy == MountStrategy.BIND_FALLBACK

    /**
     * Whether any file under [strategy] can be applied hot (without a reboot) using a stealth mechanism.
     */
    val usesZeroBindMounts: Boolean
        get() = strategy == MountStrategy.NOMOUNT_VFS || strategy == MountStrategy.METAMODULE

    /**
     * Formats this environment as a POSIX-shell-sourceable `mount_mode.conf` file so `post-fs-data.sh`,
     * `service.sh`, and UID-0 root operations always agree on the active strategy.
     */
    fun toShellConfig(): String {
        fun shVal(v: String?): String = "'" + (v.orEmpty()).replace("'", "'\\''") + "'"
        return buildString {
            appendLine("# Managed by NLSound Engine — active mount strategy")
            appendLine("MOUNT_STRATEGY=${shVal(strategy.name)}")
            appendLine("ROOT_TYPE=${shVal(rootType)}")
            appendLine("METAMODULE_ID=${shVal(metamoduleId)}")
            appendLine("METAMODULE_NAME=${shVal(metamoduleName)}")
            appendLine("NM_BIN=${shVal(nmBinaryPath)}")
            appendLine("NM_USES_RULE=${if (nmUsesRuleSubcommand) "1" else "0"}")
            appendLine("SUSFS_BIN=${shVal(susfsBinaryPath)}")
            appendLine("IS_KITSUNE_MAGISK=${if (isKitsuneMagisk) "1" else "0"}")
            appendLine("SUPPORTS_HOT_APPLY_XML=${if (supportsHotApplyXml) "1" else "0"}")
            appendLine("SYSTEM_SYMLINKS=${shVal(systemSymlinkedPartitions.sorted().joinToString(","))}")
            appendLine("VENDOR_ODM_SYMLINK=${if (vendorOdmSymlink) "1" else "0"}")
        }
    }

    companion object {
        val DEFAULT_SYSTEM_SYMLINKED_PARTITIONS: Set<String> = setOf("vendor", "product", "system_ext", "odm")

        fun parseShellConfig(text: String): MountEnvironment? {
            if (text.isBlank()) return null
            val map = mutableMapOf<String, String>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val eq = line.indexOf('=')
                if (eq <= 0) continue
                val key = line.substring(0, eq).trim()
                var value = line.substring(eq + 1).trim()
                if ((value.startsWith("'") && value.endsWith("'")) || (value.startsWith("\"") && value.endsWith("\""))) {
                    if (value.length >= 2) value = value.substring(1, value.length - 1).replace("'\\''", "'")
                }
                map[key] = value
            }
            val strategy = runCatching {
                MountStrategy.valueOf(map["MOUNT_STRATEGY"] ?: return null)
            }.getOrNull() ?: return null
            val symlinks = map["SYSTEM_SYMLINKS"]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?.takeIf { it.isNotEmpty() }
                ?: DEFAULT_SYSTEM_SYMLINKED_PARTITIONS
            return MountEnvironment(
                strategy = strategy,
                rootType = map["ROOT_TYPE"].orEmpty(),
                metamoduleId = map["METAMODULE_ID"]?.takeIf { it.isNotBlank() },
                metamoduleName = map["METAMODULE_NAME"]?.takeIf { it.isNotBlank() },
                nmBinaryPath = map["NM_BIN"]?.takeIf { it.isNotBlank() },
                nmUsesRuleSubcommand = map["NM_USES_RULE"] != "0",
                susfsBinaryPath = map["SUSFS_BIN"]?.takeIf { it.isNotBlank() },
                isKitsuneMagisk = map["IS_KITSUNE_MAGISK"] == "1",
                supportsHotApplyXml = map["SUPPORTS_HOT_APPLY_XML"] == "1" || strategy == MountStrategy.NOMOUNT_VFS,
                systemSymlinkedPartitions = symlinks,
                vendorOdmSymlink = map["VENDOR_ODM_SYMLINK"] == "1",
            )
        }
    }
}
