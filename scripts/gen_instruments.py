#!/usr/bin/env python3
"""Build the instrument catalog the native instrument picker reads.

The data comes from the upstream share/instruments/instruments.xml so the
picker offers the same instrument ids the engine expects in a new score.
"""
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

def text(node, tag):
    child = node.find(tag)
    return child.text.strip() if child is not None and child.text else ""

def read_translations(ts_path):
    """Map (instrument id, field) -> translation from the zh_CN instrument ts."""
    result = {}
    if not ts_path or not Path(ts_path).exists():
        return result
    for msg in ET.parse(ts_path).getroot().iter("message"):
        comment = (msg.findtext("comment") or "").strip()
        parts = comment.split()
        if len(parts) >= 2 and parts[1] in ("trackName", "description"):
            translation = (msg.findtext("translation") or "").strip()
            if translation and translation != "unfinished":
                result[(parts[0], parts[1])] = translation
    return result

def main():
    root_dir = Path(sys.argv[1] if len(sys.argv) > 1 else Path.home() / "code" / "MuseScore")
    out_path = Path(sys.argv[2] if len(sys.argv) > 2 else Path(__file__).resolve().parent.parent / "patches" / "android" / "assets" / "instruments.json")
    zh = read_translations(root_dir / "share" / "locale" / "instruments_zh_CN.ts")
    root = ET.parse(root_dir / "share" / "instruments" / "instruments.xml").getroot()
    families = {f.get("id"): text(f, "name") for f in root.findall("Family")}

    groups = []
    instruments = []
    for group in root.findall("InstrumentGroup"):
        group_id = group.get("id")
        group_name = text(group, "name")
        groups.append({"id": group_id, "name": group_name})
        for inst in group.findall("Instrument"):
            name = text(inst, "trackName") or text(inst, "longName")
            if not name:
                continue
            trait = text(inst, "traitName")
            if trait == "*(C)":
                trait = ""
            instrument_id = inst.get("id")
            instruments.append({
                "id": instrument_id,
                "name": name,
                "zhName": zh.get((instrument_id, "trackName"), ""),
                "trait": trait,
                "group": group_id,
                "family": families.get(text(inst, "family"), text(inst, "family")),
                "description": text(inst, "description"),
            })

    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps({"groups": groups, "instruments": instruments}, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"{len(groups)} groups, {len(instruments)} instruments -> {out_path}")

if __name__ == "__main__":
    main()
