package com.nlsound.core.root

import com.nlsound.core.audio.MountEnvironment
import com.nlsound.core.audio.MountStrategy

/**
 * Zero-hardcode runtime detector for the 4-tier mount strategy fallback chain:
 * 1. [MountStrategy.NOMOUNT_VFS]
 * 2. [MountStrategy.METAMODULE]
 * 3. [MountStrategy.MAGISK_NATIVE]
 * 4. [MountStrategy.BIND_FALLBACK]
 *
 * All environment probing is done in a single POSIX shell invocation and parsed purely in Kotlin
 * so every tier and edge case (Kitsune Magisk + mountify without `/data/adb/metamodule`, disabled
 * metamodules, Termux GNU binutils `nm` collision, etc.) can be deterministically unit-tested.
 */
object MountEnvironmentDetector {

    /**
     * Single POSIX shell probe that inspects:
     * - `/data/adb/metamodule` symlink/directory + its `module.prop` (if enabled)
     * - every enabled module under `/data/adb/modules/` (`metamodule=true|1` or active `nomount`)
     * - authentic NoMount `nm` CLI binary (rejecting GNU binutils `nm` from Termux/NDK!)
     * - `ksu_susfs` binary availability
     * - live `/system/<part>` symlinks and `/vendor/odm` symlink
     */
    fun buildProbeShellCommand(): String = """
        _meta_dir=""
        if [ -e /data/adb/metamodule ]; then
          _meta_dir=${'$'}(readlink -f /data/adb/metamodule 2>/dev/null || echo /data/adb/metamodule)
          if [ -d "${'$'}_meta_dir" ] && [ ! -e "${'$'}_meta_dir/disable" ] && [ ! -e "${'$'}_meta_dir/remove" ]; then
            _mid=${'$'}(grep -m1 '^id=' "${'$'}_meta_dir/module.prop" 2>/dev/null | cut -d= -f2-)
            _mname=${'$'}(grep -m1 '^name=' "${'$'}_meta_dir/module.prop" 2>/dev/null | cut -d= -f2-)
            echo "METAMODULE_LINK|${'$'}{_mid:-metamodule}|${'$'}{_mname:-${'$'}_mid}|${'$'}_meta_dir"
          fi
        fi

        _nm_mod_dir=""
        for _m in ${RootPaths.MODULES_ROOT}/*; do
          [ -d "${'$'}_m" ] || continue
          [ -e "${'$'}_m/disable" ] && continue
          [ -e "${'$'}_m/remove" ] && continue
          [ -f "${'$'}_m/module.prop" ] || continue
          _id=${'$'}(grep -m1 '^id=' "${'$'}_m/module.prop" 2>/dev/null | cut -d= -f2- | tr -d '\r')
          _name=${'$'}(grep -m1 '^name=' "${'$'}_m/module.prop" 2>/dev/null | cut -d= -f2- | tr -d '\r')
          _mm=${'$'}(grep -m1 '^metamodule=' "${'$'}_m/module.prop" 2>/dev/null | cut -d= -f2- | tr -d '\r' | tr 'A-Z' 'a-z')
          if [ "${'$'}_mm" = "true" ] || [ "${'$'}_mm" = "1" ]; then
            echo "METAMODULE_PROP|${'$'}_id|${'$'}_name|${'$'}_m"
          fi
          _id_lc=${'$'}(printf '%s' "${'$'}_id" | tr 'A-Z' 'a-z')
          _name_lc=${'$'}(printf '%s' "${'$'}_name" | tr 'A-Z' 'a-z')
          case "${'$'}_id_lc" in
            *nomount*)
              echo "NOMOUNT_MOD|${'$'}_id|${'$'}_name|${'$'}_m"
              _nm_mod_dir="${'$'}_m"
              ;;
            *)
              case "${'$'}_name_lc" in
                *nomount*)
                  echo "NOMOUNT_MOD|${'$'}_id|${'$'}_name|${'$'}_m"
                  _nm_mod_dir="${'$'}_m"
                  ;;
              esac
              ;;
          esac
        done

        # Probe authentic NoMount CLI (`nm` or `nomount`) while explicitly rejecting GNU binutils `nm`.
        _nm_found=""
        _nm_uses_rule="1"
        for _cand in \
          "${'$'}_nm_mod_dir/bin/nm" \
          "${'$'}_nm_mod_dir/nm" \
          "/data/adb/modules/nomount/bin/nm" \
          "/data/adb/modules/nomount/nm" \
          "/data/adb/nomount/bin/nm" \
          "/data/adb/nomount/nm" \
          "/data/adb/ksu/bin/nm" \
          "/data/adb/ap/bin/nm" \
          "/data/adb/ksu/bin/nomount" \
          "/data/adb/ap/bin/nomount" \
          "/system/bin/nm" \
          "/vendor/bin/nm"; do
          [ -n "${'$'}_cand" ] && [ -x "${'$'}_cand" ] || continue
          _help=${'$'}("${'$'}_cand" --help 2>&1 || "${'$'}_cand" -h 2>&1 || true)
          if printf '%s' "${'$'}_help" | grep -qiE 'symbols from|binutils|llvm-nm'; then
            continue
          fi
          if printf '%s' "${'$'}_help" | grep -qiE 'rule|nomount|vpath|whiteout|redirect|vfs'; then
            _nm_found="${'$'}_cand"
            if "${'$'}_cand" rule --help 2>&1 | grep -qiE 'add|del|list|whiteout'; then
              _nm_uses_rule="1"
            elif printf '%s' "${'$'}_help" | grep -qiE '\brule\b'; then
              _nm_uses_rule="1"
            else
              _nm_uses_rule="0"
            fi
            break
          fi
        done
        if [ -n "${'$'}_nm_found" ]; then
          echo "NM_BIN|${'$'}_nm_found|${'$'}_nm_uses_rule"
        fi

        # Probe ksu_susfs binary (for BIND_FALLBACK try-umount mitigation)
        _susfs=""
        for _sc in \
          "/data/adb/ksu/bin/ksu_susfs" \
          "/data/adb/ap/bin/ksu_susfs" \
          "/data/adb/modules/susfs4ksu/bin/ksu_susfs" \
          "/system/bin/ksu_susfs"; do
          if [ -x "${'$'}_sc" ]; then _susfs="${'$'}_sc"; break; fi
        done
        if [ -z "${'$'}_susfs" ]; then
          _sc=${'$'}(command -v ksu_susfs 2>/dev/null)
          [ -n "${'$'}_sc" ] && [ -x "${'$'}_sc" ] && _susfs="${'$'}_sc"
        fi
        if [ -n "${'$'}_susfs" ]; then
          echo "SUSFS_BIN|${'$'}_susfs"
        fi

        # Dynamic `/system/<part>` symlink discovery (Zero-Hardcode partition routing)
        for _p in /system/*; do
          if [ -L "${'$'}_p" ]; then
            echo "SYS_SYMLINK|${'$'}{_p#/system/}"
          fi
        done
        if [ -L /vendor/odm ]; then
          echo "VENDOR_ODM_SYMLINK|1"
        fi
    """.trimIndent()

