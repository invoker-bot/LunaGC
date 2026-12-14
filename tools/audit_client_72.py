"""Read-only comparison of LunaGC's active 7.2 profile with pinned public references."""
import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PROFILE = ROOT / "src/client-protocol/7.2.0"
REFS = ROOT / "references"
SERVERS = ("LunaGC", "AstaPS", "Grasscutter")
OPCODES = "src/main/java/emu/grasscutter/net/packet/PacketOpcodes.java"


def numbers(path, pattern):
    return {name: int(value) for name, value in re.findall(
        pattern, path.read_text(encoding="utf-8-sig"), re.MULTILINE)}


def opcodes(root):
    return numbers(root / OPCODES, r"^\s*public static final int (\w+)\s*=\s*(-?\d+);")


def active_profile():
    return numbers(PROFILE / "opcodes.properties", r"^(\w+)\s*=\s*(\d+)\s*$")


def read_entity_id_shift(root):
    """Read literal reference shifts only. Locally the build profile selects the layout."""
    path = root / "src/main/java/emu/grasscutter/GameConstants.java"
    pattern = r"^\s*public static final int (ENTITY_ID_BIT_SHIFT)\s*=\s*(\d+);"
    return numbers(path, pattern).get("ENTITY_ID_BIT_SHIFT")


def read_fields(root, messages):
    """Read named declarations only. Do not infer semantics from anonymous field types."""
    result = {}
    for message in messages:
        schema = root / "src/main/proto" / (message + ".proto")
        if schema.is_file():
            fields = numbers(schema, r"^[ \t]*(?:(?:optional|repeated)[ \t]+)?"
                             r"(?:map<[^>\n]+>|[\w.]+)[ \t]+(\w+)[ \t]*=[ \t]*(\d+)[ \t]*[;\[]")
            result.update({f"{message}.{key}": value for key, value in fields.items()})
    return result


def compare_fields(overrides, declarations):
    # 20000+ also covers the compatibility slots used by the upstream projects.
    shared = {field for field, tag in overrides.items()
              if tag < 20000 and declarations.get(field, 20000) < 20000}
    differences = {key: [overrides[key], declarations[key]] for key in sorted(shared)
                   if overrides[key] != declarations[key]}
    return {"comparable": len(shared), "different_tags": differences}


def field_summary():
    overrides = numbers(PROFILE / "scene-fields.properties", r"^([\w.]+)=(\d+)\s*$")
    messages = {name.split(".", 1)[0] for name in overrides}
    base = compare_fields(overrides, read_fields(ROOT, messages))
    return {
        "overrides": len(overrides),
        "messages": len(messages),
        "compatibility_slots": sum(value >= 50000 for value in overrides.values()),
        "changed_from_comparable_base": len(base["different_tags"]),
        "references": {name: compare_fields(overrides, read_fields(REFS / name, messages))
                       for name in SERVERS},
    }


def compare(profile, sources, commands):
    """Check names separately from raw command presence. One ID may have several aliases."""
    result = {}
    for source, table in sources.items():
        shared = profile.keys() & table.keys()
        result[source] = {
            "matching_names_and_ids": sum(profile[key] == table[key] for key in shared),
            "absent_names": sorted(profile.keys() - shared),
            "different_ids": {key: [profile[key], table[key]] for key in sorted(shared)
                              if profile[key] != table[key]},
        }
        # Some forks keep a disabled canonical entry alongside an active underscore alias.
        # Report the second spelling separately so a real disagreement remains visible.
        aliases = {
            key: "_" + key for key, opcode in sorted(profile.items())
            if opcode > 0 and table.get(key) != opcode and table.get("_" + key) == opcode
        }
        if aliases:
            result[source]["matching_underscore_aliases"] = aliases
    result["missing_from_osrel"] = sorted(set(profile.values()) - commands)
    return result


def load_json(root, filename):
    return json.loads((root / filename).read_text(encoding="utf-8-sig"))


def resource_ids(root):
    avatars = load_json(root, "ExcelBinOutput/AvatarExcelConfigData.json")
    points = load_json(root, "BinOutput/Scene/Point/scene3_point.json")["points"]
    limits = load_json(root, "ExcelBinOutput/LimitRegionExcelConfigData.json")
    return {
        "avatar_ids": {row["id"] for row in avatars},
        "scene3_point_ids": {int(key) for key in points},
        "scene3_boundary_ids": {row["id"] for row in limits if row.get("sceneId") == 3
                                and row.get("type") == "LIMIT_REGION_TYPE_BIGWORLD"
                                and row.get("openstate") and not row.get("hidePaimon")},
    }


def resource_delta(local, reference):
    return {key: {"local": len(ids), "reference": len(reference[key]),
                  "only_local": len(ids - reference[key]),
                  "only_reference": len(reference[key] - ids)}
            for key, ids in local.items()}


def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args], text=True).strip()


def verify_checkouts():
    pins = {}
    for name in (*SERVERS, "genshin-protocol", "AstaPS-Resource"):
        path = f"references/{name}"
        if not (ROOT / path / ".git").exists():
            raise SystemExit(f"Missing {path}. See docs/client-7.2-references.md for setup.")
        pin = git("rev-parse", f":{path}")
        if git("-C", path, "rev-parse", "HEAD") != pin or git("-C", path, "status", "--porcelain"):
            raise SystemExit(f"{path} differs from its clean gitlink {pin}. No files were changed.")
        pins[name] = pin
    return pins


def main():
    pins = verify_checkouts()
    raw = (REFS / "genshin-protocol/7.2.0/OSRELWin7.2.0.proto").read_text(encoding="utf-8")
    commands = set(map(int, re.findall(r"^// CmdId: (\d+)\b", raw, re.MULTILINE)))
    sources = {name: opcodes(REFS / name) for name in SERVERS}
    profile, base = active_profile(), opcodes(ROOT)
    consensus = {key: value for key, value in sources["LunaGC"].items()
                 if key in base and key not in profile and value > 0 and value in commands
                 and all(table.get(key) == value for table in sources.values())}
    local = resource_ids(ROOT / "resources")
    upstream = resource_ids(REFS / "AstaPS-Resource")
    summary = {
        "gitlinks": pins,
        "active": len(profile),
        "changed_from_base": sum(base.get(key) != value for key, value in profile.items()),
        "comparison": compare(profile, sources, commands),
        "reference_entity_id_bit_shift": {name: read_entity_id_shift(REFS / name)
                                          for name in SERVERS},
        "scene_fields": field_summary(),
        "inactive_names_with_three_matching_ids": len(consensus),
        "resource_ids": resource_delta(local, upstream),
        "additional_avatar_ids": sorted(upstream["avatar_ids"] - local["avatar_ids"]),
        "local_scene3_boundaries": sorted(local["scene3_boundary_ids"]),
    }
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
