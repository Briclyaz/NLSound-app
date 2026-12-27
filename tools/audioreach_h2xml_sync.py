#!/usr/bin/env python3
"""
Offline generator: parses official Qualcomm AudioReach SPF headers
(`audioreach-engine` H2XML-annotated `*_api.h` + `audioreach-conf/qcom/kvh2xml.h`)
and emits `AcdbSpfMetadataCatalog.kt` for `core/audio-engine`.

Usage:
    python3 tools/audioreach_h2xml_sync.py \
        --engine "$TMPDIR/audioreach_src/engine" \
        --conf "$TMPDIR/audioreach_src/conf" \
        --out core/audio-engine/src/main/kotlin/com/nlsound/core/audio/acdb/AcdbSpfMetadataCatalog.kt
"""

from __future__ import annotations

import argparse
import glob
import os
import re
from dataclasses import dataclass, field


SCALAR_TYPES: dict[str, tuple[str, int]] = {
    "uint32_t": ("UINT32", 4),
    "int32_t": ("INT32", 4),
    "uint16_t": ("UINT16", 2),
    "int16_t": ("INT16", 2),
    "uint8_t": ("UINT8", 1),
    "int8_t": ("INT8", 1),
}


@dataclass
class FieldSchema:
    name: str
    field_type: str
    byte_offset: int
    default_value: int | None = None
    enum_values: dict[int, str] = field(default_factory=dict)
    description: str = ""


@dataclass
class ParamSchema:
    param_id: int
    param_name: str
    source_file: str
    description: str
    fixed_byte_size: int
    has_variable_tail: bool
    fields: list[FieldSchema]


def kotlin_escape(s: str, max_len: int = 180) -> str:
    cleaned = re.sub(r"\s+", " ", s.replace("\\n", " ")).strip()
    if len(cleaned) > max_len:
        cleaned = cleaned[: max_len - 1].rstrip() + "…"
    return (
        cleaned.replace("\\", "\\\\")
        .replace('"', '\\"')
        .replace("$", "\\$")
    )


def parse_kvh2xml(kvh_path: str) -> tuple[dict[int, str], dict[int, dict[int, str]]]:
    txt = open(kvh_path, errors="replace").read()

    # 1. Parse enum AllKeyIds
    key_sym_to_id: dict[str, int] = {}
    key_names: dict[int, str] = {}
    m_all = re.search(r"enum\s+AllKeyIds\s*\{(.*?)\}\s*;", txt, flags=re.S)
    if m_all:
        body = m_all.group(1)
        for line in body.splitlines():
            m = re.match(r"^\s*([A-Z0-9_]+)\s*=\s*(0x[0-9A-Fa-f]+)\s*,?(.*)$", line)
            if not m:
                continue
            sym = m.group(1)
            val = int(m.group(2), 16)
            rest = m.group(3)
            m_name = re.search(r"@h2xmle_name\s*\{([^}]+)\}", rest)
            display = m_name.group(1).strip() if m_name else sym
            key_sym_to_id[sym] = val
            key_names[val] = display

    # 2. Parse each annotated enum block following @h2xmlk_key {SYM}
    value_names: dict[int, dict[int, str]] = {}
    pattern = re.compile(
        r"/\*\*?[^/]*?@h2xmlk_key\s*\{([^}]+)\}.*?\*/\s*enum\s+\w+\s*\{(.*?)\}\s*;",
        flags=re.S,
    )
    for m in pattern.finditer(txt):
        key_sym = m.group(1).strip()
        key_id = key_sym_to_id.get(key_sym)
        if key_id is None:
            continue
        entries = value_names.setdefault(key_id, {})
        for line in m.group(2).splitlines():
            em = re.match(
                r"^\s*([A-Z0-9_]+)\s*=\s*(-?0x[0-9A-Fa-f]+|-?\d+)\s*,?(.*)$",
                line,
            )
            if not em:
                continue
            sym = em.group(1)
            raw_num = em.group(2)
            num = int(raw_num, 0) & 0xFFFFFFFF
            rest = em.group(3)
            m_name = re.search(r"@h2xmle_name\s*\{([^}]+)\}", rest)
            display = m_name.group(1).strip() if m_name else sym
            entries[num] = display

    return key_names, value_names


