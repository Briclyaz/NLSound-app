package com.daxtune.core.model

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Format-agnostic adapter contract allowing DAX3 (v1), DAX2 (v1.1+), and DS1/DAX1 (v2+)
 * to plug cleanly into the same Canonical DSP Domain Model.
 */
interface DaxConfigAdapter {
    val generation: DaxGeneration
    fun canParse(rawXml: String): Boolean
    fun parse(rawXml: String): DaxDocument
    fun applyPatchLossless(rawXml: String, patch: SemanticPatch): String
}

/**
 * DAX3 XML adapter verified against OPLUS format versions 3.3.0 and 3.5.1.
 * Preserves all unknown OEM tags, attributes, comments, and node ordering verbatim.
 */
class LosslessDax3XmlAdapter : DaxConfigAdapter {

    override val generation: DaxGeneration = DaxGeneration.DAX3

    override fun canParse(rawXml: String): Boolean =
        rawXml.contains("<device_data") && rawXml.contains("<format_version")

    override fun parse(rawXml: String): DaxDocument {
        val doc = parseDom(rawXml)
        val root = doc.documentElement
        require(root.tagName == "device_data") { "Unsupported DAX3 root element: <${root.tagName}>" }

        val fmtEl = firstChildElement(root, "format_version")
        val formatVersion = DaxFormatVersion(
            major = fmtEl?.getAttribute("major")?.toIntOrNull() ?: 3,
            minor = fmtEl?.getAttribute("minor")?.toIntOrNull() ?: 0,
            maintenance = fmtEl?.getAttribute("maintenance")?.toIntOrNull() ?: 0
        )
        val toolEl = firstChildElement(root, "tool_version")
        val toolVersion = toolEl?.let {
            DaxFormatVersion(
                major = it.getAttribute("major").toIntOrNull() ?: 0,
                minor = it.getAttribute("minor").toIntOrNull() ?: 0,
                maintenance = it.getAttribute("maintenance").toIntOrNull() ?: 0
            )
        }

        val ieqPresets = mutableListOf<IeqPreset>()
        val geqPresets = mutableListOf<GeqPreset>()
        val profiles = mutableListOf<DaxProfile>()
        val tunings = mutableListOf<DaxTuning>()

        val children = childElements(root)
        val ieq = IeqIndex(children)
        for (child in children) {
            when (child.tagName) {
                "preset" -> parsePreset(child, ieq, ieqPresets, geqPresets)
                "profile" -> profiles += parseProfile(child, ieq)
                "tuning" -> tunings += parseTuning(child)
            }
        }

        val gen = if (formatVersion.major >= 3) DaxGeneration.DAX3 else DaxGeneration.DAX2
        return DaxDocument(
            generation = gen,
            formatVersion = formatVersion,
            toolVersion = toolVersion,
            ieqPresets = ieqPresets,
            geqPresets = geqPresets,
            profiles = profiles,
            tunings = tunings
        )
    }

