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

    /**
     * Returns a partition-appropriate SELinux fallback context for an absolute system path.
     * Never returns `system_file` for `/vendor` or `/odm` paths.
     */
    fun fallbackContextForPath(systemPath: String): String {
        val clean = systemPath.replace(Regex("/+"), "/")
        return when {
            clean == "/vendor/etc" || clean.startsWith("/vendor/etc/") ||
                clean == "/system/vendor/etc" || clean.startsWith("/system/vendor/etc/") ||
                clean == "/odm/etc" || clean.startsWith("/odm/etc/") ||
                clean == "/system/odm/etc" || clean.startsWith("/system/odm/etc/") ->
                "u:object_r:vendor_configs_file:s0"

            clean == "/vendor" || clean.startsWith("/vendor/") ||
                clean == "/system/vendor" || clean.startsWith("/system/vendor/") ||
                clean == "/odm" || clean.startsWith("/odm/") ||
                clean == "/system/odm" || clean.startsWith("/system/odm/") ->
                "u:object_r:vendor_file:s0"

            else -> "u:object_r:system_file:s0"
        }
    }

    /**
     * Pure POSIX `/system/bin/sh` helper functions (`nl_fallback_ctx` and `nl_apply_ctx`) that:
     * 1. Read the reference SELinux context via `stat -c %C` with an `ls -dZ` fallback (no `--reference`).
     * 2. Reject poisoned contexts (`adb_data_file`, `unlabeled`, `magisk_file`, or `system_file` on `/vendor`/`/odm`)
     *    so re-applying over an already-mislabeled overlay self-heals automatically.
     * 3. Fall back to a partition-correct context (`vendor_configs_file` / `vendor_file` / `system_file`).
     */
    fun shellFunctions(): String = """
        nl_fallback_ctx() {
          case "${'$'}1" in
            /vendor/etc|/vendor/etc/*|/system/vendor/etc|/system/vendor/etc/*|/odm/etc|/odm/etc/*|/system/odm/etc|/system/odm/etc/*)
              printf '%s' "u:object_r:vendor_configs_file:s0" ;;
            /vendor|/vendor/*|/system/vendor|/system/vendor/*|/odm|/odm/*|/system/odm|/system/odm/*)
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
                /vendor|/vendor/*|/system/vendor|/system/vendor/*|/odm|/odm/*|/system/odm|/system/odm/*)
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
    """.trimIndent()

    /**
     * Builds a shell command that clones [referencePath]'s SELinux context onto every target path
     * without using `chcon --reference`.
     */
    fun buildCloneContextCommand(referencePath: String, vararg targetPaths: String): String {
        if (targetPaths.isEmpty()) return "true"
        val fb = fallbackContextForPath(referencePath)
        val applyCalls = targetPaths.joinToString("\n") { dst ->
            "nl_apply_ctx ${shellQuote(referencePath)} ${shellQuote(dst)} ${shellQuote(fb)}"
        }
        return "${shellFunctions()}\n$applyCalls"
    }

    /**
     * Builds a shell script that prunes empty overlay directories and repairs ownership,
     * permissions, and SELinux contexts on EVERY directory and file inside `$modDir/system`
     * and `$modDir/extra_partitions`.
     */
    fun buildRelabelOverlayTreeCommand(modDir: String): String {
        val sysDir = "$modDir/system"
        val extraDir = "$modDir/extra_partitions"
        return """
            ${shellFunctions()}
            find ${shellQuote(sysDir)} ${shellQuote(extraDir)} -type d -empty -delete 2>/dev/null || true
            if [ -d ${shellQuote(sysDir)} ]; then
              find ${shellQuote(sysDir)} 2>/dev/null | while IFS= read -r p; do
                chown 0:0 "${'$'}p" 2>/dev/null
                rel="${'$'}{p#${sysDir}}"
                if [ -d "${'$'}p" ]; then
                  chmod 0755 "${'$'}p" 2>/dev/null
                else
                  case "${'$'}rel" in
                    /bin/*|/xbin/*|/vendor/bin/*|/product/bin/*|/system_ext/bin/*)
                      chmod 0755 "${'$'}p" 2>/dev/null ;;
                    *)
                      chmod 0644 "${'$'}p" 2>/dev/null ;;
                  esac
                fi
                if [ -z "${'$'}rel" ]; then
                  nl_apply_ctx "/system" "${'$'}p" "u:object_r:system_file:s0"
                elif [ -e "${'$'}rel" ]; then
                  nl_apply_ctx "${'$'}rel" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                elif [ -e "/system${'$'}rel" ]; then
                  nl_apply_ctx "/system${'$'}rel" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                else
                  nl_apply_ctx "" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                fi
              done
            fi
            if [ -d ${shellQuote(extraDir)} ]; then
              find ${shellQuote(extraDir)} 2>/dev/null | while IFS= read -r p; do
                chown 0:0 "${'$'}p" 2>/dev/null
                if [ -d "${'$'}p" ]; then
                  chmod 0755 "${'$'}p" 2>/dev/null
                else
                  chmod 0644 "${'$'}p" 2>/dev/null
                fi
                rel="${'$'}{p#${extraDir}}"
                if [ -n "${'$'}rel" ] && [ -e "${'$'}rel" ]; then
                  nl_apply_ctx "${'$'}rel" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                elif [ -n "${'$'}rel" ]; then
                  nl_apply_ctx "" "${'$'}p" "${'$'}(nl_fallback_ctx "${'$'}rel")"
                fi
              done
            fi
        """.trimIndent()
    }
}