def parse_range_list(comment_block: str, defines: dict[str, int]) -> dict[int, str]:
    m = re.search(r"@h2xmle_range[Ll]ist\s*\{([^}]+)\}", comment_block, flags=re.S)
    if not m:
        return {}
    out: dict[int, str] = {}
    body = m.group(1)
    for item in re.finditer(r'"([^"]+)"\s*=\s*([A-Za-z0-9_xX+-]+)', body):
        label = re.sub(r"\s+", " ", item.group(1)).strip()
        val_tok = item.group(2).strip()
        val: int | None = None
        try:
            val = int(val_tok, 0)
        except ValueError:
            val = defines.get(val_tok)
        if val is not None:
            out[val] = label
    return out


def parse_default_val(comment_block: str, defines: dict[str, int]) -> int | None:
    m = re.search(r"@h2xmle_default\s*\{([^}]+)\}", comment_block)
    if not m:
        return None
    tok = m.group(1).strip()
    try:
        return int(tok, 0)
    except ValueError:
        return defines.get(tok)


def parse_h2xml_desc(comment_block: str, tag: str) -> str:
    m = re.search(rf"@{tag}\s*\{{([^}}]+)\}}", comment_block, flags=re.S)
    if not m:
        return ""
    return re.sub(r"\s+", " ", m.group(1).replace("\\n", " ")).strip()


def parse_struct_fields(struct_body: str, defines: dict[str, int]) -> tuple[list[FieldSchema], int, bool]:
    """
    Walk packed C struct body, extracting scalar fields, byte offsets,
    and trailing H2XML field comments (`/**< ... */` or `/*#< ... */`).
    """
    fields: list[FieldSchema] = []
    offset = 0
    has_var_tail = False

    # Tokenize into statements (`type name[arr];`) and following comments
    pos = 0
    n = len(struct_body)
    field_decl_re = re.compile(
        r"\b(uint32_t|int32_t|uint16_t|int16_t|uint8_t|int8_t)\s+([A-Za-z_][A-Za-z0-9_]*)\s*(\[[^\]]*\])?\s*;"
    )
    comment_re = re.compile(r"/\*.*?\*/", flags=re.S)

    decls = list(field_decl_re.finditer(struct_body))
    for idx, dm in enumerate(decls):
        c_type, f_name, arr_part = dm.group(1), dm.group(2), dm.group(3)
        # Skip if declaration is actually inside a /* ... */ comment
        prefix = struct_body[: dm.start()]
        if prefix.rfind("/*") > prefix.rfind("*/"):
            continue
        k_type, sz = SCALAR_TYPES[c_type]
        if arr_part:
            inner = arr_part[1:-1].strip()
            if inner in ("", "0"):
                has_var_tail = True
                break
            try:
                count = int(inner, 0)
            except ValueError:
                count = defines.get(inner, 0)
            if count > 0:
                offset += sz * count
            else:
                has_var_tail = True
                break
            continue

        # Collect comments between this declaration and the next declaration
        next_start = decls[idx + 1].start() if idx + 1 < len(decls) else n
        tail_slice = struct_body[dm.end() : next_start]
        comments = "\n".join(cm.group(0) for cm in comment_re.finditer(tail_slice))

        enum_vals = parse_range_list(comments, defines)
        default_val = parse_default_val(comments, defines)
        desc = parse_h2xml_desc(comments, "h2xmle_description")

        fields.append(
            FieldSchema(
                name=f_name,
                field_type=k_type,
                byte_offset=offset,
                default_value=default_val,
                enum_values=enum_vals,
                description=desc,
            )
        )
        offset += sz

    return fields, offset, has_var_tail


def find_next_struct_body(txt: str, start: int, end: int) -> str | None:
    m = re.search(r"\bstruct\s+\w+\s*\{", txt[start:end])
    if not m:
        return None
    i = start + m.end()
    depth = 1
    in_block = False
    in_line = False
    while i < end:
        c = txt[i]
        nxt = txt[i + 1] if i + 1 < end else ""
        if in_block:
            if c == "*" and nxt == "/":
                in_block = False
                i += 2
                continue
        elif in_line:
            if c == "\n":
                in_line = False
        else:
            if c == "/" and nxt == "*":
                in_block = True
                i += 2
                continue
            if c == "/" and nxt == "/":
                in_line = True
                i += 2
                continue
            if c == "{":
                depth += 1
            elif c == "}":
                depth -= 1
                if depth == 0:
                    return txt[start + m.end() : i]
        i += 1
    return None