    /**
     * Applies only the entries in [patch] directly onto the DOM tree of [rawXml],
     * leaving every untouched node, OEM extension tag, comment, and attribute byte-equivalent.
     */
    override fun applyPatchLossless(rawXml: String, patch: SemanticPatch): String {
        if (patch.entries.isEmpty()) return rawXml
        val doc = parseDom(rawXml)
        val root = doc.documentElement
        val ieq = IeqIndex(childElements(root))

        for (entry in patch.entries) {
            when (entry.targetType) {
                PatchTargetType.GEQ_BAND -> {
                    val preset = childElements(root).firstOrNull {
                        it.tagName == "preset" &&
                            it.getAttribute("type") == "geq" &&
                            it.getAttribute("id") == entry.containerId
                    } ?: continue
                    val data = firstChildElement(preset, "data") ?: continue
                    val bandsEl = firstChildElement(data, "graphic-equalizer-bands") ?: continue
                    val bandIdx = entry.subKey.toIntOrNull() ?: continue
                    val bands = childElements(bandsEl).filter { it.tagName == "band_geq" }
                    bands.getOrNull(bandIdx)?.setAttribute(entry.field, entry.newValue)
                }

                PatchTargetType.IEQ_BAND -> {
                    val preset = ieq.preset(entry.containerId) ?: continue
                    val data = firstChildElement(preset, "data") ?: continue
                    val bandsEl = firstChildElement(data, "ieq-bands") ?: continue
                    val bandIdx = entry.subKey.toIntOrNull() ?: continue
                    val bands = childElements(bandsEl).filter { it.tagName == "band_ieq" }
                    bands.getOrNull(bandIdx)?.setAttribute(entry.field, entry.newValue)
                }

                PatchTargetType.PROFILE_PARAM -> {
                    val profile = findProfileEl(root, entry.containerId) ?: continue
                    val data = firstChildElement(profile, "data") ?: continue
                    setScalarParam(doc, data, entry.field, entry.newValue)
                }

                PatchTargetType.PROFILE_ENDPOINT_PARAM -> {
                    val profile = findProfileEl(root, entry.containerId) ?: continue
                    val data = firstChildElement(profile, "data") ?: continue
                    val ep = findEndpointEl(data, entry.subKey) ?: continue
                    setScalarParam(doc, ep, entry.field, entry.newValue)
                }

                PatchTargetType.PROFILE_ENDPOINT_IEQ_REF -> {
                    val profile = findProfileEl(root, entry.containerId) ?: continue
                    val data = firstChildElement(profile, "data") ?: continue
                    val ep = findEndpointEl(data, entry.subKey) ?: continue
                    val preset = ieq.preset(entry.newValue) ?: continue
                    val ref = ieq.reference(childElements(ep)) ?: continue
                    ref.include.setAttribute(ref.attribute, preset.getAttribute("id"))
                }

                PatchTargetType.PROFILE_IEQ_REF -> {
                    val profile = findProfileEl(root, entry.containerId) ?: continue
                    val preset = ieq.preset(entry.newValue) ?: continue
                    val ref = ieq.reference(childElements(profile)) ?: continue
                    ref.include.setAttribute(ref.attribute, preset.getAttribute("id"))
                }

                PatchTargetType.TUNING_PARAM -> {
                    val tuning = findTuningEl(root, entry.containerId) ?: continue
                    val data = firstChildElement(tuning, "data") ?: continue
                    setScalarParam(doc, data, entry.field, entry.newValue)
                }

                PatchTargetType.TUNING_OPTIMIZER_BAND -> {
                    val tuning = findTuningEl(root, entry.containerId) ?: continue
                    val data = firstChildElement(tuning, "data") ?: continue
                    val bandsEl = firstChildElement(data, "audio-optimizer-bands") ?: continue
                    val bandIdx = entry.subKey.toIntOrNull() ?: continue
                    val bands = childElements(bandsEl).filter { it.tagName == "band_optimizer" }
                    bands.getOrNull(bandIdx)?.setAttribute(entry.field, entry.newValue)
                }

                PatchTargetType.TUNING_REGULATOR_BAND -> {
                    val tuning = findTuningEl(root, entry.containerId) ?: continue
                    val data = firstChildElement(tuning, "data") ?: continue
                    val bandsEl = firstChildElement(data, "regulator-tuning") ?: continue
                    val bandIdx = entry.subKey.toIntOrNull() ?: continue
                    val bands = childElements(bandsEl).filter { it.tagName == "band_regulator" }
                    bands.getOrNull(bandIdx)?.setAttribute(entry.field, entry.newValue)
                }
            }
        }

        return serializeDom(doc)
    }

    private data class IeqReference(val include: Element, val attribute: String, val id: Int)

    /**
     * DAX 3.3 uses named IEQ IDs, while 3.5 uses numbers. Resolve references against
     * the entire document, including profiles that precede their preset definitions.
     * Only model and patch IDs are canonicalized. XML always keeps its original IDs.
     */
    private inner class IeqIndex(children: List<Element>) {
        private val ids = mutableMapOf<String, Int>()
        private val elements = mutableMapOf<Int, Element>()
        private val otherPresetIds = mutableSetOf<String>()

        init {
            val named = sortedMapOf<String, Element>()
            for (el in children) {
                if (el.tagName != "preset") continue
                val raw = el.getAttribute("id")
                if (raw.isBlank()) continue
                if (el.getAttribute("type") != "ieq") {
                    otherPresetIds += raw
                    continue
                }
                val data = firstChildElement(el, "data") ?: continue
                if (firstChildElement(data, "ieq-bands") == null) continue
                val number = raw.toIntOrNull()
                if (number == null) named[raw] = el else register(raw, number, el)
            }
            // Explicit numeric IDs take precedence. The three OPLUS curves match
            // across versions, but detailed and balanced swap declaration order.
            for ((raw, el) in named) {
                val standardId = when (raw) {
                    "ieq_detailed" -> 1
                    "ieq_balanced" -> 2
                    "ieq_warm" -> 3
                    else -> null
                }
                // OEM extensions get stable internal IDs independent of XML order.
                var id = standardId?.takeUnless { it in elements } ?: (raw.hashCode() or Int.MIN_VALUE)
                while (id in elements) id = if (id == -1) Int.MIN_VALUE else id + 1
                register(raw, id, el)
            }
        }

        private fun register(raw: String, id: Int, el: Element) {
            if (id in elements) return
            ids[raw] = id
            elements[id] = el
        }

        fun idOf(el: Element): Int? = ids[el.getAttribute("id")]?.takeIf { elements[it] === el }

        fun preset(modelId: String): Element? = modelId.toIntOrNull()?.let { elements[it] }

        fun reference(children: List<Element>): IeqReference? {
            var generic: IeqReference? = null
            for (include in children) {
                if (include.tagName != "include") continue
                if (include.hasAttribute("ieq_preset")) {
                    val id = ids[include.getAttribute("ieq_preset")] ?: continue
                    return IeqReference(include, "ieq_preset", id)
                }
                val raw = include.getAttribute("preset")
                if (raw in otherPresetIds) continue
                val id = ids[raw] ?: continue
                if (generic == null) generic = IeqReference(include, "preset", id)
            }
            return generic
        }
    }

