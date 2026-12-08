package com.nlsound.app.core.rollback

import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.ShellResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class BackupTestShell(
    private val blockPrimaryStorage: Boolean = false,
    private val corruptWrites: Boolean = false,
) : RootShell {
    override val isReadOnlyDemo: Boolean = false
    override val tinymixPath: String = "/system/bin/tinymix_ext"

    val files = LinkedHashMap<String, ByteArray>()
    val dirs = LinkedHashSet<String>()

    override suspend fun exec(command: String): ShellResult {
        if (command.contains("snapshots") && command.contains("wc -l")) {
            val snapPrefix = files.keys.mapNotNull { path ->
                val idx = path.indexOf("/snapshots/")
                if (idx >= 0) path.substring(idx + "/snapshots/".length).substringBefore('/') else null
            }.distinct()
            return ShellResult(0, listOf(snapPrefix.size.toString()))
        }
        return ShellResult(0, emptyList())
    }

    override suspend fun execLines(commands: List<String>): ShellResult = ShellResult(0, emptyList())
    override suspend fun exists(path: String): Boolean = files.containsKey(path)
    override suspend fun isDirectory(path: String): Boolean =
        path in dirs || files.keys.any { it.startsWith("$path/") }

    override suspend fun readText(path: String): String? = files[path]?.toString(Charsets.UTF_8)
    override suspend fun readBytes(path: String): ByteArray? = files[path]

    override suspend fun writeText(path: String, content: String, modeOctal: String): Boolean =
        writeBytes(path, content.toByteArray(Charsets.UTF_8), modeOctal)

    override suspend fun writeBytes(path: String, bytes: ByteArray, modeOctal: String): Boolean {
        if (blockPrimaryStorage && path.startsWith("/storage/emulated/0")) return false
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) dirs += parent
        files[path] = if (corruptWrites && path.contains("/backups/") && !path.endsWith(".nlsound_probe")) {
            bytes.copyOf().also { if (it.isNotEmpty()) it[0] = (it[0].toInt() xor 0xFF).toByte() }
        } else {
            bytes.copyOf()
        }
        return true
    }

    override suspend fun mkdirs(path: String): Boolean {
        if (blockPrimaryStorage && path.startsWith("/storage/emulated/0")) return false
        dirs += path
        return true
    }

    override suspend fun deleteRecursive(path: String): Boolean {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
        dirs.removeAll { it == path || it.startsWith("$path/") }
        return true
    }

    override suspend fun copyFile(src: String, dst: String): Boolean {
        val data = files[src] ?: return false
        return writeBytes(dst, data)
    }

    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String): Boolean = true
    override suspend fun getProp(key: String): String = ""
    override suspend fun setPersistProp(key: String, value: String): Boolean = true
    override suspend fun deleteProp(key: String): Boolean = true
}

class PublicBackupManagerTest {

    @Test
    fun writesImmutableStockAndTimestampedSnapshotWithSha256Verification() = runTest {
        val shell = BackupTestShell()
        val stockMixer = "<mixer><ctl name=\"RX0\" value=\"84\"/></mixer>".toByteArray()
        shell.files["/vendor/etc/mixer_paths.xml"] = stockMixer

        val mgr = PublicBackupManager()
        val progressEvents = mutableListOf<Pair<Int, Int>>()

        val res1 = mgr.backupFilesBeforeApply(
            shell = shell,
            filePaths = listOf("/vendor/etc/mixer_paths.xml"),
            deviceCodename = "ishtar",
            reason = "First tweak",
            nowMillis = 1700000000000L,
        ) { done, total, _ -> progressEvents += (done to total) }

        assertTrue(res1.success)
        assertEquals(1, res1.copiedStockCount)
        assertEquals(1, res1.copiedSnapshotCount)
        assertTrue(progressEvents.isNotEmpty())

        val stockDst = "/storage/emulated/0/NLSound/backups/stock/vendor/etc/mixer_paths.xml"
        assertArrayEquals(stockMixer, shell.files[stockDst])
        assertNotNull(shell.files["/storage/emulated/0/NLSound/backups/stock/manifest.json"])

        // Simulate patching live file and running a second backup:
        // stock/ MUST remain pristine original, while snapshots/ captures the pre-second-apply bytes
        val patchedMixer = "<mixer><ctl name=\"RX0\" value=\"96\"/></mixer>".toByteArray()
        shell.files["/vendor/etc/mixer_paths.xml"] = patchedMixer

        val res2 = mgr.backupFilesBeforeApply(
            shell = shell,
            filePaths = listOf("/vendor/etc/mixer_paths.xml"),
            deviceCodename = "ishtar",
            reason = "Second tweak",
            nowMillis = 1700000060000L,
        )

        assertTrue(res2.success)
        assertEquals(0, res2.copiedStockCount) // already backed up & verified!
        assertEquals(1, res2.copiedSnapshotCount)
        assertArrayEquals(stockMixer, shell.files[stockDst]) // stock never overwritten!

        val status = mgr.inspectStatus(shell)
        assertEquals(1, status.stockFileCount)
        assertEquals(2, status.snapshotCount)
        assertTrue("/vendor/etc/mixer_paths.xml" in status.backedUpStockPaths)
    }

    @Test
    fun fallsBackToDataMediaWhenPrimaryEmulatedStorageBlocked() = runTest {
        val shell = BackupTestShell(blockPrimaryStorage = true)
        val xml = "<policy/>".toByteArray()
        shell.files["/vendor/etc/audio_policy_configuration.xml"] = xml

        val mgr = PublicBackupManager()
        val res = mgr.backupFilesBeforeApply(
            shell = shell,
            filePaths = listOf("/vendor/etc/audio_policy_configuration.xml"),
            deviceCodename = "ishtar",
            reason = "Fallback test",
        )

        assertTrue(res.success)
        assertArrayEquals(
            xml,
            shell.files["/data/media/0/NLSound/backups/stock/vendor/etc/audio_policy_configuration.xml"],
        )
    }

    @Test
    fun abortsCleanlyWhenSha256VerificationFails() = runTest {
        val shell = BackupTestShell(corruptWrites = true)
        shell.files["/vendor/etc/mixer_paths.xml"] = "<mixer/>".toByteArray()

        val mgr = PublicBackupManager()
        val res = mgr.backupFilesBeforeApply(
            shell = shell,
            filePaths = listOf("/vendor/etc/mixer_paths.xml"),
            deviceCodename = "ishtar",
            reason = "Corrupt test",
        )

        assertFalse(res.success)
        assertEquals("/vendor/etc/mixer_paths.xml", res.failedPath)
        assertNotNull(res.errorMessage)
    }
}