def parse_engine_headers(
    engine_root: str,
) -> tuple[dict[int, str], dict[int, str], dict[int, ParamSchema]]:
    header_paths = sorted(
        p for p in glob.glob(os.path.join(engine_root, "**", "*.h"), recursive=True) if "/api/" in p
    )

    # Pass 1: collect all integer #defines across API headers
    defines: dict[str, int] = {}
    mids: dict[int, str] = {}
    pids: dict[int, str] = {}

    for path in header_paths:
        txt = open(path, errors="replace").read()
        for m in re.finditer(r"^\s*#define\s+([A-Z][A-Z0-9_]+)\s+\(?\s*(-?0x[0-9A-Fa-f]+|-?\d+)\s*\)?", txt, re.M):
            sym, raw = m.group(1), m.group(2)
            val = int(raw, 0)
            defines[sym] = val
            if sym.startswith("MODULE_ID_") and val >= 0:
                mids[val] = sym.removeprefix("MODULE_ID_")
            elif sym.startswith("PARAM_ID_") and val >= 0:
                pids[val] = sym

    # Pass 2: parse @h2xmlp_parameter -> immediately following struct { ... }
    schemas: dict[int, ParamSchema] = {}
    param_tag_re = re.compile(
        r'@h2xmlp_parameter\s*\{\s*"([^"]+)"\s*,\s*([A-Z0-9_x]+)\s*\}',
        flags=re.S,
    )

    for path in header_paths:
        txt = open(path, errors="replace").read()
        fname = os.path.basename(path)
        for pm in param_tag_re.finditer(txt):
            p_name = pm.group(1).strip()
            p_sym = pm.group(2).strip()
            pid = defines.get(p_sym)
            if pid is None:
                try:
                    pid = int(p_sym, 0)
                except ValueError:
                    continue
            if pid < 0:
                continue

            # Find enclosing comment block for @h2xmlp_description
            c_start = txt.rfind("/*", 0, pm.start())
            c_end = txt.find("*/", pm.end())
            p_comment = txt[c_start:c_end] if c_start >= 0 and c_end > pm.end() else ""
            p_desc = parse_h2xml_desc(p_comment, "h2xmlp_description")

            # Find the next struct definition before the next @h2xmlp_parameter
            next_pm = param_tag_re.search(txt, pm.end())
            search_end = min(len(txt), pm.end() + 24000, next_pm.start() if next_pm else len(txt))
            struct_body = find_next_struct_body(txt, pm.end(), search_end)
            if not struct_body:
                continue

            fields, fixed_sz, has_var = parse_struct_fields(struct_body, defines)
            if not fields and fixed_sz == 0:
                continue

            # Prefer richer schema (e.g. mfc_api.h / more fields & enum entries)
            prev = schemas.get(pid)
            cur_score = (len(fields), sum(len(f.enum_values) for f in fields))
            prev_score = (len(prev.fields), sum(len(f.enum_values) for f in prev.fields)) if prev else (-1, -1)
            if prev is None or cur_score > prev_score:
                schemas[pid] = ParamSchema(
                    param_id=pid,
                    param_name=p_name,
                    source_file=fname,
                    description=p_desc,
                    fixed_byte_size=fixed_sz,
                    has_variable_tail=has_var,
                    fields=fields,
                )

    return mids, pids, schemas