    private fun parsePreset(
        el: Element,
        ieq: IeqIndex,
        ieqOut: MutableList<IeqPreset>,
        geqOut: MutableList<GeqPreset>
    ) {
        val type = el.getAttribute("type")
        val data = firstChildElement(el, "data") ?: return
        when (type) {
            "ieq" -> {
                val id = ieq.idOf(el) ?: return
                val bandsEl = firstChildElement(data, "ieq-bands") ?: return
                val bands = childElements(bandsEl)
                    .filter { it.tagName == "band_ieq" }
                    .map {
                        EqBand(
                            frequencyHz = it.getAttribute("frequency").toIntOrNull() ?: 0,
                            gainRaw = it.getAttribute("target").toIntOrNull() ?: 0
                        )
                    }
                val name = el.getAttribute("name").ifBlank {
                    val raw = el.getAttribute("id")
                    if (raw.toIntOrNull() == null) raw.removePrefix("ieq_") else ""
                }
                ieqOut += IeqPreset(id = id, name = name, bands = bands)
            }
            "geq" -> {
                val id = el.getAttribute("id").toIntOrNull() ?: return
                val bandsEl = firstChildElement(data, "graphic-equalizer-bands") ?: return
                val bands = childElements(bandsEl)
                    .filter { it.tagName == "band_geq" }
                    .map {
                        EqBand(
                            frequencyHz = it.getAttribute("frequency").toIntOrNull() ?: 0,
                            gainRaw = it.getAttribute("gain").toIntOrNull() ?: 0
                        )
                    }
                geqOut += GeqPreset(id = id, bands = bands)
            }
        }
    }

    private fun parseProfile(el: Element, ieq: IeqIndex): DaxProfile {
        val id = el.getAttribute("id").toIntOrNull() ?: 0
        val name = el.getAttribute("name")
        val group = el.getAttribute("group")
        val params = linkedMapOf<String, RawParamEntry>()
        val endpoints = linkedMapOf<String, ProfileEndpoint>()

        val data = firstChildElement(el, "data")
        if (data != null) {
            for (child in childElements(data)) {
                if (child.tagName == "endpoint_type") {
                    val epId = child.getAttribute("id").ifBlank { child.getAttribute("name") }
                    val epChildren = childElements(child)
                    val selectedIeq = ieq.reference(epChildren)?.id
                    val epParams = linkedMapOf<String, RawParamEntry>()
                    for (epChild in epChildren) {
                        if (epChild.tagName != "include") {
                            epParams[epChild.tagName] = elementToRawParam(epChild)
                        }
                    }
                    endpoints[epId] = ProfileEndpoint(epId, selectedIeq, epParams)
                } else {
                    params[child.tagName] = elementToRawParam(child)
                }
            }
        }
        val profileIeq = ieq.reference(childElements(el))?.id
        return DaxProfile(id, name, group, params, endpoints, profileIeq)
    }

