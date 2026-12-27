#!/usr/bin/env python3
"""
Merges official Qualcomm AudioReach open-source metadata (extracted from
`AcdbSpfMetadataCatalog.kt` or `audioreach-engine`/`kvh2xml.h`) with QACT 8.x
`Definitions.xml` and emits a compact JSON resource:
    core/audio-engine/src/main/resources/acdb/spf_metadata_catalog.json
"""

from __future__ import annotations

import argparse
import gzip
import json
import os
import re
import xml.etree.ElementTree as ET


XML_SCALAR_TYPES: dict[str, tuple[str, int]] = {
    "uint32": ("UINT32", 4),
    "int32": ("INT32", 4),
    "uint16": ("UINT16", 2),
    "int16": ("INT16", 2),
    "uint8": ("UINT8", 1),
    "int8": ("INT8", 1),
    "float": ("FLOAT32", 4),
    "float32": ("FLOAT32", 4),
}


def clean_text(s: str, max_len: int = 120) -> str:
    c = re.sub(r"\s+", " ", (s or "").replace("\\n", " ")).strip()
    if len(c) > max_len:
        c = c[: max_len - 1].rstrip() + "…"
    return c


def parse_int_any(raw: str | None) -> int | None:
    if raw is None:
        return None
    s = raw.strip()
    if not s:
        return None
    try:
        return int(s, 0)
    except ValueError:
        try:
            f = float(s)
            if f.is_integer():
                return int(f)
        except ValueError:
            pass
    return None


def load_existing_kotlin_catalog(kt_path: str) -> tuple[dict[str, str], dict[str, dict[str, str]], dict[str, str], dict[str, str], dict[str, dict]]:
    """Bootstrap from previously generated AcdbSpfMetadataCatalog.kt so no open-source entry is ever lost."""
    pal_keys: dict[str, str] = {}
    pal_vals: dict[str, dict[str, str]] = {}
    mids: dict[str, str] = {}
    pids: dict[str, str] = {}
    schemas: dict[str, dict] = {}
    if not os.path.isfile(kt_path):
        return pal_keys, pal_vals, mids, pids, schemas

    txt = open(kt_path, encoding="utf-8", errors="replace").read()

    def extract_section(name: str) -> str:
        m = re.search(rf"val {name}:.*?=\s*mapOf\((.*?)\n    \)", txt, flags=re.S)
        return m.group(1) if m else ""

    for k, v in re.findall(r'0x([0-9A-Fa-f]+)u\s+to\s+"([^"]+)"', extract_section("PAL_KEY_NAMES")):
        pal_keys[f"0x{int(k, 16):08X}"] = v

    pv_sec = extract_section("PAL_VALUE_NAMES")
    for km in re.finditer(r"0x([0-9A-Fa-f]+)u\s+to\s+mapOf\((.*?)\n        \),", pv_sec, flags=re.S):
        key_hex = f"0x{int(km.group(1), 16):08X}"
        inner = {}
        for vk, vv in re.findall(r'0x([0-9A-Fa-f]+)u\s+to\s+"([^"]+)"', km.group(2)):
            inner[f"0x{int(vk, 16):08X}"] = vv
        if inner:
            pal_vals[key_hex] = inner

    for k, v in re.findall(r'0x([0-9A-Fa-f]+)u\s+to\s+"([^"]+)"', extract_section("SPF_MODULE_NAMES")):
        mids[f"0x{int(k, 16):08X}"] = v

    for k, v in re.findall(r'0x([0-9A-Fa-f]+)u\s+to\s+"([^"]+)"', extract_section("SPF_PARAM_NAMES")):
        pids[f"0x{int(k, 16):08X}"] = v

    return pal_keys, pal_vals, mids, pids, schemas


