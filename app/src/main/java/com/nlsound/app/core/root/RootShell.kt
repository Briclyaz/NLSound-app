package com.nlsound.app.core.root

interface RootShell {
    val isReadOnlyDemo: Boolean
    val tinymixPath: String

    suspend fun exec(command: String): ShellResult
    suspend fun execLines(commands: List<String>): ShellResult
    suspend fun exists(path: String): Boolean
    suspend fun isDirectory(path: String): Boolean
    suspend fun readText(path: String): String?
    suspend fun readBytes(path: String): ByteArray?
    suspend fun writeText(path: String, content: String, modeOctal: String = "0644"): Boolean
    suspend fun writeBytes(path: String, bytes: ByteArray, modeOctal: String = "0644"): Boolean
    suspend fun mkdirs(path: String): Boolean
    suspend fun deleteRecursive(path: String): Boolean
    suspend fun copyFile(src: String, dst: String): Boolean
    suspend fun cloneSelinuxContext(referencePath: String, targetPath: String): Boolean
    suspend fun getProp(key: String): String
    suspend fun setPersistProp(key: String, value: String): Boolean
    suspend fun deleteProp(key: String): Boolean
}

fun shellQuote(value: String): String {
    return "'" + value.replace("'", "'\\''") + "'"
}