    private fun parseTuning(el: Element): DaxTuning {
        val name = el.getAttribute("name")
        val endpointType = el.getAttribute("endpoint_type")
        val monoDevice = el.getAttribute("mono_device").equals("true", ignoreCase = true)
        val tunedRate = el.getAttribute("tuned_rate").toIntOrNull() ?: DEFAULT_TUNED_RATE_HZ
        val orientation = el.getAttribute("orientation").toIntOrNull() ?: 1
        val outputChannels = el.getAttribute("output_channels").toIntOrNull() ?: 2

        val deviceRefs = childElements(el)
            .filter { it.tagName == "device_id" }
            .map {
                DeviceTuningRef(
                    deviceId = it.getAttribute("id"),
                    endpointPort = it.getAttribute("endpoint_port")
                )
            }

        val optimizerBands = mutableListOf<OptimizerBand>()
        val regulatorBands = mutableListOf<RegulatorBand>()
        val outputMixMatrix = mutableListOf<Int>()
        val params = linkedMapOf<String, RawParamEntry>()

        val data = firstChildElement(el, "data")
        if (data != null) {
            for (child in childElements(data)) {
                when (child.tagName) {
                    "audio-optimizer-bands" -> {
                        for (b in childElements(child)) {
                            if (b.tagName == "band_optimizer") {
                                optimizerBands += OptimizerBand(
                                    frequencyHz = b.getAttribute("frequency").toIntOrNull() ?: 0,
                                    gainLeftRaw = b.getAttribute("gain_left").toIntOrNull() ?: 0,
                                    gainRightRaw = b.getAttribute("gain_right").toIntOrNull() ?: 0,
                                    gainLeftSurroundRaw = b.getAttribute("gain_left_surround").toIntOrNull(),
                                    gainRightSurroundRaw = b.getAttribute("gain_right_surround").toIntOrNull()
                                )
                            }
                        }
                    }
                    "regulator-tuning" -> {
                        for (b in childElements(child)) {
                            if (b.tagName == "band_regulator") {
                                regulatorBands += RegulatorBand(
                                    frequencyHz = b.getAttribute("frequency").toIntOrNull() ?: 0,
                                    thresholdLowRaw = b.getAttribute("threshold_low").toIntOrNull() ?: 0,
                                    thresholdHighRaw = b.getAttribute("threshold_high").toIntOrNull() ?: 0,
                                    isolatedBand = b.getAttribute("isolated_band").equals("true", ignoreCase = true)
                                )
                            }
                        }
                    }
                    "output-mode" -> {
                        val mixEl = firstChildElement(child, "mix_matrix")
                        if (mixEl != null) {
                            for (elNode in childElements(mixEl)) {
                                if (elNode.tagName == "element") {
                                    elNode.getAttribute("value").split(",")
                                        .mapNotNull { it.trim().toIntOrNull() }
                                        .forEach { outputMixMatrix += it }
                                }
                            }
                        }
                        params[child.tagName] = elementToRawParam(child)
                    }
                    else -> {
                        params[child.tagName] = elementToRawParam(child)
                    }
                }
            }
        }

        return DaxTuning(
            name = name,
            endpointType = endpointType,
            monoDevice = monoDevice,
            tunedRate = tunedRate,
            orientation = orientation,
            outputChannels = outputChannels,
            deviceRefs = deviceRefs,
            optimizerBands = optimizerBands,
            regulatorBands = regulatorBands,
            params = params,
            outputMixMatrix = outputMixMatrix
        )
    }

    private fun elementToRawParam(el: Element): RawParamEntry {
        val attrs = linkedMapOf<String, String>()
        val nnm = el.attributes
        for (i in 0 until nnm.length) {
            val a = nnm.item(i)
            attrs[a.nodeName] = a.nodeValue
        }
        val primaryValue = attrs["value"]
            ?: attrs.entries.joinToString(",") { "${it.key}=${it.value}" }
        return RawParamEntry(tag = el.tagName, value = primaryValue, attributes = attrs)
    }

    private fun setScalarParam(doc: Document, container: Element, tag: String, newValue: String) {
        val existing = firstChildElement(container, tag)
        if (existing != null) {
            if (existing.hasAttribute("value") || existing.attributes.length == 0) {
                existing.setAttribute("value", newValue)
            } else {
                // Multi-attribute tags like virtual-bass-src-freqs ("frequency_low=40,frequency_high=151")
                for (pair in newValue.split(",")) {
                    val idx = pair.indexOf('=')
                    if (idx > 0) {
                        existing.setAttribute(pair.substring(0, idx).trim(), pair.substring(idx + 1).trim())
                    }
                }
            }
        } else {
            val created = doc.createElement(tag)
            created.setAttribute("value", newValue)
            container.appendChild(created)
        }
    }

    private fun findProfileEl(root: Element, id: String): Element? =
        childElements(root).firstOrNull { it.tagName == "profile" && it.getAttribute("id") == id }

    private fun findEndpointEl(profileData: Element, epId: String): Element? =
        childElements(profileData).firstOrNull {
            it.tagName == "endpoint_type" && (it.getAttribute("id") == epId || it.getAttribute("name") == epId)
        }

    private fun findTuningEl(root: Element, name: String): Element? =
        childElements(root).firstOrNull { it.tagName == "tuning" && it.getAttribute("name") == name }

    private fun parseDom(rawXml: String): Document {
        val clean = rawXml.trimStart('\uFEFF', '\u0000', ' ', '\t', '\r', '\n')
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isIgnoringComments = false
            isCoalescing = false
        }
        return factory.newDocumentBuilder().parse(InputSource(StringReader(clean)))
    }

    private fun serializeDom(doc: Document): String {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString()
    }

    private fun childElements(parent: Element): List<Element> {
        val result = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                result += node as Element
            }
        }
        return result
    }

    private fun firstChildElement(parent: Element, tagName: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && node.nodeName == tagName) {
                return node as Element
            }
        }
        return null
    }

    companion object {
        const val DEFAULT_TUNED_RATE_HZ = 48000
    }
}