def parse_definitions_xml(
    xml_path: str,
    pal_keys: dict[str, str],
    pal_vals: dict[str, dict[str, str]],
    mids: dict[str, str],
    pids: dict[str, str],
    schemas: dict[str, dict],
) -> None:
    root = ET.parse(xml_path).getroot()

    # 0. Collect all <STRUCT name="..."> definitions for nested struct expansion
    structs_by_name: dict[str, ET.Element] = {}
    for st_el in root.findall(".//STRUCT"):
        sname = (st_el.attrib.get("name") or "").strip()
        if sname and sname not in structs_by_name:
            structs_by_name[sname] = st_el

    # 1. Keys & Key values
    for key_el in root.findall(".//KEY//Key_List/Key"):
        kid = parse_int_any(key_el.attrib.get("id"))
        kname = (key_el.attrib.get("name") or "").strip()
        if kid is None or not kname:
            continue
        khex = f"0x{kid & 0xFFFFFFFF:08X}"
        pal_keys.setdefault(khex, kname)
        vmap = pal_vals.setdefault(khex, {})
        for idx_el in key_el.findall("Index"):
            vid = parse_int_any(idx_el.attrib.get("val"))
            vname = (idx_el.attrib.get("name") or "").strip()
            if vid is not None and vname:
                vhex = f"0x{vid & 0xFFFFFFFF:08X}"
                vmap.setdefault(vhex, vname)

    # 2. Modules
    for mod_el in root.findall(".//SPF_MODULE//MODULE_LIST/Module"):
        mid = parse_int_any(mod_el.attrib.get("id"))
        mname = (mod_el.attrib.get("name") or "").strip()
        if mid is None or not mname:
            continue
        mhex = f"0x{mid & 0xFFFFFFFF:08X}"
        short_name = mname.removeprefix("MODULE_ID_")
        mids[mhex] = short_name

    def walk_elements(
        parent: ET.Element,
        prefix: str,
        fields: list[dict],
        offset: int,
        depth: int = 0,
    ) -> tuple[int, bool]:
        has_var_tail = False
        for child in parent:
            tag = child.tag
            if tag == "CONFIG_ELEMENT":
                raw_type_orig = (child.attrib.get("type") or "").strip()
                raw_type = raw_type_orig.lower()
                fname = (child.attrib.get("name") or "").strip()
                full_name = f"{prefix}.{fname}" if prefix else fname

                if raw_type == "rawdata":
                    bsz = parse_int_any(child.attrib.get("byteSize"))
                    if bsz and bsz > 0:
                        offset += bsz
                        continue
                    return offset, True

                if raw_type not in XML_SCALAR_TYPES:
                    nested = structs_by_name.get(raw_type_orig)
                    if nested is not None and depth < 4:
                        offset, sub_var = walk_elements(nested, full_name, fields, offset, depth + 1)
                        if sub_var:
                            return offset, True
                        continue
                    return offset, True

                ktype, sz = XML_SCALAR_TYPES[raw_type]
                fdesc = clean_text(child.attrib.get("description") or "", 110)
                dfmt = (child.attrib.get("dataFormat") or "").strip()
                if dfmt == "Q0":
                    dfmt = ""
                def_val = parse_int_any(child.attrib.get("default"))

                enums: dict[str, str] = {}
                rl = child.find("RANGE_LIST")
                if rl is not None:
                    for rng in rl.findall("RANGE"):
                        rval = parse_int_any(rng.attrib.get("value"))
                        rname = clean_text(rng.attrib.get("name") or "", 56)
                        if rval is not None and rname:
                            enums[str(rval)] = rname

                if len(fields) < 48:
                    fobj: dict = {
                        "n": full_name,
                        "t": ktype,
                        "o": offset,
                    }
                    if def_val is not None:
                        fobj["d"] = def_val
                    if dfmt:
                        fobj["q"] = dfmt
                    if enums:
                        fobj["e"] = enums
                    if fdesc:
                        fobj["s"] = fdesc
                    fields.append(fobj)
                offset += sz

            elif tag == "CONFIG_ELEMENT_ARRAY":
                raw_type_orig = (child.attrib.get("type") or "").strip()
                raw_type = raw_type_orig.lower()
                arr_len = parse_int_any(child.attrib.get("length"))
                if raw_type in XML_SCALAR_TYPES and arr_len and arr_len > 0:
                    _, sz = XML_SCALAR_TYPES[raw_type]
                    offset += sz * arr_len
                else:
                    return offset, True
            elif tag == "CONFIG_ELEMENT_SEQUENCE":
                return offset, True
        return offset, has_var_tail

    # 3. Parameters & Field Schemas
    for param_el in root.findall(".//SPF_MODULE//PARAM_LIST/Param"):
        pid = parse_int_any(param_el.attrib.get("id"))
        pname = (param_el.attrib.get("name") or "").strip()
        if pid is None or not pname:
            continue
        phex = f"0x{pid & 0xFFFFFFFF:08X}"
        pids[phex] = pname

        fields: list[dict] = []
        offset, has_var_tail = walk_elements(param_el, "", fields, 0, 0)
        if not fields:
            continue

        pdesc = clean_text(param_el.attrib.get("description") or "", 140)
        cand = {
            "id": phex,
            "n": pname,
            "h": "QACT Definitions.xml",
            "s": pdesc,
            "sz": offset,
            "v": has_var_tail,
            "f": fields,
        }
        prev = schemas.get(phex)
        prev_score = (len(prev["f"]), sum(len(f.get("e", {})) for f in prev["f"])) if prev else (-1, -1)
        cand_score = (len(fields), sum(len(f.get("e", {})) for f in fields))
        if prev is None or cand_score > prev_score:
            schemas[phex] = cand


