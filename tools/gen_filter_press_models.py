"""Screw press geometry only. Texture slots are placeholders, independent of species generation."""
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MODELS = ROOT / "src/main/resources/assets/chemicaladdon/models/block"
FACES = ("north", "south", "east", "west", "up", "down")
TEXTURES = {"particle": "chemicaladdon:block/filter_press_frame",
            "metal": "chemicaladdon:block/filter_press_frame",
            "copper": "chemicaladdon:block/filter_press",
            "cloth": "chemicaladdon:block/filter_press_screen"}


def box(lo, hi, texture="metal"):
    return {"from": list(lo), "to": list(hi),
            "faces": {face: {"texture": "#" + texture} for face in FACES}}


def write(name, elements, extra=None):
    path = MODELS / (name + ".json")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"textures": {**TEXTURES, **(extra or {})}, "elements": elements}, indent=2) + "\n", encoding="utf-8")


def generate():
    # Four-pixel beams: connected faces extend, exposed faces retain end caps.
    write("filter_press_frame", [box((6, 0, 6), (10, 16, 10)), box((0, 6, 6), (16, 10, 10))])
    arms = {"north": ((6,6,0),(10,10,6)), "south": ((6,6,10),(10,10,16)),
            "west": ((0,6,6),(6,10,10)), "east": ((10,6,6),(16,10,10)),
            "down": ((6,0,6),(10,6,10)), "up": ((6,10,6),(10,16,10))}
    opposite = {"north":"south", "south":"north", "west":"east", "east":"west", "up":"down", "down":"up"}
    for face, (lo, hi) in arms.items():
        arm = box(lo, hi)
        arm["faces"] = {f: value for f, value in arm["faces"].items() if f not in (face, opposite[face])}
        write("filter_press_frame/arm_" + face, [arm])
        cap = box((6,6,6), (10,10,10), "cap")
        cap["faces"] = {face: cap["faces"][face]}
        write("filter_press_frame/cap_" + face, [cap], {"cap":"chemicaladdon:block/filter_press_frame_end"})
    for obsolete in ("plain", "horizontal", "vertical", "top_left", "top_right", "bottom_left", "bottom_right"):
        (MODELS / ("filter_press_frame/" + obsolete + ".json")).unlink(missing_ok=True)
    for role in ("feed", "wash", "cake"):
        port = box((5, 0 if role == "cake" else 10, 5), (11, 6 if role == "cake" else 16, 11), "port")
        write("filter_press_frame/" + role, [port],
              {"port": f"chemicaladdon:block/filter_press_{role}_marker"})
    # Continuous cloth across tile boundaries, not separately boxed small machines.
    write("filter_press_screen", [box((0, 0, 6), (16, 16, 10), "cloth")])
    # Gearbox at the front centre. The local machine axis points +Z.
    write("filter_press", [box((2, 2, 1), (14, 14, 7), "copper"),
                           box((4, 4, 0), (12, 12, 1)),
                           box((5, 5, 7), (11, 11, 10)),
                           box((0, 6, 3), (16, 10, 5))])
    write("filter_press_manifold", [box((2, 2, 2), (14, 14, 8), "copper"),
                                    box((5, 5, 8), (11, 11, 16), "port")],
          {"port": "chemicaladdon:block/filter_press_manifold_bottom"})
    write("filter_press/platen", [box((0, 0, 0), (16, 16, 2), "copper"),
                                  box((1, 7, -1), (15, 9, 0)),
                                  box((7, 1, -1), (9, 15, 0))])
    # Low-poly helical ridge: .15 block lead matches the renderer's position/angle mapping.
    screw = [box((6.75, 6.75, 5), (9.25, 9.25, 22))]
    for i in range(56):
        angle = i * math.pi / 4
        x, y = 8 + 1.7 * math.cos(angle), 8 + 1.7 * math.sin(angle)
        z = 5 + i * .3
        screw.append(box((x - .65, y - .65, z), (x + .65, y + .65, z + .4), "copper"))
    write("filter_press/leadscrew", screw)


if __name__ == "__main__":
    generate()
    print("Screw press geometry generated; materials remain replaceable placeholders.")
