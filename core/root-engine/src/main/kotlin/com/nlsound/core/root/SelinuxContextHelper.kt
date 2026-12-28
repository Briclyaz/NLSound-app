package com.nlsound.core.root

/**
 * Android Toybox-safe SELinux context utilities.
 *
 * Android's `/system/bin/chcon` (Toybox) only implements `chcon [-hRv] CONTEXT FILE...`
 * and does NOT support GNU coreutils `--reference=RFILE`. Using `chcon --reference` silently
 * fails and triggers generic `system_file` fallbacks on `/vendor/etc`, which breaks vendor
 * HALs (such as Camera HAL / CamX / MediaCodec) under Treble SELinux isolation.
 */
object SelinuxContextHelper {

    private val VENDOR_PARTITION_PREFIXES = listOf(
        "/vendor", "/system/vendor", "/vendor_dlkm",
        "/odm", "/system/odm", "/odm_dlkm",
    )

    /**
     * OEM-owned partitions (e.g. `/my_product`, `/my_stock`, `/mi_ext`) discovered from `/`
     * instead of a hardcoded vendor whitelist — keeps Treble context mapping correct for any
     * OEM layout without per-vendor maintenance.
     */
    private val discoveredVendorPartitionPrefixes: List<String>
        get() = DevicePartitionDiscovery.discoverFirmwareRoots()
            .map { it.absolutePath }
            .filterNot { it in VENDOR_PARTITION_PREFIXES }

    val AUDIO_SEPOLICY_RULES: List<String> = listOf(
        "allow hal_audio_default vendor_file file { read open getattr }",
        "allow hal_audio_default vendor_configs_file file { read open getattr }",
        "allow hal_audio_default odm_file file { read open getattr }",
        "allow audioserver vendor_file file { read open getattr }",
        "allow audioserver vendor_configs_file file { read open getattr }",
        "allow audioserver odm_file file { read open getattr }",
    )

    fun sepolicyRuleFileContent(): String =
        AUDIO_SEPOLICY_RULES.joinToString("\n") + "\n"

    fun liveSepolicyShellBlock(): String {
        val rules = listOf(
            "allow hal_audio_default { vendor_file vendor_configs_file odm_file } file { read open getattr }",
            "allow audioserver { vendor_file vendor_configs_file odm_file } file { read open getattr }",
        )
        val magisk = rules.joinToString("\n") { """  magiskpolicy --live "$it" 2>/dev/null""" }
        val su = rules.joinToString("\n") { """  supolicy --live "$it" 2>/dev/null""" }
        return """
            if command -v magiskpolicy >/dev/null 2>&1; then
            $magisk
            elif command -v supolicy >/dev/null 2>&1; then
            $su
            fi
        """.trimIndent()
    }

    /**
     * Returns a partition-appropriate SELinux fallback context for an absolute system path.
     * Never returns `system_file` for `/vendor`, `/odm`, or vendor-owned OEM partition paths.
     */
    fun fallbackContextForPath(systemPath: String): String {
        val clean = systemPath.replace(Regex("/+"), "/")
        val prefixes = VENDOR_PARTITION_PREFIXES + discoveredVendorPartitionPrefixes
        return when {
            prefixes.any { clean == "$it/etc" || clean.startsWith("$it/etc/") } ->
                "u:object_r:vendor_configs_file:s0"

            prefixes.any { clean == it || clean.startsWith("$it/") } ->
                "u:object_r:vendor_file:s0"

            else -> "u:object_r:system_file:s0"
        }
    }

