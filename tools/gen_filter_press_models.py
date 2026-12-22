"""Complete wood-and-brass Create-style filter press model & pixel-art texture generator.

Generates:
  - 16x16 / 32x32 pixel-art textures under textures/block/filter_press/
  - Static block models (frame arms/caps/ports, standalone screen, empty assembled screen, drive head, manifold)
  - Dynamic partial models for FilterPressRenderer (all authored facing SOUTH / +Z)
"""
import json
import math
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/chemicaladdon"
MODELS = ASSETS / "models/block"
TEX_DIR = ASSETS / "textures/block/filter_press"
FACES = ("north", "south", "east", "west", "up", "down")


def clamp(v):
    return max(0, min(255, int(round(v))))


def hex_rgb(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def mix(c1, c2, t):
    return tuple(clamp(c1[i] + (c2[i] - c1[i]) * t) for i in range(4))


def hash2(x, y, seed=0):
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def save_tex(name, img):
    TEX_DIR.mkdir(parents=True, exist_ok=True)
    img.save(TEX_DIR / f"{name}.png")


def gen_textures():
    # Create-authentic warm oak / dark walnut palette
    oak_dark = hex_rgb("#422c1b")
    oak_mid = hex_rgb("#65452b")
    oak_hi = hex_rgb("#825b39")
    oak_edge = hex_rgb("#352214")

    # Create-authentic lustrous honey-gold brass palette
    br_deep = hex_rgb("#6d4d1b")
    br_dark = hex_rgb("#966c27")
    br_mid = hex_rgb("#c7963c")
    br_hi = hex_rgb("#e6bd64")
    br_spec = hex_rgb("#fae3a2")

    # Oil-rubbed bronze / cast iron accents
    bz_deep = hex_rgb("#261f19")
    bz_dark = hex_rgb("#3a3027")
    bz_mid = hex_rgb("#544638")
    bz_hi = hex_rgb("#73604c")

    # 1. oak_beam (16x16 clean straight-sawn Create dark-oak timber, subtle grain)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        row_shift = (hash2(0, y, 1) - 0.5) * 0.25
        for x in range(16):
            streak = (hash2(x // 3, y, 11) - 0.5) * 0.20 + row_shift
            fine = (hash2(x, y, 19) - 0.5) * 0.08
            t = max(0.0, min(1.0, 0.48 + streak + fine))
            c = mix(oak_dark, oak_hi, t)
            if y == 0:
                c = mix(c, oak_hi, 0.28)
            elif y == 15:
                c = mix(c, oak_edge, 0.45)
            px[x, y] = c
    save_tex("oak_beam", img)

    # 2. oak_beam_end (16x16 clean recessed dark-oak end-grain with thin brass trim)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            border = min(x, y, 15 - x, 15 - y)
            if border == 0:
                px[x, y] = oak_edge
            elif border == 1:
                px[x, y] = oak_hi if (x == 1 or y == 1) else oak_dark
            else:
                d = math.hypot(x - 7.5, y - 7.5)
                ring = (math.sin(d * 1.4) * 0.5 + 0.5) * 0.25
                n = (hash2(x, y, 2) - 0.5) * 0.14
                px[x, y] = mix(oak_dark, oak_mid, max(0, min(1, ring + n + 0.3)))
    save_tex("oak_beam_end", img)

    # 3. oak_panel (16x16 vertical planked Create casing)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            if x % 4 == 0:
                c = oak_edge
            else:
                plank = x // 4
                n = (hash2(x, y, 3 + plank) - 0.5) * 0.24
                grain = (math.sin(y * 0.55 + plank * 1.9) * 0.5 + 0.5) * 0.55
                c = mix(oak_dark, oak_hi, max(0, min(1, grain + n + 0.2)))
                if x % 4 == 1:
                    c = mix(c, oak_hi, 0.22)
            if y in (0, 15):
                c = mix(c, oak_edge, 0.45)
            px[x, y] = c
    save_tex("oak_panel", img)

    # 4. brass_plate (16x16 brushed Create brass with chamfer & corner rivets)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            border = min(x, y, 15 - x, 15 - y)
            if border == 0:
                c = br_deep if (x == 15 or y == 15) else br_dark
            elif border == 1:
                c = br_spec if (x == 1 or y == 1) else br_dark if (x == 14 or y == 14) else br_mid
            else:
                diag = 1.0 - abs((x + y) / 30.0 - 0.35) * 0.85
                n = (hash2(x, y, 4) - 0.5) * 0.14
                c = mix(br_dark, br_hi, max(0, min(1, diag * 0.72 + n + 0.15)))
            px[x, y] = c
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[rx, ry] = br_spec
        px[min(15, rx + 1), min(15, ry + 1)] = br_deep
    save_tex("brass_plate", img)

    # 5. brass_dark (16x16 oil-rubbed bronze / dark structural brass)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            border = min(x, y, 15 - x, 15 - y)
            n = (hash2(x, y, 5) - 0.5) * 0.2
            t = max(0, min(1, 0.45 + math.sin((x + y) * 0.45) * 0.2 + n))
            c = mix(bz_deep, bz_hi, t)
            if border == 0:
                c = bz_deep
            elif border == 1 and (x == 1 or y == 1):
                c = mix(c, br_mid, 0.25)
            px[x, y] = c
    save_tex("brass_dark", img)

    # 6. brass_bar (16x16 cylindrical-shaded polished brass rod)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            sheen = math.sin((x / 15.0) * math.pi)
            n = (hash2(x, y, 6) - 0.5) * 0.08
            c = mix(br_dark, br_spec, max(0, min(1, sheen * 0.88 + n)))
            if y % 8 == 0:
                c = mix(c, br_deep, 0.22)
            px[x, y] = c
    save_tex("brass_bar", img)

    # 7. filter_cloth (16x16 fine woven unbleached linen canvas, no loud checker)
    cloth_lo = hex_rgb("#b2a288")
    cloth_mid = hex_rgb("#ccc0a8")
    cloth_hi = hex_rgb("#dfd4be")
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            border = min(x, y, 15 - x, 15 - y)
            if border == 0:
                px[x, y] = oak_dark
            else:
                warp = 0.08 if (x % 2 == 0) else -0.05
                weft = 0.08 if (y % 2 == 0) else -0.05
                seam = -0.14 if (x in (5, 10) or y in (5, 10)) else 0.0
                n = (hash2(x, y, 7) - 0.5) * 0.10
                t = max(0.0, min(1.0, 0.52 + warp + weft + seam + n))
                px[x, y] = mix(cloth_lo, cloth_hi, t)
    save_tex("filter_cloth", img)

    # 8. filter_cake (16x16 matte neutral-bright pressed mineral cake for dynamic solid tinting)
    cake_lo = hex_rgb("#b9b3a8")
    cake_hi = hex_rgb("#eeeae2")
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            border = min(x, y, 15 - x, 15 - y)
            n = hash2(x, y, 8)
            crack = 0.0
            if (x == 5 and 3 <= y <= 10) or (y == 9 and 6 <= x <= 12):
                crack = 0.35
            t = max(0, min(1, 0.35 + n * 0.55 - crack))
            c = mix(cake_lo, cake_hi, t)
            if border == 0:
                c = mix(c, cake_lo, 0.45)
            px[x, y] = c
    save_tex("filter_cake", img)

    # 9. gauge_dial (32x32 circular brass bezel + cream dial + red pressure arc)
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = img.load()
    cx = cy = 15.5
    cream = hex_rgb("#f4ebd7")
    cream_edge = hex_rgb("#d5c6a8")
    ink = hex_rgb("#2e241b")
    red_arc = hex_rgb("#b8392b")
    for y in range(32):
        for x in range(32):
            dx, dy = x - cx, y - cy
            d = math.hypot(dx, dy)
            if d > 15.2:
                continue
            if d >= 13.0:
                ang = math.atan2(dy, dx)
                shade = 0.5 + 0.45 * math.cos(ang + 2.2)
                px[x, y] = mix(br_dark, br_spec, max(0, min(1, shade)))
            elif d >= 11.7:
                px[x, y] = br_deep
            else:
                t = max(0, min(1, (d / 11.7) ** 2))
                c = mix(cream, cream_edge, t * 0.7)
                ang = math.degrees(math.atan2(dy, dx))
                # Active sweep: 135 deg (bottom-left) clockwise through top to 45 deg (bottom-right)
                norm = (ang - 135.0) % 360.0
                if norm <= 270.0 and 8.2 <= d <= 10.6:
                    if norm >= 195.0 and d >= 9.0:
                        c = red_arc
                    elif abs(((norm + 15.0) % 30.0) - 15.0) < 3.6 and d >= 8.3:
                        c = ink
                if d <= 2.1:
                    c = br_hi if d <= 1.2 else br_deep
                px[x, y] = c
    save_tex("gauge_dial", img)

    # 10. port markers (brass flange + color ring)
    for role, accent in (
        ("port_feed", hex_rgb("#d07a2d")),
        ("port_wash", hex_rgb("#3f94bf")),
        ("port_filtrate", hex_rgb("#48b8a8")),
        ("port_cake", hex_rgb("#4c3926")),
    ):
        img = Image.new("RGBA", (16, 16))
        px = img.load()
        for y in range(16):
            for x in range(16):
                border = min(x, y, 15 - x, 15 - y)
                if border in (0, 1):
                    px[x, y] = br_deep if border == 0 else br_hi if (x + y < 16) else br_mid
                elif border in (2, 3):
                    px[x, y] = mix(accent, hex_rgb("#ffffff"), 0.12 if border == 2 else -0.15)
                elif border == 4:
                    px[x, y] = br_dark
                else:
                    px[x, y] = bz_deep if role != "port_cake" else hex_rgb("#241b13")
        save_tex(role, img)

    # 11. manifold_front (16x16 bolted brass plate with recessed sight channel)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    glass_dark = hex_rgb("#5d8ea1")
    glass_hi = hex_rgb("#b8e4f0")
    for y in range(16):
        for x in range(16):
            border = min(x, y, 15 - x, 15 - y)
            if border == 0:
                px[x, y] = br_deep
            elif border <= 2:
                px[x, y] = br_hi if (x == 1 or y == 1) else br_mid
            elif 6 <= x <= 9 and 3 <= y <= 12:
                gl = (x == 7 and y in (4, 5, 6, 7))
                px[x, y] = glass_hi if gl else mix(glass_dark, glass_hi, (12 - y) / 16.0)
            else:
                px[x, y] = mix(oak_dark, oak_mid, 0.4 + (hash2(x, y, 11) - 0.5) * 0.2)
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13), (2, 7), (13, 7)):
        px[rx, ry] = br_spec
    save_tex("manifold_front", img)

    # 12. filtrate_stream (16x16 translucent pale droplet streak)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(16):
        for x in range(16):
            if 5 <= x <= 10:
                wave = (math.sin(y * 0.8 + x * 0.5) * 0.5 + 0.5)
                if wave > 0.35:
                    a = int(120 + 115 * wave)
                    if x in (5, 10):
                        a = int(a * 0.55)
                    c = (210, 238, 250, a) if x in (7, 8) else (165, 212, 232, a)
                    px[x, y] = c
    save_tex("filtrate_stream", img)

    # 13. chamber_glass (16x16 crystal-clear industrial glass with subtle brass mullion edge & sheen)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(16):
        for x in range(16):
            border = min(x, y, 15 - x, 15 - y)
            if border == 0:
                px[x, y] = (176, 138, 66, 215)
            elif border == 1:
                px[x, y] = (195, 224, 236, 95)
            elif (x + y) in (7, 8) and 3 <= x <= 11:
                px[x, y] = (232, 246, 252, 82)
            elif (x + y) == 14 and 6 <= x <= 12:
                px[x, y] = (224, 242, 250, 56)
            else:
                px[x, y] = (182, 218, 234, 28)
    save_tex("chamber_glass", img)

    # 14. slurry_liquid (16x16 soft neutral-bright fluid surface for dynamic tinting)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(16):
        for x in range(16):
            wave = math.sin(x * 0.78 + math.cos(y * 0.65) * 1.1) * 0.5 + 0.5
            ripple = math.cos(y * 0.85 - x * 0.35) * 0.5 + 0.5
            t = 0.72 + 0.28 * (wave * 0.6 + ripple * 0.4)
            v = clamp(210 * t + 30)
            px[x, y] = (v, v, v, 178)
    save_tex("slurry_liquid", img)


def box(lo, hi, tex="oak", faces=None):
    use_faces = faces if faces is not None else FACES
    return {
        "from": [round(v, 4) for v in lo],
        "to": [round(v, 4) for v in hi],
        "faces": {f: {"texture": "#" + tex} for f in use_faces},
    }


def box_uv(lo, hi, tex_map):
    return {
        "from": [round(v, 4) for v in lo],
        "to": [round(v, 4) for v in hi],
        "faces": {f: {"texture": "#" + t} for f, t in tex_map.items()},
    }


BASE_TEX = {
    "particle": "chemicaladdon:block/filter_press/oak_beam",
    "oak": "chemicaladdon:block/filter_press/oak_beam",
    "oak_end": "chemicaladdon:block/filter_press/oak_beam_end",
    "panel": "chemicaladdon:block/filter_press/oak_panel",
    "brass": "chemicaladdon:block/filter_press/brass_plate",
    "dark": "chemicaladdon:block/filter_press/brass_dark",
    "bar": "chemicaladdon:block/filter_press/brass_bar",
    "cloth": "chemicaladdon:block/filter_press/filter_cloth",
    "cake": "chemicaladdon:block/filter_press/filter_cake",
    "dial": "chemicaladdon:block/filter_press/gauge_dial",
    "front": "chemicaladdon:block/filter_press/manifold_front",
    "stream": "chemicaladdon:block/filter_press/filtrate_stream",
    "glass": "chemicaladdon:block/filter_press/chamber_glass",
    "liquid": "chemicaladdon:block/filter_press/slurry_liquid",
}


def write_model(name, elements, extra_tex=None, render_type=None):
    path = MODELS / (name + ".json")
    path.parent.mkdir(parents=True, exist_ok=True)
    data = {"textures": {**BASE_TEX, **(extra_tex or {})}}
    if render_type:
        data["render_type"] = render_type
    data["elements"] = elements
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def gen_models():
    # --- Static Frame (clean 5px continuous dark-oak beams, zero noisy repeating brass rings) ---
    write_model("filter_press_frame", [
        box((5.5, 0, 5.5), (10.5, 16, 10.5), "oak"),
        box((0, 5.5, 5.5), (16, 10.5, 10.5), "oak"),
    ])
    arms = {
        "north": ((5.5, 5.5, 0), (10.5, 10.5, 5.5)),
        "south": ((5.5, 5.5, 10.5), (10.5, 10.5, 16)),
        "west": ((0, 5.5, 5.5), (5.5, 10.5, 10.5)),
        "east": ((10.5, 5.5, 5.5), (16, 10.5, 10.5)),
        "down": ((5.5, 0, 5.5), (10.5, 5.5, 10.5)),
        "up": ((5.5, 10.5, 5.5), (10.5, 16, 10.5)),
    }
    opposite = {"north": "south", "south": "north", "west": "east", "east": "west", "up": "down", "down": "up"}
    for face, (lo, hi) in arms.items():
        arm = box(lo, hi, "oak", [f for f in FACES if f not in (face, opposite[face])])
        write_model(f"filter_press_frame/arm_{face}", [arm])
        cap = box((5.5, 5.5, 5.5), (10.5, 10.5, 10.5), "oak_end", [face])
        write_model(f"filter_press_frame/cap_{face}", [cap])

    for role in ("feed", "wash", "filtrate"):
        # Horizontal side brass flange nozzle pointing +Z (rotated per facing in blockstate)
        write_model(f"filter_press_frame/{role}", [
            box((4.5, 4.5, 10), (11.5, 11.5, 14), "dark"),
            box((3.5, 3.5, 14), (12.5, 12.5, 16), "port"),
        ], {"port": f"chemicaladdon:block/filter_press/port_{role}"})
    # Cake discharge chute points straight DOWN
    write_model("filter_press_frame/cake", [
        box((4.5, 2, 4.5), (11.5, 6, 11.5), "dark"),
        box((3.5, 0, 3.5), (12.5, 2, 12.5), "port"),
    ], {"port": "chemicaladdon:block/filter_press/port_cake"})

    # --- Static Screen (standalone horizontal oak-and-canvas plate) + empty assembled replacement ---
    write_model("filter_press_screen", [
        box((0, 6.2, 0), (16, 9.8, 3), "oak"),
        box((0, 6.2, 13), (16, 9.8, 16), "oak"),
        box((0, 6.2, 3), (3, 9.8, 13), "oak"),
        box((13, 6.2, 3), (16, 9.8, 13), "oak"),
        box((0, 5.9, 0), (2.5, 10.1, 2.5), "brass"),
        box((13.5, 5.9, 0), (16, 10.1, 2.5), "brass"),
        box((0, 5.9, 13.5), (2.5, 10.1, 16), "brass"),
        box((13.5, 5.9, 13.5), (16, 10.1, 16), "brass"),
        box((3, 7.0, 3), (13, 9.0, 13), "cloth"),
    ])
    # Rendered dynamically when assembled so zero clipping/z-fighting occurs
    write_model("filter_press_screen_assembled", [])

    # --- Static Top Drive Head (filter_press: vertical shaft on UP, leadscrew exits DOWN) ---
    write_model("filter_press", [
        # Main oak gearbox crown
        box((1.5, 5.5, 1.5), (14.5, 13.5, 14.5), "panel"),
        # Brass upper/lower perimeter bands
        box((1.0, 12.2, 1.0), (15.0, 14.0, 15.0), "brass"),
        box((1.0, 4.8, 1.0), (15.0, 6.6, 15.0), "brass"),
        # Top bronze bearing collar for vertical Create input shaft (flush at y=16)
        box((4.0, 14.0, 4.0), (12.0, 15.3, 12.0), "dark"),
        box((5.0, 15.3, 5.0), (11.0, 16.0, 11.0), "brass"),
        # Bottom brass thrust collar where the single vertical leadscrew exits downward
        box((4.5, 2.2, 4.5), (11.5, 4.8, 11.5), "brass"),
        box((5.4, 0.8, 5.4), (10.6, 2.2, 10.6), "dark"),
        # Horizontal oak mounting arms tying into top frame ring
        box((0, 6.5, 5.5), (16, 11.5, 10.5), "oak"),
        box((5.5, 6.5, 0), (10.5, 11.5, 16), "oak"),
    ])

    # --- Static Bottom Manifold Head (filter_press_manifold: receiver bed on UP, outlet pipe on DOWN) ---
    write_model("filter_press_manifold", [
        # Heavy oak collector block
        box((1.5, 4.8, 1.5), (14.5, 12.5, 14.5), "panel"),
        # Brass upper/lower perimeter collars
        box((1.0, 11.2, 1.0), (15.0, 13.0, 15.0), "brass"),
        box((1.0, 4.0, 1.0), (15.0, 5.8, 15.0), "brass"),
        # Top brass receiver flange
        box((3.0, 13.0, 3.0), (13.0, 14.2, 13.0), "brass"),
        # Bottom filtrate outlet stub (strictly non-coplanar, flush at y=0)
        box((4.5, 2.6, 4.5), (11.5, 4.0, 11.5), "brass"),
        box((5.2, 1.4, 5.2), (10.8, 2.6, 10.8), "dark"),
        box((4.2, 0.0, 4.2), (11.8, 1.4, 11.8), "brass"),
        # Horizontal oak mounting arms tying into bottom frame ring
        box((0, 6.0, 5.5), (16, 11.0, 10.5), "oak"),
        box((5.5, 6.0, 0), (10.5, 11.0, 16), "oak"),
    ])

    # ============================================================
    # Dynamic Partials (rendered by FilterPressRenderer)
    # ============================================================

    # 1. Spoked Brass-and-Oak Drive Flywheel / Reduction Gear (centered at 8,8,0..2)
    fw = [
        # Central bronze hub
        box((6.2, 6.2, -0.6), (9.8, 9.8, 1.8), "dark"),
        box((6.6, 6.6, -1.0), (9.4, 9.4, 2.2), "brass"),
    ]
    # 6 oak spokes + 12 brass rim segments forming a crisp octagonal wheel
    for i in range(6):
        ang = i * math.pi / 3.0
        for step in (1, 2, 3):
            r = 1.6 + step * 1.35
            x = 8.0 + math.cos(ang) * r
            y = 8.0 + math.sin(ang) * r
            fw.append(box((x - 0.75, y - 0.75, 0.0), (x + 0.75, y + 0.75, 1.2), "oak"))
    for i in range(12):
        ang = i * math.pi / 6.0
        x = 8.0 + math.cos(ang) * 5.8
        y = 8.0 + math.sin(ang) * 5.8
        fw.append(box((x - 1.1, y - 1.1, -0.3), (x + 1.1, y + 1.1, 1.5), "brass"))
    # Outer brass crank pegs / gear lugs
    for i in range(12):
        ang = (i + 0.5) * math.pi / 6.0
        x = 8.0 + math.cos(ang) * 6.8
        y = 8.0 + math.sin(ang) * 6.8
        fw.append(box((x - 0.65, y - 0.65, -0.1), (x + 0.65, y + 0.65, 1.3), "dark"))
    write_model("filter_press/flywheel_gear", fw)

    # 2. Leadscrew (dark bronze shaft + crisp helical brass flights, 0.15 block/rev lead)
    screw = [box((6.8, 6.8, 6.0), (9.2, 9.2, 23.5), "dark")]
    for i in range(58):
        angle = i * math.pi / 4.0
        x = 8.0 + 1.55 * math.cos(angle)
        y = 8.0 + 1.55 * math.sin(angle)
        z = 6.2 + i * 0.295
        screw.append(box((x - 0.6, y - 0.6, z), (x + 0.6, y + 0.6, z + 0.36), "brass"))
    write_model("filter_press/leadscrew", screw)

    # 3. Follower Head Platen Frame (unit [0..16], scaled by FilterPressRenderer)
    write_model("filter_press/platen_frame", [
        # Recessed oak backing slab
        box((1.0, 1.0, 0.4), (15.0, 15.0, 2.2), "panel"),
        # Heavy perimeter brass straps
        box((0.0, 14.2, 0.0), (16.0, 16.0, 2.6), "brass"),
        box((0.0, 0.0, 0.0), (16.0, 1.8, 2.6), "brass"),
        box((0.0, 1.8, 0.0), (1.8, 14.2, 2.6), "brass"),
        box((14.2, 1.8, 0.0), (16.0, 14.2, 2.6), "brass"),
        # Structural oak & brass cross-ribs on the rear face
        box((1.8, 7.1, -0.8), (14.2, 8.9, 0.4), "dark"),
        box((7.1, 1.8, -0.8), (8.9, 14.2, 0.4), "dark"),
        box((2.0, 7.4, -1.0), (14.0, 8.6, -0.7), "brass"),
        box((7.4, 2.0, -1.0), (8.6, 14.0, -0.7), "brass"),
    ])

    # 4. Unscaled Platen Center Thrust Nut & Corner Guide Bushings
    write_model("filter_press/platen_hub", [
        box((4.6, 4.6, -2.0), (11.4, 11.4, 0.4), "brass"),
        box((5.6, 5.6, -3.2), (10.4, 10.4, -1.6), "dark"),
        box((6.2, 6.2, -3.8), (9.8, 9.8, -3.0), "brass"),
    ])

    write_model("filter_press/guide_bushing", [
        box((6.2, 6.2, -0.8), (9.8, 9.8, 3.2), "brass"),
        box((6.8, 6.8, -1.2), (9.2, 9.2, 3.6), "dark"),
    ])

    # 5. Individual Filter Plate (oak-slatted frame + linen cloth + brass corner lugs + bottom drain spigot)
    write_model("filter_press/filter_plate", [
        # Outer oak frame
        box((0.6, 14.2, 0.0), (15.4, 16.0, 1.3), "oak"),
        box((0.6, 0.0, 0.0), (15.4, 1.8, 1.3), "oak"),
        box((0.6, 1.8, 0.0), (2.2, 14.2, 1.3), "oak"),
        box((13.8, 1.8, 0.0), (15.4, 14.2, 1.3), "oak"),
        # Brass corner clamps
        box((0.2, 14.0, -0.15), (2.6, 16.2, 1.45), "brass"),
        box((13.4, 14.0, -0.15), (15.8, 16.2, 1.45), "brass"),
        box((0.2, -0.2, -0.15), (2.6, 2.0, 1.45), "brass"),
        box((13.4, -0.2, -0.15), (15.8, 2.0, 1.45), "brass"),
        # Side brass lifting lugs kept flush inside the glass corners
        box((0.0, 13.8, 0.1), (0.6, 15.6, 1.2), "brass"),
        box((15.4, 13.8, 0.1), (16.0, 15.6, 1.2), "brass"),
        # Bottom brass filtrate drainage spigot
        box((7.3, -1.3, 0.2), (8.7, 0.2, 1.1), "brass"),
        # Woven linen filter cloth recess
        box((2.2, 1.8, 0.25), (13.8, 14.2, 1.05), "cloth"),
    ])

    # 6. Pressed Filter Cake Slab (beveled mineral cake, dynamically scaled in Z and tinted)
    write_model("filter_press/cake_slab", [
        box((2.4, 2.0, 0.0), (13.6, 14.0, 1.0), "cake"),
    ])

    # 7. Horizontal Brass Tie-Bar (unit Z = [0..16], scaled to span drive..manifold)
    write_model("filter_press/tie_bar", [
        box((7.0, 7.0, 0.0), (9.0, 9.0, 16.0), "bar"),
    ])
    write_model("filter_press/tie_collar", [
        box((6.3, 6.3, 0.0), (9.7, 9.7, 1.8), "dark"),
        box((6.6, 6.6, 1.8), (9.4, 9.4, 2.6), "brass"),
    ])

    # 8. Brass Toggle / Scissor Arm (unit X = [0..16], rotated dynamically)
    write_model("filter_press/toggle_arm", [
        box((0.0, 7.1, 7.1), (16.0, 8.9, 8.9), "brass"),
        box((-0.8, 6.6, 6.6), (1.0, 9.4, 9.4), "dark"),
        box((15.0, 6.6, 6.6), (16.8, 9.4, 9.4), "dark"),
    ])

    # 9. Bottom Oak-and-Brass Filtrate Launder Trough (unit X = [0..16], scaled across cavity)
    write_model("filter_press/trough", [
        # Bottom plank
        box((0.0, 0.0, 2.0), (16.0, 1.3, 14.0), "oak"),
        # Front & rear lips
        box((0.0, 1.3, 1.5), (16.0, 3.2, 2.8), "brass"),
        box((0.0, 1.3, 13.2), (16.0, 3.2, 14.5), "brass"),
    ])

    # 10. Front Brass Pressure Gauge Dial & Crimson Needle
    write_model("filter_press/gauge_face", [
        box((4.2, 4.2, 0.0), (11.8, 11.8, 0.8), "dial"),
    ], render_type="cutout")
    write_model("filter_press/gauge_needle", [
        # Centered at (8,8) extending UP (+Y) so Z-rotation maps directly to dial angle
        box((7.65, 7.65, 0.0), (8.35, 11.1, 0.35), "needle"),
        box((7.3, 7.3, -0.1), (8.7, 8.7, 0.45), "brass"),
    ], {"needle": "chemicaladdon:block/filter_press/port_feed"})

    # 11. Translucent Filtrate Drip Stream
    write_model("filter_press/drip_stream", [
        box((7.1, 0.0, 7.1), (8.9, 16.0, 8.9), "stream"),
    ], render_type="translucent")

    # 12. Thick Industrial Glass Side Wall Panel (2.0 px thick, matches vessel viewport heft)
    write_model("filter_press/glass_wall", [
        box((0.0, 0.0, 7.0), (16.0, 16.0, 9.0), "glass"),
    ], render_type="translucent")

    # 13. Real Translucent Slurry Liquid Volume (unit [0..16], scaled to chamber fill height)
    write_model("filter_press/liquid_volume", [
        box((0.0, 0.0, 0.0), (16.0, 16.0, 16.0), "liquid"),
    ], render_type="translucent")


if __name__ == "__main__":
    gen_textures()
    gen_models()
    print("Generated wood-and-brass filter press textures and models.")