def emit_kotlin(
    out_path: str,
    pal_keys: dict[int, str],
    pal_values: dict[int, dict[int, str]],
    mids: dict[int, str],
    pids: dict[int, str],
    schemas: dict[int, ParamSchema],
) -> None:
    lines: list[str] = [
        "package com.nlsound.core.audio.acdb",
        "",
        "/**",
        " * AUTO-GENERATED by `tools/audioreach_h2xml_sync.py` from official Qualcomm AudioReach SPF",
        " * open-source headers (`audioreach-engine` + `audioreach-conf/qcom/kvh2xml.h`, BSD-3-Clause).",
        " *",
        " * Provides authoritative PAL/SPF GKV/CKV/TKV key & value dictionaries, official MODULE_ID /",
        " * PARAM_ID catalogs, and H2XML-derived field/enum schemas for schema-driven inspection.",
        " */",
        "enum class AcdbSpfFieldType(val byteSize: Int) {",
        "    UINT32(4),",
        "    INT32(4),",
        "    UINT16(2),",
        "    INT16(2),",
        "    UINT8(1),",
        "    INT8(1),",
        "}",
        "",
        "data class AcdbSpfFieldSchema(",
        "    val name: String,",
        "    val type: AcdbSpfFieldType,",
        "    val byteOffset: Int,",
        "    val defaultValue: Long? = null,",
        "    val enumValues: Map<Long, String> = emptyMap(),",
        "    val description: String = \"\",",
        ")",
        "",
        "data class AcdbSpfParamSchema(",
        "    val paramId: UInt,",
        "    val paramName: String,",
        "    val sourceHeader: String,",
        "    val description: String,",
        "    val fixedByteSize: Int,",
        "    val hasVariableTail: Boolean,",
        "    val fields: List<AcdbSpfFieldSchema>,",
        ")",
        "",
        "object AcdbSpfMetadataCatalog {",
        "",
        "    val PAL_KEY_NAMES: Map<UInt, String> = mapOf(",
    ]

    for k, name in sorted(pal_keys.items()):
        lines.append(f'        0x{k:08X}u to "{kotlin_escape(name, 80)}",')
    lines.append("    )")
    lines.append("")
    lines.append("    val PAL_VALUE_NAMES: Map<UInt, Map<UInt, String>> = mapOf(")
    for k, vmap in sorted(pal_values.items()):
        if not vmap:
            continue
        lines.append(f"        0x{k:08X}u to mapOf(")
        for v, vname in sorted(vmap.items()):
            lines.append(f'            0x{v:08X}u to "{kotlin_escape(vname, 80)}",')
        lines.append("        ),")
    lines.append("    )")
    lines.append("")
    lines.append("    val SPF_MODULE_NAMES: Map<UInt, String> = mapOf(")
    for mid, name in sorted(mids.items()):
        lines.append(f'        0x{mid:08X}u to "{kotlin_escape(name, 80)}",')
    lines.append("    )")
    lines.append("")
    lines.append("    val SPF_PARAM_NAMES: Map<UInt, String> = mapOf(")
    for pid, name in sorted(pids.items()):
        lines.append(f'        0x{pid:08X}u to "{kotlin_escape(name, 96)}",')
    lines.append("    )")
    lines.append("")
    lines.append("    val SPF_PARAM_SCHEMAS: Map<UInt, AcdbSpfParamSchema> = mapOf(")
    for pid, sc in sorted(schemas.items()):
        lines.append(f"        0x{pid:08X}u to AcdbSpfParamSchema(")
        lines.append(f"            paramId = 0x{pid:08X}u,")
        lines.append(f'            paramName = "{kotlin_escape(sc.param_name, 96)}",')
        lines.append(f'            sourceHeader = "{kotlin_escape(sc.source_file, 64)}",')
        lines.append(f'            description = "{kotlin_escape(sc.description, 160)}",')
        lines.append(f"            fixedByteSize = {sc.fixed_byte_size},")
        lines.append(f"            hasVariableTail = {'true' if sc.has_variable_tail else 'false'},")
        lines.append("            fields = listOf(")
        for f in sc.fields:
            parts = [
                f'name = "{kotlin_escape(f.name, 64)}"',
                f"type = AcdbSpfFieldType.{f.field_type}",
                f"byteOffset = {f.byte_offset}",
            ]
            if f.default_value is not None:
                parts.append(f"defaultValue = {f.default_value}L")
            if f.enum_values:
                ev_str = ", ".join(
                    f'{ev}L to "{kotlin_escape(el, 64)}"' for ev, el in sorted(f.enum_values.items())
                )
                parts.append(f"enumValues = mapOf({ev_str})")
            if f.description:
                parts.append(f'description = "{kotlin_escape(f.description, 120)}"')
            lines.append("                AcdbSpfFieldSchema(" + ", ".join(parts) + "),")
        lines.append("            ),")
        lines.append("        ),")
    lines.append("    )")
    lines.append("}")
    lines.append("")

    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines))


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--engine", required=True, help="Path to audioreach-engine checkout")
    ap.add_argument("--conf", required=True, help="Path to audioreach-conf checkout")
    ap.add_argument("--out", required=True, help="Output Kotlin file path")
    args = ap.parse_args()

    kvh = os.path.join(args.conf, "qcom", "kvh2xml.h")
    pal_keys, pal_values = parse_kvh2xml(kvh)
    mids, pids, schemas = parse_engine_headers(args.engine)
    emit_kotlin(args.out, pal_keys, pal_values, mids, pids, schemas)
    total_vals = sum(len(v) for v in pal_values.values())
    total_fields = sum(len(s.fields) for s in schemas.values())
    print(
        f"Generated {args.out}: "
        f"{len(pal_keys)} PAL keys, {total_vals} PAL values, "
        f"{len(mids)} MODULE_IDs, {len(pids)} PARAM_IDs, "
        f"{len(schemas)} H2XML param schemas ({total_fields} fields)"
    )


if __name__ == "__main__":
    main()