    /**
     * Pure POSIX `/system/bin/sh` helper functions (`nl_fallback_ctx` and `nl_apply_ctx`) that:
     * 1. Read the reference SELinux context via `stat -c %C` with an `ls -dZ` fallback (no `--reference`).
     * 2. Reject poisoned contexts (`adb_data_file`, `unlabeled`, `magisk_file`, or `system_file` on `/vendor`/`/odm`/OEM vendor partitions)
     *    so re-applying over an already-mislabeled overlay self-heals automatically.
     * 3. Fall back to a partition-correct context (`vendor_configs_file` / `vendor_file` / `system_file`).
     */
    fun shellFunctions(): String {
        val allPrefixes = VENDOR_PARTITION_PREFIXES + discoveredVendorPartitionPrefixes
        val etcCase = allPrefixes.joinToString("|") { "$it/etc|$it/etc/*" }
        val rootCase = allPrefixes.joinToString("|") { "$it|$it/*" }
        return """
            nl_fallback_ctx() {
              case "${'$'}1" in
                $etcCase)
                  printf '%s' "u:object_r:vendor_configs_file:s0" ;;
                $rootCase)
                  printf '%s' "u:object_r:vendor_file:s0" ;;
                *)
                  printf '%s' "u:object_r:system_file:s0" ;;
              esac
            }
            nl_apply_ctx() {
              _ref="${'$'}1"
              _dst="${'$'}2"
              _fb="${'$'}3"
              if [ -z "${'$'}_fb" ]; then
                _fb=${'$'}(nl_fallback_ctx "${'$'}_ref")
              fi
              _ctx=""
              if [ -n "${'$'}_ref" ] && [ -e "${'$'}_ref" ]; then
                _ctx=${'$'}(stat -c %C "${'$'}_ref" 2>/dev/null)
                case "${'$'}_ctx" in
                  u:object_r:*:*) ;;
                  *)
                    _ctx=""
                    for _tok in ${'$'}(ls -dZ "${'$'}_ref" 2>/dev/null); do
                      case "${'$'}_tok" in
                        u:object_r:*:*) _ctx="${'$'}_tok"; break ;;
                      esac
                    done
                    ;;
                esac
              fi
              case "${'$'}_ctx" in
                u:object_r:adb_data_file:*|u:object_r:system_data_file:*|u:object_r:unlabeled:*|u:object_r:magisk_file:*|u:object_r:ksu_file:*|u:object_r:apatch_file:*|u:object_r:tmpfs:*)
                  _ctx="" ;;
                u:object_r:system_file:*)
                  case "${'$'}_ref" in
                    $rootCase)
                      _ctx="" ;;
                  esac
                  ;;
                u:object_r:*:*) ;;
                *) _ctx="" ;;
              esac
              if [ -n "${'$'}_ctx" ]; then
                chcon "${'$'}_ctx" "${'$'}_dst" 2>/dev/null || chcon "${'$'}_fb" "${'$'}_dst" 2>/dev/null || true
              else
                chcon "${'$'}_fb" "${'$'}_dst" 2>/dev/null || true
              fi
            }
            nl_apply_meta() {
              _ref="${'$'}1"
              _dst="${'$'}2"
              _fb="${'$'}3"
              _uid=""
              _gid=""
              _mode=""
              if [ -n "${'$'}_ref" ] && [ -e "${'$'}_ref" ]; then
                _uid=${'$'}(stat -c '%u' "${'$'}_ref" 2>/dev/null)
                _gid=${'$'}(stat -c '%g' "${'$'}_ref" 2>/dev/null)
                _mode=${'$'}(stat -c '%a' "${'$'}_ref" 2>/dev/null)
              fi
              case "${'$'}_uid" in ''|*[!0-9]*) _uid="0" ;; esac
              case "${'$'}_gid" in ''|*[!0-9]*) _gid="0" ;; esac
              chown "${'$'}_uid:${'$'}_gid" "${'$'}_dst" 2>/dev/null || chown 0:0 "${'$'}_dst" 2>/dev/null || true
              case "${'$'}_mode" in
                [0-7][0-7][0-7]|[0-7][0-7][0-7][0-7])
                  chmod "${'$'}_mode" "${'$'}_dst" 2>/dev/null || true ;;
                *)
                  if [ -d "${'$'}_dst" ]; then
                    chmod 0755 "${'$'}_dst" 2>/dev/null || true
                  else
                    chmod 0644 "${'$'}_dst" 2>/dev/null || true
                  fi
                  ;;
              esac
              nl_apply_ctx "${'$'}_ref" "${'$'}_dst" "${'$'}_fb"
            }
        """.trimIndent()
    }

    /**
     * Builds a shell command that clones [referencePath]'s ownership, permissions, and SELinux
     * context 1:1 onto every target path without using `chcon --reference`.
     */
    fun buildClonePermissionsAndContextCommand(referencePath: String, vararg targetPaths: String): String {
        if (targetPaths.isEmpty()) return "true"
        val fb = fallbackContextForPath(referencePath)
        val applyCalls = targetPaths.joinToString("\n") { dst ->
            "nl_apply_meta ${shellQuote(referencePath)} ${shellQuote(dst)} ${shellQuote(fb)}"
        }
        return "${shellFunctions()}\n$applyCalls"
    }

    /**
     * Builds a shell command that clones [referencePath]'s SELinux context onto every target path
     * without using `chcon --reference`.
     */
    fun buildCloneContextCommand(referencePath: String, vararg targetPaths: String): String =
        buildClonePermissionsAndContextCommand(referencePath, *targetPaths)

    /**
     * Builds a shell script that prunes empty overlay directories and repairs ownership (`uid:gid`),
     * permissions (`mode`), and SELinux contexts 1:1 from live system targets on EVERY directory
     * and file inside `$modDir/system`, `$modDir/extra_partitions`, and `$modDir/vfs_payload`.
     *
     * This ensures full compatibility with `meta-overlayfs`, `mountify`, `meta-hybrid`, and
     * `magic_mount_rs` (preserving e.g. `/vendor` `0:2000` ownership and Treble vendor contexts).
     */
    fun buildRelabelOverlayTreeCommand(modDir: String): String {
        val sysDir = "$modDir/system"
        val extraDir = "$modDir/extra_partitions"
        val vfsDir = "$modDir/vfs_payload"
        return """
            ${shellFunctions()}
            find ${shellQuote(sysDir)} ${shellQuote(extraDir)} ${shellQuote(vfsDir)} -type d -empty -delete 2>/dev/null || true
            if [ -d ${shellQuote(sysDir)} ]; then
              find ${shellQuote(sysDir)} 2>/dev/null | while IFS= read -r p; do
                rel="${'$'}{p#${sysDir}}"
                if [ -z "${'$'}rel" ]; then
                  nl_apply_meta "/system" "${'$'}p" "u:object_r:system_file:s0"
                elif [ -e "${'$'}rel" ]; then
                  nl_apply_meta "${'$'}rel" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                elif [ -e "/system${'$'}rel" ]; then
                  nl_apply_meta "/system${'$'}rel" "${'$'}p" "${'$'}(nl_fallback_ctx "/system${'$'}rel")"
                else
                  nl_apply_meta "" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                fi
              done
            fi
            for _base in ${shellQuote(extraDir)} ${shellQuote(vfsDir)}; do
              if [ -d "${'$'}_base" ]; then
                find "${'$'}_base" 2>/dev/null | while IFS= read -r p; do
                  rel="${'$'}{p#${'$'}_base}"
                  if [ -n "${'$'}rel" ] && [ -e "${'$'}rel" ]; then
                    nl_apply_meta "${'$'}rel" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                  elif [ -n "${'$'}rel" ]; then
                    nl_apply_meta "" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                  else
                    chown 0:0 "${'$'}p" 2>/dev/null || true
                    chmod 0755 "${'$'}p" 2>/dev/null || true
                  fi
                done
              fi
            done
        """.trimIndent()
    }
}