def load_existing_json_catalog(json_path: str) -> tuple[dict[str, str], dict[str, dict[str, str]], dict[str, str], dict[str, str], dict[str, dict]]:
    if not os.path.isfile(json_path):
        return {}, {}, {}, {}, {}
    d = json.load(open(json_path, encoding="utf-8"))
    schemas = {s["id"]: s for s in d.get("schemas", [])}
    return (
        dict(d.get("palKeys", {})),
        {k: dict(v) for k, v in d.get("palValues", {}).items()},
        dict(d.get("modules", {})),
        dict(d.get("params", {})),
        schemas,
    )


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--existing-kt", default="")
    ap.add_argument("--existing-json", default="")
    ap.add_argument("--definitions-xml", required=True)
    ap.add_argument("--out-json", required=True)
    args = ap.parse_args()

    if args.existing_json and os.path.isfile(args.existing_json):
        pal_keys, pal_vals, mids, pids, schemas = load_existing_json_catalog(args.existing_json)
    else:
        pal_keys, pal_vals, mids, pids, schemas = load_existing_kotlin_catalog(args.existing_kt)
    parse_definitions_xml(args.definitions_xml, pal_keys, pal_vals, mids, pids, schemas)

    payload = {
        "palKeys": dict(sorted(pal_keys.items())),
        "palValues": {k: dict(sorted(v.items())) for k, v in sorted(pal_vals.items()) if v},
        "modules": dict(sorted(mids.items())),
        "params": dict(sorted(pids.items())),
        "schemas": [schemas[k] for k in sorted(schemas.keys())],
    }

    os.makedirs(os.path.dirname(args.out_json), exist_ok=True)
    raw_json = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    with open(args.out_json, "wb") as fh:
        fh.write(raw_json)
    gz_len = len(gzip.compress(raw_json, compresslevel=9))

    total_vals = sum(len(v) for v in payload["palValues"].values())
    total_fields = sum(len(s["f"]) for s in payload["schemas"])
    print(
        f"Wrote {args.out_json}: raw={len(raw_json)/1024:.1f} KB, gzip={gz_len/1024:.1f} KB | "
        f"{len(pal_keys)} PAL keys, {total_vals} PAL values, "
        f"{len(mids)} modules, {len(pids)} params, "
        f"{len(schemas)} schemas ({total_fields} fields)"
    )


if __name__ == "__main__":
    main()
