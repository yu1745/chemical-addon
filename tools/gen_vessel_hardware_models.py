"""Generates Create-style brass & bronze outer silhouette hardware for reaction vessels.

Partials under models/block/vessel_hardware/ (reusing our crisp filter_press wood/brass palette):
  - rim_segment.json     : wide flanged upper reactor lip (overhang + bolts)
  - hoop_segment.json    : riveted horizontal boiler reinforcement hoop
  - base_skirt.json      : heavy stepped flanged base skirt
  - corner_strap.json    : slim vertical chamfered edge brass strap
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MODELS = ROOT / "src/main/resources/assets/chemicaladdon/models/block/vessel_hardware"
FACES = ("north", "south", "east", "west", "up", "down")

TEX = {
    "particle": "chemicaladdon:block/filter_press/brass_plate",
    "brass": "chemicaladdon:block/filter_press/brass_plate",
    "dark": "chemicaladdon:block/filter_press/brass_dark",
    "bar": "chemicaladdon:block/filter_press/brass_bar",
    "screen": "chemicaladdon:block/vessel_hardware/console_screen",
    "keypad": "chemicaladdon:block/vessel_hardware/console_keypad",
    "chassis": "chemicaladdon:block/vessel_hardware/console_chassis",
}


def box(lo, hi, tex="brass"):
    return {
        "from": [round(v, 4) for v in lo],
        "to": [round(v, 4) for v in hi],
        "faces": {f: {"texture": "#" + tex} for f in FACES},
    }


def write(name, elements):
    MODELS.mkdir(parents=True, exist_ok=True)
    data = {"textures": TEX, "elements": elements}
    (MODELS / f"{name}.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def gen_console_textures():
    """Crisp vintage industrial computer terminal textures (CC:Tweaked / OpenComputers style)."""
    from PIL import Image
    tdir = ROOT / "src/main/resources/assets/chemicaladdon/textures/block/vessel_hardware"
    tdir.mkdir(parents=True, exist_ok=True)

    # 1. console_chassis (16x16 dark matte slate-bronze computer housing)
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            b = min(x, y, 15 - x, 15 - y)
            if b == 0:
                px[x, y] = (34, 31, 28, 255)
            elif b == 1 and (x == 1 or y == 1):
                px[x, y] = (74, 68, 62, 255)
            else:
                px[x, y] = (54, 49, 45, 255) if (x + y) % 3 else (48, 44, 40, 255)
    im.save(tdir / "console_chassis.png")

    # 2. console_screen (32x16 glowing dark-phosphor CRT with crisp retro status lines & mini graph)
    im = Image.new("RGBA", (32, 16), (12, 26, 24, 255))
    px = im.load()
    for y in range(16):
        for x in range(32):
            if y % 2 == 0:
                px[x, y] = (15, 32, 29, 255)
            if min(x, y, 31 - x, 15 - y) == 0:
                px[x, y] = (8, 18, 16, 255)
    # Crisp phosphor-green terminal text rows (left side)
    text_rows = [(3, 3, 14), (6, 3, 11), (9, 3, 15), (12, 3, 9)]
    for ry, x0, x1 in text_rows:
        for x in range(x0, x1):
            if x not in (7, 12):
                px[x, ry] = (92, 232, 162, 255)
    # Mini bar-graph / process curve (right side)
    for bx, bh, col in ((19, 4, (82, 214, 150, 255)), (21, 7, (82, 214, 150, 255)),
                        (23, 9, (238, 194, 88, 255)), (25, 6, (82, 214, 150, 255)),
                        (27, 8, (82, 214, 150, 255)), (29, 10, (230, 104, 82, 255))):
        for y in range(13 - bh, 13):
            px[bx, y] = col
    # Subtle glass glare streak
    for i in range(4):
        px[3 + i, 2 + i] = (145, 245, 200, 255)
    im.save(tdir / "console_screen.png")

    # 3. console_keypad (32x16 neat mechanical keycap rows + subtle colored function keys)
    im = Image.new("RGBA", (32, 16), (38, 34, 31, 255))
    px = im.load()
    # 3 crisp rows of miniature mechanical keycaps (2x2 caps with 1px dark gap)
    for row_idx, y0 in enumerate((2, 6, 10)):
        for col_idx in range(9):
            x0 = 2 + col_idx * 3
            if x0 + 2 >= 30:
                continue
            # Clean cream-gray keycaps; right-most column gets crisp functional accents
            if col_idx == 8 and row_idx == 0:
                hi, lo = (110, 210, 140, 255), (56, 132, 80, 255)   # RUN
            elif col_idx == 8 and row_idx == 1:
                hi, lo = (232, 178, 72, 255), (156, 106, 32, 255)   # HOLD
            elif col_idx == 8 and row_idx == 2:
                hi, lo = (218, 92, 78, 255), (138, 46, 36, 255)     # STOP
            else:
                hi, lo = (206, 198, 182, 255), (142, 134, 120, 255)
            px[x0, y0] = hi; px[x0 + 1, y0] = hi
            px[x0, y0 + 1] = lo; px[x0 + 1, y0 + 1] = lo
    # Wide spacebar on bottom row
    for x in range(8, 20):
        px[x, 10] = (196, 188, 172, 255)
        px[x, 11] = (132, 124, 110, 255)
    im.save(tdir / "console_keypad.png")


def main():
    gen_console_textures()
    # Authored facing +Z (outward from vessel wall at z=0): spans X=[0..16], Y=[0..16] scaled by renderer.
    # 1. Wide flanged upper rim lip (沿): projects ~3.2 px outward with bolted flange & dark bronze underside
    write("rim_segment", [
        # Lower dark-bronze gusset collar hugging the wall
        box((0.0, 2.0, 0.0), (16.0, 7.0, 1.4), "dark"),
        # Wide overhanging Create brass flange lip
        box((0.0, 7.0, 0.0), (16.0, 11.8, 3.2), "brass"),
        # Crisp top bevel cap
        box((0.0, 11.8, 0.0), (16.0, 13.6, 2.2), "bar"),
        # Evenly spaced bolt heads along the flange rim
        box((1.5, 13.6, 0.8), (3.1, 14.9, 2.4), "dark"),
        box((7.2, 13.6, 0.8), (8.8, 14.9, 2.4), "dark"),
        box((12.9, 13.6, 0.8), (14.5, 14.9, 2.4), "dark"),
    ])

    # 2. Understated slim dark-bronze boiler tension band (lets the copper/steel/brick shell shine)
    write("hoop_segment", [
        box((0.0, 6.8, 0.0), (16.0, 9.2, 0.9), "dark"),
        box((2.0, 7.4, 0.9), (3.2, 8.6, 1.3), "brass"),
        box((12.8, 7.4, 0.9), (14.0, 8.6, 1.3), "brass"),
    ])

    # 3. Heavy stepped flanged base skirt (anchors vessel solidly to floor)
    write("base_skirt", [
        # Lower wide base flange sitting flush on floor
        box((0.0, 0.0, 0.0), (16.0, 3.4, 2.8), "dark"),
        # Mid brass compression band
        box((0.0, 3.4, 0.0), (16.0, 6.2, 1.9), "brass"),
        # Upper bronze trim edge
        box((0.0, 6.2, 0.0), (16.0, 7.4, 1.1), "dark"),
    ])

    # 4. Slim dark-bronze vertical chamfer corner trim
    write("corner_strap", [
        box((7.1, 0.0, 7.1), (8.9, 16.0, 8.9), "dark"),
        box((6.7, 0.0, 6.7), (9.3, 1.0, 9.3), "brass"),
        box((6.7, 15.0, 6.7), (9.3, 16.0, 9.3), "brass"),
    ])

    # 5. Sealed Vessel Octagonal Chamfered Lid (exact flush match to the 45° chamfered shell!)
    # Reusable slab for center (flatLen x flatLen) + 4 cardinal wings (flatLen x 1) — zero overlap
    write("lid_slab", [
        box((0.0, 0.0, 0.0), (16.0, 2.8, 16.0), "dark"),
        box((0.0, 2.8, 0.0), (16.0, 3.6, 16.0), "brass"),
    ])
    # Central bolted stuffing-box collar & 4 radial stiffening ribs sitting cleanly on top of the brass plate
    write("lid_hub", [
        box((1.0, 3.6, 7.1), (15.0, 4.4, 8.9), "dark"),
        box((7.1, 3.6, 1.0), (8.9, 4.4, 15.0), "dark"),
        box((5.6, 3.6, 5.6), (10.4, 5.8, 10.4), "dark"),
        box((6.2, 5.8, 6.2), (9.8, 6.8, 9.8), "brass"),
    ])
    # Outer edge raised dark-bronze bevel lip segment for flat & chamfered sides
    write("lid_edge", [
        box((0.0, 0.0, 0.0), (16.0, 3.8, 1.4), "dark"),
    ])
    # Exact 1x1 right-triangle lid corner (SE +X/+Z corner; rotated 90° for the other 3 corners)
    def write_lid_chamfer_obj():
        r = 0.7071067811865476
        # Dark-bronze outer triangular prism (y: 0 -> 2.8/16) + brass top triangular deck (y: 2.8/16 -> 3.6/16)
        def prism_faces(y0, y1):
            a0, b0, c0 = (0.0, y0, 0.0), (1.0, y0, 0.0), (0.0, y0, 1.0)
            a1, b1, c1 = (0.0, y1, 0.0), (1.0, y1, 0.0), (0.0, y1, 1.0)
            return [
                ((0, 0, -1), [(b0, (0, 1)), (a0, (1, 1)), (a1, (1, 0)), (b1, (0, 0))]),
                ((-1, 0, 0), [(a0, (0, 1)), (c0, (1, 1)), (c1, (1, 0)), (a1, (0, 0))]),
                ((r, 0, r),  [(c0, (0, 1)), (b0, (1, 1)), (b1, (1, 0)), (c1, (0, 0))]),
                ((0, 1, 0),  [(a1, (0, 0)), (c1, (0, 1)), (b1, (1, 0))]),
                ((0, -1, 0), [(a0, (0, 1)), (b0, (1, 1)), (c0, (0, 0))]),
            ]
        verts, uvs, normals = [], [], []
        def idx(tbl, item):
            if item not in tbl:
                tbl.append(item)
            return tbl.index(item) + 1
        body = []
        for mat, y0, y1 in (("dark", 0.0, 2.8 / 16.0), ("brass", 2.8 / 16.0, 3.6 / 16.0)):
            body += [f"o {mat}", f"usemtl {mat}"]
            for nrm, corners in prism_faces(y0, y1):
                ni = idx(normals, nrm)
                body.append("f " + " ".join(f"{idx(verts, v)}/{idx(uvs, uv)}/{ni}" for v, uv in corners))
        lines = ["mtllib lid_chamfer.mtl"]
        lines += [f"v {x:.6f} {y:.6f} {z:.6f}" for x, y, z in verts]
        lines += [f"vt {u:.6f} {v:.6f}" for u, v in uvs]
        lines += [f"vn {x:.6f} {y:.6f} {z:.6f}" for x, y, z in normals]
        (MODELS / "lid_chamfer.obj").write_text("\n".join(lines + body) + "\n", encoding="utf-8")
        (MODELS / "lid_chamfer.mtl").write_text(
            "newmtl dark\nmap_Kd #dark\n\nnewmtl brass\nmap_Kd #brass\n",
            encoding="utf-8",
        )
        (MODELS / "lid_chamfer.json").write_text(json.dumps({
            "loader": "forge:obj",
            "model": "chemicaladdon:models/block/vessel_hardware/lid_chamfer.obj",
            "flip_v": False,
            "textures": {
                "particle": "chemicaladdon:block/filter_press/brass_dark",
                "dark": "chemicaladdon:block/filter_press/brass_dark",
                "brass": "chemicaladdon:block/filter_press/brass_plate",
            },
        }, indent=2) + "\n", encoding="utf-8")

    write_lid_chamfer_obj()
    # Keep legacy reactor_lid name unused/clean if removed, or regenerate minimal stub? Remove unused square model.
    legacy_lid = MODELS / "reactor_lid.json"
    if legacy_lid.exists():
        legacy_lid.unlink()
    write("relief_vent", [
        # Base brass mounting flange
        box((5.8, 0.0, 5.8), (10.2, 1.6, 10.2), "brass"),
        # Vertical dark-bronze chimney stack shaft
        box((6.5, 1.6, 6.5), (9.5, 8.2, 9.5), "dark"),
        # Mid brass reinforcement collar
        box((6.2, 5.0, 6.2), (9.8, 5.9, 9.8), "brass"),
        # Flared hollow brass chimney crown (4 rim walls + recessed dark flue)
        box((6.0, 8.2, 6.0), (10.0, 9.4, 6.9), "brass"),
        box((6.0, 8.2, 9.1), (10.0, 9.4, 10.0), "brass"),
        box((6.0, 8.2, 6.9), (6.9, 9.4, 9.1), "brass"),
        box((9.1, 8.2, 6.9), (10.0, 9.4, 9.1), "brass"),
        box((6.9, 8.2, 6.9), (9.1, 8.5, 9.1), "dark"),
    ])

    # 6. Sleek wall-mounted 3D Industrial Computer Console (slim CRT monitor + projecting keyboard deck)
    write("reactor_console", [
        # Thin rear mounting flange
        box((1.0, 1.0, 0.0), (15.0, 15.0, 1.0), "dark"),
        # Slim flat-profile monitor cabinet hugging the wall
        box((1.5, 6.2, 1.0), (14.5, 14.4, 2.8), "chassis"),
        # Subtle brass top/bottom edge trim
        box((1.3, 14.0, 0.8), (14.7, 14.8, 3.1), "brass"),
        box((1.3, 6.0, 0.8), (14.7, 6.6, 3.2), "brass"),
        # Open bezel framing the recessed glowing phosphor CRT screen
        box((1.9, 13.0, 2.6), (14.1, 13.8, 3.3), "chassis"),
        box((1.9, 6.6, 2.6), (14.1, 7.4, 3.3), "chassis"),
        box((1.9, 7.4, 2.6), (2.7, 13.0, 3.3), "chassis"),
        box((13.3, 7.4, 2.6), (14.1, 13.0, 3.3), "chassis"),
        box((2.7, 7.4, 2.7), (13.3, 13.0, 3.05), "screen"),
        # Slim lower mechanical keyboard desk projecting outward
        box((1.5, 3.0, 1.0), (14.5, 6.0, 7.4), "chassis"),
        box((1.3, 5.4, 1.0), (14.7, 6.1, 7.7), "brass"),
        # Crisp flat mechanical keypad surface (3 rows of tiny keycaps + spacebar + RUN/HOLD/STOP)
        box((2.1, 6.05, 3.6), (13.9, 6.35, 7.1), "keypad"),
        # Clean structural support brackets under the desk
        box((2.0, 1.6, 1.2), (3.4, 3.0, 6.2), "dark"),
        box((12.6, 1.6, 1.2), (14.0, 3.0, 6.2), "dark"),
    ])

    print("Generated reaction vessel hardware partials in", MODELS)


if __name__ == "__main__":
    main()
