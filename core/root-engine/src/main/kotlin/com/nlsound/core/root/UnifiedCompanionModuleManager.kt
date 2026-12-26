package com.nlsound.core.root

import com.nlsound.core.audio.AudioPatchFunctions
import com.nlsound.core.audio.SynthesizedState

/**
 * Manages the SINGLE unified Magisk / KernelSU / APatch companion module at
 * `/data/adb/modules/nlsound_engine` for BOTH NLSound System Audio AND Dolby Atmos DAX3:
 * - Preserves active Dolby XML overlays & Dolby props when updating System Audio tweaks
 * - Merges System props + Dolby props into one `system.prop`
 * - Uses shared Bootloop Guard (`post-fs-data.sh`) + Audio-HAL Crashloop Guard (`service.sh`)
 * - Clears BOTH System Audio and Dolby Atmos cleanly on full stock restore.
 */
class UnifiedCompanionModuleManager(
    private val appVersionName: String = "2.0.0",
    private val appVersionCode: Int = 200,
    private val appPackageId: String = "com.nlsound.app",
) {

    fun buildModuleProp(activeChangesCount: Int, hasDolbyOverlay: Boolean = false): String {
        val desc = when {
            activeChangesCount > 0 && hasDolbyOverlay ->
                "NLSound 2.0 unified audio engine ($activeChangesCount system tweaks + Dolby Atmos DAX3). Disable to revert at boot."
            activeChangesCount > 0 ->
                "NLSound 2.0 unified audio engine ($activeChangesCount active system audio tweaks). Disable to revert at boot."
            hasDolbyOverlay ->
                "NLSound 2.0 unified audio engine (Dolby Atmos DAX3 overlay active). Disable to revert at boot."
            else ->
                "NLSound 2.0 unified audio engine (stock / no active overlays)."
        }
        return """
            id=${RootPaths.COMPANION_MODULE_ID}
            name=NLSound Engine
            version=v$appVersionName
            versionCode=$appVersionCode
            author=NLSound Team
            description=$desc
        """.trimIndent() + "\n"
    }

    fun buildSepolicyRule(): String = sepolicyRule()

    fun buildServiceScript(state: SynthesizedState, forcePriorityOnBoot: Boolean = false): String {
        val sb = StringBuilder()
        sb.appendLine("#!/system/bin/sh")
        sb.appendLine("""MODDIR="${'$'}{0%/*}"""")
        sb.appendLine("""STATE_DIR="${RootPaths.STATE_DIR}"""")
        sb.appendLine("""ATTEMPTS_FILE="${RootPaths.BOOT_ATTEMPTS_FILE}"""")
        sb.appendLine("""WATCHDOG_FILE="${RootPaths.WATCHDOG_REPORT_FILE}"""")
        sb.appendLine("""MANIFEST_TSV="${RootPaths.INTEGRITY_TSV_FILE}"""")
        sb.appendLine("""FORCE_FLAG="${RootPaths.INTEGRITY_FORCE_PRIORITY_FILE}"""")
        sb.appendLine("""ALERT_FILE="${RootPaths.INTEGRITY_BOOT_ALERT_FILE}"""")
        sb.appendLine("""LAST_BOOT_FILE="${RootPaths.INTEGRITY_LAST_BOOT_CHECK_FILE}"""")
        sb.appendLine("""export PATH="${'$'}MODDIR/bin:/system/bin:/vendor/bin:${'$'}PATH"""")
        sb.appendLine()
        sb.appendLine("""until [ "${'$'}(getprop sys.boot_completed)" = "1" ]; do""")
        sb.appendLine("  sleep 3")
        sb.appendLine("done")
        sb.appendLine("sleep 4")
        sb.appendLine()
        sb.appendLine(SelinuxContextHelper.shellFunctions())
        sb.appendLine()
        sb.appendLine("# --- Optional Boot Priority Enforcement (enabled only when user chose Keep + Force Priority) ---")
        val forceDefault = if (forcePriorityOnBoot) "1" else "0"
        sb.appendLine("""FORCE_ACTIVE="$forceDefault"""")
        sb.appendLine("""[ -f "${'$'}FORCE_FLAG" ] && [ "${'$'}(cat "${'$'}FORCE_FLAG" 2>/dev/null)" = "1" ] && FORCE_ACTIVE="1"""")
        sb.appendLine("""TAB=${'$'}(printf '\t')""")
        sb.appendLine("""if [ "${'$'}FORCE_ACTIVE" = "1" ] && [ -f "${'$'}MANIFEST_TSV" ]; then""")
        sb.appendLine("  NL_REMOUNTED=0")
        sb.appendLine("""  while IFS="${'$'}TAB" read -r kind a b c d; do""")
        sb.appendLine("""    if [ "${'$'}kind" = "FILE" ] && [ -f "${'$'}a" ] && [ -f "${'$'}b" ]; then""")
        sb.appendLine("""      CUR_SHA=${'$'}(sha256sum "${'$'}a" 2>/dev/null | cut -d' ' -f1)""")
        sb.appendLine("""      if [ -n "${'$'}CUR_SHA" ] && [ "${'$'}CUR_SHA" != "${'$'}c" ]; then""")
        sb.appendLine("""        chmod 0644 "${'$'}b" 2>/dev/null""")
        sb.appendLine("""        nl_apply_ctx "${'$'}a" "${'$'}b" "${'$'}(nl_fallback_ctx "${'$'}a")"""")
        sb.appendLine("""        nsenter -t 1 -m mount -o bind "${'$'}b" "${'$'}a" 2>/dev/null || mount -o bind "${'$'}b" "${'$'}a" 2>/dev/null""")
        sb.appendLine("        NL_REMOUNTED=1")
        sb.appendLine("      fi")
        sb.appendLine("""    elif [ "${'$'}kind" = "PROP" ] && [ -n "${'$'}a" ]; then""")
        sb.appendLine("""      CUR_VAL=${'$'}(getprop "${'$'}a" 2>/dev/null)""")
        sb.appendLine("""      if [ "${'$'}CUR_VAL" != "${'$'}b" ]; then""")
        sb.appendLine("""        resetprop -n "${'$'}a" "${'$'}b" 2>/dev/null || resetprop "${'$'}a" "${'$'}b" 2>/dev/null || setprop "${'$'}a" "${'$'}b" 2>/dev/null""")
        sb.appendLine("      fi")
        sb.appendLine("    fi")
        sb.appendLine("""  done < "${'$'}MANIFEST_TSV"""")
        sb.appendLine("""  if [ "${'$'}NL_REMOUNTED" = "1" ]; then""")
        sb.appendLine("""    kill -9 ${'$'}(pidof audioserver) 2>/dev/null || killall -9 audioserver 2>/dev/null || true""")
        sb.appendLine("    sleep 2")
        sb.appendLine("  fi")
        sb.appendLine("fi")
        sb.appendLine()

        if (state.sysfsWrites.isNotEmpty()) {
            sb.appendLine("# --- Sysfs parameters ---")
            for ((path, value) in state.sysfsWrites) {
                val qp = shellQuote(path)
                val qv = shellQuote(value)
                sb.appendLine("[ -f $qp ] && echo $qv > $qp 2>/dev/null")
            }
            sb.appendLine()
        }

        if (state.tinymixRules.isNotEmpty()) {
            sb.appendLine("# --- Dynamic ALSA tinymix controls ---")
            for (rule in state.tinymixRules) {
                val qCtrl = shellQuote(rule.control)
                val valueArgs = rule.value.trim().split(Regex("\\s+")).joinToString(" ") { shellQuote(it) }
                sb.appendLine("\"\$MODDIR/bin/alsa_ctl\" --set --card ${rule.cardId} --name $qCtrl $valueArgs 2>/dev/null || tinymix_ext -D ${rule.cardId} set $qCtrl $valueArgs 2>/dev/null || tinymix_ext set $qCtrl $valueArgs 2>/dev/null")
            }
            sb.appendLine()
        }

        sb.appendLine("# --- USB DAC Mic persistent mount hook ---")
        sb.appendLine("""if [ -f "${'$'}MODDIR/.usb_mic_fix_active" ] && [ -f "${'$'}MODDIR/.usb_mic_mounts" ]; then""")
        sb.appendLine("  while IFS=' ' read -r src dst; do")
        sb.appendLine("""    if [ -f "${'$'}src" ] && [ -f "${'$'}dst" ]; then""")
        sb.appendLine("""      nsenter -t 1 -m mount -o bind "${'$'}src" "${'$'}dst" 2>/dev/null || mount -o bind "${'$'}src" "${'$'}dst" 2>/dev/null""")
        sb.appendLine("    fi")
        sb.appendLine("  done < \"${'$'}MODDIR/.usb_mic_mounts\"")
        sb.appendLine("fi")
        sb.appendLine()

        sb.appendLine("# --- Shared Audio-HAL Crashloop Guard ---")
        sb.appendLine("PREV_PID=\"\"")
        sb.appendLine("RESTARTS=0")
        sb.appendLine("for i in 1 2 3; do")
        sb.appendLine("  CUR_PID=${'$'}(pidof audioserver 2>/dev/null)")
        sb.appendLine("""  if [ -z "${'$'}CUR_PID" ]; then""")
        sb.appendLine("    RESTARTS=${'$'}((RESTARTS + 1))")
        sb.appendLine("""  elif [ -n "${'$'}PREV_PID" ] && [ "${'$'}CUR_PID" != "${'$'}PREV_PID" ]; then""")
        sb.appendLine("    RESTARTS=${'$'}((RESTARTS + 1))")
        sb.appendLine("  fi")
        sb.appendLine("""  PREV_PID="${'$'}CUR_PID"""")
        sb.appendLine("  sleep 4")
        sb.appendLine("done")
        sb.appendLine()
        sb.appendLine("if [ \"${'$'}RESTARTS\" -ge 2 ]; then")
        sb.appendLine("  touch \"${'$'}MODDIR/disable\"")
        sb.appendLine("  echo \"AUDIO_HAL_CRASHLOOP (audioserver_restarts=${'$'}RESTARTS, ts=${'$'}(date +%s))\" > \"${'$'}WATCHDOG_FILE\"")
        sb.appendLine("  if [ -d \"${'$'}MODDIR/extra_partitions\" ]; then")
        sb.appendLine("    find \"${'$'}MODDIR/extra_partitions\" -type f 2>/dev/null | while IFS= read -r src; do")
        sb.appendLine("      target=\"/${'$'}{src#${'$'}MODDIR/extra_partitions/}\"")
        sb.appendLine("      umount -l \"${'$'}target\" 2>/dev/null")
        sb.appendLine("    done")
        sb.appendLine("  fi")
        sb.appendLine("  kill -9 ${'$'}(pidof audioserver) 2>/dev/null")
        sb.appendLine("fi")
        sb.appendLine("echo \"0\" > \"${'$'}ATTEMPTS_FILE\"")
        sb.appendLine()
        sb.appendLine("# --- Post-Boot Integrity Guard Audit (zero background polling; triggers app notification only on mismatch) ---")
        sb.appendLine("""if [ ! -f "${'$'}WATCHDOG_FILE" ] && [ -f "${'$'}MANIFEST_TSV" ]; then""")
        sb.appendLine("""  CUR_BOOT=${'$'}(cat /proc/sys/kernel/random/boot_id 2>/dev/null)""")
        sb.appendLine("""  echo "${'$'}CUR_BOOT" > "${'$'}LAST_BOOT_FILE"""")
        sb.appendLine("  MISMATCHES=0")
        sb.appendLine("  MANIFEST_ACTIVE=0")
        sb.appendLine("  MANIFEST_BOOT=\"\"")
        sb.appendLine("""  if [ -f "${'$'}MODDIR/skip_mount" ]; then MISMATCHES=${'$'}((MISMATCHES + 1)); fi""")
        sb.appendLine("""  while IFS="${'$'}TAB" read -r kind a b c d; do""")
        sb.appendLine("""    if [ "${'$'}kind" = "META" ] && [ "${'$'}a" = "active" ]; then MANIFEST_ACTIVE="${'$'}b"; fi""")
        sb.appendLine("""    if [ "${'$'}kind" = "META" ] && [ "${'$'}a" = "boot_id" ]; then MANIFEST_BOOT="${'$'}b"; fi""")
        sb.appendLine("""    if [ "${'$'}kind" = "FILE" ] && [ -f "${'$'}a" ]; then""")
        sb.appendLine("""      if [ "${'$'}MANIFEST_BOOT" = "${'$'}CUR_BOOT" ] && [ "${'$'}d" != "1" ]; then continue; fi""")
        sb.appendLine("""      CUR_SHA=${'$'}(sha256sum "${'$'}a" 2>/dev/null | cut -d' ' -f1)""")
        sb.appendLine("""      if [ -n "${'$'}CUR_SHA" ] && [ "${'$'}CUR_SHA" != "${'$'}c" ]; then MISMATCHES=${'$'}((MISMATCHES + 1)); fi""")
        sb.appendLine("""    elif [ "${'$'}kind" = "PROP" ] && [ -n "${'$'}a" ]; then""")
        sb.appendLine("""      if [ "${'$'}MANIFEST_BOOT" = "${'$'}CUR_BOOT" ] && [ "${'$'}c" != "1" ]; then continue; fi""")
        sb.appendLine("""      CUR_VAL=${'$'}(getprop "${'$'}a" 2>/dev/null)""")
        sb.appendLine("""      if [ "${'$'}CUR_VAL" != "${'$'}b" ]; then MISMATCHES=${'$'}((MISMATCHES + 1)); fi""")
        sb.appendLine("    fi")
        sb.appendLine("""  done < "${'$'}MANIFEST_TSV"""")
        sb.appendLine("""  if [ "${'$'}MANIFEST_ACTIVE" = "1" ] && [ "${'$'}MISMATCHES" -gt 0 ]; then""")
        sb.appendLine("""    echo "mismatches=${'$'}MISMATCHES ts=${'$'}(date +%s)" > "${'$'}ALERT_FILE"""")
        val alertAction = "$appPackageId.ACTION_INTEGRITY_BOOT_ALERT"
        sb.appendLine("""    am broadcast -a $alertAction -n $appPackageId/com.nlsound.app.service.IntegrityAlertReceiver --ei mismatch_count "${'$'}MISMATCHES" >/dev/null 2>&1 || true""")
        sb.appendLine("  else")
        sb.appendLine("""    rm -f "${'$'}ALERT_FILE" 2>/dev/null || true""")
        sb.appendLine("  fi")
        sb.appendLine("fi")

        return sb.toString()
    }

    suspend fun deploySynthesizedState(
        backend: RootBackend,
        state: SynthesizedState,
        removedOverlayPaths: List<String>,
        hotBindMountXml: Boolean,
        cleanStaleOverlays: Boolean = false,
        obsoleteOverlayPaths: Collection<String> = emptyList(),
    ): Boolean {
        val modDir = RootPaths.COMPANION_DIR
        backend.mkdirs(modDir)
        backend.mkdirs(RootPaths.STATE_DIR)

        backend.deleteRecursive("$modDir/disable")
        backend.deleteRecursive("$modDir/remove")
        backend.deleteRecursive("$modDir/skip_mount")
        backend.deleteRecursive(RootPaths.WATCHDOG_REPORT_FILE)
        backend.deleteRecursive(RootPaths.INTEGRITY_BOOT_ALERT_FILE)
        backend.writeText(RootPaths.BOOT_ATTEMPTS_FILE, "0", "0600")

        val deployedTinymix = "$modDir/bin/tinymix_ext"
        if (backend.tinymixPath.startsWith("/") && backend.tinymixPath != deployedTinymix) {
            backend.copyFile(backend.tinymixPath, deployedTinymix)
            backend.exec(
                "chmod 0755 ${shellQuote(deployedTinymix)} && chown 0:0 ${shellQuote(deployedTinymix)} && " +
                    "chcon u:object_r:system_file:s0 ${shellQuote(deployedTinymix)} 2>/dev/null || true",
            )
        }
        val deployedAlsaCtl = "$modDir/bin/alsa_ctl"
        if (backend.alsaProbePath.startsWith("/") && backend.alsaProbePath != deployedAlsaCtl) {
            backend.copyFile(backend.alsaProbePath, deployedAlsaCtl)
            backend.exec(
                "chmod 0755 ${shellQuote(deployedAlsaCtl)} && chown 0:0 ${shellQuote(deployedAlsaCtl)} && " +
                    "chcon u:object_r:system_file:s0 ${shellQuote(deployedAlsaCtl)} 2>/dev/null || true",
            )
        }

        // Preserve any active Dolby XML path managed by DaxTune integration
        val protectedDolbyTarget = backend.readText(RootPaths.DOLBY_TARGET_PATH_FILE)?.trim().orEmpty()

        for (origPath in (removedOverlayPaths + obsoleteOverlayPaths).distinct()) {
            if (origPath == protectedDolbyTarget || origPath in state.files) continue
            val (relOverlay, _) = AudioPatchFunctions.normalizeOverlayPath(origPath)
            val overlayFull = "$modDir$relOverlay"
            unmountTarget(backend, origPath)
            backend.deleteRecursive(overlayFull)
        }

        // During a clean rebuild from scratch, prune EVERY existing overlay file in `$modDir/extra_partitions`
        // that is no longer part of `state.files` (preserving only the active Dolby XML target).
        if (cleanStaleOverlays) {
            val extraRoot = "$modDir/extra_partitions"
            val desiredPaths = state.files.keys
            val existingOverlayFiles = collectFilesRecursively(backend, extraRoot)
            for (overlayFile in existingOverlayFiles) {
                val origPath = overlayFile.removePrefix(extraRoot)
                if (origPath.isBlank() || origPath == protectedDolbyTarget || origPath in desiredPaths) continue
                unmountTarget(backend, origPath)
                backend.deleteRecursive(overlayFile)
            }
            backend.exec("find ${shellQuote(extraRoot)} -type d -empty -delete 2>/dev/null || true")
        }

        // Remove the ENTIRE legacy `$modDir/system` tree so KernelSU / Magisk / APatch NEVER mounts
        // directory-level OverlayFS over `/system/etc` (which strips privapp-permissions on HyperOS 3 /
        // Android 16 and breaks ScreenRecorder), `/system/bin`, or `/vendor/etc` (Camera/CamX).
        // Every patched audio config is bind-mounted individually from `$modDir/extra_partitions/...`.
        backend.deleteRecursive("$modDir/system")

        // Heal any legacy camera/codec/FTM overlays (media_codecs*audio.xml, microphone_characteristics*.xml, ftm_mixer_paths*.xml):
        // unmount any active bind-mount first, then delete the overlay file so stock Camera/MediaRecorder/FTM recovers cleanly.
        backend.exec(
            """
            for _root in ${shellQuote("$modDir/system")} ${shellQuote("$modDir/extra_partitions")}; do
              if [ -d "${'$'}_root" ]; then
                find "${'$'}_root" -type f \( -name 'media_codecs_*audio.xml' -o -name 'microphone_characteristics*.xml' -o -name 'ftm_mixer_paths*.xml' \) 2>/dev/null | while IFS= read -r _f; do
                  _rel="${'$'}{_f#${'$'}_root}"
                  if [ -n "${'$'}_rel" ]; then
                    nsenter -t 1 -m umount -l "${'$'}_rel" 2>/dev/null || umount -l "${'$'}_rel" 2>/dev/null || true
                    nsenter -t 1 -m umount -l "/system${'$'}_rel" 2>/dev/null || umount -l "/system${'$'}_rel" 2>/dev/null || true
                  fi
                  rm -f "${'$'}_f" 2>/dev/null || true
                done
              fi
            done
            """.trimIndent(),
        )

        for ((_, file) in state.files) {
            if (file.originalPath == protectedDolbyTarget) continue
            val lowerPath = file.originalPath.lowercase()
            val lowerName = lowerPath.substringAfterLast('/')
            if (lowerPath.contains("/etc/permissions/")) continue
            if (lowerName.startsWith("microphone_characteristics")) continue
            if (lowerName.startsWith("ftm_mixer_paths")) continue
            if (lowerName.startsWith("media_codecs") && lowerName != "media_codecs_dolby_audio.xml") continue

            val dst = "$modDir${file.overlayRelPath}"
            val ok = backend.writeBytes(dst, file.patchedBytes, "0644")
            if (!ok) return false

            if (hotBindMountXml && !file.isBinary) {
                // Unmount any prior overlay first so cloneSelinuxContext reads the true stock SELinux label
                unmountTarget(backend, file.originalPath)
                backend.cloneSelinuxContext(file.originalPath, dst)
                bindMount(backend, dst, file.originalPath)
            } else {
                backend.cloneSelinuxContext(file.originalPath, dst)
            }
        }

        // Ensure every overlay directory & file has valid ownership, permissions, and partition-correct SELinux context
        // (never `adb_data_file` and never `system_file` on `/vendor` or `/odm`, which breaks Camera/Media HALs).
        backend.exec(SelinuxContextHelper.buildRelabelOverlayTreeCommand(modDir))

        val hasDolbyOverlay = backend.exists(RootPaths.DOLBY_PAYLOAD_FILE)
        backend.writeText("$modDir/module.prop", buildModuleProp(state.config.activeCount, hasDolbyOverlay), "0644")
        backend.writeText("$modDir/sepolicy.rule", buildSepolicyRule(), "0644")
        backend.saveSystemPropsAndRebuildMerged(state.systemProps)
        backend.rebuildUnifiedPostFsData()
        val forcePriority = backend.readText(RootPaths.INTEGRITY_FORCE_PRIORITY_FILE)?.trim() == "1"
        backend.writeText("$modDir/service.sh", buildServiceScript(state, forcePriorityOnBoot = forcePriority), "0755")

        if (state.config.usbDacMicFix) {
            backend.writeText(RootPaths.USB_MIC_STATE_FILE, "1", "0644")
            val usbMounts = state.files.values
                .filter { it.originalPath.contains("usb", ignoreCase = true) || it.originalPath.contains("audio_policy", ignoreCase = true) }
                .joinToString("\n") { "$modDir${it.overlayRelPath} ${it.originalPath}" }
            if (usbMounts.isNotBlank()) {
                backend.writeText(RootPaths.USB_MIC_MOUNTS_FILE, "$usbMounts\n", "0644")
            }
        } else {
            backend.deleteRecursive(RootPaths.USB_MIC_STATE_FILE)
            backend.deleteRecursive(RootPaths.USB_MIC_MOUNTS_FILE)
        }

        return true
    }

    /**
     * Full unified restore: clears BOTH NLSound System Audio overlays AND Dolby Atmos DAX3 overlay/props.
     */
    suspend fun clearAllOverlaysAndDisable(backend: RootBackend) {
        val modDir = RootPaths.COMPANION_DIR

        val mounts = backend.exec("grep ${shellQuote(RootPaths.COMPANION_MODULE_ID)} /proc/mounts 2>/dev/null | awk '{print \$2}' | sort -u")
        for (dst in mounts.stdout.map { it.trim() }.filter { it.startsWith("/") }) {
            unmountTarget(backend, dst)
        }

        // Clear Dolby overlay state cleanly as well
        backend.clearDolbyOverlayOnly()

        backend.deleteRecursive("$modDir/system")
        backend.deleteRecursive("$modDir/bin")
        backend.deleteRecursive("$modDir/extra_partitions")
        backend.deleteRecursive(RootPaths.USB_MIC_STATE_FILE)
        backend.deleteRecursive(RootPaths.USB_MIC_MOUNTS_FILE)
        backend.saveSystemPropsAndRebuildMerged(emptyMap())
        backend.writeText("$modDir/module.prop", buildModuleProp(0, hasDolbyOverlay = false), "0644")
        backend.writeText("$modDir/service.sh", "#!/system/bin/sh\necho \"0\" > \"${RootPaths.BOOT_ATTEMPTS_FILE}\"\n", "0755")
        backend.writeText("$modDir/disable", "", "0644")
        backend.writeText(RootPaths.BOOT_ATTEMPTS_FILE, "0", "0600")
        backend.deleteRecursive(RootPaths.WATCHDOG_REPORT_FILE)
    }

    suspend fun bindMount(backend: RootBackend, src: String, dst: String): Boolean {
        val qs = shellQuote(src)
        val qd = shellQuote(dst)
        return backend.exec(
            "nsenter -t 1 -m mount -o bind $qs $qd 2>/dev/null || " +
                "su -mm -c \"mount -o bind $qs $qd\" 2>/dev/null || " +
                "/system/bin/toybox mount -o bind $qs $qd 2>/dev/null || " +
                "mount -o bind $qs $qd 2>/dev/null",
        ).isSuccess
    }

    suspend fun unmountTarget(backend: RootBackend, dst: String) {
        val qd = shellQuote(dst)
        backend.exec(
            "nsenter -t 1 -m umount -l $qd 2>/dev/null; " +
                "su -mm -c \"umount -l $qd\" 2>/dev/null; " +
                "/system/bin/toybox umount -l $qd 2>/dev/null || umount -l $qd 2>/dev/null || true",
        )
    }

    suspend fun restartAudioStack(backend: RootBackend): Boolean {
        return backend.exec(
            """
            pkill -f -9 "android.hardware.audio.*service" 2>/dev/null
            pkill -f -9 "vendor.qti.audio-hal" 2>/dev/null
            pkill -f -9 "audio.primary" 2>/dev/null
            kill -9 ${'$'}(pidof audioserver) 2>/dev/null || killall -9 audioserver 2>/dev/null || true
            sleep 1
            """.trimIndent(),
        ).isSuccess
    }

    suspend fun rebootDevice(backend: RootBackend) {
        backend.exec("svc power reboot || reboot")
    }

    companion object {
        /** Shared SELinux policy for the unified companion module (read-only vendor config access). */
        fun sepolicyRule(): String = SelinuxContextHelper.sepolicyRuleFileContent()
    }

    private suspend fun collectFilesRecursively(
        backend: RootBackend,
        rootDir: String,
        maxDepth: Int = 8,
    ): List<String> {
        if (!backend.isDirectory(rootDir)) return emptyList()
        val out = mutableListOf<String>()
        suspend fun walk(dir: String, depth: Int) {
            if (depth > maxDepth) return
            val entries = backend.listDir(dir)
            for (name in entries) {
                if (name.isBlank() || name == "." || name == "..") continue
                val child = "$dir/$name"
                if (backend.isDirectory(child)) {
                    walk(child, depth + 1)
                } else {
                    out += child
                }
            }
        }
        walk(rootDir, 0)
        return out
    }
}
