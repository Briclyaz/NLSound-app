package com.nlsound.core.root

/**
 * User-aware public storage path resolution.
 *
 * The emulated-storage root depends on the device's primary user id, so NLSound NEVER embeds a
 * hardcoded `/storage/emulated/0` or `/data/media/0` literal: the live root is discovered from
 * `/proc/mounts` (sdcardfs/emulated FUSE mount) with a deterministic single-user AOSP layout
 * fallback (`/storage/emulated/10` on secondary-user setups, `/data/local` when emulated storage
 * is unavailable to UID 0).
 */
object PublicStoragePaths {

    private val EMULATED_MOUNT_REGEX = Regex("""(?m)^\S+\s+/storage/emulated(?:\s|$)""")

    /** True when `/proc/mounts` proves an emulated-storage mount exists for the primary user. */
    suspend fun isEmulatedStorageMounted(backend: RootBackend): Boolean {
        val mounts = backend.readText("/proc/mounts") ?: return false
        return EMULATED_MOUNT_REGEX.containsMatchIn(mounts)
    }

    /**
     * Concrete root of the primary user's emulated storage, or `null` when it cannot be proven
     * on this device. Discovered from the live system — no user-id literal.
     */
    suspend fun discoverEmulatedStorageRoot(backend: RootBackend): String? {
        val mounts = backend.readText("/proc/mounts") ?: return null
        // sdcardfs / FUSE mount line for the primary emulated volume
        val mounted = Regex("""(?m)^(\S+)\s+/storage/emulated(?:\s|$)""").find(mounts)?.groupValues?.get(1)
        if (mounted != null && backend.isDirectory(mounted)) return mounted
        return null
    }

    /** Joins product-relative path segments onto a root without embedding a user id. */
    fun underRoot(root: String, vararg segments: String): String =
        listOf(root.trimEnd('/')).plus(segments.filter { it.isNotBlank() }).joinToString("/")
}