    suspend fun detect(
        backend: RootBackend,
        managerType: RootManagerType,
        managerVersion: String,
    ): MountEnvironment {
        val out = backend.exec(buildProbeShellCommand()).stdout
        return parseProbeOutput(managerType, managerVersion, out)
    }

    fun parseProbeOutput(
        managerType: RootManagerType,
        managerVersion: String,
        probeLines: List<String>,
    ): MountEnvironment {
        var metaLinkId: String? = null
        var metaLinkName: String? = null
        var metaPropId: String? = null
        var metaPropName: String? = null
        var noMountModId: String? = null
        var noMountModName: String? = null
        var nmBin: String? = null
        var nmUsesRule = true
        var susfsBin: String? = null
        val symlinks = linkedSetOf<String>()
        var vendorOdmSymlink = false

        for (raw in probeLines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val parts = line.split('|')
            when (parts[0]) {
                "METAMODULE_LINK" -> {
                    metaLinkId = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                    metaLinkName = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: metaLinkId
                }
                "METAMODULE_PROP" -> {
                    if (metaPropId == null) {
                        metaPropId = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                        metaPropName = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: metaPropId
                    }
                }
                "NOMOUNT_MOD" -> {
                    noMountModId = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                    noMountModName = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: noMountModId
                }
                "NM_BIN" -> {
                    nmBin = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                    nmUsesRule = parts.getOrNull(2)?.trim() != "0"
                }
                "SUSFS_BIN" -> {
                    susfsBin = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                }
                "SYS_SYMLINK" -> {
                    parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { symlinks += it }
                }
                "VENDOR_ODM_SYMLINK" -> {
                    vendorOdmSymlink = parts.getOrNull(1)?.trim() == "1"
                }
            }
        }

        val verLower = managerVersion.lowercase()
        val isKitsune = managerType == RootManagerType.MAGISK &&
            (verLower.contains("kitsune") || verLower.contains("delta"))

        val rootTypeLabel = when (managerType) {
            RootManagerType.MAGISK -> when {
                verLower.contains("kitsune") -> "Kitsune Magisk"
                verLower.contains("delta") -> "Magisk Delta"
                else -> "Magisk"
            }
            RootManagerType.KERNELSU -> when {
                verLower.contains("sukisu") -> "SukiSU"
                verLower.contains("next") -> "KernelSU Next"
                else -> "KernelSU"
            }
            RootManagerType.APATCH -> "APatch"
            RootManagerType.SU_GENERIC -> "su"
            RootManagerType.NONE -> ""
        }

        val resolvedSymlinks = if (symlinks.isNotEmpty()) {
            symlinks
        } else {
            MountEnvironment.DEFAULT_SYSTEM_SYMLINKED_PARTITIONS
        }

        // Tier 1: NoMount VFS (requires active nomount module + authentic nm CLI)
        if (noMountModId != null && nmBin != null) {
            return MountEnvironment(
                strategy = MountStrategy.NOMOUNT_VFS,
                rootType = rootTypeLabel,
                metamoduleId = noMountModId,
                metamoduleName = noMountModName ?: "NoMount",
                nmBinaryPath = nmBin,
                nmUsesRuleSubcommand = nmUsesRule,
                susfsBinaryPath = susfsBin,
                isKitsuneMagisk = isKitsune,
                supportsHotApplyXml = true,
                systemSymlinkedPartitions = resolvedSymlinks,
                vendorOdmSymlink = vendorOdmSymlink,
            )
        }

        // Tier 2: Any active metamodule (/data/adb/metamodule OR enabled module with metamodule=true/1)
        val activeMetaId = metaLinkId ?: metaPropId
        val activeMetaName = metaLinkName ?: metaPropName
        if (activeMetaId != null) {
            return MountEnvironment(
                strategy = MountStrategy.METAMODULE,
                rootType = rootTypeLabel,
                metamoduleId = activeMetaId,
                metamoduleName = activeMetaName ?: activeMetaId,
                nmBinaryPath = nmBin,
                nmUsesRuleSubcommand = nmUsesRule,
                susfsBinaryPath = susfsBin,
                isKitsuneMagisk = isKitsune,
                supportsHotApplyXml = false,
                systemSymlinkedPartitions = resolvedSymlinks,
                vendorOdmSymlink = vendorOdmSymlink,
            )
        }

        // Tier 3: Native Magisk (Official / Delta / Kitsune) without a metamodule
        if (managerType == RootManagerType.MAGISK) {
            return MountEnvironment(
                strategy = MountStrategy.MAGISK_NATIVE,
                rootType = rootTypeLabel,
                metamoduleId = null,
                metamoduleName = null,
                nmBinaryPath = null,
                nmUsesRuleSubcommand = true,
                susfsBinaryPath = susfsBin,
                isKitsuneMagisk = isKitsune,
                supportsHotApplyXml = false,
                systemSymlinkedPartitions = resolvedSymlinks,
                vendorOdmSymlink = vendorOdmSymlink,
            )
        }

        // Tier 4: Bind Fallback (KernelSU / APatch / generic su without any metamodule)
        return MountEnvironment(
            strategy = MountStrategy.BIND_FALLBACK,
            rootType = rootTypeLabel,
            metamoduleId = null,
            metamoduleName = null,
            nmBinaryPath = null,
            nmUsesRuleSubcommand = true,
            susfsBinaryPath = susfsBin,
            isKitsuneMagisk = false,
            supportsHotApplyXml = false,
            systemSymlinkedPartitions = resolvedSymlinks,
            vendorOdmSymlink = vendorOdmSymlink,
        )
    }
}
