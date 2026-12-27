#!/usr/bin/env python3
"""通炁、异兽两档外形逐副骨架过 PA 的动作门禁。

剪辑和门禁在 Players Animation 仓，两档外形的几何在本仓，所以由本仓来查：
  python3 scripts/check_tier_looks.py <PA 仓> [外形…]
门禁的线不动。没过的只认 tier_look_exceptions.json 里登记的那一条：哪副外形、哪段剪辑、哪对骨头、最深多少。
登记了却不再出现的也算没过，要从清单里删掉。
"""
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
GEO = HERE.parent / "fabric/src/main/resources/assets/meridian_wild_beasts/geo"
LISTED = HERE / "tier_look_exceptions.json"
RIGS = {"quadruped": ("mountain_wolf", "leopard", "tiger", "dhole", "bear"),
        "avian": ("eagle", "cormorant"), "serpent": ("viper",)}
KINDS = ((re.compile(r"^(\w+×\w+) 穿 ([\d.]+) px"), "overlap"), (re.compile(r"^(\w+) 穿地 ([\d.]+) px"), "ground"),
         (re.compile(r"^(重心)出支撑面 ([\d.]+) px"), "balance"))


def sort_failure(text):
    for pattern, kind in KINDS:
        found = pattern.match(text)
        if found:
            return kind, found[1], float(found[2])
    return None


def main() -> int:
    pa = Path(sys.argv[1]).resolve()
    sys.dont_write_bytecode = True
    sys.path.insert(0, str(pa / "scripts"))
    import analyze_avian
    import analyze_quadruped
    import analyze_serpent
    from animation_analysis import SkeletonModel, load_json
    from geo_to_bbmodel import convert

    assets = pa / "src/main/resources/assets/kizuna_players_animation"
    entries = load_json(assets / "player_anim_index.json")["animations"]
    listed = load_json(LISTED)["exceptions"]
    clips = bad = used = 0
    for family, names in RIGS.items():
        for look in (f"{name}{tier}" for name in names for tier in ("_qi", "_true")):
            if sys.argv[2:] and look not in sys.argv[2:]:
                continue
            geo = load_json(GEO / f"{look}.geo.json")
            model = SkeletonModel(convert(geo, geo["minecraft:geometry"][0]["description"]["identifier"]))
            own = [e for e in entries if e.get("rig_model") == look.rsplit("_", 1)[0]]
            assert own, f"{look} 没有剪辑"
            for entry in own:
                document = load_json(assets / entry["file"])
                if family == "quadruped":
                    report = analyze_quadruped.analyze(model, document, entry["id"], dict(entry))
                    failures = [f for gate in report.values() if isinstance(gate, dict) for f in gate.get("failures", [])]
                    if not report["pass"] and not failures:
                        failures = [name for name, gate in report.items() if isinstance(gate, dict) and not gate["pass"]]
                else:
                    failures = (analyze_avian if family == "avian" else analyze_serpent).analyze(model, document, entry)
                clips += 1
                allowed = dict(listed.get(look, {}).get(entry["id"], {}))
                left = []
                for failure in failures:
                    kind = sort_failure(failure)
                    limit = allowed.pop(f"{kind[0]} {kind[1]}", None) if kind else None
                    if limit is None or kind[2] > limit:
                        left.append(failure)
                    else:
                        used += 1
                left += [f"清单里的 {key} 用不上了，删掉" for key in allowed]
                bad += bool(left)
                for failure in left:
                    print(f"{look} {entry['id']}: {failure}")
    print(f"两档外形 {clips} 段，没过 {bad} 段，用到例外 {used} 条")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
