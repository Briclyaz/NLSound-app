package com.nlsound.core.root

import com.nlsound.core.audio.PropValueOrigin
import java.io.File

/**
 * Resolves init `.rc` property triggers/setprops and attributes live property values to their
 * real origin (NLSound module, third-party module, partition `build.prop`, init `.rc`,
 * `/data/property/persistent_properties`, or compiled ROM binary default).
 */
object PropOriginResolver {

    data class RcScanResult(
        val aliveTriggers: Map<String, List<String>>,
        val setpropSources: Map<String, String>,
    )

    private val WAIT_FOR_PROP_REGEX = Regex("""^\s*wait_for_prop\s+([a-zA-Z0-9_.-]+)""")
    private val PROPERTY_TRIGGER_REGEX = Regex("""property:([a-zA-Z0-9_.-]+)""")
    private val PROP_INTERP_REGEX = Regex("""\$\{([a-zA-Z0-9_.-]+)\}""")
    private val SETPROP_REGEX = Regex("""^\s*setprop\s+([a-zA-Z0-9_.-]+)\s+""")
    private val PERSIST_TOKEN_REGEX = Regex("""persist\.[a-zA-Z0-9_.-]{3,92}""")

    fun parseRcFiles(rcPaths: List<String>): RcScanResult {
        val triggers = LinkedHashMap<String, LinkedHashSet<String>>()
        val setprops = LinkedHashMap<String, String>()

        for (path in rcPaths) {
            val file = File(path)
            if (!file.isFile || !file.canRead()) continue
            runCatching {
                file.forEachLine { rawLine ->
                    val line = rawLine.trimStart()
                    if (line.isEmpty() || line.startsWith("#")) return@forEachLine

                    SETPROP_REGEX.find(line)?.let { m ->
                        setprops.putIfAbsent(m.groupValues[1], path)
                    }
                    WAIT_FOR_PROP_REGEX.find(line)?.let { m ->
                        triggers.getOrPut(m.groupValues[1]) { LinkedHashSet() }.add(path)
                    }
                    PROPERTY_TRIGGER_REGEX.findAll(line).forEach { m ->
                        triggers.getOrPut(m.groupValues[1]) { LinkedHashSet() }.add(path)
                    }
                    PROP_INTERP_REGEX.findAll(line).forEach { m ->
                        triggers.getOrPut(m.groupValues[1]) { LinkedHashSet() }.add(path)
                    }
                }
            }
        }

        return RcScanResult(
            aliveTriggers = triggers.mapValues { it.value.toList() },
            setpropSources = setprops,
        )
    }

    fun resolveOrigins(
        keys: Set<String>,
        propFilePaths: List<String>,
        rcSetprops: Map<String, String>,
        liveProps: Map<String, String>,
        compiledDefaults: Map<String, String?>,
        modulesRoot: File = File(RootPaths.MODULES_ROOT),
        persistentPropsFile: File = File("/data/property/persistent_properties"),
    ): Map<String, Pair<PropValueOrigin, String>> {
        val out = LinkedHashMap<String, Pair<PropValueOrigin, String>>()
        if (keys.isEmpty()) return out

        // 1. Active root modules (/data/adb/modules/*/system.prop)
        val moduleSources = scanModulePropSources(keys, modulesRoot)

        // 2. Partition *.prop files
        val buildPropSources = scanBuildPropSources(keys, propFilePaths)

        // 3. Persistent property store
        val persistKeys = scanPersistentPropKeys(keys, persistentPropsFile)

        for (key in keys) {
            val mod = moduleSources[key]
            if (mod != null) {
                val origin = if (mod == RootPaths.COMPANION_MODULE_ID) PropValueOrigin.NLSOUND_MODULE else PropValueOrigin.EXTERNAL_MODULE
                out[key] = origin to mod
                continue
            }
            val bp = buildPropSources[key]
            if (bp != null) {
                out[key] = PropValueOrigin.BUILD_PROP to bp
                continue
            }
            if (key in persistKeys) {
                out[key] = PropValueOrigin.PERSIST_DATA to persistentPropsFile.absolutePath
                continue
            }
            val rc = rcSetprops[key]
            if (rc != null) {
                out[key] = PropValueOrigin.INIT_RC to rc.substringAfterLast('/')
                continue
            }
            val liveVal = liveProps[key]?.trim().orEmpty()
            val defVal = compiledDefaults[key]
            if (defVal != null && (liveVal.isEmpty() || liveVal.equals(defVal, ignoreCase = true))) {
                out[key] = PropValueOrigin.ROM_BINARY_DEFAULT to defVal
            } else {
                out[key] = PropValueOrigin.UNKNOWN to ""
            }
        }

        return out
    }

    fun scanModulePropSources(
        keys: Set<String>,
        modulesRoot: File = File(RootPaths.MODULES_ROOT),
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val modDirs = modulesRoot.listFiles { f -> f.isDirectory } ?: return out
        for (modDir in modDirs) {
            if (File(modDir, "remove").exists() || File(modDir, "disable").exists()) continue
            val modId = modDir.name
            val sysProp = File(modDir, "system.prop")
            if (sysProp.isFile && sysProp.canRead()) {
                runCatching {
                    sysProp.forEachLine { raw ->
                        val line = raw.trim()
                        if (line.isEmpty() || line.startsWith("#")) return@forEachLine
                        val eq = line.indexOf('=')
                        if (eq <= 0) return@forEachLine
                        val k = line.substring(0, eq).trim()
                        if (k in keys) out[k] = modId
                    }
                }
            }
        }
        return out
    }

    private fun scanBuildPropSources(keys: Set<String>, propFilePaths: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (path in propFilePaths) {
            val file = File(path)
            if (!file.isFile || !file.canRead()) continue
            val part = path.removePrefix("/").substringBefore('/')
            val label = "$part/${file.name}"
            runCatching {
                file.forEachLine { raw ->
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@forEachLine
                    val eq = line.indexOf('=')
                    if (eq <= 0) return@forEachLine
                    val k = line.substring(0, eq).trim()
                    if (k in keys && !out.containsKey(k)) {
                        out[k] = label
                    }
                }
            }
        }
        return out
    }

    private fun scanPersistentPropKeys(keys: Set<String>, file: File): Set<String> {
        if (!file.isFile || !file.canRead()) return emptySet()
        val found = HashSet<String>()
        runCatching {
            val text = file.readBytes().toString(Charsets.ISO_8859_1)
            PERSIST_TOKEN_REGEX.findAll(text).forEach { m ->
                val tok = m.value
                if (tok in keys) found += tok
            }
        }
        return found
    }
}
