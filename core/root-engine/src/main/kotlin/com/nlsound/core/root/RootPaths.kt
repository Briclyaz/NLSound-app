package com.nlsound.core.root

/**
 * Single unified filesystem contract for NLSound 2.0 (System Audio + Dolby Atmos).
 * Everything lives under ONE Magisk/KernelSU/APatch module (`/data/adb/modules/nlsound_engine`)
 * and ONE private state directory (`/data/adb/nlsound_state`).
 */
object RootPaths {
    const val MODULES_ROOT = "/data/adb/modules"
    const val COMPANION_MODULE_ID = "nlsound_engine"
    const val COMPANION_DIR = "$MODULES_ROOT/$COMPANION_MODULE_ID"

    // Legacy or standalone conflicting module IDs offered for 1-tap disabling
    const val LEGACY_NLSOUND_MODULE_ID = "NLSound"
    const val STANDALONE_DAXTUNE_MODULE_ID = "zz_daxtune_overlay"
    const val AML_MODULE_ID = "aml"

    // Unified persistent private state directory
    const val STATE_DIR = "/data/adb/nlsound_state"
    const val ORIGINALS_DIR = "$STATE_DIR/originals"
    const val ACDB_RECIPES_DIR = "$STATE_DIR/acdb_recipes"
    const val DOLBY_GOLDEN_DIR = "$STATE_DIR/dolby_golden"
    const val DOLBY_GOLDEN_META_FILE = "$DOLBY_GOLDEN_DIR/golden_metadata.txt"
    const val BASELINE_META_FILE = "$STATE_DIR/baseline.json"
    const val ACTIVE_CONFIG_FILE = "$STATE_DIR/active_config.json"
    const val SYSTEM_PROPS_STORE_FILE = "$STATE_DIR/system_props.json"
    const val DOLBY_PROPS_STORE_FILE = "$STATE_DIR/dolby_props.json"
    const val PROP_TRUTH_CACHE_FILE = "$STATE_DIR/prop_truth_cache.json"
    const val BOOT_ATTEMPTS_FILE = "$STATE_DIR/boot_attempts"
    const val WATCHDOG_REPORT_FILE = "$STATE_DIR/watchdog_triggered.txt"
    const val JOURNAL_FILE = "$STATE_DIR/journal.jsonl"
    const val MOUNT_MODE_CONF_FILE = "$STATE_DIR/mount_mode.conf"

    // Integrity Guard state files
    const val INTEGRITY_MANIFEST_FILE = "$STATE_DIR/integrity_manifest.json"
    const val INTEGRITY_TSV_FILE = "$STATE_DIR/integrity_manifest.tsv"
    const val INTEGRITY_IGNORED_FILE = "$STATE_DIR/integrity_ignored.json"
    const val INTEGRITY_FORCE_PRIORITY_FILE = "$STATE_DIR/force_priority_on_boot"
    const val INTEGRITY_BOOT_ALERT_FILE = "$STATE_DIR/boot_integrity_alert.txt"
    const val INTEGRITY_LAST_BOOT_CHECK_FILE = "$STATE_DIR/last_boot_check_id"

    // Companion module markers & hooks
    const val SYSTEM_PROP_FILE = "$COMPANION_DIR/system.prop"
    const val VFS_PAYLOAD_DIR = "$COMPANION_DIR/vfs_payload"
    const val USB_MIC_STATE_FILE = "$COMPANION_DIR/.usb_mic_fix_active"
    const val USB_MIC_MOUNTS_FILE = "$COMPANION_DIR/.usb_mic_mounts"
    const val DOLBY_PAYLOAD_BASENAME = ".dolby_payload.xml"
    const val DOLBY_PAYLOAD_FILE = "$COMPANION_DIR/$DOLBY_PAYLOAD_BASENAME"
    const val DOLBY_TARGET_PATH_FILE = "$COMPANION_DIR/.dolby_target_path"
    const val DOLBY_COMMIT_SHA_FILE = "$COMPANION_DIR/.dolby_commit_sha256"
    const val DOLBY_COMMIT_BOOT_ID_FILE = "$COMPANION_DIR/.dolby_commit_boot_id"

    // Shared public/kernel/property contracts
    const val MODULES_PATH_MARKER = "/adb/modules/"

    /**
     * User-aware public storage paths. The emulated-storage root depends on the primary user id
     * (see `UserManager`), so the real path is discovered from the live system — `/proc/mounts`
     * (`/storage/emulated`) with an AOSP layout fallback — instead of a hardcoded `/…/0` literal.
     */
    const val PUBLIC_DOWNLOADS_DIR = "/storage/emulated/Download"
    const val PUBLIC_BACKUP_PRIMARY_ROOT = "/storage/emulated/NLSound/backups"
    const val PUBLIC_ACDB_RECIPES_PRIMARY_DIR = "/storage/emulated/NLSound/acdb_recipes"

    /** Last-resort private fallback for devices without usable emulated storage. */
    const val PUBLIC_BACKUP_FALLBACK_ROOT = "/data/local/nlsound_backups"
    const val PUBLIC_ACDB_RECIPES_FALLBACK_DIR = "/data/local/nlsound_acdb_recipes"
    const val PROC_BOOT_ID_PATH = "/proc/sys/kernel/random/boot_id"
    const val PROP_BUILD_FINGERPRINT = "ro.build.fingerprint"

    // Dolby vendor SQLite database
    const val DOLBY_SQLITE_DB_PATH = "/data/vendor/dolby/dax_sqlite3.db"
}
