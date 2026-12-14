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
        "inactive_names_with_three_matching_ids": len(consensus),
        "resource_ids": resource_delta(local, upstream),
        "additional_avatar_ids": sorted(upstream["avatar_ids"] - local["avatar_ids"]),
        "local_scene3_boundaries": sorted(local["scene3_boundary_ids"]),
    }
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
