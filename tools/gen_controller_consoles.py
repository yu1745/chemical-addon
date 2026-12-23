"""Generate unified 3D CRT console models & themed phosphor screen textures for the 4 remaining controllers:
  - tower_controller
  - furnace_controller
  - crystallizer_controller
  - plc_controller

Matches the slim wall-mounted reactor_console style (1.8px CRT monitor + projecting mechanical keypad desk)
with front facing NORTH (-Z) per blockstates.
"""
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/chemicaladdon"
MODELS = ASSETS / "models/block"
HW_TEX = ASSETS / "textures/block/vessel_hardware"


def hex_rgba(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def make_screen(name, bg, border, fn):
    w, h = 32, 18
    img = Image.new("RGBA", (w, h), bg)
    px = img.load()
    # Subtle scanlines
    for y in range(h):
        if y % 2 == 1:
            for x in range(w):
                r, g, b, a = px[x, y]
                px[x, y] = (max(0, r - 4), max(0, g - 5), max(0, b - 4), a)
    # 1px inner border
    for x in range(w):
        px[x, 0] = border
        px[x, h - 1] = border
    for y in range(h):
        px[0, y] = border
        px[w - 1, y] = border
    fn(px, w, h)
    HW_TEX.mkdir(parents=True, exist_ok=True)
    img.save(HW_TEX / f"{name}.png")


def draw_tower(px, w, h):
    cyan = hex_rgba("#5ae0f0")
    amber = hex_rgba("#f2b64c")
    dim = hex_rgba("#1e5b68")
    # Column schematic on left
    for y in range(3, 15):
        px[5, y] = dim
        px[11, y] = dim
    for x in range(5, 12):
        px[x, 3] = cyan
        px[x, 14] = amber
    for ty in (5, 8, 11):
        for x in range(6, 11):
            px[x, ty] = cyan if ty < 10 else amber
    # Temperature gradient bars on right
    heights = [3, 5, 7, 9, 11, 13, 10, 8, 6, 4]
    for i, bh in enumerate(heights):
        x = 15 + i * 1
        if i % 2 == 1:
            continue
        for k in range(min(11, bh)):
            y = 14 - k
            px[x, y] = cyan if k < 5 else amber
            px[x + 1, y] = cyan if k < 5 else amber
    # Status dots
    px[27, 4] = hex_rgba("#58f08a")
    px[27, 7] = amber
    px[27, 10] = cyan


def draw_furnace(px, w, h):
    orange = hex_rgba("#ff8c38")
    gold = hex_rgba("#ffd26a")
    red = hex_rgba("#e04a2b")
    dim = hex_rgba("#5a2614")
    # Thermal ramp curve on left
    curve = [14, 13, 12, 10, 8, 6, 5, 4, 4, 5, 6, 7, 9, 11]
    for i, y in enumerate(curve):
        x = 3 + i
        px[x, y] = gold if y <= 6 else orange
        for yy in range(y + 1, 15):
            px[x, yy] = dim
    # Right side heat bars
    for row, (col, length) in enumerate(((red, 9), (orange, 11), (gold, 7), (orange, 10))):
        y = 4 + row * 3
        for dx in range(length):
            px[19 + dx, y] = col
            px[19 + dx, y + 1] = col


def draw_crystallizer(px, w, h):
    ice = hex_rgba("#9ff0ff")
    cyan = hex_rgba("#38b8e0")
    blue = hex_rgba("#2468a8")
    # Cooling curve descending left-to-right
    curve = [4, 4, 5, 6, 8, 10, 11, 12, 13, 13, 14, 14]
    for i, y in enumerate(curve):
        x = 3 + i
        px[x, y] = ice
        if y + 1 < 15:
            px[x, y + 1] = cyan
    # Crisp crystal diamond icon on right
    cx, cy = 23, 8
    for d in range(-4, 5):
        for e in range(-4, 5):
            if abs(d) + abs(e) == 4:
                px[cx + d, cy + e] = ice
            elif abs(d) + abs(e) < 3:
                px[cx + d, cy + e] = cyan if abs(d) + abs(e) <= 1 else blue
    px[cx, cy] = hex_rgba("#ffffff")


def draw_plc(px, w, h):
    green = hex_rgba("#52f088")
    dim = hex_rgba("#1e5e36")
    amber = hex_rgba("#f0c048")
    # 3 ladder logic rungs
    for ry in (4, 8, 12):
        for x in range(3, 21):
            px[x, ry] = dim if x % 5 in (2, 3) else green
        px[4, ry - 1] = green
        px[4, ry + 1] = green
        px[18, ry - 1] = green
        px[18, ry + 1] = green
    # Right-side I/O status LED matrix
    leds = [
        (24, 4, green), (27, 4, green),
        (24, 8, amber), (27, 8, green),
        (24, 12, green), (27, 12, hex_rgba("#e05246")),
    ]
    for lx, ly, c in leds:
        px[lx, ly] = c
        px[lx + 1, ly] = c
        px[lx, ly + 1] = c
        px[lx + 1, ly + 1] = c


def make_console_block_model(model_name, body_tex, screen_tex):
    """Build a block model: solid flush casing + north-facing (-Z) slim 3D CRT console."""
    def face_uv(tx, f):
        return {side: {"uv": f.get(side, [0, 0, 16, 16]), "texture": f"#{tx}"} for side in ("north", "south", "east", "west", "up", "down")}

    def box(lo, hi, tx):
        return {"from": list(lo), "to": list(hi), "faces": face_uv(tx, {})}

    def box_uv(lo, hi, tx, north_uv=None, up_uv=None):
        faces = {}
        for side in ("north", "south", "east", "west", "up", "down"):
            uv = [0, 0, 16, 16]
            if side == "north" and north_uv is not None:
                uv = north_uv
            elif side == "up" and up_uv is not None:
                uv = up_uv
            faces[side] = {"uv": uv, "texture": f"#{tx}"}
        return {"from": list(lo), "to": list(hi), "faces": faces}

    # Elements: facing NORTH (-Z) means projecting into negative Z
    elements = [
        # Full solid backing casing cube flush with surrounding vessel wall
        box((0, 0, 0), (16, 16, 16), "body"),
        # Thin rear mounting flange on north face
        box((1.0, 1.0, -0.8), (15.0, 15.0, 0.0), "dark"),
        # Slim flat-profile CRT monitor cabinet hugging the wall (1.8px deep)
        box((1.5, 6.2, -2.6), (14.5, 14.4, -0.8), "chassis"),
        # Brass top/bottom edge trim
        box((1.3, 14.0, -2.9), (14.7, 14.8, -0.6), "brass"),
        box((1.3, 6.0, -3.0), (14.7, 6.6, -0.6), "brass"),
        # Open 4-bar bezel framing the recessed glowing phosphor CRT screen
        box((1.9, 13.0, -3.1), (14.1, 13.8, -2.4), "chassis"),
        box((1.9, 6.6, -3.1), (14.1, 7.4, -2.4), "chassis"),
        box((1.9, 7.4, -3.1), (2.7, 13.0, -2.4), "chassis"),
        box((13.3, 7.4, -3.1), (14.1, 13.0, -2.4), "chassis"),
        # Glowing themed CRT screen (mapped full texture on north face)
        box_uv((2.7, 7.4, -2.85), (13.3, 13.0, -2.5), "screen", north_uv=[0, 0, 16, 16]),
        # Slim projecting mechanical keyboard desk
        box((1.5, 3.0, -7.2), (14.5, 6.0, -0.8), "chassis"),
        box((1.3, 5.4, -7.5), (14.7, 6.1, -0.8), "brass"),
        # Crisp flat mechanical keypad surface
        box_uv((2.1, 6.05, -6.9), (13.9, 6.35, -3.4), "keypad", up_uv=[0, 0, 16, 16]),
        # Support brackets under desk
        box((2.0, 1.6, -6.0), (3.4, 3.0, -1.0), "dark"),
        box((12.6, 1.6, -6.0), (14.0, 3.0, -1.0), "dark"),
    ]

    data = {
        "textures": {
            "particle": body_tex,
            "body": body_tex,
            "brass": "chemicaladdon:block/filter_press/brass_plate",
            "dark": "chemicaladdon:block/filter_press/brass_dark",
            "chassis": "chemicaladdon:block/vessel_hardware/console_chassis",
            "keypad": "chemicaladdon:block/vessel_hardware/console_keypad",
            "screen": f"chemicaladdon:block/vessel_hardware/{screen_tex}",
        },
        "elements": elements,
    }
    (MODELS / f"{model_name}.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def main():
    make_screen("screen_tower", hex_rgba("#0d2226"), hex_rgba("#2b7a85"), draw_tower)
    make_screen("screen_furnace", hex_rgba("#24120c"), hex_rgba("#8a4220"), draw_furnace)
    make_screen("screen_crystallizer", hex_rgba("#0d1c2b"), hex_rgba("#2f74a8"), draw_crystallizer)
    make_screen("screen_plc", hex_rgba("#0c1f12"), hex_rgba("#287a42"), draw_plc)

    make_console_block_model("tower_controller", "chemicaladdon:block/vessel_steel", "screen_tower")
    make_console_block_model("furnace_controller", "chemicaladdon:block/vessel_acid_brick", "screen_furnace")
    make_console_block_model("crystallizer_controller", "chemicaladdon:block/vessel_steel", "screen_crystallizer")
    make_console_block_model("plc_controller", "chemicaladdon:block/filter_press/brass_dark", "screen_plc")
    print("Generated 4 unified 3D CRT controller consoles & themed phosphor screens.")


if __name__ == "__main__":
    main()
