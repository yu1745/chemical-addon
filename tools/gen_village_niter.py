#!/usr/bin/env python3
"""Village niter yard (plans/near-term.md 原料来源 · 硝石): derive the structure
piece from vanilla's plains_accessory_1 (a flower planter with a street jigsaw),
turning its flower beds into half-grown niter beds.

Usage (needs amulet-nbt, see scripts/venv-setup.sh in the server-v2 repo):
    .venv/bin/python tools/gen_village_niter.py <plains_accessory_1.nbt>
The input is extracted from the Minecraft 1.20.1 client jar
(data/minecraft/structures/village/plains/houses/plains_accessory_1.nbt);
the vanilla file is not copied into this repository, only the derived piece.
"""
import sys
from pathlib import Path

import amulet_nbt as n

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/data/chemicaladdon/structures/village/niter_yard.nbt"
FLOWERS = {"minecraft:poppy", "minecraft:oxeye_daisy", "minecraft:dandelion"}


def main(src):
    root = n.load(src)
    t = root.compound
    palette = t["palette"]
    air = next(i for i, p in enumerate(palette) if p["Name"].py_str == "minecraft:air")
    bed = len(palette)
    palette.append(n.CompoundTag({
        "Name": n.StringTag("chemicaladdon:niter_bed"),
        "Properties": n.CompoundTag({"crust": n.StringTag("2"), "feed": n.StringTag("1")}),
    }))
    flower = {i for i, p in enumerate(palette) if p["Name"].py_str in FLOWERS}
    beds = set()
    for b in t["blocks"]:
        if b["state"].py_int in flower:
            x, y, z = (v.py_int for v in b["pos"])
            beds.add((x, y - 1, z))
            b["state"] = n.IntTag(air)
    for b in t["blocks"]:
        if tuple(v.py_int for v in b["pos"]) in beds:
            b["state"] = n.IntTag(bed)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    root.save_to(str(OUT), compressed=True)
    print(f"{OUT}: {len(beds)} niter beds")


if __name__ == "__main__":
    main(sys.argv[1])
