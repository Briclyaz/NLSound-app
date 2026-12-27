package com.nlsound.core.audio.acdb

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Official Qualcomm AudioReach SPF + QACT 8.x (`Definitions.xml` + `audioreach-engine` + `kvh2xml.h`)
 * metadata catalog loaded lazily from classpath resource `acdb/spf_metadata_catalog.json`.
 *
 * Covers 65 PAL keys, 432 PAL values, 190 SPF modules, 736 SPF parameters, and 644 H2XML field schemas
 * (~3,726 typed fields with byte offsets, Q-formats, defaults, and enum dictionaries) with zero
 * `<clinit>` bytecode bloat.
 */
enum class AcdbSpfFieldType(val byteSize: Int) {
    UINT32(4),
    INT32(4),
    UINT16(2),
    INT16(2),
    UINT8(1),
    INT8(1),
    FLOAT32(4),
}

data class AcdbSpfFieldSchema(
    val name: String,
    val type: AcdbSpfFieldType,
    val byteOffset: Int,
    val defaultValue: Long? = null,
    val dataFormat: String = "",
    val enumValues: Map<Long, String> = emptyMap(),
    val description: String = "",
)

data class AcdbSpfParamSchema(
    val paramId: UInt,
    val paramName: String,
    val sourceHeader: String,
    val description: String,
    val fixedByteSize: Int,
    val hasVariableTail: Boolean,
    val fields: List<AcdbSpfFieldSchema>,
)

object AcdbSpfMetadataCatalog {

    private const val RESOURCE_PATH = "acdb/spf_metadata_catalog.json"

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class RawField(
        val n: String,
        val t: String,
        val o: Int,
        val d: Long? = null,
        val q: String = "",
        val e: Map<String, String> = emptyMap(),
        val s: String = "",
    )

    @Serializable
    private data class RawSchema(
        val id: String,
        val n: String,
        val h: String = "",
        val s: String = "",
        val sz: Int = 0,
        val v: Boolean = false,
        val f: List<RawField> = emptyList(),
    )

    @Serializable
    private data class RawCatalog(
        val palKeys: Map<String, String> = emptyMap(),
        val palValues: Map<String, Map<String, String>> = emptyMap(),
        val modules: Map<String, String> = emptyMap(),
        val params: Map<String, String> = emptyMap(),
        val schemas: List<RawSchema> = emptyList(),
    )

    private data class LoadedCatalog(
        val palKeys: Map<UInt, String>,
        val palValues: Map<UInt, Map<UInt, String>>,
        val modules: Map<UInt, String>,
        val params: Map<UInt, String>,
        val schemas: Map<UInt, AcdbSpfParamSchema>,
    )

    private val loaded: LoadedCatalog by lazy(LazyThreadSafetyMode.PUBLICATION) {
        loadFromResource()
    }

    val PAL_KEY_NAMES: Map<UInt, String> get() = loaded.palKeys
    val PAL_VALUE_NAMES: Map<UInt, Map<UInt, String>> get() = loaded.palValues
    val SPF_MODULE_NAMES: Map<UInt, String> get() = loaded.modules
    val SPF_PARAM_NAMES: Map<UInt, String> get() = loaded.params
    val SPF_PARAM_SCHEMAS: Map<UInt, AcdbSpfParamSchema> get() = loaded.schemas

    private fun parseHexUInt(raw: String): UInt? =
        raw.trim().removePrefix("0x").removePrefix("0X").toULongOrNull(16)?.toUInt()

    private fun loadFromResource(): LoadedCatalog {
        val stream = AcdbSpfMetadataCatalog::class.java.classLoader?.getResourceAsStream(RESOURCE_PATH)
            ?: return LoadedCatalog(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap())
        val rawText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val raw = runCatching { json.decodeFromString(RawCatalog.serializer(), rawText) }
            .getOrElse { return LoadedCatalog(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap()) }

        val palKeys = LinkedHashMap<UInt, String>(raw.palKeys.size)
        for ((k, v) in raw.palKeys) {
            parseHexUInt(k)?.let { palKeys[it] = v }
        }

        val palValues = LinkedHashMap<UInt, Map<UInt, String>>(raw.palValues.size)
        for ((k, vm) in raw.palValues) {
            val ku = parseHexUInt(k) ?: continue
            val inner = LinkedHashMap<UInt, String>(vm.size)
            for ((vk, vv) in vm) {
                parseHexUInt(vk)?.let { inner[it] = vv }
            }
            if (inner.isNotEmpty()) palValues[ku] = inner
        }

        val modules = LinkedHashMap<UInt, String>(raw.modules.size)
        for ((k, v) in raw.modules) {
            parseHexUInt(k)?.let { modules[it] = v }
        }

        val params = LinkedHashMap<UInt, String>(raw.params.size)
        for ((k, v) in raw.params) {
            parseHexUInt(k)?.let { params[it] = v }
        }

        val schemas = LinkedHashMap<UInt, AcdbSpfParamSchema>(raw.schemas.size)
        for (rs in raw.schemas) {
            val pid = parseHexUInt(rs.id) ?: continue
            val fields = rs.f.mapNotNull { rf ->
                val ft = runCatching { AcdbSpfFieldType.valueOf(rf.t) }.getOrNull() ?: return@mapNotNull null
                val enums = LinkedHashMap<Long, String>(rf.e.size)
                for ((ek, ev) in rf.e) {
                    ek.toLongOrNull()?.let { enums[it] = ev }
                }
                AcdbSpfFieldSchema(
                    name = rf.n,
                    type = ft,
                    byteOffset = rf.o,
                    defaultValue = rf.d,
                    dataFormat = rf.q,
                    enumValues = enums,
                    description = rf.s,
                )
            }
            if (fields.isNotEmpty()) {
                schemas[pid] = AcdbSpfParamSchema(
                    paramId = pid,
                    paramName = rs.n,
                    sourceHeader = rs.h,
                    description = rs.s,
                    fixedByteSize = rs.sz,
                    hasVariableTail = rs.v,
                    fields = fields,
                )
            }
        }

        return LoadedCatalog(
            palKeys = palKeys,
            palValues = palValues,
            modules = modules,
            params = params,
            schemas = schemas,
        )
    }
}
