"""Procedural Minecraft block-model generator for the three solids-handling machines:
  1. Jaw Crusher (jaw_crusher_frame, jaw_crusher_jaw, jaw_crusher_flywheel, jaw_crusher_item)
  2. Bucket Elevator (bucket_elevator_boot, _middle, _head, _bucket, _sprocket, _item)
  3. Vibrating Screen (vibrating_screen_feed, _middle, _outlet, _deck, _item)

Style matches rotary_kiln_*, ball_mill_*, rod_mill_*: dark riveted heavy cast-iron frames,
Create brass trims & oil cups, clean steel/manganese wear parts, readable silhouettes.

All element coordinates stay strictly within [-16, 32] (and [0, 16] for 1-block sections),
rotations use a single axis with multiples of 22.5 degrees, and no cullface is set on
renderer-drawn parts.
"""
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/assets/chemicaladdon/models/block"


def r3(v):
    return round(float(v), 3)


def face(tex, uv=None, rot=None, cull=None):
    d = {"uv": [r3(x) for x in (uv if uv is not None else (0, 0, 16, 16))], "texture": f"#{tex}"}
    if rot:
        d["rotation"] = rot
    if cull:
        d["cullface"] = cull
    return d


def auto_uv(f, t, side):
    x0, y0, z0 = f
    x1, y1, z1 = t
    if side in ("north", "south"):
        w, h = abs(x1 - x0), abs(y1 - y0)
    elif side in ("east", "west"):
        w, h = abs(z1 - z0), abs(y1 - y0)
    else:
        w, h = abs(x1 - x0), abs(z1 - z0)
    # Scale into 0..16 keeping pixel density proportional (16 px per block)
    return (0, 0, min(16.0, max(1.0, w)), min(16.0, max(1.0, h)))


def box(name, f, t, tex, sides=None, rot=None, uv_mode="auto", uv_map=None, rot_map=None, cull_map=None):
    """Create a model element.

    tex: either a string texture key for all faces, or a dict mapping side->texkey (with optional 'default').
    """
    for v in f + t:
        assert -16.0 <= v <= 32.0, f"{name}: coord {v} out of [-16, 32] in {f} -> {t}"
    assert all(f[i] < t[i] for i in range(3)), f"{name}: degenerate box {f} -> {t}"

    all_sides = ("north", "south", "east", "west", "up", "down")
    use_sides = all_sides if sides is None else sides
    faces = {}
    for s in use_sides:
        if isinstance(tex, dict):
            tk = tex.get(s, tex.get("default"))
            if tk is None:
                continue
        else:
            tk = tex
        if uv_map and s in uv_map:
            uv = uv_map[s]
        elif uv_mode == "full":
            uv = (0, 0, 16, 16)
        elif uv_mode == "tile_pos":
            # World-aligned UVs modulo 16 for seamless tiling
            x0, y0, z0 = f
            x1, y1, z1 = t
            if s in ("north", "south"):
                w, h = x1 - x0, y1 - y0
            elif s in ("east", "west"):
                w, h = z1 - z0, y1 - y0
            else:
                w, h = x1 - x0, z1 - z0
            uv = (0, 0, min(16.0, max(0.5, w)), min(16.0, max(0.5, h)))
        else:
            uv = auto_uv(f, t, s)
        frot = rot_map.get(s) if rot_map else None
        fcull = cull_map.get(s) if cull_map else None
        faces[s] = face(tk, uv, frot, fcull)

    el = {
        "name": name,
        "from": [r3(v) for v in f],
        "to": [r3(v) for v in t],
        "faces": faces,
    }
    if rot is not None:
        ox, oy, oz, axis, angle = rot
        assert axis in ("x", "y", "z"), f"{name}: bad axis {axis}"
        assert angle in (-45, -22.5, 0, 22.5, 45), f"{name}: bad angle {angle}"
        el["rotation"] = {"origin": [r3(ox), r3(oy), r3(oz)], "axis": axis, "angle": angle}
    return el


def rot_pt_x(y, z, oy, oz, deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return oy + (y - oy) * c - (z - oz) * s, oz + (y - oy) * s + (z - oz) * c


def rot_box_x_target(name, x0, x1, y_c, z_c, h, d, oy, oz, deg, tex, uv_mode="full", uv_map=None, sides=None, rot_map=None):
    """Build an element whose *rotated* YZ center is (y_c, z_c), with pre-rotation size (h, d)
    rotated around X at (8, oy, oz) by `deg`. Returns element with coords strictly in [-16, 32]."""
    py, pz = rot_pt_x(y_c, z_c, oy, oz, -deg)
    f = (x0, py - h / 2.0, pz - d / 2.0)
    t = (x1, py + h / 2.0, pz + d / 2.0)
    return box(name, f, t, tex, sides=sides, rot=(8, oy, oz, "x", deg), uv_mode=uv_mode, uv_map=uv_map, rot_map=rot_map)


def write_model(name, textures, elements, display=None, render_type=None):
    # Sanity check every element
    for e in elements:
        for k in ("from", "to"):
            for v in e[k]:
                assert -16.0 <= v <= 32.0, f"{name}/{e['name']}: {k}={e[k]} out of [-16,32]"
    data = {
        "parent": "minecraft:block/block",
        "textures": textures,
        "elements": elements,
    }
    if render_type is not None:
        data["render_type"] = render_type
    if display is not None:
        data["display"] = display
    OUT.mkdir(parents=True, exist_ok=True)
    # Compact element-per-line formatting matching existing machine models
    lines = ["{", ' "parent": "minecraft:block/block",']
    if render_type is not None:
        lines.append(f' "render_type": {json.dumps(render_type)},')
    lines.append(' "textures": {')
    tex_items = list(textures.items())
    for i, (k, v) in enumerate(tex_items):
        comma = "," if i < len(tex_items) - 1 else ""
        lines.append(f'  {json.dumps(k)}: {json.dumps(v)}{comma}')
    lines.append(" },")
    if display is not None:
        lines.append(' "display": ' + json.dumps(display, separators=(",", ":")) + ",")
    lines.append(' "elements": [')
    for i, e in enumerate(elements):
        comma = "," if i < len(elements) - 1 else ""
        lines.append("  " + json.dumps(e, separators=(",", ":")) + comma)
    lines.append(" ]")
    lines.append("}")
    (OUT / f"{name}.json").write_text("\n".join(lines) + "\n")


def ring_segments_x(prefix, x0, x1, r_in, r_out, cy, cz, tex_outer, tex_inner, tex_side, n=16, side_skip=False, stagger_x=0.0):
    """Build a hollow circular ring revolving around X axis at (cy, cz) using 16 segments (22.5 deg steps).
    Set stagger_x > 0 to eliminate coplanar side-face z-fighting between adjacent overlapping segments."""
    els = []
    # Half chord length so adjacent segments meet cleanly without gaps
    half_chord = r_out * math.tan(math.pi / n) + 0.03
    for i in range(n):
        sx0 = x0 + (stagger_x if i % 2 == 1 else 0.0)
        sx1 = x1 - (stagger_x if i % 2 == 1 else 0.0)
        ang_deg = i * (360.0 / n)
        # Map to nearest 90-degree cardinal + JSON rotation in {-45, -22.5, 0, 22.5, 45}
        card = round(ang_deg / 90.0) * 90 % 360
        rem = ang_deg - card
        if rem > 180:
            rem -= 360
        if rem < -180:
            rem += 360
        # MC X-rotation: +angle moves +Y -> +Z and +Z -> -Y
        if card == 0:  # top (+Y)
            f = (sx0, cy + r_in, cz - half_chord)
            t = (sx1, cy + r_out, cz + half_chord)
            tex = {"up": tex_outer, "down": tex_inner, "east": tex_side, "west": tex_side}
            sides = ("up", "down") if side_skip else ("up", "down", "east", "west")
            rm = {"up": 90, "down": 90}
        elif card == 90:  # front (+Z)
            f = (sx0, cy - half_chord, cz + r_in)
            t = (sx1, cy + half_chord, cz + r_out)
            tex = {"south": tex_outer, "north": tex_inner, "east": tex_side, "west": tex_side}
            sides = ("south", "north") if side_skip else ("south", "north", "east", "west")
            rm = {"south": 90, "north": 90}
        elif card == 180:  # bottom (-Y)
            f = (sx0, cy - r_out, cz - half_chord)
            t = (sx1, cy - r_in, cz + half_chord)
            tex = {"down": tex_outer, "up": tex_inner, "east": tex_side, "west": tex_side}
            sides = ("down", "up") if side_skip else ("down", "up", "east", "west")
            rm = {"down": 90, "up": 90}
        else:  # back (-Z)
            f = (sx0, cy - half_chord, cz - r_out)
            t = (sx1, cy + half_chord, cz - r_in)
            tex = {"north": tex_outer, "south": tex_inner, "east": tex_side, "west": tex_side}
            sides = ("north", "south") if side_skip else ("north", "south", "east", "west")
            rm = {"north": 90, "south": 90}
        rot = (8, cy, cz, "x", rem) if rem != 0 else None
        els.append(box(f"{prefix}_{i}", f, t, tex, sides=sides, rot=rot, uv_mode="full", rot_map=rm))
    return els


# ==============================================================================
# 1. JAW CRUSHER
# ==============================================================================

JC_TEX = {
    "frame": "chemicaladdon:block/heavy_frame_iron",
    "frame_top": "chemicaladdon:block/heavy_frame_top",
    "bearing": "chemicaladdon:block/bearing_block",
    "hood": "chemicaladdon:block/kiln_hood_steel",
    "inner": "chemicaladdon:block/acid_chimney_inner",
    "flange": "chemicaladdon:block/acid_flange_side",
    "flange_top": "chemicaladdon:block/acid_flange_top",
    "brass": "chemicaladdon:block/acid_brass_trim",
    "brass_r": "chemicaladdon:block/sprayer_brass",
    "endp": "chemicaladdon:block/mill_end_plate",
    "gear": "chemicaladdon:block/ring_gear_iron",
    "tooth": "chemicaladdon:block/ring_gear_tooth",
    "jaw": "chemicaladdon:block/crusher_jaw_plate",
    "rim": "chemicaladdon:block/crusher_flywheel_rim",
    "cwt": "chemicaladdon:block/crusher_counterweight",
    "roller": "chemicaladdon:block/drum_roller_face",
    "particle": "chemicaladdon:block/heavy_frame_iron",
}


def build_jaw_crusher_frame():
    e = []
    # --- Heavy bedplate / foundation standing on y = -16 ---
    # Left & right heavy foot rails (wider at floor to anchor the 3x2 footprint cleanly; flywheels bottom is y=-2.8)
    e.append(box("jc_foot_l", (-14.5, -16, 0.5), (-5.5, -13.5, 31.5),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    e.append(box("jc_foot_r", (21.5, -16, 0.5), (30.5, -13.5, 31.5),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    # Anchor bolt pads at corners of bedplate
    for idx, (fx, fz) in enumerate(((-14.2, 1.0), (-14.2, 27.5), (26.2, 1.0), (26.2, 27.5))):
        e.append(box(f"jc_pad_{idx}", (fx, -13.5, fz), (fx + 4.0, -12.8, fz + 3.5), "flange_top", uv_mode="full"))
    # Center bedplate cross-beams (front and back only so discharge area below jaw stays cleanly structured)
    e.append(box("jc_base_b", (-5.5, -16, 0.5), (21.5, -13.2, 5.5),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    e.append(box("jc_base_f", (-5.5, -16, 20.5), (21.5, -13.6, 31.5),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    # Mid floor trough under crushing chamber (clean closed shadow plate)
    e.append(box("jc_base_m", (-5.5, -16, 5.5), (21.5, -14.2, 20.5),
                 {"up": "inner", "default": "frame"}, uv_mode="full"))

    # --- Heavy twin cast-iron side cheeks (x = -10..-6 and x = 22..26) ---
    # Split slightly around the shaft at (y 8, z 8) only if needed? No, shaft passes cleanly through bearings!
    # Main body side walls: y = -13.5..29.5, z = 1..30
    for tag, x0, x1 in (("l", -10, -6), ("r", 22, 26)):
        # Upper full side wall above bottom base (leave z=0.5..31.5 framed by vertical flange ribs)
        e.append(box(f"jc_side_{tag}", (x0, -13.5, 1.0), (x1, 29.0, 30.0),
                     {"west": "hood", "east": "hood", "default": "frame"}, uv_mode="full"))
        # Thick outer vertical stiffening ribs (avoid z=4..12 shaft bearing zone so no z-fighting)
        rx0, rx1 = (x0 - 0.5, x0) if tag == "l" else (x1, x1 + 0.5)
        e.append(box(f"jc_srib_b_{tag}", (rx0, -13.0, 1.2), (rx1, 28.5, 3.6), "frame", uv_mode="full"))
        e.append(box(f"jc_srib_f_{tag}", (rx0, -13.0, 26.8), (rx1, 28.5, 29.8), "frame", uv_mode="full"))
        e.append(box(f"jc_srib_m_{tag}", (rx0, -13.0, 17.5), (rx1, 24.0, 20.2), "frame", uv_mode="full"))
        # Horizontal gusset flanges along side wall (stepped inward from flywheel plane x=-10.5/26.5)
        e.append(box(f"jc_srib_h1_{tag}", (rx0, 18.0, 3.6), (rx1, 20.0, 26.8), "flange", uv_mode="full"))
        e.append(box(f"jc_srib_h2_{tag}", (rx0, -6.5, 3.6), (rx1, -4.5, 26.8), "flange", uv_mode="full"))
        # Buttress knee braces on lower outside foot
        bx0, bx1 = (-12.5, x0) if tag == "l" else (x1, 28.5)
        e.append(box(f"jc_knee_b_{tag}", (bx0, -13.5, 1.5), (bx1, -7.5, 5.2), "endp", uv_mode="full"))
        e.append(box(f"jc_knee_f_{tag}", (bx0, -13.5, 23.0), (bx1, -7.5, 28.5), "endp", uv_mode="full"))

    # --- Drive shaft pillow-block bearings at (y=8, z=8) ---
    for tag, x0, x1 in (("l", -10.4, -5.6), ("r", 21.6, 26.4)):
        e.append(box(f"jc_brg_{tag}", (x0, 4.4, 4.4), (x1, 11.6, 11.6),
                     {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
        # Outer brass shaft collar rim
        cx0, cx1 = (-10.5, -10.4) if tag == "l" else (26.4, 26.5)
        e.append(box(f"jc_brg_cap_{tag}", (cx0, 5.2, 5.2), (cx1, 10.8, 10.8),
                     {"west": "bearing", "east": "bearing", "default": "brass"}, uv_mode="full"))
        # Oil cup on top of bearing
        ox0, ox1 = (-9.0, -7.6) if tag == "l" else (23.6, 25.0)
        e.append(box(f"jc_oil_{tag}", (ox0, 11.6, 7.3), (ox1, 13.0, 8.7), "brass_r", uv_mode="full"))
        # Bearing pedestal base flange
        e.append(box(f"jc_brg_fl_{tag}", (x0, 3.0, 3.8), (x1, 4.4, 12.2), "flange", uv_mode="full"))

    # --- Jaw hinge bearings at (y=28, z=9) + steel hinge shaft spanning across ---
    for tag, x0, x1 in (("l", -10.8, -5.5), ("r", 21.5, 26.8)):
        e.append(box(f"jc_hbrg_{tag}", (x0, 24.8, 5.8), (x1, 31.2, 12.2),
                     {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
        # Brass oil cup on hinge cap
        e.append(box(f"jc_hoil_{tag}", ((x0 + x1) / 2 - 0.6, 31.2, 8.4), ((x0 + x1) / 2 + 0.6, 32.0, 9.6),
                     "brass_r", uv_mode="full"))
    # Hinge pin sticking slightly proud on both cheeks
    e.append(box("jc_hinge_pin", (-11.3, 26.6, 7.6), (27.3, 29.4, 10.4),
                 {"west": "brass", "east": "brass", "default": "roller"}, uv_mode="full"))

    # --- Back housing (z = 0..2.5) ---
    # Solid lower rear apron (y=-13.2..4) with upper cross-beam at y=25..29 so back looks solid yet shows pitman
    e.append(box("jc_back_low", (-6.0, -13.2, 0.5), (22.0, 3.8, 2.5),
                 {"north": "hood", "south": "inner", "default": "frame"}, uv_mode="full"))
    # Heavy rear cross-beams (clear of shaft at y 6..10, z 6..10!)
    e.append(box("jc_back_mid", (-6.0, 12.5, 0.8), (22.0, 16.5, 3.0), "frame", uv_mode="full"))
    e.append(box("jc_back_top", (-6.0, 24.5, 0.5), (22.0, 29.0, 3.2),
                 {"north": "hood", "south": "inner", "default": "frame"}, uv_mode="full"))
    # Brass rear nameplate / trim strip across mid beam
    e.append(box("jc_back_trim", (-3.5, 13.5, 0.4), (19.5, 15.5, 0.8), "brass", uv_mode="full"))
    # Lower rear inspection hatch rib
    e.append(box("jc_back_rib_l", (-5.5, -12.8, 0.2), (-3.5, 3.4, 0.5), "flange", uv_mode="full"))
    e.append(box("jc_back_rib_r", (19.5, -12.8, 0.2), (21.5, 3.4, 0.5), "flange", uv_mode="full"))
    e.append(box("jc_back_toggle", (-5.5, -1.5, 2.5), (21.5, 1.5, 5.2), "endp", uv_mode="full"))

    # --- Fixed ribbed jaw plate sloping from (y=28, z=28) down to (y=-8, z=18) ---
    # Line: z(y) = 18 + (y + 8) * (10 / 36) = 18 + (y + 8) * 0.2778
    # Build solid stepped heavy cast backing behind the liner so zero light leaks through the front,
    # PLUS a crisp corrugated tooth face following the exact slope!
    steps = 9
    y_bot, y_top = -8.0, 28.0
    for i in range(steps):
        ya = y_bot + i * (y_top - y_bot) / steps
        yb = y_bot + (i + 1) * (y_top - y_bot) / steps
        ym = 0.5 * (ya + yb)
        # Front crushing face z at step midpoint (gap to moving jaw at z~13.5..14.0 narrows 14 -> 3.8!)
        zf = 18.0 + (ym + 8.0) * (10.0 / 36.0)
        # Solid backing runs all the way to z=30.0 (front exterior plane)
        e.append(box(f"jc_fj_back_{i}", (-6.0, ya, zf + 1.0), (22.0, yb, 30.0),
                     {"south": "hood", "north": "endp", "default": "frame"}, uv_mode="full"))
        # Manganese corrugated wear liner on crushing face (-Z side facing chamber)
        e.append(box(f"jc_fj_plate_{i}", (-5.6, ya, zf), (21.6, yb, zf + 1.0),
                     {"north": "jaw", "default": "endp"}, uv_mode="full"))

    # Front exterior structural fascia (bold frame ribs, brass badge bar, closed down to y=-1.5 above chute mouth)
    e.append(box("jc_front_top", (-10.2, 26.2, 30.0), (26.2, 29.8, 31.8),
                 {"south": "flange", "default": "frame"}, uv_mode="full"))
    e.append(box("jc_front_mid", (-6.0, 13.5, 30.0), (22.0, 16.5, 31.35), "flange", uv_mode="full"))
    e.append(box("jc_front_bar", (-6.0, -1.5, 30.0), (22.0, 1.5, 31.5), "flange", uv_mode="full"))
    # Vertical front side pilasters (stepped cleanly in Z vs horizontal cross-beams!)
    e.append(box("jc_front_pl", (-10.2, -13.5, 30.0), (-6.0, 26.2, 31.65), "frame", uv_mode="full"))
    e.append(box("jc_front_pr", (22.0, -13.5, 30.0), (26.2, 26.2, 31.65), "frame", uv_mode="full"))
    # Vertical riveted stiffening ribs bracing the sloped fixed jaw front plate
    e.append(box("jc_front_vrl", (1.6, 1.5, 30.0), (3.4, 26.2, 30.7), "frame", uv_mode="full"))
    e.append(box("jc_front_vrr", (12.6, 1.5, 30.0), (14.4, 26.2, 30.7), "frame", uv_mode="full"))
    # Brass nameplate badge across front upper crossbeam
    e.append(box("jc_front_brass", (2.0, 14.1, 31.35), (14.0, 15.9, 31.75), "brass", uv_mode="full"))
    # Recessed lower front chute lintel framing the open product mouth (y=-13..-1.5)
    e.append(box("jc_chute_lintel", (-6.0, -3.5, 29.0), (22.0, -1.5, 31.2), "endp", uv_mode="full"))

    # --- Open front product discharge chute (items emerge around y=-3, z=37) ---
    # Sloped discharge trough bed from (y=-7.6, z=17.5) out to (y=-13.2, z=32.0) — strictly above floor y=-16!
    e.append(box("jc_chute_bed", (-5.8, -8.8, 17.5), (21.8, -7.2, 32.0),
                 {"up": "inner", "down": "hood", "south": "brass", "default": "endp"},
                 rot=(8, -7.2, 17.5, "x", 22.5), uv_mode="full"))
    # Static filler under chute bed so no floating sliver
    e.append(box("jc_chute_sub", (-5.8, -13.6, 17.8), (21.8, -9.8, 24.5), "frame", uv_mode="full"))
    # Left & right chute cheek walls guiding product straight out the mouth
    e.append(box("jc_chute_wl", (-6.0, -13.5, 20.5), (-4.2, -3.5, 32.0),
                 {"south": "flange", "default": "hood"}, uv_mode="full"))
    e.append(box("jc_chute_wr", (20.2, -13.5, 20.5), (22.0, -3.5, 32.0),
                 {"south": "flange", "default": "hood"}, uv_mode="full"))
    # Brass front chute lip trim
    e.append(box("jc_chute_lip", (-4.2, -13.8, 31.2), (20.2, -12.6, 32.0), "brass", uv_mode="full"))

    # --- Flared top feed hopper (completely open center x=0..16, z=2..24 so dropped items are visible!) ---
    # Outer hopper collar framing x=-10..26, z=0..32 at y=29..32
    e.append(box("jc_hop_l", (-10.8, 29.0, 0.5), (-5.2, 32.0, 31.5),
                 {"up": "frame_top", "default": "hood"}, uv_mode="full"))
    e.append(box("jc_hop_r", (21.2, 29.0, 0.5), (26.8, 32.0, 31.5),
                 {"up": "frame_top", "default": "hood"}, uv_mode="full"))
    e.append(box("jc_hop_b", (-5.2, 29.0, 0.2), (21.2, 32.0, 3.0),
                 {"up": "frame_top", "default": "hood"}, uv_mode="full"))
    e.append(box("jc_hop_f", (-5.2, 29.0, 27.2), (21.2, 32.0, 31.8),
                 {"up": "frame_top", "default": "hood"}, uv_mode="full"))
    # Subtle brass rim strips around the open hopper mouth
    e.append(box("jc_hop_bl", (-5.2, 31.2, 3.0), (-4.4, 32.0, 27.2), "brass", uv_mode="full"))
    e.append(box("jc_hop_br", (20.4, 31.2, 3.0), (21.2, 32.0, 27.2), "brass", uv_mode="full"))
    e.append(box("jc_hop_bb", (-4.4, 31.2, 3.0), (20.4, 32.0, 3.8), "brass", uv_mode="full"))
    e.append(box("jc_hop_bf", (-4.4, 31.2, 26.4), (20.4, 32.0, 27.2), "brass", uv_mode="full"))

    return e


def build_jaw_crusher_jaw():
    """Swinging ribbed jaw drawn IN PLACE directly in body coordinates (b037c1d+).
    Hinge is at body (y=28, z=9); swings +3 degrees towards +Z about the hinge.
    Hangs down to body y=-10; clears shaft (y=6..10, z=6..10) and frame side walls (x=-6..22)."""
    e = []
    # Heavy hinge boss wrapping body (y=28, z=9)
    e.append(box("jj_hinge", (-5.4, 25.4, 6.4), (21.4, 30.6, 11.6),
                 {"west": "brass", "east": "brass", "default": "endp"}, uv_mode="full"))
    # Brass bushing collar rings at hinge ends
    e.append(box("jj_hcol_l", (-5.6, 26.0, 7.0), (-5.4, 30.0, 11.0), "brass_r", uv_mode="full"))
    e.append(box("jj_hcol_r", (21.4, 26.0, 7.0), (21.6, 30.0, 11.0), "brass_r", uv_mode="full"))

    # Full-height solid cast-iron swinging jaw body (y=-9.5..26.0, z=10.5..13.2)
    # Note: drive shaft is y=6..10, z=6..10 -> clears by >= 0.5 at bite=0, and opens further at bite=3!
    e.append(box("jj_body", (-5.2, -9.5, 10.5), (21.2, 26.0, 13.2),
                 {"south": "endp", "north": "hood", "default": "frame"}, uv_mode="full"))
    # Bold bevelled manganese corrugated crushing liner on +Z face (z=13.2..14.0, full height!)
    # Split into 3 tiled segments so horizontal teeth stay crisp at 16px/block!
    for idx, (ya, yb) in enumerate(((-9.3, 2.5), (2.5, 14.3), (14.3, 25.6))):
        e.append(box(f"jj_plate_{idx}", (-4.8, ya, 13.2), (20.8, yb, 14.0),
                     {"south": "jaw", "default": "endp"}, uv_mode="full"))
    # Slightly projecting bottom crushing tip lip
    e.append(box("jj_tip", (-4.8, -10.0, 12.2), (20.8, -9.3, 14.0),
                 {"south": "jaw", "down": "endp", "default": "endp"}, uv_mode="full"))

    # Heavy projecting side cheek ribs framing the moving jaw (x=-5.4..-4.4 and 20.4..21.4)
    e.append(box("jj_chk_l", (-5.4, -9.8, 10.6), (-4.4, 25.8, 14.1), "frame", uv_mode="full"))
    e.append(box("jj_chk_r", (20.4, -9.8, 10.6), (21.4, 25.8, 14.1), "frame", uv_mode="full"))

    # Rear stiffening ribs strictly ABOVE the shaft (y=11.0..25.8) and BELOW the shaft (y=-8.8..4.8)!
    for idx, rx in enumerate((-1.0, 7.0, 15.0)):
        e.append(box(f"jj_rib_u_{idx}", (rx, 11.2, 8.6), (rx + 2.0, 25.8, 10.5), "endp", uv_mode="full"))
        e.append(box(f"jj_rib_d_{idx}", (rx, -8.8, 8.4), (rx + 2.0, 4.8, 10.5), "endp", uv_mode="full"))

    # Rear structural horizontal cross-braces clearing shaft
    e.append(box("jj_cross_u", (-4.8, 15.5, 9.0), (20.8, 18.0, 10.5), "flange", uv_mode="full"))
    e.append(box("jj_cross_d", (-4.8, -2.5, 8.6), (20.8, 0.2, 10.5), "flange", uv_mode="full"))

    # Pitman / eccentric thrust yoke strapping behind the shaft zone (clear of y=6..10, z=6..10!)
    e.append(box("jj_pit_l", (-3.2, 10.8, 6.8), (-1.2, 25.4, 8.6), "flange", uv_mode="full"))
    e.append(box("jj_pit_r", (17.2, 10.8, 6.8), (19.2, 25.4, 8.6), "flange", uv_mode="full"))
    # Brass bolt-line bar across upper neck & eccentric strap
    e.append(box("jj_neck_br", (-4.4, 23.8, 13.8), (20.4, 25.2, 14.3), "brass", uv_mode="full"))
    e.append(box("jj_pit_br", (-3.8, 5.2, 10.2), (19.8, 9.2, 10.5), "brass", uv_mode="full"))
    return e


def build_jaw_crusher_flywheel():
    """Big heavy spoked flywheel turning about X, pivot (8,8,8), radius 10.8, thickness x 5.5..10.5.
    Includes one distinct crimson/brass counterweight wedge and one brass index spoke."""
    e = []
    # Outer thick rim (r = 8.4..10.8, x = 5.5..10.5), staggered by 0.03 in X to stop radial seam z-fighting!
    e += ring_segments_x("jf_rim", 5.5, 10.5, 8.4, 10.8, 8.0, 8.0, "rim", "gear", "gear", n=16, stagger_x=0.03)
    # Recessed inner bevel lip ring for crisp depth
    e += ring_segments_x("jf_lip", 6.1, 9.9, 7.6, 8.4, 8.0, 8.0, "gear", "endp", "endp", n=16, stagger_x=0.03)

    # Central heavy hub (staggered planes — ZERO z-fighting!)
    e.append(box("jf_hub_a", (5.7, 5.2, 5.2), (10.3, 10.8, 10.8),
                 {"west": "endp", "east": "endp", "default": "gear"}, uv_mode="full"))
    e.append(box("jf_hub_b", (5.85, 5.2, 5.2), (10.15, 10.8, 10.8),
                 {"west": "endp", "east": "endp", "default": "gear"},
                 rot=(8, 8, 8, "x", 45), uv_mode="full"))
    # Brass bearing face cap rings strictly proud on both sides of the hub
    e.append(box("jf_hcap_l", (5.5, 6.2, 6.2), (5.7, 9.8, 9.8), "brass", uv_mode="full"))
    e.append(box("jf_hcap_r", (10.3, 6.2, 6.2), (10.5, 9.8, 9.8), "brass", uv_mode="full"))

    # 8 radial spokes (4 heavy cardinal spokes + 4 recessed diagonal spokes)
    # Highlight the +Z (+90°) spoke in brass so it AND the +Y counterweight make 2 bold landmarks!
    e.append(box("jf_spk_top", (6.3, 10.4, 6.8), (9.7, 16.5, 9.2), "endp", uv_mode="full"))
    e.append(box("jf_spk_bot", (6.3, -0.5, 6.8), (9.7, 5.6, 9.2), "endp", uv_mode="full"))
    e.append(box("jf_spk_s_br", (6.3, 6.8, 10.4), (9.7, 9.2, 16.5), "brass", uv_mode="full"))
    e.append(box("jf_spk_n", (6.3, 6.8, -0.5), (9.7, 9.2, 5.6), "endp", uv_mode="full"))

    for tag, ang in (("ne", 45), ("nw", -45)):
        e.append(box(f"jf_dspk_u_{tag}", (6.8, 10.2, 7.1), (9.2, 16.4, 8.9), "gear",
                     rot=(8, 8, 8, "x", ang), uv_mode="full"))
        e.append(box(f"jf_dspk_d_{tag}", (6.8, -0.4, 7.1), (9.2, 5.8, 8.9), "gear",
                     rot=(8, 8, 8, "x", ang), uv_mode="full"))

    # Bold crimson brass-riveted counterweight crescent on +Y quadrant (staggered planes — ZERO z-fighting!)
    e.append(box("jf_cwt_0", (5.88, 12.6, 5.5), (10.12, 16.3, 10.5), "cwt", uv_mode="full"))
    e.append(box("jf_cwt_1", (5.94, 12.7, 6.4), (10.06, 16.1, 9.6), "cwt",
                 rot=(8, 8, 8, "x", 22.5), uv_mode="full"))
    e.append(box("jf_cwt_2", (6.00, 12.7, 6.4), (10.00, 16.1, 9.6), "cwt",
                 rot=(8, 8, 8, "x", -22.5), uv_mode="full"))
    # Brass counterweight outer boss dots
    e.append(box("jf_cwt_pin_l", (5.65, 13.8, 7.3), (5.88, 15.2, 8.7), "brass_r", uv_mode="full"))
    e.append(box("jf_cwt_pin_r", (10.12, 13.8, 7.3), (10.35, 15.2, 8.7), "brass_r", uv_mode="full"))

    return e


def _scale_translate_elements(els, sx, sy, sz, ox, oy, oz, tx, ty, tz, suffix):
    """Uniformly scale elements about (ox, oy, oz) and translate to (tx, ty, tz)."""
    out = []
    for el in els:
        ne = dict(el)
        ne["name"] = f"{el['name']}_{suffix}"
        f = [r3((el["from"][i] - (ox, oy, oz)[i]) * (sx, sy, sz)[i] + (tx, ty, tz)[i]) for i in range(3)]
        t = [r3((el["to"][i] - (ox, oy, oz)[i]) * (sx, sy, sz)[i] + (tx, ty, tz)[i]) for i in range(3)]
        # Skip sub-pixel degenerate slivers in item view
        if any(t[i] - f[i] < 0.01 for i in range(3)):
            continue
        # Clamp strictly into [-16, 32]
        f = [max(-16.0, min(32.0, v)) for v in f]
        t = [max(-16.0, min(32.0, v)) for v in t]
        ne["from"] = f
        ne["to"] = t
        if "rotation" in el:
            ro = el["rotation"]["origin"]
            ne["rotation"] = {
                "origin": [r3((ro[i] - (ox, oy, oz)[i]) * (sx, sy, sz)[i] + (tx, ty, tz)[i]) for i in range(3)],
                "axis": el["rotation"]["axis"],
                "angle": el["rotation"]["angle"],
            }
        out.append(ne)
    return out


def _translate_elements(els, dx, dy, dz):
    out = []
    for el in els:
        ne = dict(el)
        ne["from"] = [r3(el["from"][0] + dx), r3(el["from"][1] + dy), r3(el["from"][2] + dz)]
        ne["to"] = [r3(el["to"][0] + dx), r3(el["to"][1] + dy), r3(el["to"][2] + dz)]
        if "rotation" in el:
            ro = el["rotation"]["origin"]
            ne["rotation"] = {
                "origin": [r3(ro[0] + dx), r3(ro[1] + dy), r3(ro[2] + dz)],
                "axis": el["rotation"]["axis"],
                "angle": el["rotation"]["angle"],
            }
        out.append(ne)
    return out


ITEM_DISPLAY_LARGE = {
    "gui": {"rotation": [24, 140, 0], "translation": [0, -0.5, 0], "scale": [0.78, 0.78, 0.78]},
    "ground": {"translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
    "fixed": {"rotation": [0, 180, 0], "scale": [0.70, 0.70, 0.70]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.38, 0.38, 0.38]},
    "firstperson_righthand": {"rotation": [0, 135, 0], "scale": [0.42, 0.42, 0.42]},
}


def build_jaw_crusher_item(frame_els, jaw_els, fw_els):
    # Assemble in body coordinates then scale 1/3 centered at (8,8,8)
    s = 1.0 / 3.0
    els = []
    els += _scale_translate_elements(frame_els, s, s, s, 8, 8, 16, 8, 8, 8, "f")
    # jaw_els is already in body coordinates (b037c1d+)!
    els += _scale_translate_elements(jaw_els, s, s, s, 8, 8, 16, 8, 8, 8, "j")
    fw_l = _translate_elements(fw_els, -21, 0, 0)
    fw_r = _translate_elements(fw_els, 21, 0, 0)
    els += _scale_translate_elements(fw_l, s, s, s, 8, 8, 16, 8, 8, 8, "wl")
    els += _scale_translate_elements(fw_r, s, s, s, 8, 8, 16, 8, 8, 8, "wr")
    return els


# ==============================================================================
# 2. BUCKET ELEVATOR (all static models strictly in [0, 16])
# ==============================================================================

BE_TEX = {
    "frame": "chemicaladdon:block/heavy_frame_iron",
    "frame_top": "chemicaladdon:block/heavy_frame_top",
    "panel": "chemicaladdon:block/elevator_casing_panel",
    "bearing": "chemicaladdon:block/bearing_block",
    "hood": "chemicaladdon:block/kiln_hood_steel",
    "inner": "chemicaladdon:block/acid_chimney_inner",
    "flange": "chemicaladdon:block/acid_flange_side",
    "flange_top": "chemicaladdon:block/acid_flange_top",
    "brass": "chemicaladdon:block/acid_brass_trim",
    "brass_r": "chemicaladdon:block/sprayer_brass",
    "endp": "chemicaladdon:block/mill_end_plate",
    "gear": "chemicaladdon:block/ring_gear_iron",
    "tooth": "chemicaladdon:block/ring_gear_tooth",
    "bucket": "chemicaladdon:block/elevator_bucket",
    "chain": "chemicaladdon:block/elevator_chain",
    "particle": "chemicaladdon:block/heavy_frame_iron",
}


def _be_corner_posts(e, y0=0.0, y1=16.0):
    # Slim 1.4-unit corner angle-iron posts so buckets remain wide open and visible
    for tag, x0, x1, z0, z1 in (
        ("nw", 0.0, 1.4, 0.0, 1.4),
        ("ne", 14.6, 16.0, 0.0, 1.4),
        ("sw", 0.0, 1.4, 14.6, 16.0),
        ("se", 14.6, 16.0, 14.6, 16.0),
    ):
        e.append(box(f"be_post_{tag}", (x0, y0, z0), (x1, y1, z1), "frame", uv_mode="full"))


def _be_flange_collar(e, prefix, y0, y1, front_open=False, back_open=False, sides_open=False):
    # Slim horizontal steel mating frame joining stacked elevator sections seamlessly
    if not back_open:
        e.append(box(f"{prefix}_b", (1.4, y0, 0.0), (14.6, y1, 0.65), "flange", uv_mode="full"))
    if not front_open:
        e.append(box(f"{prefix}_f", (1.4, y0, 15.35), (14.6, y1, 16.0), "flange", uv_mode="full"))
    if not sides_open:
        e.append(box(f"{prefix}_l", (0.0, y0, 1.4), (0.65, y1, 14.6), "flange", uv_mode="full"))
        e.append(box(f"{prefix}_r", (15.35, y0, 1.4), (16.0, y1, 14.6), "flange", uv_mode="full"))


def _be_shaft_bearings(e, prefix):
    """Shaft runs along X at (y=8, z=8). Put crisp pillow blocks inset 0.08 from block edge
    so Create's shaft end face never z-fights with the bearing face."""
    for tag, x0, x1 in (("l", 0.08, 1.8), ("r", 14.2, 15.92)):
        bx0, bx1 = (0.0, 1.4) if tag == "l" else (14.6, 16.0)
        e.append(box(f"{prefix}_brg_{tag}", (x0, 5.2, 5.2), (x1, 10.8, 10.8),
                     {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
        # Slim horizontal bearing rail connecting front & back corner posts cleanly
        e.append(box(f"{prefix}_brm_{tag}", (bx0, 6.8, 1.4), (bx1, 9.2, 5.2), "flange", uv_mode="full"))
        e.append(box(f"{prefix}_brm2_{tag}", (bx0, 6.8, 10.8), (bx1, 9.2, 14.6), "flange", uv_mode="full"))
        # Brass oil cup on top of bearing block
        e.append(box(f"{prefix}_oil_{tag}", (x0 + 0.3, 10.8, 7.4), (x1 - 0.3, 11.7, 8.6), "brass_r", uv_mode="full"))


def build_bucket_elevator_boot():
    e = []
    # Solid heavy steel base plate
    e.append(box("beb_floor", (0.0, 0.0, 0.0), (16.0, 1.0, 16.0),
                 {"up": "inner", "down": "frame", "default": "flange"},
                 uv_mode="full", cull_map={"down": "down"}))
    # Slim corner posts above base
    _be_corner_posts(e, 1.0, 16.0)
    # Upper mating collar joining middle seamlessly
    _be_flange_collar(e, "beb_top", 14.9, 16.0)
    # Thin brass trim strip directly below upper front collar
    e.append(box("beb_br_f", (1.4, 14.4, 15.45), (14.6, 14.9, 16.0), "brass", uv_mode="full"))
    # Shaft bearings at (8, 8)
    _be_shaft_bearings(e, "beb")

    # Open feed mouths at BACK (-Z) and SIDES (±X), framed with slim lips
    e.append(box("beb_fb_lip", (1.4, 1.0, 0.0), (14.6, 1.8, 1.1), "flange_top", uv_mode="full"))
    e.append(box("beb_fb_hdr", (1.4, 12.2, 0.15), (14.6, 14.9, 0.7), "panel", uv_mode="full"))
    e.append(box("beb_fb_br", (1.4, 11.6, 0.0), (14.6, 12.2, 0.75), "brass", uv_mode="full"))

    e.append(box("beb_sl_lip", (0.0, 1.0, 1.4), (0.9, 1.8, 14.6), "flange_top", uv_mode="full"))
    e.append(box("beb_sr_lip", (15.1, 1.0, 1.4), (16.0, 1.8, 14.6), "flange_top", uv_mode="full"))

    # Low front splash guard so bottom scooping buckets stay wide open to view
    e.append(box("beb_ff_low", (1.4, 1.0, 15.3), (14.6, 3.0, 15.85), "panel", uv_mode="full"))
    e.append(box("beb_ff_br", (1.4, 3.0, 15.4), (14.6, 3.55, 16.0), "brass", uv_mode="full"))
    return e


def build_bucket_elevator_middle():
    e = []
    # Slim seamless corner posts (1.4 wide) full 0..16
    _be_corner_posts(e, 0.0, 16.0)
    # Matching slim top & bottom flange collars
    _be_flange_collar(e, "bem_bot", 0.0, 1.0)
    _be_flange_collar(e, "bem_top", 15.0, 16.0)

    # Riveted dark back panel (recessed behind raised center spine rib — zero z-fighting!)
    e.append(box("bem_back", (1.4, 1.0, 0.2), (14.6, 15.0, 0.7),
                 {"north": "panel", "south": "inner", "default": "frame"}, uv_mode="full"))
    e.append(box("bem_brib", (7.4, 1.0, 0.0), (8.6, 15.0, 0.2), "flange", uv_mode="full"))

    # NO X-bracing! Sides and front are completely open except ONE slim horizontal tie strap at y=7.7..8.3
    for tag, x0, x1 in (("l", 0.0, 0.5), ("r", 15.5, 16.0)):
        e.append(box(f"bem_sh_{tag}", (x0, 7.75, 1.4), (x1, 8.25, 14.6), "flange", uv_mode="full"))

    # Open front sight window with ONE thin horizontal strap + brass corner accents at top flange
    e.append(box("bem_fmid", (1.4, 7.75, 15.5), (14.6, 8.25, 16.0), "flange", uv_mode="full"))
    e.append(box("bem_fbr", (1.4, 14.55, 15.55), (14.6, 15.0, 16.0), "brass", uv_mode="full"))
    return e


def build_bucket_elevator_head():
    e = []
    # Slim lower corner posts & mating collar matching middle
    _be_corner_posts(e, 0.0, 10.6)
    _be_flange_collar(e, "beh_bot", 0.0, 1.0)
    # Side shaft bearings at (8, 8)
    _be_shaft_bearings(e, "beh")

    # Closed back panel curving up into the hood
    e.append(box("beh_back", (1.4, 1.0, 0.0), (14.6, 11.2, 0.65),
                 {"north": "panel", "south": "inner", "default": "frame"}, uv_mode="full"))
    # Slimmer side cheek skirt starting above the sprocket so the top turn stays readable
    e.append(box("beh_cheek_l", (0.0, 10.6, 0.8), (1.1, 13.6, 15.2), "hood", uv_mode="full"))
    e.append(box("beh_cheek_r", (14.9, 10.6, 0.8), (16.0, 13.6, 15.2), "hood", uv_mode="full"))
    # Open lower front under discharge spout (just a low guard lip!)
    e.append(box("beh_f_low", (1.4, 1.0, 15.4), (14.6, 3.2, 16.0), "panel", uv_mode="full"))
    # Open discharge spout mouth at front (+Z), items leave at (y~14.4, z=20)
    e.append(box("beh_sp_bed", (1.6, 6.2, 12.6), (14.4, 7.2, 16.0),
                 {"up": "inner", "down": "hood", "south": "brass", "default": "endp"},
                 rot=(8, 7.2, 12.6, "x", 22.5), uv_mode="full"))
    e.append(box("beh_sp_wl", (1.1, 5.5, 13.2), (2.0, 14.0, 16.0), "hood", uv_mode="full"))
    e.append(box("beh_sp_wr", (14.0, 5.5, 13.2), (14.9, 14.0, 16.0), "hood", uv_mode="full"))
    e.append(box("beh_sp_top", (1.1, 14.0, 14.4), (14.9, 14.8, 16.0), "brass", uv_mode="full"))
    e.append(box("beh_sp_bot", (1.1, 5.0, 15.2), (14.9, 5.8, 16.0), "brass", uv_mode="full"))

    # Closed rounded cap on top (strictly within [0, 16]!)
    e.append(box("beh_cap_top", (0.2, 15.25, 4.4), (15.8, 16.0, 11.6),
                 {"up": "hood", "down": "inner", "default": "flange"}, uv_mode="full"))
    e.append(box("beh_cap_b", (0.2, 14.1, 0.9), (15.8, 15.1, 5.2),
                 {"up": "hood", "down": "inner", "default": "flange"},
                 rot=(8, 14.9, 4.6, "x", -22.5), uv_mode="full"))
    e.append(box("beh_cap_f", (0.2, 14.1, 10.8), (15.8, 15.1, 15.1),
                 {"up": "hood", "down": "inner", "default": "flange"},
                 rot=(8, 14.9, 11.4, "x", 22.5), uv_mode="full"))
    e.append(box("beh_cap_cb", (0.2, 10.6, 0.0), (15.8, 14.4, 1.4), "hood", uv_mode="full"))
    e.append(box("beh_cap_cf", (0.2, 14.6, 14.6), (15.8, 15.1, 15.6), "hood", uv_mode="full"))
    e.append(box("beh_cap_rl", (0.0, 15.3, 4.6), (0.9, 16.0, 11.4), "brass", uv_mode="full"))
    e.append(box("beh_cap_rr", (15.1, 15.3, 4.6), (16.0, 16.0, 11.4), "brass", uv_mode="full"))
    e.append(box("beh_scap_l", (0.0, 12.2, 0.8), (1.1, 15.25, 15.2), "hood", uv_mode="full"))
    e.append(box("beh_scap_r", (14.9, 12.2, 0.8), (16.0, 15.25, 15.2), "hood", uv_mode="full"))
    return e


def build_bucket_elevator_bucket():
    """Rising-side bucket: pivot (8,8,8) sits on path (z=4). Mouth UP (+Y), chain on +Z side.
    EXACTLY 8 units of chain long (y=4..12) so successive buckets form an unbroken chain.
    Bright galvanised scoop with brass lip and LOW cut side cheeks so material carried at
    (8, 10, 7.5) is clearly visible from both the side AND front above!"""
    e = []
    # Twin unbroken vertical roller chains on +Z side (y=4..12 exactly!)
    for tag, x0, x1 in (("l", 3.5, 4.5), ("r", 11.5, 12.5)):
        e.append(box(f"bb_ch_{tag}", (x0, 4.0, 8.1), (x1, 12.0, 8.9), "chain",
                     uv_map={"north": (0, 0, 16, 16), "south": (0, 0, 16, 16),
                             "east": (0, 0, 6, 16), "west": (0, 0, 6, 16),
                             "up": (0, 0, 6, 6), "down": (0, 0, 6, 6)}))
        # Slim chain mounting lug gripping bucket back
        e.append(box(f"bb_lug_{tag}", (x0 - 0.1, 5.8, 7.6), (x1 + 0.1, 8.6, 8.1), "flange", uv_mode="full"))

    # Connecting cross-pin bar between twin chains (low so carried item sits cleanly in the open mouth)
    e.append(box("bb_pin_b", (4.5, 5.3, 8.2), (11.5, 5.85, 8.8), "gear", uv_mode="full"))
    e.append(box("bb_pin_t", (4.5, 10.6, 8.2), (11.5, 11.1, 8.8), "gear", uv_mode="full"))

    # Bright galvanised steel open-scoop bucket (x=3.0..13.0, y=5.3..9.8, z=4.7..8.1)
    # Back wall (on +Z side facing chain)
    e.append(box("bb_bk", (3.0, 5.3, 7.55), (13.0, 9.6, 8.1),
                 {"north": "bucket", "south": "bucket", "default": "bucket"}, uv_mode="full"))
    # Deep bottom scoop floor (slightly thicker for crisp silhouette against dark back panel)
    e.append(box("bb_bt", (3.0, 5.3, 5.25), (13.0, 6.1, 7.55),
                 {"up": "bucket", "down": "brass_r", "default": "bucket"}, uv_mode="full"))
    # Low-profile side cheeks (only y=6.1..8.0 so carried limestone at y=7.2..12.8 reads clearly from the side!)
    e.append(box("bb_sl", (3.0, 6.1, 5.05), (3.75, 8.0, 7.55), "bucket", uv_mode="full"))
    e.append(box("bb_sr", (12.25, 6.1, 5.05), (13.0, 8.0, 7.55), "bucket", uv_mode="full"))
    # Stepped rear ear tabs tying low side cheeks up to the back plate
    e.append(box("bb_sl_ear", (3.0, 8.0, 6.7), (3.75, 9.4, 7.55), "bucket", uv_mode="full"))
    e.append(box("bb_sr_ear", (12.25, 8.0, 6.7), (13.0, 9.4, 7.55), "bucket", uv_mode="full"))
    # Low sloped front lip (-Z side) flaring forward so top mouth is wide open and catches the light!
    e.append(box("bb_fr", (3.75, 6.0, 5.55), (12.25, 8.35, 6.15), "bucket",
                 rot=(8, 6.0, 5.85, "x", -22.5), uv_mode="full"))
    # Bold warm brass digging lip edge right across the front scoop mouth!
    e.append(box("bb_lip", (3.0, 7.85, 4.65), (13.0, 8.55, 5.35), "brass", uv_mode="full"))
    return e


def build_bucket_elevator_sprocket():
    """Twin toothed sprockets aligned with the twin chains at x=3.6..4.7 and 11.3..12.4,
    turning about X with pivot (8,8,8), outer tooth radius ~3.85."""
    e = []
    # Central steel hub sleeve wrapping the X shaft (r ~ 2.5)
    e.append(box("bs_hub_a", (3.4, 5.6, 5.6), (12.6, 10.4, 10.4), "gear", uv_mode="full"))
    e.append(box("bs_hub_b", (3.4, 5.6, 5.6), (12.6, 10.4, 10.4), "gear",
                 rot=(8, 8, 8, "x", 45), uv_mode="full"))
    # Twin sprocket wheel discs + 8 radial teeth meshing cleanly with chains!
    for tag, x0, x1 in (("l", 3.65, 4.65), ("r", 11.35, 12.35)):
        # Inner solid rim disc
        e += ring_segments_x(f"bs_rim_{tag}", x0, x1, 2.3, 3.2, 8.0, 8.0, "gear", "endp", "endp", n=8)
        # 8 chunky protruding sprocket teeth (r=3.0..3.95)
        for i in range(8):
            ang_deg = i * 45.0
            card = round(ang_deg / 90.0) * 90 % 360
            rem = ang_deg - card
            if rem > 180:
                rem -= 360
            if rem < -180:
                rem += 360
            # Highlight tooth 0 in brass so rotation reads cleanly from the side!
            ttex = "brass" if i == 0 else "tooth"
            if card == 0:
                f, t = (x0 + 0.08, 10.9, 7.35), (x1 - 0.08, 11.95, 8.65)
            elif card == 90:
                f, t = (x0 + 0.08, 7.35, 10.9), (x1 - 0.08, 8.65, 11.95)
            elif card == 180:
                f, t = (x0 + 0.08, 4.05, 7.35), (x1 - 0.08, 5.1, 8.65)
            else:
                f, t = (x0 + 0.08, 7.35, 4.05), (x1 - 0.08, 8.65, 5.1)
            rot = (8, 8, 8, "x", rem) if rem != 0 else None
            e.append(box(f"bs_t_{tag}_{i}", f, t, ttex, rot=rot, uv_mode="full"))
        # Brass collar ring on outer cheek
        cx0, cx1 = (x0 - 0.12, x0) if tag == "l" else (x1, x1 + 0.12)
        e.append(box(f"bs_col_{tag}", (cx0, 6.4, 6.4), (cx1, 9.6, 9.6), "brass_r", uv_mode="full"))
    return e


def build_bucket_elevator_item(boot_els, head_els, bucket_els, sprocket_els):
    # Compact stack: half-height boot + head with visible sprocket & two buckets!
    els = []
    els += _scale_translate_elements(boot_els, 1.0, 0.5, 1.0, 8, 0, 8, 8, 0, 8, "bt")
    els += _scale_translate_elements(head_els, 1.0, 0.5, 1.0, 8, 0, 8, 8, 8, 8, "hd")
    # Visible top sprocket & two buckets inside
    els += _scale_translate_elements(sprocket_els, 1.0, 0.85, 0.85, 8, 8, 8, 8, 12, 8, "sp")
    els += _scale_translate_elements(bucket_els, 0.9, 0.65, 0.9, 8, 8, 8, 8, 5.5, 4.2, "b1")
    # Upside-down bucket on front side
    b2 = _translate_elements(bucket_els, 0, 0, 0)
    els += _scale_translate_elements(b2, 0.9, 0.65, 0.9, 8, 8, 8, 8, 6.5, 11.4, "b2")
    return els


# ==============================================================================
# 3. VIBRATING SCREEN (all static models strictly in [0, 16])
# ==============================================================================

VS_TEX = {
    "frame": "chemicaladdon:block/heavy_frame_iron",
    "frame_top": "chemicaladdon:block/heavy_frame_top",
    "bearing": "chemicaladdon:block/bearing_block",
    "hood": "chemicaladdon:block/kiln_hood_steel",
    "inner": "chemicaladdon:block/acid_chimney_inner",
    "flange": "chemicaladdon:block/acid_flange_side",
    "flange_top": "chemicaladdon:block/acid_flange_top",
    "brass": "chemicaladdon:block/acid_brass_trim",
    "brass_r": "chemicaladdon:block/sprayer_brass",
    "endp": "chemicaladdon:block/mill_end_plate",
    "gear": "chemicaladdon:block/ring_gear_iron",
    "mesh": "chemicaladdon:block/screen_mesh",
    "spring": "chemicaladdon:block/screen_spring",
    "particle": "chemicaladdon:block/heavy_frame_iron",
}


def _vs_side_beams(e, prefix, split_for_bearing=False):
    """Static longitudinal side girders at x=0..1.8 and x=14.2..16, y=4.6..7.6, z=0..16.
    When split_for_bearing=True, leaves a clean pocket for the bearing block (z=5.2..10.8, y=5.2..10.8)
    so zero faces are coplanar with the pillow block."""
    for tag, x0, x1 in (("l", 0.0, 1.8), ("r", 14.2, 16.0)):
        if split_for_bearing:
            e.append(box(f"{prefix}_bmb_{tag}", (x0, 4.6, 0.0), (x1, 7.6, 5.2),
                         {"up": "frame_top", "default": "frame"}, uv_mode="full"))
            e.append(box(f"{prefix}_bmf_{tag}", (x0, 4.6, 10.8), (x1, 7.6, 16.0),
                         {"up": "frame_top", "default": "frame"}, uv_mode="full"))
            # Low rail continuously spanning beneath the pillow-block bearing
            e.append(box(f"{prefix}_bmu_{tag}", (x0, 4.6, 5.2), (x1, 5.2, 10.8), "frame", uv_mode="full"))
        else:
            e.append(box(f"{prefix}_bm_{tag}", (x0, 4.6, 0.0), (x1, 7.6, 16.0),
                         {"up": "frame_top", "default": "frame"}, uv_mode="full"))
        # Lower flange skirt ridge
        e.append(box(f"{prefix}_bf_{tag}", (x0, 4.0, 0.0), (x1, 4.6, 16.0), "flange", uv_mode="full"))


def _vs_leg_pair(e, prefix, z0, z1):
    for tag, x0, x1 in (("l", 0.0, 2.0), ("r", 14.0, 16.0)):
        e.append(box(f"{prefix}_leg_{tag}", (x0, 0.8, z0), (x1, 4.0, z1), "frame", uv_mode="full"))
        # Broad bolted footpad
        fx0, fx1 = (0.0, 2.4) if tag == "l" else (13.6, 16.0)
        e.append(box(f"{prefix}_fpd_{tag}", (fx0, 0.0, max(0.0, z0 - 0.5)), (fx1, 0.8, min(16.0, z1 + 0.5)),
                     "flange_top", uv_mode="full", cull_map={"down": "down"}))


def _vs_coil_springs(e, prefix, z_positions):
    """Chunky coil springs seated on side beams (y=7.6..9.6) directly beneath deck side-lugs (y>=10.4, clears 0.6 shake!)."""
    for i, zc in enumerate(z_positions):
        for tag, xc in (("l", 1.15), ("r", 14.85)):
            # Cast-iron lower spring cup
            e.append(box(f"{prefix}_scb_{tag}_{i}", (xc - 1.0, 7.4, zc - 1.0), (xc + 1.0, 7.85, zc + 1.0),
                         "endp", uv_mode="full"))
            # Coiled spring cylinder (slightly octagonal / stepped!)
            e.append(box(f"{prefix}_sp_{tag}_{i}", (xc - 0.78, 7.85, zc - 0.78), (xc + 0.78, 9.45, zc + 0.78),
                         "spring", uv_mode="full"))
            # Brass upper spring cap seat
            e.append(box(f"{prefix}_sct_{tag}_{i}", (xc - 0.95, 9.45, zc - 0.95), (xc + 0.95, 9.8, zc + 0.95),
                         "brass", uv_mode="full"))


def _vs_bearings(e, prefix):
    """Shaft runs along X at (y=8, z=8) in feed and outlet only.
    Inset 0.08 from block edge so Create's shaft end face never z-fights with the bearing face."""
    for tag, x0, x1 in (("l", 0.08, 1.9), ("r", 14.1, 15.92)):
        e.append(box(f"{prefix}_brg_{tag}", (x0, 5.2, 5.2), (x1, 10.8, 10.8),
                     {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
        # Brass oil cup on side/top (offset outward so it clears shaking deck at x=2.1..13.9!)
        ox0, ox1 = (0.3, 1.5) if tag == "l" else (14.5, 15.7)
        e.append(box(f"{prefix}_oil_{tag}", (ox0, 10.8, 7.4), (ox1, 11.7, 8.6), "brass_r", uv_mode="full"))


def build_vibrating_screen_feed():
    e = []
    _vs_side_beams(e, "vsf", split_for_bearing=True)
    _vs_leg_pair(e, "vsf", 0.5, 3.5)
    _vs_bearings(e, "vsf")
    # Coil springs fore and aft of the shaft bearing (z=2.2 and z=13.6)
    _vs_coil_springs(e, "vsf", (2.2, 13.6))

    # Back plate at z=0.3..1.2 (recessed behind flat 6x6 filter pad at z=0.0..0.3 — zero z-fighting!)
    e.append(box("vsf_back", (1.8, 1.4, 0.3), (14.2, 9.5, 1.2),
                 {"north": "hood", "south": "inner", "default": "frame"}, uv_mode="full"))
    # Flat 6x6 filter mount pad centered at (x=8, y=6, z=0)
    e.append(box("vsf_fpad", (5.0, 3.0, 0.0), (11.0, 9.0, 0.3),
                 {"north": "hood", "default": "frame"}, uv_mode="full"))
    # Raised brass bezel framing the flat 6x6 filter pad (strictly outside x=5..11, y=3..9!)
    e.append(box("vsf_fl_t", (4.35, 9.0, 0.0), (11.65, 9.55, 0.3), "brass", uv_mode="full"))
    e.append(box("vsf_fl_b", (4.35, 2.45, 0.0), (11.65, 3.0, 0.3), "brass", uv_mode="full"))
    e.append(box("vsf_fl_l", (4.35, 3.0, 0.0), (5.0, 9.0, 0.3), "brass", uv_mode="full"))
    e.append(box("vsf_fl_r", (11.0, 3.0, 0.0), (11.65, 9.0, 0.3), "brass", uv_mode="full"))
    # Lower rear cross-girder anchoring the two feed legs
    e.append(box("vsf_cross", (2.0, 1.2, 1.2), (14.0, 3.0, 3.2), "frame", uv_mode="full"))
    return e


def build_vibrating_screen_middle():
    e = []
    _vs_side_beams(e, "vsm", split_for_bearing=False)
    # Mid-span lightweight leg piers (keeps under-deck wide open so falling grains are super clear!)
    _vs_leg_pair(e, "vsm", 6.5, 9.5)
    # Pair of center coil springs carrying the middle of the deck
    _vs_coil_springs(e, "vsm", (8.0,))
    return e


def build_vibrating_screen_outlet():
    e = []
    _vs_side_beams(e, "vso", split_for_bearing=True)
    _vs_leg_pair(e, "vso", 12.5, 15.5)
    _vs_bearings(e, "vso")
    _vs_coil_springs(e, "vso", (2.4, 13.8))

    # Front cross-tie beam between legs (low so underside remains open!)
    e.append(box("vso_cross", (2.0, 1.4, 13.0), (14.0, 3.2, 15.2), "frame", uv_mode="full"))

    # Discharge lip / chute below the shaking deck (clears deck at y=10.4 - 0.6 = 9.8!)
    # Angles downward & outward to z=16.0 so oversize lumps tumble right onto the belt!
    e.append(box("vso_lip_bed", (2.2, 8.2, 10.6), (13.8, 9.1, 16.0),
                 {"up": "inner", "down": "hood", "south": "brass", "default": "endp"},
                 rot=(8, 9.1, 10.6, "x", 22.5), uv_mode="full"))
    # Lip side cheek guards
    e.append(box("vso_lip_wl", (1.8, 7.6, 11.4), (2.2, 9.6, 16.0), "hood", uv_mode="full"))
    e.append(box("vso_lip_wr", (13.8, 7.6, 11.4), (14.2, 9.6, 16.0), "hood", uv_mode="full"))
    # Brass front discharge rim trim sitting flush under the sloped bed edge
    e.append(box("vso_lip_br", (2.2, 6.0, 15.25), (13.8, 6.8, 16.0), "brass", uv_mode="full"))
    return e


def build_vibrating_screen_deck():
    """Shaking deck: same for ALL sections, repeats seamlessly along Z (0..16).
    Shakes +-0.6 in Y and Z. Nothing above y=15.3 (15.3 + 0.6 = 15.9 <= 16.0!).
    Wire mesh surface strictly at y=11.5!
    Must clear shaft (y=6..10, z=6..10) with 0.6 play -> stay above y=10.65 inside z=5.4..10.6!"""
    e = []
    # Side boards enclosing the deck (x=2.1..3.2 and 12.8..13.9; clears frame beams x=0..1.8 and 14.2..16!)
    for tag, x0, x1 in (("l", 2.1, 3.2), ("r", 12.8, 13.9)):
        e.append(box(f"vsd_side_{tag}", (x0, 10.7, 0.0), (x1, 14.6, 16.0),
                     {"west": "hood", "east": "hood", "up": "brass", "default": "frame"}, uv_mode="full"))
        # Brass top rail capping side boards (top y=15.2 -> max shake y=15.8!)
        e.append(box(f"vsd_rail_{tag}", (x0 - 0.1, 14.6, 0.0), (x1 + 0.1, 15.2, 16.0), "brass", uv_mode="full"))
        # Bottom flange resting just over coil springs (bottom y=10.4 -> clears spring top 9.8 by 0.6!)
        e.append(box(f"vsd_sft_{tag}", (x0 - 0.15, 10.4, 0.0), (x1 + 0.15, 10.7, 16.0), "flange", uv_mode="full"))

    # See-through woven wire mesh (cutout texture!) with surface EXACTLY at y=11.5!
    e.append(box("vsd_mesh", (3.2, 11.2, 0.0), (12.8, 11.5, 16.0),
                 "mesh", sides=("up", "down"),
                 uv_map={"up": (0, 0, 12, 16), "down": (0, 0, 12, 16)}))

    # Slender under-mesh longitudinal stiffener bars (above y=10.7 to clear shaft at y=10.6!)
    e.append(box("vsd_lbar_1", (6.0, 10.75, 0.0), (6.5, 11.2, 16.0), "frame", uv_mode="full"))
    e.append(box("vsd_lbar_2", (9.5, 10.75, 0.0), (10.0, 11.2, 16.0), "frame", uv_mode="full"))

    # Cross stiffener beams strictly OUTSIDE shaft danger zone (z=5.4..10.6)!
    for idx, (z0, z1) in enumerate(((1.4, 3.0), (13.0, 14.6))):
        e.append(box(f"vsd_xbar_{idx}", (3.2, 9.7, z0), (12.8, 11.2, z1), "endp", uv_mode="full"))
        # Eccentric weight cap strips hanging slightly proud on the side stiffeners
        e.append(box(f"vsd_wt_{idx}", (5.0, 9.2, z0 + 0.2), (11.0, 9.7, z1 - 0.2), "brass", uv_mode="full"))

    # Slim central cross-strap directly ABOVE the shaft zone (y=10.7..11.2 clears shaft y=10.6!)
    e.append(box("vsd_cbar", (3.2, 10.7, 7.3), (12.8, 11.2, 8.7), "flange", uv_mode="full"))
    return e


def build_vibrating_screen_item(feed_els, outlet_els, deck_els):
    els = []
    # Combine front half of outlet + rear half of feed + full deck for an unmistakable single-block icon!
    els += _scale_translate_elements(feed_els, 1.0, 1.0, 0.5, 8, 8, 0, 8, 8, 0, "fd")
    els += _scale_translate_elements(outlet_els, 1.0, 1.0, 0.5, 8, 8, 16, 8, 8, 16, "ol")
    # Deck intact
    els += [dict(el, name=el["name"] + "_dk") for el in deck_els]
    return els


# ==============================================================================
# 4. ROTARY DRUM VACUUM FILTER (3x3x3 body, FRAME space -16..32 each way)
# ==============================================================================

DF_TEX = {
    "frame": "chemicaladdon:block/heavy_frame_iron",
    "frame_top": "chemicaladdon:block/heavy_frame_top",
    "bearing": "chemicaladdon:block/bearing_block",
    "hood": "chemicaladdon:block/kiln_hood_steel",
    "inner": "chemicaladdon:block/acid_chimney_inner",
    "flange": "chemicaladdon:block/acid_flange_side",
    "flange_top": "chemicaladdon:block/acid_flange_top",
    "brass": "chemicaladdon:block/acid_brass_trim",
    "brass_r": "chemicaladdon:block/sprayer_brass",
    "copper": "chemicaladdon:block/sprayer_pipe_copper",
    "endp": "chemicaladdon:block/mill_end_plate",
    "gear": "chemicaladdon:block/ring_gear_iron",
    "tooth": "chemicaladdon:block/ring_gear_tooth",
    "roller": "chemicaladdon:block/drum_roller_face",
    "roller_side": "chemicaladdon:block/drum_roller_side",
    "cloth": "chemicaladdon:block/filter_cloth",
    "cloth_seam": "chemicaladdon:block/filter_cloth_seam",
    "cake": "chemicaladdon:block/filter_cake",
    "flg_slurry": "chemicaladdon:block/filter_flange_slurry",
    "flg_water": "chemicaladdon:block/filter_flange_water",
    "flg_filtrate": "chemicaladdon:block/filter_flange_filtrate",
    "particle": "chemicaladdon:block/heavy_frame_iron",
}


def build_drum_filter_frame():
    """Static 3x3x3 frame (x,y,z in -16..32). Drum axis (y=8, z=12); shaft axis (y=8, z=-8).
    Widely open above the trough so the cloth drum, white cake, sprays and blade are the showpiece."""
    e = []
    # --- Heavy foundation bedplate standing on y=-16 ---
    e.append(box("df_base_l", (-16.0, -16.0, -16.0), (-9.2, -13.6, 32.0),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    e.append(box("df_base_r", (25.2, -16.0, -16.0), (32.0, -13.6, 32.0),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    e.append(box("df_base_b", (-9.2, -16.0, -16.0), (25.2, -13.6, -6.4),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    e.append(box("df_base_f", (-9.2, -16.0, 30.2), (25.2, -13.6, 32.0),
                 {"up": "frame_top", "default": "frame"}, uv_mode="full"))
    # Sub-trough floor plate keeping slurry bottom (y=-13) completely enclosed
    e.append(box("df_vat_floor", (-9.5, -16.0, -6.5), (25.5, -13.5, 30.3),
                 {"up": "inner", "default": "frame"}, uv_mode="full"))
    # Corner anchor bolt pads
    for idx, (px, pz) in enumerate(((-15.5, -15.5), (-15.5, 27.5), (27.5, -15.5), (27.5, 27.5))):
        e.append(box(f"df_pad_{idx}", (px, -13.6, pz), (px + 4.0, -12.9, pz + 4.0), "flange_top", uv_mode="full"))

    # --- Semicircular steel slurry trough (x=-9.5..25.5, inner radius >= 18.5 around (y=8, z=12)) ---
    cy, cz = 8.0, 12.0
    r_in, r_out = 18.6, 20.0
    half_chord = r_out * math.tan(math.pi / 16) + 0.08
    # 7 lower arc segments from 112.5 deg (front +Z) through 180 deg (bottom) to 247.5 deg (back -Z)
    for idx, ang_deg in enumerate((112.5, 135.0, 157.5, 180.0, 202.5, 225.0, 247.5)):
        card = round(ang_deg / 90.0) * 90 % 360
        rem = ang_deg - card
        stagger = 0.02 if idx % 2 == 1 else 0.0
        tx0, tx1 = -9.5 + stagger, 25.5 - stagger
        if card == 90:  # front (+Z)
            f, t = (tx0, cy - half_chord, cz + r_in), (tx1, cy + half_chord, cz + r_out)
            tex = {"south": "hood", "north": "inner", "default": "frame"}
        elif card == 180:  # bottom (-Y)
            f, t = (tx0, cy - r_out, cz - half_chord), (tx1, cy - r_in, cz + half_chord)
            tex = {"down": "hood", "up": "inner", "default": "frame"}
        else:  # back (-Z)
            f, t = (tx0, cy - half_chord, cz - r_out), (tx1, cy + half_chord, cz - r_in)
            tex = {"north": "hood", "south": "inner", "default": "frame"}
        rot = (8, cy, cz, "x", rem) if rem != 0 else None
        e.append(box(f"df_vat_arc_{idx}", f, t, tex, rot=rot, uv_mode="full"))

    # Full-height front/back trough enclosure walls (y=-13.6..2.6) so code-drawn rectangular slurry
    # box (x=-9..25, y=-13..2, z=-6..30) never pokes out through the curved lower arc!
    e.append(box("df_vat_bk", (-9.5, -13.6, -7.8), (25.5, 2.6, -6.1),
                 {"north": "hood", "south": "inner", "up": "flange_top", "default": "frame"}, uv_mode="full"))
    e.append(box("df_vat_fr", (-9.5, -13.6, 30.1), (25.5, 2.6, 31.6),
                 {"south": "hood", "north": "inner", "up": "flange_top", "default": "frame"}, uv_mode="full"))
    # Brass rim trim along top of back trough wall
    e.append(box("df_vat_br_b", (-9.2, 2.2, -7.9), (25.2, 2.8, -7.1), "brass", uv_mode="full"))

    # Watertight trough end walls enclosing left (x=-10.6..-9.0) & right (x=25.0..26.6)
    e.append(box("df_vat_wl", (-10.6, -13.6, -7.6), (-9.1, 2.7, 31.4),
                 {"west": "hood", "east": "inner", "up": "flange_top", "default": "frame"}, uv_mode="full"))
    e.append(box("df_vat_wr", (25.1, -13.6, -7.6), (26.6, 2.7, 31.4),
                 {"east": "hood", "west": "inner", "up": "flange_top", "default": "frame"}, uv_mode="full"))

    # Saddle cradle bolsters supporting trough belly down to bedplate
    for idx, sx in enumerate((-4.0, 7.0, 18.0)):
        e.append(box(f"df_cradle_{idx}", (sx, -13.5, -2.0), (sx + 2.2, -11.4, 26.0), "endp", uv_mode="full"))
        e.append(box(f"df_srib_b_{idx}", (sx + 0.1, -13.5, -6.5), (sx + 2.1, -2.0, -4.8), "flange", uv_mode="full"))
        e.append(box(f"df_srib_f_{idx}", (sx + 0.1, -13.5, 28.8), (sx + 2.1, -2.0, 30.2), "flange", uv_mode="full"))

    # --- Heavy end frames & bearings ---
    # LEFT SIDE: keep x=-14.2..-10.8 WIDE OPEN so the ring gear & meshing pinion are 100% visible!
    # Left drum bearing pedestal strictly inside ring gear (x=-10.7..-8.4)
    e.append(box("df_ped_dl", (-10.7, 2.7, 7.2), (-8.4, 4.6, 16.8), "frame", uv_mode="full"))
    e.append(box("df_brg_dl", (-10.7, 4.6, 8.2), (-8.4, 11.4, 15.8),
                 {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
    e.append(box("df_oil_dl", (-10.1, 11.4, 11.3), (-8.9, 12.6, 12.7), "brass_r", uv_mode="full"))

    # Left outer drive shaft bearing pedestal (x=-15.92..-14.2, inset 0.08 so shaft exits cleanly!)
    e.append(box("df_ped_sl", (-15.9, -13.6, -12.0), (-14.2, 4.9, -4.0), "frame", uv_mode="full"))
    e.append(box("df_brg_sl", (-15.92, 4.9, -11.1), (-14.2, 11.1, -4.9),
                 {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
    e.append(box("df_oil_sl", (-15.5, 11.1, -8.6), (-14.5, 12.2, -7.4), "brass_r", uv_mode="full"))
    # Low rear stiffener foot along left outer side clear of ring gear (z=16..31)
    e.append(box("df_lfoot_f", (-15.6, -13.6, 26.8), (-10.6, 2.7, 30.8), "frame", uv_mode="full"))

    # RIGHT SIDE: beefy drum pedestal (x=25.3..29.6) + rear drive shaft pedestal (x=26.6..31.9)
    e.append(box("df_ped_dr", (25.3, 2.7, 6.2), (29.6, 4.4, 17.8), "frame", uv_mode="full"))
    e.append(box("df_ped_dr_leg", (26.6, -13.6, 7.2), (30.8, 2.7, 16.8), "frame", uv_mode="full"))
    e.append(box("df_brg_dr", (25.3, 4.4, 8.2), (29.2, 11.6, 15.8),
                 {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
    e.append(box("df_oil_dr", (26.6, 11.6, 11.3), (27.8, 12.8, 12.7), "brass_r", uv_mode="full"))
    # Right outer drive shaft bearing pedestal (x=27.0..31.92, inset 0.08 from x=32!)
    e.append(box("df_ped_sr", (27.0, -13.6, -12.0), (31.8, 4.9, -4.0), "frame", uv_mode="full"))
    e.append(box("df_brg_sr", (27.0, 4.9, -11.1), (31.92, 11.1, -4.9),
                 {"west": "bearing", "east": "bearing", "default": "endp"}, uv_mode="full"))
    e.append(box("df_oil_sr", (29.0, 11.1, -8.6), (30.2, 12.2, -7.4), "brass_r", uv_mode="full"))
    # Diagonal strut tying front right leg cleanly to right end wall
    e.append(box("df_rfoot_f", (26.6, -13.6, 26.8), (31.4, 2.7, 30.8), "frame", uv_mode="full"))

    # --- Slender side stanchions + two rear-upper spray pipes with brass nozzles ---
    # Left & right stanchion posts at z=-0.5..0.8 rising cleanly to y=27.4 (never hides the drum!)
    for tag, x0, x1 in (("l", -10.5, -9.3), ("r", 25.3, 26.5)):
        e.append(box(f"df_st_{tag}", (x0, 2.7, -0.8), (x1, 27.6, 0.8), "frame", uv_mode="full"))
        e.append(box(f"df_st_arm_{tag}", (x0 + 0.1, 26.3, 0.8), (x1 - 0.1, 27.6, 7.0), "flange", uv_mode="full"))

    # Upper spray pipe along X at (y=27, z=6)
    e.append(box("df_sp_hi", (-9.4, 26.15, 5.15), (25.4, 27.85, 6.85), "copper", uv_mode="full"))
    # Rear spray pipe along X at (y=25, z=0)
    e.append(box("df_sp_lo", (-9.4, 24.15, -0.85), (25.4, 25.85, 0.85), "copper", uv_mode="full"))
    # Brass collar bands + 6 angled downward nozzles along each spray pipe
    for i, nx in enumerate((-5.0, 0.2, 5.4, 10.6, 15.8, 21.0)):
        # Upper nozzles aimed steeply down onto top cake
        e.append(box(f"df_nzh_{i}", (nx - 0.45, 24.5, 5.7), (nx + 0.45, 26.15, 6.6), "brass_r",
                     rot=(nx, 26.15, 6.0, "x", 22.5), uv_mode="full"))
        # Lower rear nozzles aimed slightly forward onto rising cake
        e.append(box(f"df_nzl_{i}", (nx - 0.45, 22.7, -0.3), (nx + 0.45, 24.15, 0.6), "brass_r",
                     rot=(nx, 24.15, 0.0, "x", 45), uv_mode="full"))
    # Connecting pipe bridge between rear & upper spray headers on right side
    e.append(box("df_sp_link", (24.4, 24.3, 0.85), (25.6, 26.15, 5.15), "copper", uv_mode="full"))
    # Copper wash-water riser shifted cleanly behind filtrate pipe (z=-14.6..-13.2)
    e.append(box("df_wpipe_v", (24.0, 7.2, -14.6), (25.4, 25.6, -13.2), "copper", uv_mode="full"))
    e.append(box("df_wpipe_t", (24.0, 24.2, -13.2), (25.4, 25.6, -0.85), "copper", uv_mode="full"))
    e.append(box("df_wpipe_b", (8.0, 7.2, -14.6), (24.0, 8.6, -13.2), "copper", uv_mode="full"))
    e.append(box("df_wpipe_s", (7.15, 7.15, -14.8), (8.85, 8.85, -13.2), "copper", uv_mode="full"))

    # --- Front tilted scraper blade + full-width sloped discharge chute ---
    # Scraper blade edge touches front of drum around (y=7.0, z=28.8), x=-7.8..23.8
    e.append(box("df_blade", (-7.8, 6.2, 28.05), (23.8, 7.1, 30.2),
                 {"north": "roller", "south": "endp", "default": "roller"},
                 rot=(8, 6.8, 29.0, "x", 22.5), uv_mode="full"))
    # Riveted blade holder bar & brass clamp strip
    e.append(box("df_bhold", (-9.4, 6.5, 29.9), (25.4, 8.0, 31.3), "frame", uv_mode="full"))
    e.append(box("df_bclamp", (-7.8, 7.0, 29.6), (23.8, 7.6, 30.0), "brass", uv_mode="full"))
    # Blade mount ears tying blade holder solidly onto left/right front pilasters
    e.append(box("df_bear_l", (-10.6, 2.7, 28.2), (-9.0, 8.2, 31.4), "endp", uv_mode="full"))
    e.append(box("df_bear_r", (25.0, 2.7, 28.2), (26.6, 8.2, 31.4), "endp", uv_mode="full"))

    # Full-width sloped discharge chute underneath the blade (y=5.4 -> 2.0 at z=32.0!)
    e.append(box("df_ch_bed", (-7.8, 4.1, 27.6), (23.8, 5.2, 32.0),
                 {"up": "inner", "down": "hood", "south": "brass", "default": "endp"},
                 rot=(8, 5.2, 27.6, "x", 22.5), uv_mode="full"))
    # Chute side cheek plates
    e.append(box("df_ch_wl", (-8.8, 2.4, 28.0), (-7.8, 6.6, 32.0), "hood", uv_mode="full"))
    e.append(box("df_ch_wr", (23.8, 2.4, 28.0), (24.8, 6.6, 32.0), "hood", uv_mode="full"))
    # Brass front discharge lip trim
    e.append(box("df_ch_lip", (-7.8, 2.6, 31.2), (23.8, 3.35, 32.0), "brass", uv_mode="full"))

    # --- Three color-coded pipe flanges at back (z=-16), middle of each block at y=8 ---
    flanges = (
        ("slurry", -8.0, "flg_slurry", "frame"),
        ("water", 8.0, "flg_water", "copper"),
        ("filtrate", 24.0, "flg_filtrate", "endp"),
    )
    for tag, fx, ftex, ptex in flanges:
        # Bolted face flange flush on back edge z=-16..-14.8
        e.append(box(f"df_flg_{tag}", (fx - 3.6, 4.4, -16.0), (fx + 3.6, 11.6, -14.8),
                     {"north": ftex, "south": "flange", "default": "flange"}, uv_mode="full"))
        # Connecting stub pipe running forward into trough / manifold
        if tag == "slurry":
            e.append(box("df_spipe_in", (fx - 1.5, 6.5, -14.8), (fx + 1.5, 9.5, -7.8), ptex, uv_mode="full"))
            e.append(box("df_spipe_dn", (fx - 1.5, 0.5, -8.8), (fx + 1.5, 9.5, -6.4), ptex, uv_mode="full"))
        elif tag == "filtrate":
            e.append(box("df_fpipe_in", (fx - 1.5, 6.5, -14.8), (fx + 1.5, 9.5, -11.0), ptex, uv_mode="full"))
            e.append(box("df_fpipe_dn", (fx - 1.5, -13.6, -12.8), (fx + 1.5, 9.5, -10.8), ptex, uv_mode="full"))
            e.append(box("df_fpipe_br", (fx - 1.7, 2.0, -13.0), (fx + 1.7, 2.9, -10.6), "brass", uv_mode="full"))

    # Structural flange manifold rack anchoring all 3 back flanges firmly to the rear bedplate
    e.append(box("df_flg_rack", (-11.6, 7.0, -14.8), (27.6, 9.0, -14.0), "flange", uv_mode="full"))
    e.append(box("df_flg_leg_l", (-11.4, -13.6, -15.4), (-9.8, 4.4, -14.2), "frame", uv_mode="full"))
    e.append(box("df_flg_leg_r", (25.8, -13.6, -15.4), (27.4, 4.4, -14.2), "frame", uv_mode="full"))
    e.append(box("df_flg_leg_c", (7.2, -13.6, -15.4), (8.8, 4.4, -14.2), "frame", uv_mode="full"))
    return e


def build_drum_filter_drum():
    """16-sided cloth-covered drum turning about X, pivot (8,8,8), radius 16, x=-8..24.
    Ring gear at x=-14..-11 (radius 16, teeth to 16.8)."""
    e = []
    cy, cz = 8.0, 8.0
    n = 16
    r_in, r_out = 14.8, 16.0
    half_chord = r_out * math.tan(math.pi / n) + 0.04
    for i in range(n):
        ang_deg = i * (360.0 / n)
        card = round(ang_deg / 90.0) * 90 % 360
        rem = ang_deg - card
        if rem > 180:
            rem -= 360
        if rem < -180:
            rem += 360
        # Put darker stitched brass-studded seam panels every 4th panel so rotation is unmistakable!
        stex = "cloth_seam" if (i % 4 == 0) else "cloth"
        sx0 = -8.0 + (0.025 if i % 2 == 1 else 0.0)
        sx1 = 24.0 - (0.025 if i % 2 == 1 else 0.0)
        if card == 0:
            f, t = (sx0, cy + r_in, cz - half_chord), (sx1, cy + r_out, cz + half_chord)
            tex = {"up": stex, "down": "inner", "east": "endp", "west": "endp"}
            rm = {}
        elif card == 90:
            f, t = (sx0, cy - half_chord, cz + r_in), (sx1, cy + half_chord, cz + r_out)
            tex = {"south": stex, "north": "inner", "east": "endp", "west": "endp"}
            rm = {}
        elif card == 180:
            f, t = (sx0, cy - r_out, cz - half_chord), (sx1, cy - r_in, cz + half_chord)
            tex = {"down": stex, "up": "inner", "east": "endp", "west": "endp"}
            rm = {}
        else:
            f, t = (sx0, cy - half_chord, cz - r_out), (sx1, cy + half_chord, cz - r_in)
            tex = {"north": stex, "south": "inner", "east": "endp", "west": "endp"}
            rm = {}
        rot = (8, cy, cz, "x", rem) if rem != 0 else None
        e.append(box(f"dfd_sh_{i}", f, t, tex, rot=rot, uv_mode="full", rot_map=rm))

    # 4 crisp brass division-bar ribs running the length of the drum (just barely proud to catch light)
    for tag, f, t, rot in (
        ("t", (-7.9, 23.85, 7.65), (23.9, 24.18, 8.35), None),
        ("b", (-7.9, -8.18, 7.65), (23.9, -7.85, 8.35), None),
        ("f", (-7.9, 7.65, 23.85), (23.9, 8.35, 24.18), None),
        ("k", (-7.9, 7.65, -8.18), (23.9, 8.35, -7.85), None),
    ):
        e.append(box(f"dfd_rib_{tag}", f, t, "brass", rot=rot, uv_mode="full"))

    # Recessed end discs + radial cast-iron spoke webs + axle stubs
    for tag, x0, x1 in (("l", -7.8, -6.6), ("r", 22.6, 23.8)):
        # 8 radial spokes (staggered in X so crossing hub never z-fights!)
        e.append(box(f"dfd_spk_a_{tag}", (x0 + 0.1, -6.8, 6.7), (x1 - 0.1, 22.8, 9.3), "endp", uv_mode="full"))
        e.append(box(f"dfd_spk_b_{tag}", (x0 + 0.15, 6.7, -6.8), (x1 - 0.15, 9.3, 22.8), "endp", uv_mode="full"))
        e.append(box(f"dfd_spk_c_{tag}", (x0 + 0.2, -6.6, 7.0), (x1 - 0.2, 22.6, 9.0), "gear",
                     rot=(8, 8, 8, "x", 45), uv_mode="full"))
        e.append(box(f"dfd_spk_d_{tag}", (x0 + 0.25, 7.0, -6.6), (x1 - 0.25, 9.0, 22.6), "gear",
                     rot=(8, 8, 8, "x", 45), uv_mode="full"))
        # Solid inner web plate (inset cleanly inside spokes)
        wx0, wx1 = (x0 + 0.35, x1 - 0.35)
        e.append(box(f"dfd_web_{tag}", (wx0, -2.5, -2.5), (wx1, 18.5, 18.5), "gear", uv_mode="full"))
        e.append(box(f"dfd_web2_{tag}", (wx0 + 0.05, -2.5, -2.5), (wx1 - 0.05, 18.5, 18.5), "gear",
                     rot=(8, 8, 8, "x", 45), uv_mode="full"))
        # Central brass hub ring
        hx0, hx1 = (x0 - 0.2, x0 + 0.3) if tag == "l" else (x1 - 0.3, x1 + 0.2)
        e.append(box(f"dfd_hub_{tag}", (hx0, 4.4, 4.4), (hx1, 11.6, 11.6), "brass", uv_mode="full"))

    # Axle stubs running cleanly through bearings on both sides
    e.append(box("dfd_ax_l", (-11.6, 5.6, 5.6), (-7.8, 10.4, 10.4), "roller", uv_mode="full"))
    e.append(box("dfd_ax_r", (23.8, 5.6, 5.6), (26.6, 10.4, 10.4), "roller", uv_mode="full"))

    # --- Ring gear at x=-14..-11 (radius 16.0, 16 teeth out to 16.8!) ---
    e += ring_segments_x("dfd_rg", -14.0, -11.0, 14.3, 16.0, 8.0, 8.0, "gear", "endp", "gear", n=16, stagger_x=0.03)
    # 4 heavy web spokes connecting ring gear down to the left axle stub
    e.append(box("dfd_rg_sp1", (-13.3, -6.4, 6.7), (-11.7, 22.4, 9.3), "endp", uv_mode="full"))
    e.append(box("dfd_rg_sp2", (-13.2, 6.7, -6.4), (-11.8, 9.3, 22.4), "endp", uv_mode="full"))
    # Central hub on ring gear with radial bolt cap detail
    e.append(box("dfd_rg_hub", (-14.1, 4.8, 4.8), (-10.9, 11.2, 11.2),
                 {"west": "roller_side", "east": "gear", "default": "gear"}, uv_mode="full"))
    # 16 radial teeth (r=15.8..16.8) meshing with pinion at center distance 20!
    for i in range(16):
        ang_deg = i * 22.5
        card = round(ang_deg / 90.0) * 90 % 360
        rem = ang_deg - card
        if rem > 180:
            rem -= 360
        if rem < -180:
            rem += 360
        ttex = "brass" if i == 0 else "tooth"
        if card == 0:
            f, t = (-13.9, 15.8 + 8.0, 6.85), (-11.1, 16.8 + 8.0, 9.15)
        elif card == 90:
            f, t = (-13.9, 6.85, 15.8 + 8.0), (-11.1, 9.15, 16.8 + 8.0)
        elif card == 180:
            f, t = (-13.9, 8.0 - 16.8, 6.85), (-11.1, 8.0 - 15.8, 9.15)
        else:
            f, t = (-13.9, 6.85, 8.0 - 16.8), (-11.1, 9.15, 8.0 - 15.8)
        rot = (8, 8, 8, "x", rem) if rem != 0 else None
        e.append(box(f"dfd_rg_t_{i}", f, t, ttex, rot=rot, uv_mode="full"))
    return e


def build_drum_filter_cake():
    """Single 22.5-degree crystalline cake strip on top of drum: x=-7..23, y=24..25.2, z=8+-3.4.
    Nearly white texture so renderer's .color(cakeColor) tints accurately; 16 strips close cleanly."""
    e = []
    # Main continuous base strip (z=4.6..11.4 overlaps neighbors by ~0.22 for zero gaps!)
    e.append(box("dfc_base", (-7.0, 23.9, 4.6), (23.0, 24.85, 11.4), "cake", uv_mode="full"))
    # Lumpy crystalline relief patches (+0.3..0.8 above base, slightly inset in Z to avoid coplanar flicker)
    patches = (
        (-6.2, 2.0, 5.2, 9.4, 25.35),
        (-1.5, 8.5, 6.8, 10.9, 25.55),
        (4.0, 12.0, 4.9, 7.6, 25.25),
        (9.5, 17.5, 6.2, 10.6, 25.60),
        (14.5, 22.4, 5.0, 8.4, 25.30),
        (19.0, 22.8, 8.2, 11.0, 25.45),
    )
    for idx, (x0, x1, z0, z1, y1) in enumerate(patches):
        e.append(box(f"dfc_lump_{idx}", (x0, 24.85, z0), (x1, y1, z1), "cake", uv_mode="full"))
    return e


def build_drum_filter_pinion():
    """Pinion of radius 4 at x=-14..-11 meshing with ring gear (20 apart), plus 4x4 shaft x=-16..32."""
    e = []
    # Full 4x4 drive shaft along X inside the machine
    e.append(box("dfp_shaft", (-16.0, 6.0, 6.0), (32.0, 10.0, 10.0), "roller", uv_mode="full"))
    # Pinion hub disc (x=-14..-11, r=3.2)
    e.append(box("dfp_hub_a", (-14.0, 4.9, 4.9), (-11.0, 11.1, 11.1), "gear", uv_mode="full"))
    e.append(box("dfp_hub_b", (-13.9, 4.9, 4.9), (-11.1, 11.1, 11.1), "gear",
                 rot=(8, 8, 8, "x", 45), uv_mode="full"))
    # Brass collar ring flanking the pinion
    e.append(box("dfp_col", (-11.0, 5.4, 5.4), (-10.4, 10.6, 10.6), "brass", uv_mode="full"))
    # 8 radial teeth (r=3.0..4.25) meshing cleanly with ring gear teeth
    for i in range(8):
        ang_deg = i * 45.0
        card = round(ang_deg / 90.0) * 90 % 360
        rem = ang_deg - card
        if rem > 180:
            rem -= 360
        if rem < -180:
            rem += 360
        ttex = "brass" if i == 0 else "tooth"
        if card == 0:
            f, t = (-13.9, 10.9, 7.15), (-11.1, 12.25, 8.85)
        elif card == 90:
            f, t = (-13.9, 7.15, 10.9), (-11.1, 8.85, 12.25)
        elif card == 180:
            f, t = (-13.9, 3.75, 7.15), (-11.1, 5.1, 8.85)
        else:
            f, t = (-13.9, 7.15, 3.75), (-11.1, 8.85, 5.1)
        rot = (8, 8, 8, "x", rem) if rem != 0 else None
        e.append(box(f"dfp_t_{i}", f, t, ttex, rot=rot, uv_mode="full"))
    return e


def build_drum_filter_item(frame_els, drum_els, pinion_els, cake_els):
    # Assemble full machine in FRAME coords (drum at z=12 -> +4 in Z from (8,8,8); pinion at z=-8 -> -16)
    s = 1.0 / 3.0
    els = []
    els += _scale_translate_elements(frame_els, s, s, s, 8, 8, 8, 8, 8, 8, "fr")
    drum_pos = _translate_elements(drum_els, 0, 0, 4)
    els += _scale_translate_elements(drum_pos, s, s, s, 8, 8, 8, 8, 8, 8, "dr")
    pinion_pos = _translate_elements(pinion_els, 0, 0, -16)
    els += _scale_translate_elements(pinion_pos, s, s, s, 8, 8, 8, 8, 8, 8, "pn")
    # Add a white cake cap strip across top of drum so inventory icon immediately reads as a drum filter!
    cake_base = [el for el in cake_els if el["name"] == "dfc_base"]
    for ang in (-45, -22.5, 0, 22.5, 45):
        c_rot = []
        for el in cake_base:
            ne = dict(el)
            ne["name"] = f"dfc_{int(ang)}"
            ne["rotation"] = {"origin": [8, 8, 8], "axis": "x", "angle": ang}
            c_rot.append(ne)
        c_pos = _translate_elements(c_rot, 0, 0, 4)
        els += _scale_translate_elements(c_pos, s, s, s, 8, 8, 8, 8, 8, 8, f"ck{int(ang)}")
    return els


# ==============================================================================
# 5. MULTIPLE HEARTH ROASTER (Herreshoff Pyrite Furnace, 3x3 wide, 4 storeys high)
# ==============================================================================

HR_TEX_BASE = {
    "brick": "chemicaladdon:block/roaster_brick",
    "frame": "chemicaladdon:block/heavy_frame_iron",
    "frame_top": "chemicaladdon:block/heavy_frame_top",
    "hood": "chemicaladdon:block/kiln_hood_steel",
    "inner": "chemicaladdon:block/acid_chimney_inner",
    "flange": "chemicaladdon:block/acid_flange_side",
    "flange_top": "chemicaladdon:block/acid_flange_top",
    "brass": "chemicaladdon:block/acid_brass_trim",
    "brass_r": "chemicaladdon:block/sprayer_brass",
    "bearing": "chemicaladdon:block/bearing_block",
    "endp": "chemicaladdon:block/mill_end_plate",
    "gear": "chemicaladdon:block/ring_gear_iron",
    "port_face": "chemicaladdon:block/pipe_flange_face",
    "bed": "chemicaladdon:block/roaster_bed_cold",
    "embers": "chemicaladdon:block/roaster_bed_embers",
    "grate": "chemicaladdon:block/roaster_grate",
    "particle": "chemicaladdon:block/roaster_brick",
}
HR_TEX = {
    **HR_TEX_BASE,
    "glass": "chemicaladdon:block/roaster_glass",
    "peephole": "chemicaladdon:block/roaster_peephole",
    "door": "chemicaladdon:block/roaster_door",
    "particle": "chemicaladdon:block/roaster_brick",
}


def _hr_oct_floor(e, prefix, y0, y1, tex_top, tex_bot, grated_center=False):
    """Regular octagonal masonry floor slab (flat faces facing all 4 cardinal archways & 4 diagonals)."""
    if grated_center:
        # Leave central 16x16 (x=0..16, z=0..16) open with a cutout cast-iron burner grate!
        e.append(box(f"{prefix}_fl_n", (-14.0, y0, -14.0), (30.0, y1, 0.0),
                     {"up": tex_top, "down": tex_bot, "default": "brick"}, uv_mode="full"))
        e.append(box(f"{prefix}_fl_s", (-14.0, y0, 16.0), (30.0, y1, 30.0),
                     {"up": tex_top, "down": tex_bot, "default": "brick"}, uv_mode="full"))
        e.append(box(f"{prefix}_fl_w", (-14.0, y0, 0.0), (0.0, y1, 16.0),
                     {"up": tex_top, "down": tex_bot, "default": "brick"}, uv_mode="full"))
        e.append(box(f"{prefix}_fl_e", (16.0, y0, 0.0), (30.0, y1, 16.0),
                     {"up": tex_top, "down": tex_bot, "default": "brick"}, uv_mode="full"))
        e.append(box(f"{prefix}_grate", (0.0, y0 + 0.5, 0.0), (16.0, y1 - 0.15, 16.0),
                     "grate", sides=("up", "down"), uv_mode="full"))
    else:
        # Regular octagon (apothem 22.0, corner width 18.2) matching inner masonry shell cleanly
        e.append(box(f"{prefix}_fl_a", (-14.0, y0, -1.1), (30.0, y1, 17.1),
                     {"up": tex_top, "down": tex_bot, "default": "brick"}, uv_mode="full"))
        e.append(box(f"{prefix}_fl_b", (-1.1, y0 + 0.02, -14.0), (17.1, y1 - 0.02, 30.0),
                     {"up": tex_top, "down": tex_bot, "default": "brick"}, uv_mode="full"))
        e.append(box(f"{prefix}_fl_c", (-14.0, y0 + 0.04, -1.1), (30.0, y1 - 0.04, 17.1),
                     {"up": tex_top, "down": tex_bot, "default": "brick"},
                     rot=(8, 8, 8, "y", 45), uv_mode="full"))
        e.append(box(f"{prefix}_fl_d", (-1.1, y0 + 0.06, -14.0), (17.1, y1 - 0.06, 30.0),
                     {"up": tex_top, "down": tex_bot, "default": "brick"},
                     rot=(8, 8, 8, "y", 45), uv_mode="full"))


def _hr_glass_window_z(e, prefix, tag, z_center, y_bot=3.8, y_top=12.6):
    """Recessed 3-bay heat-resistant cutout observation glass in a riveted iron frame
    spanning the front/back brick arch opening (x=-2..18, y=y_bot..y_top).
    Pane thickness 0.3 with BOTH north & south faces visible; mullions sit outside central shaft (5.4..10.6)."""
    fz0, fz1 = z_center - 0.25, z_center + 0.25
    pz0, pz1 = z_center - 0.13, z_center + 0.13
    # Outer riveted iron glazing frame (tucked inside jambs/sill/lintel, clear of corbel faces)
    e.append(box(f"{prefix}_gf_b_{tag}", (-1.92, y_bot - 0.04, fz0), (17.92, y_bot + 0.65, fz1), "frame", uv_mode="full"))
    e.append(box(f"{prefix}_gf_t_{tag}", (-1.92, y_top - 0.65, fz0), (17.92, y_top + 0.04, fz1), "frame", uv_mode="full"))
    e.append(box(f"{prefix}_gf_l_{tag}", (-1.92, y_bot + 0.65, fz0), (-1.15, y_top - 0.65, fz1), "frame", uv_mode="full"))
    e.append(box(f"{prefix}_gf_r_{tag}", (17.15, y_bot + 0.65, fz0), (17.92, y_top - 0.65, fz1), "frame", uv_mode="full"))
    # Two slim vertical iron mullions flanking the central shaft (5.4..10.6 stays wide open!)
    e.append(box(f"{prefix}_gf_m1_{tag}", (4.4, y_bot + 0.65, fz0), (4.9, y_top - 0.65, fz1), "frame", uv_mode="full"))
    e.append(box(f"{prefix}_gf_m2_{tag}", (11.1, y_bot + 0.65, fz0), (11.6, y_top - 0.65, fz1), "frame", uv_mode="full"))
    # 3 near-square cutout glass panes (both faces visible from outside AND inside!)
    gy0, gy1 = y_bot + 0.65, y_top - 0.65
    for idx, (gx0, gx1) in enumerate(((-1.15, 4.4), (4.9, 11.1), (11.6, 17.15))):
        e.append(box(f"{prefix}_gl_{tag}_{idx}", (gx0, gy0, pz0), (gx1, gy1, pz1),
                     "glass", sides=("north", "south"), uv_mode="full"))


def _hr_inspection_door_x(e, prefix, tag, x_center, outward_sign):
    """Gas-tight hinged cast-iron inspection door closing the side arch opening (z=-2..18, y=3.8..12.6),
    with sealing rim, dual hinge knuckles (north edge), brass latch wheel & dog bolts (south edge),
    and a centered 4.8x4.8 cutout glass peephole (y=4.8..9.6) showing the glowing bed & arms."""
    dx0, dx1 = x_center - 0.25, x_center + 0.25
    px0, px1 = x_center - 0.13, x_center + 0.13
    # Helper to push proud hardware strictly outward (never inward toward spinning arms!)
    def proud(d0, d1):
        a = x_center + outward_sign * d0
        b = x_center + outward_sign * d1
        return (min(a, b), max(a, b))

    # Door leaf split cleanly around peephole aperture (z=5.6..10.4, y=4.8..9.6)
    e.append(box(f"{prefix}_dr_b_{tag}", (dx0, 3.75, -1.92), (dx1, 4.8, 17.92), "door", uv_mode="full"))
    e.append(box(f"{prefix}_dr_t_{tag}", (dx0, 9.6, -1.92), (dx1, 12.65, 17.92), "door", uv_mode="full"))
    e.append(box(f"{prefix}_dr_n_{tag}", (dx0, 4.8, -1.92), (dx1, 9.6, 5.6), "door", uv_mode="full"))
    e.append(box(f"{prefix}_dr_s_{tag}", (dx0, 4.8, 10.4), (dx1, 9.6, 17.92), "door", uv_mode="full"))

    # Raised sealing rim around the door perimeter (proud 0.26..0.72, clear of door leaf & corbels)
    rx0, rx1 = proud(0.26, 0.72)
    e.append(box(f"{prefix}_drm_b_{tag}", (rx0, 3.8, -1.88), (rx1, 4.55, 17.88), "flange", uv_mode="full"))
    e.append(box(f"{prefix}_drm_t_{tag}", (rx0, 11.85, -1.88), (rx1, 12.56, 17.88), "flange", uv_mode="full"))
    e.append(box(f"{prefix}_drm_n_{tag}", (rx0, 4.55, -1.88), (rx1, 11.85, -1.05), "flange", uv_mode="full"))
    e.append(box(f"{prefix}_drm_s_{tag}", (rx0, 4.55, 17.05), (rx1, 11.85, 17.88), "flange", uv_mode="full"))

    # Dual heavy hinges along north edge (strap + brass knuckle)
    hx0, hx1 = proud(0.73, 1.04)
    kx0, kx1 = proud(0.66, 1.20)
    for idx, hy in enumerate((5.1, 10.1)):
        e.append(box(f"{prefix}_dh_st_{tag}_{idx}", (hx0, hy, -1.75), (hx1, hy + 1.1, 2.8), "frame", uv_mode="full"))
        e.append(box(f"{prefix}_dh_kn_{tag}_{idx}", (kx0, hy - 0.25, -1.96), (kx1, hy + 1.35, -0.7), "brass", uv_mode="full"))

    # Latch bar, brass clamping dog bolts & central brass handwheel on south edge
    lx0, lx1 = proud(0.73, 1.02)
    wx0, wx1 = proud(0.92, 1.26)
    e.append(box(f"{prefix}_dl_bar_{tag}", (lx0, 4.8, 15.65), (lx1, 11.6, 16.55), "frame", uv_mode="full"))
    for idx, dy in enumerate((5.1, 10.3)):
        e.append(box(f"{prefix}_dl_dg_{tag}_{idx}", (kx0, dy, 14.95), (kx1, dy + 0.85, 17.2), "brass", uv_mode="full"))
    # Latch wheel (rim box + brass cross spokes & hub)
    e.append(box(f"{prefix}_dl_wh_{tag}", (wx0, 7.2, 14.7), (wx1, 9.2, 16.7), "brass_r", uv_mode="full"))
    e.append(box(f"{prefix}_dl_hb_{tag}", (proud(1.27, 1.44)[0], 7.8, 15.3), (proud(1.27, 1.44)[1], 8.6, 16.1), "brass", uv_mode="full"))

    # Peephole bezel frame (strictly proud 0.28..0.60 outside door leaf, zero overlap with aperture walls!)
    bx0, bx1 = proud(0.28, 0.60)
    e.append(box(f"{prefix}_ph_b_{tag}", (bx0, 4.3, 5.1), (bx1, 4.8, 10.9), "endp", uv_mode="full"))
    e.append(box(f"{prefix}_ph_t_{tag}", (bx0, 9.6, 5.1), (bx1, 10.1, 10.9), "endp", uv_mode="full"))
    e.append(box(f"{prefix}_ph_n_{tag}", (bx0, 4.8, 5.1), (bx1, 9.6, 5.6), "endp", uv_mode="full"))
    e.append(box(f"{prefix}_ph_s_{tag}", (bx0, 4.8, 10.4), (bx1, 9.6, 10.9), "endp", uv_mode="full"))
    # Cutout glass peephole pane (BOTH west & east faces visible!)
    e.append(box(f"{prefix}_ph_gl_{tag}", (px0, 4.8, 5.6), (px1, 9.6, 10.4),
                 "peephole", sides=("west", "east"), uv_mode="full"))


def _hr_storey_shell(e, prefix, sill_y=2.0, hoop_bot_y0=1.6, hoop_bot_y1=3.6, arch_top=13.0, close_south_chute=False):
    """Octagonal red-brown brick masonry shell with gas-tight closures on ALL 4 sides:
    recessed heat-resistant cutout glass windows on front/back (Z) and hinged cast-iron
    inspection doors with peepholes on left/right (X), bound with riveted iron hoops and buckstays."""
    # 4 chamfered diagonal brick corner piers (45 deg about (8, 8))
    # Width 18.6, outer radius ~23.2 -> strictly inside [-16, 32]!
    for idx, (f, t, ang) in enumerate((
        ((-1.0, 0.0, 29.2), (17.0, 16.0, 31.2), 45),
        ((-1.0, 0.0, 29.2), (17.0, 16.0, 31.2), -45),
        ((-1.0, 0.0, -15.2), (17.0, 16.0, -13.2), 45),
        ((-1.0, 0.0, -15.2), (17.0, 16.0, -13.2), -45),
    )):
        e.append(box(f"{prefix}_diag_{idx}", f, t,
                     {"north": "brick", "south": "brick", "default": "brick"},
                     rot=(8, 8, 8, "y", ang), uv_mode="full"))
        # Riveted iron hoops wrapping diagonal corner piers (proud 0.4 outward, staggered cleanly)
        hb_f = (f[0] - 0.1, hoop_bot_y0, f[2] - (0.35 if f[2] < 8 else 0.0))
        hb_t = (t[0] + 0.1, hoop_bot_y1, t[2] + (0.35 if t[2] > 8 else 0.0))
        ht_f = (f[0] - 0.1, arch_top + 0.1, f[2] - (0.35 if f[2] < 8 else 0.0))
        ht_t = (t[0] + 0.1, arch_top + 1.9, t[2] + (0.35 if t[2] > 8 else 0.0))
        e.append(box(f"{prefix}_dhb_{idx}", hb_f, hb_t, "flange", rot=(8, 8, 8, "y", ang), uv_mode="full"))
        e.append(box(f"{prefix}_dht_{idx}", ht_f, ht_t, "flange", rot=(8, 8, 8, "y", ang), uv_mode="full"))

    # 4 cardinal sides: wide arched opening (-2..18, y=4..13), masonry piers, iron frame & buckstays!
    sides_cfg = (
        ("n", -16.0, -13.8, "z"),
        ("s", 29.8, 32.0, "z"),
        ("w", -16.0, -13.8, "x"),
        ("e", 29.8, 32.0, "x"),
    )
    for tag, p0, p1, axis in sides_cfg:
        if axis == "z":
            # Left & right arch jamb piers (x=-6.0..-2.0 and 18.0..22.0)
            e.append(box(f"{prefix}_jl_{tag}", (-6.0, 0.0, p0 + 0.2), (-2.0, 16.0, p1 - 0.2), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_jr_{tag}", (18.0, 0.0, p0 + 0.2), (22.0, 16.0, p1 - 0.2), "brick", uv_mode="full"))
            # Vertical iron buckstay tie-bars flanking the arch (proud to p0/p1!)
            e.append(box(f"{prefix}_bl_{tag}", (-3.4, 0.0, p0), (-1.9, 16.0, p1), "frame", uv_mode="full"))
            e.append(box(f"{prefix}_br_{tag}", (17.9, 0.0, p0), (19.4, 16.0, p1), "frame", uv_mode="full"))
            # Bottom brick sill + riveted hoop band across opening (y=sill_y..4.0)
            e.append(box(f"{prefix}_sill_{tag}", (-2.0, sill_y, p0 + 0.3), (18.0, 3.8, p1 - 0.3), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_hb_{tag}", (-6.2, hoop_bot_y0, p0), (22.2, hoop_bot_y1, p1), "flange", uv_mode="full"))
            # Upper masonry header + iron arch lintel + stepped corner arch corbels
            e.append(box(f"{prefix}_hdr_{tag}", (-2.0, arch_top + 0.2, p0 + 0.25), (18.0, 16.0, p1 - 0.25), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_ht_{tag}", (-6.2, arch_top + 0.1, p0), (22.2, arch_top + 1.9, p1), "flange", uv_mode="full"))
            e.append(box(f"{prefix}_lin_{tag}", (-2.0, arch_top - 0.4, p0 + 0.15), (18.0, arch_top + 0.25, p1 - 0.15), "endp", uv_mode="full"))
            e.append(box(f"{prefix}_cr1_{tag}", (-2.0, arch_top - 1.9, p0 + 0.2), (1.0, arch_top - 0.4, p1 - 0.2), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_cr2_{tag}", (15.0, arch_top - 1.9, p0 + 0.2), (18.0, arch_top - 0.4, p1 - 0.2), "brick", uv_mode="full"))
            zc = -14.3 if tag == "n" else 30.3
            if close_south_chute and tag == "s":
                # Base storey front: chute fills x=1.2..14.8, y=2.0..6.2; seal side aprons & put glass above y=6.35
                e.append(box(f"{prefix}_ap_l_{tag}", (-1.9, 3.76, zc - 0.26), (1.25, 6.32, zc + 0.26), "door", uv_mode="full"))
                e.append(box(f"{prefix}_ap_r_{tag}", (14.75, 3.76, zc - 0.26), (17.9, 6.32, zc + 0.26), "door", uv_mode="full"))
                _hr_glass_window_z(e, prefix, tag, zc, y_bot=6.35, y_top=12.6)
            else:
                _hr_glass_window_z(e, prefix, tag, zc, y_bot=3.8, y_top=12.6)
        else:
            e.append(box(f"{prefix}_jl_{tag}", (p0 + 0.2, 0.0, -6.0), (p1 - 0.2, 16.0, -2.0), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_jr_{tag}", (p0 + 0.2, 0.0, 18.0), (p1 - 0.2, 16.0, 22.0), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_bl_{tag}", (p0, 0.0, -3.4), (p1, 16.0, -1.9), "frame", uv_mode="full"))
            e.append(box(f"{prefix}_br_{tag}", (p0, 0.0, 17.9), (p1, 16.0, 19.4), "frame", uv_mode="full"))
            e.append(box(f"{prefix}_sill_{tag}", (p0 + 0.3, sill_y, -2.0), (p1 - 0.3, 3.8, 18.0), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_hb_{tag}", (p0, hoop_bot_y0, -6.2), (p1, hoop_bot_y1, 22.2), "flange", uv_mode="full"))
            e.append(box(f"{prefix}_hdr_{tag}", (p0 + 0.25, arch_top + 0.2, -2.0), (p1 - 0.25, 16.0, 18.0), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_ht_{tag}", (p0, arch_top + 0.1, -6.2), (p1, arch_top + 1.9, 22.2), "flange", uv_mode="full"))
            e.append(box(f"{prefix}_lin_{tag}", (p0 + 0.15, arch_top - 0.4, -2.0), (p1 - 0.15, arch_top + 0.25, 18.0), "endp", uv_mode="full"))
            e.append(box(f"{prefix}_cr1_{tag}", (p0 + 0.2, arch_top - 1.9, -2.0), (p1 - 0.2, arch_top - 0.4, 1.0), "brick", uv_mode="full"))
            e.append(box(f"{prefix}_cr2_{tag}", (p0 + 0.2, arch_top - 1.9, 15.0), (p1 - 0.2, arch_top - 0.4, 18.0), "brick", uv_mode="full"))
            xc = -14.3 if tag == "w" else 30.3
            osign = -1.0 if tag == "w" else 1.0
            _hr_inspection_door_x(e, prefix, tag, xc, osign)


def build_hearth_roaster_top():
    """Storey 0 (uppermost): open arched masonry + low domed iron cover, center shaft bearing,
    top feed hopper mouth ring, and gas pipe flanges on left, right, and back at y=8."""
    e = []
    _hr_oct_floor(e, "hrt", 0.0, 2.0, "inner", "hood", grated_center=False)
    _hr_storey_shell(e, "hrt")

    # Low domed OCTAGONAL iron cover (y=14.2..16.0) tucked flush inside brick parapet — zero overhanging eaves!
    # Lower octagonal skirt split cleanly around central shaft opening (5.4..10.6)
    e.append(box("hrt_dm_n", (-2.0, 14.2, -14.2), (18.0, 15.15, 5.2), "hood", uv_mode="full"))
    e.append(box("hrt_dm_s", (-2.0, 14.2, 10.8), (18.0, 15.15, 30.2), "hood", uv_mode="full"))
    e.append(box("hrt_dm_w", (-14.2, 14.22, -2.0), (5.2, 15.13, 18.0), "hood", uv_mode="full"))
    e.append(box("hrt_dm_e", (10.8, 14.22, -2.0), (30.2, 15.13, 18.0), "hood", uv_mode="full"))
    # 45-degree corner dome fill strips (strictly inside octagonal parapet!)
    e.append(box("hrt_dm_d1", (-1.8, 14.24, -14.0), (17.8, 15.11, 5.0), "hood", rot=(8, 8, 8, "y", 45), uv_mode="full"))
    e.append(box("hrt_dm_d2", (-1.8, 14.24, 11.0), (17.8, 15.11, 30.0), "hood", rot=(8, 8, 8, "y", 45), uv_mode="full"))
    e.append(box("hrt_dm_d3", (-14.0, 14.26, -1.8), (5.0, 15.09, 17.8), "hood", rot=(8, 8, 8, "y", 45), uv_mode="full"))
    e.append(box("hrt_dm_d4", (11.0, 14.26, -1.8), (30.0, 15.09, 17.8), "hood", rot=(8, 8, 8, "y", 45), uv_mode="full"))
    # Raised inner dome crown (staggered slightly above skirt)
    e.append(box("hrt_dm_c1", (-7.0, 15.15, -7.0), (23.0, 15.75, 5.0), "frame_top", uv_mode="full"))
    e.append(box("hrt_dm_c2", (-7.0, 15.15, 11.0), (23.0, 15.75, 23.0), "frame_top", uv_mode="full"))
    e.append(box("hrt_dm_c3", (-7.0, 15.17, 5.0), (5.0, 15.73, 11.0), "frame_top", uv_mode="full"))
    e.append(box("hrt_dm_c4", (11.0, 15.17, 5.0), (23.0, 15.73, 11.0), "frame_top", uv_mode="full"))
    # Central shaft bearing collar (leaves 5.8..10.2 open for incoming 4x4 drive shaft!)
    e.append(box("hrt_brg_n", (4.0, 14.8, 4.0), (12.0, 16.0, 5.8), "flange_top", uv_mode="full"))
    e.append(box("hrt_brg_s", (4.0, 14.8, 10.2), (12.0, 16.0, 12.0), "flange_top", uv_mode="full"))
    e.append(box("hrt_brg_w", (4.0, 14.8, 5.8), (5.8, 16.0, 10.2), "flange_top", uv_mode="full"))
    e.append(box("hrt_brg_e", (10.2, 14.8, 5.8), (12.0, 16.0, 10.2), "flange_top", uv_mode="full"))
    # Brass bearing ring rim dots
    e.append(box("hrt_brg_br1", (4.2, 15.75, 4.2), (11.8, 16.0, 4.8), "brass", uv_mode="full"))
    e.append(box("hrt_brg_br2", (4.2, 15.75, 11.2), (11.8, 16.0, 11.8), "brass", uv_mode="full"))

    # Top feed hopper mouth ring (positioned at roaster.py drop zone x~20.8, z~8!)
    e.append(box("hrt_hop_n", (16.4, 15.2, 3.6), (25.2, 16.0, 4.8), "brass", uv_mode="full"))
    e.append(box("hrt_hop_s", (16.4, 15.2, 11.2), (25.2, 16.0, 12.4), "brass", uv_mode="full"))
    e.append(box("hrt_hop_w", (16.4, 15.2, 4.8), (17.6, 16.0, 11.2), "brass", uv_mode="full"))
    e.append(box("hrt_hop_e", (24.0, 15.2, 4.8), (25.2, 16.0, 11.2), "brass", uv_mode="full"))
    # Gas-tight hinged iron feed flap / charging bell closing the hopper ring (y<=16.0!)
    e.append(box("hrt_hop_lid", (17.6, 15.2, 4.8), (24.0, 15.65, 11.2), "door", uv_mode="full"))
    e.append(box("hrt_hop_bell", (18.6, 15.65, 5.8), (22.92, 15.88, 10.2), "endp", uv_mode="full"))
    e.append(box("hrt_hop_boss", (20.0, 15.88, 7.2), (21.6, 15.98, 8.8), "brass", uv_mode="full"))
    # Hinge bar & knuckles along north edge of hopper ring
    e.append(box("hrt_hop_hng", (18.2, 15.68, 4.25), (23.4, 15.94, 5.1), "frame", uv_mode="full"))
    e.append(box("hrt_hop_kn1", (18.5, 15.62, 4.15), (19.6, 15.98, 5.2), "brass", uv_mode="full"))
    e.append(box("hrt_hop_kn2", (22.0, 15.62, 4.15), (23.1, 15.98, 5.2), "brass", uv_mode="full"))
    # Lifting handle / counterweight arm on south edge
    e.append(box("hrt_hop_hdl", (20.2, 15.68, 10.35), (21.4, 15.96, 12.15), "brass", uv_mode="full"))

    # Gas pipe flanges on LEFT (x=-16), RIGHT (x=32), and BACK (z=-16) at y=8 beside the openings!
    e.append(box("hrt_gas_w", (-16.0, 5.0, 18.2), (-14.4, 11.0, 24.2),
                 {"west": "port_face", "default": "flange"}, uv_mode="full"))
    e.append(box("hrt_gas_e", (30.4, 5.0, 18.2), (32.0, 11.0, 24.2),
                 {"east": "port_face", "default": "flange"}, uv_mode="full"))
    e.append(box("hrt_gas_n", (18.2, 5.0, -16.0), (24.2, 11.0, -14.4),
                 {"north": "port_face", "default": "flange"}, uv_mode="full"))
    return e


def build_hearth_roaster_middle():
    """Storeys 1 & 2: seamless repeating open-arched masonry drum bound with riveted hoops."""
    e = []
    _hr_oct_floor(e, "hrm", 0.0, 2.0, "inner", "hood", grated_center=False)
    _hr_storey_shell(e, "hrm")
    return e


def build_hearth_roaster_base():
    """Storey 3 (on ground): grated burner opening in center floor, heavy base ring + feet,
    and front discharge chute with counterweighted gas-tight flap (within z=32)."""
    e = []
    _hr_oct_floor(e, "hrb", 0.0, 2.0, "inner", "hood", grated_center=True)
    _hr_storey_shell(e, "hrb", sill_y=1.6, hoop_bot_y0=0.0, hoop_bot_y1=2.2, arch_top=13.0, close_south_chute=True)

    # Heavy corner anchor footpads seating the furnace cleanly on the ground (y=0..1.4)
    for idx, (fx, fz) in enumerate(((-15.5, -15.5), (-15.5, 27.5), (27.5, -15.5), (27.5, 27.5))):
        e.append(box(f"hrb_pad_{idx}", (fx, 0.0, fz), (fx + 4.0, 1.4, fz + 4.0), "flange_top", uv_mode="full"))

    # Front discharge chute (mouth within z=32; clear of spinning arms at z<=27.8!)
    e.append(box("hrb_ch_bed", (2.0, 3.6, 27.8), (14.0, 4.6, 32.0),
                 {"up": "inner", "down": "hood", "south": "brass", "default": "endp"},
                 rot=(8, 4.6, 27.8, "x", 22.5), uv_mode="full"))
    e.append(box("hrb_ch_wl", (1.2, 2.0, 28.2), (2.2, 6.2, 32.0), "hood", uv_mode="full"))
    e.append(box("hrb_ch_wr", (13.8, 2.0, 28.2), (14.8, 6.2, 32.0), "hood", uv_mode="full"))
    e.append(box("hrb_ch_lip", (2.0, 2.2, 31.2), (14.0, 2.95, 32.0), "brass", uv_mode="full"))
    # Chute top hood sealing the gap between cheeks and glass window above (y=5.85..6.36)
    e.append(box("hrb_ch_hood", (1.26, 5.85, 29.85), (14.74, 6.36, 31.55), "frame", uv_mode="full"))
    # Counterweighted discharge flapper gate closing the chute mouth (within z<=32, clear of sill face 31.7!)
    e.append(box("hrb_ch_flap", (2.22, 2.94, 31.12), (13.78, 5.86, 31.64), "door", uv_mode="full"))
    e.append(box("hrb_ch_frib", (2.4, 3.25, 31.65), (13.6, 3.85, 31.92), "flange", uv_mode="full"))
    # Hinge rod & brass knuckles along top edge of flap
    e.append(box("hrb_ch_hrod", (1.1, 5.55, 31.1), (15.5, 6.08, 31.76), "frame", uv_mode="full"))
    e.append(box("hrb_ch_kn1", (3.2, 5.42, 31.02), (4.6, 6.18, 31.86), "brass", uv_mode="full"))
    e.append(box("hrb_ch_kn2", (11.4, 5.42, 31.02), (12.8, 6.18, 31.86), "brass", uv_mode="full"))
    # Side counterweight lever arm + brass counterweight bob (right side of chute, strictly z<=32)
    e.append(box("hrb_ch_arm", (14.95, 5.52, 31.18), (16.9, 6.05, 31.66), "frame", uv_mode="full"))
    e.append(box("hrb_ch_cwt", (15.95, 4.95, 30.85), (17.25, 6.45, 31.95), "brass", uv_mode="full"))
    return e


def _hr_bed_disc(prefix, tex):
    """Exact same geometry for hearth_roaster_bed and hearth_roaster_embers:
    regular flat-faced octagonal ore layer disc within radius 21 (apothem 19.2, r=20.8), y=2.04..3.0.
    Staggered by 0.02 in Y so zero z-fighting and zero pointy vertices facing archways!"""
    e = []
    e.append(box(f"{prefix}_a", (-11.2, 2.04, 0.0), (27.2, 3.00, 16.0), tex, uv_mode="full"))
    e.append(box(f"{prefix}_b", (0.0, 2.05, -11.2), (16.0, 2.99, 27.2), tex, uv_mode="full"))
    e.append(box(f"{prefix}_c", (-11.2, 2.06, 0.0), (27.2, 2.98, 16.0), tex,
                 rot=(8, 8, 8, "y", 45), uv_mode="full"))
    e.append(box(f"{prefix}_d", (0.0, 2.07, -11.2), (16.0, 2.97, 27.2), tex,
                 rot=(8, 8, 8, "y", 45), uv_mode="full"))
    return e


def build_hearth_roaster_bed():
    return _hr_bed_disc("hrd", "bed")


def build_hearth_roaster_embers():
    return _hr_bed_disc("hre", "embers")


def build_hearth_roaster_arms():
    """Hollow cast-iron upright shaft (5.2 thick, y=0..16 seamless across storeys),
    two opposite rabble arms reaching radius 19.8, 5 slanting plough blades per arm down to y=3.2."""
    e = []
    # Central shaft (seamless y=0..16!)
    e.append(box("hra_sh_a", (5.4, 0.0, 5.4), (10.6, 16.0, 10.6), "frame", uv_mode="full"))
    e.append(box("hra_sh_b", (5.45, 0.05, 5.45), (10.55, 15.95, 10.55), "gear",
                 rot=(8, 8, 8, "y", 45), uv_mode="full"))
    # Brass storey coupling collars near top and bottom of shaft
    e.append(box("hra_col_b", (4.9, 0.4, 4.9), (11.1, 1.3, 11.1), "brass", uv_mode="full"))
    e.append(box("hra_col_t", (4.9, 14.7, 4.9), (11.1, 15.6, 11.1), "brass", uv_mode="full"))
    # Central rabble-arm socket hub boss
    e.append(box("hra_hub", (4.4, 6.2, 5.6), (11.6, 9.8, 10.4), "endp", uv_mode="full"))

    # Two opposite rabble arms along X reaching radius 19.6 (x=-11.6..27.6, clears walls r>=22!)
    e.append(box("hra_arm_l", (-11.6, 7.2, 6.9), (4.4, 9.1, 9.1), "endp", uv_mode="full"))
    e.append(box("hra_arm_r", (11.6, 7.2, 6.9), (27.6, 9.1, 9.1), "endp", uv_mode="full"))
    # Brass end caps on rabble arms
    e.append(box("hra_cap_l", (-11.8, 7.0, 6.7), (-11.2, 9.3, 9.3), "brass", uv_mode="full"))
    e.append(box("hra_cap_r", (27.2, 7.0, 6.7), (27.8, 9.3, 9.3), "brass", uv_mode="full"))

    # 5 slanting cast-iron plough blades per arm reaching down to y=3.2 (clears ore bed y=3.0!)
    for idx, bx in enumerate((-10.0, -6.5, -3.0, 0.5, 3.2)):
        e.append(box(f"hra_pl_l_{idx}", (bx - 0.5, 3.2, 6.1), (bx + 0.5, 7.4, 9.9), "frame",
                     rot=(bx, 5.3, 8.0, "y", 22.5), uv_mode="full"))
    for idx, bx in enumerate((12.8, 15.5, 19.0, 22.5, 26.0)):
        e.append(box(f"hra_pl_r_{idx}", (bx - 0.5, 3.2, 6.1), (bx + 0.5, 7.4, 9.9), "frame",
                     rot=(bx, 5.3, 8.0, "y", -22.5), uv_mode="full"))
    return e


def build_hearth_roaster_item(top_els, mid_els, base_els, embers_els, arms_els):
    # Stack 4 storeys (y=0..64) scaled by 1/4 centered into (8, 8, 8)
    s = 0.25
    els = []
    # Storeys from bottom (0) to top (3)
    for i, src in enumerate((base_els, mid_els, mid_els, top_els)):
        st = _translate_elements(src, 0, i * 16, 0)
        els += _scale_translate_elements(st, s, s, s, 8, 0, 8, 8, 0, 8, f"s{i}")
        # Add glowing embers disc on each storey so item icon reads unmistakably as a hot roaster!
        em = _translate_elements(embers_els, 0, i * 16, 0)
        els += _scale_translate_elements(em, s, s, s, 8, 0, 8, 8, 0, 8, f"em{i}")
    # Include unrotated arms on alternate storeys (0 and 2) so blades are visible cleanly
    for i in (0, 2):
        ar = _translate_elements([a for a in arms_els if a["name"].startswith(("hra_sh_", "hra_arm_"))], 0, i * 16, 0)
        els += _scale_translate_elements(ar, s, s, s, 8, 0, 8, 8, 0, 8, f"ar{i}")
    return els


def main():
    # 1. Jaw crusher
    jc_frame = build_jaw_crusher_frame()
    jc_jaw = build_jaw_crusher_jaw()
    jc_fw = build_jaw_crusher_flywheel()
    jc_item = build_jaw_crusher_item(jc_frame, jc_jaw, jc_fw)
    write_model("jaw_crusher_frame", JC_TEX, jc_frame)
    write_model("jaw_crusher_jaw", JC_TEX, jc_jaw)
    write_model("jaw_crusher_flywheel", JC_TEX, jc_fw)
    write_model("jaw_crusher_item", JC_TEX, jc_item, display=ITEM_DISPLAY_LARGE)

    # 2. Bucket elevator
    be_boot = build_bucket_elevator_boot()
    be_mid = build_bucket_elevator_middle()
    be_head = build_bucket_elevator_head()
    be_bucket = build_bucket_elevator_bucket()
    be_sprocket = build_bucket_elevator_sprocket()
    be_item = build_bucket_elevator_item(be_boot, be_head, be_bucket, be_sprocket)
    write_model("bucket_elevator_boot", BE_TEX, be_boot)
    write_model("bucket_elevator_middle", BE_TEX, be_mid)
    write_model("bucket_elevator_head", BE_TEX, be_head)
    write_model("bucket_elevator_bucket", BE_TEX, be_bucket)
    write_model("bucket_elevator_sprocket", BE_TEX, be_sprocket)
    write_model("bucket_elevator_item", BE_TEX, be_item, display=ITEM_DISPLAY_LARGE)

    # 3. Vibrating screen
    vs_feed = build_vibrating_screen_feed()
    vs_mid = build_vibrating_screen_middle()
    vs_outlet = build_vibrating_screen_outlet()
    vs_deck = build_vibrating_screen_deck()
    vs_item = build_vibrating_screen_item(vs_feed, vs_outlet, vs_deck)
    write_model("vibrating_screen_feed", VS_TEX, vs_feed)
    write_model("vibrating_screen_middle", VS_TEX, vs_mid)
    write_model("vibrating_screen_outlet", VS_TEX, vs_outlet)
    write_model("vibrating_screen_deck", VS_TEX, vs_deck)
    write_model("vibrating_screen_item", VS_TEX, vs_item, display=ITEM_DISPLAY_LARGE)

    # 4. Rotary drum vacuum filter
    df_frame = build_drum_filter_frame()
    df_drum = build_drum_filter_drum()
    df_cake = build_drum_filter_cake()
    df_pinion = build_drum_filter_pinion()
    df_item = build_drum_filter_item(df_frame, df_drum, df_pinion, df_cake)
    write_model("drum_filter_frame", DF_TEX, df_frame)
    write_model("drum_filter_drum", DF_TEX, df_drum)
    write_model("drum_filter_cake", DF_TEX, df_cake)
    write_model("drum_filter_pinion", DF_TEX, df_pinion)
    write_model("drum_filter_item", DF_TEX, df_item, display=ITEM_DISPLAY_LARGE)

    # 5. Multiple hearth roaster (4 storeys)
    hr_top = build_hearth_roaster_top()
    hr_mid = build_hearth_roaster_middle()
    hr_base = build_hearth_roaster_base()
    hr_bed = build_hearth_roaster_bed()
    hr_embers = build_hearth_roaster_embers()
    hr_arms = build_hearth_roaster_arms()
    hr_item = build_hearth_roaster_item(hr_top, hr_mid, hr_base, hr_embers, hr_arms)
    write_model("hearth_roaster_top", HR_TEX, hr_top)
    write_model("hearth_roaster_middle", HR_TEX, hr_mid)
    write_model("hearth_roaster_base", HR_TEX, hr_base)
    write_model("hearth_roaster_bed", HR_TEX_BASE, hr_bed)
    write_model("hearth_roaster_embers", HR_TEX_BASE, hr_embers)
    write_model("hearth_roaster_arms", HR_TEX_BASE, hr_arms)
    write_model("hearth_roaster_item", HR_TEX, hr_item, display=ITEM_DISPLAY_LARGE, render_type="minecraft:cutout")

    counts = {
        "jaw_crusher_frame": len(jc_frame),
        "jaw_crusher_jaw": len(jc_jaw),
        "jaw_crusher_flywheel": len(jc_fw),
        "jaw_crusher_item": len(jc_item),
        "bucket_elevator_boot": len(be_boot),
        "bucket_elevator_middle": len(be_mid),
        "bucket_elevator_head": len(be_head),
        "bucket_elevator_bucket": len(be_bucket),
        "bucket_elevator_sprocket": len(be_sprocket),
        "bucket_elevator_item": len(be_item),
        "vibrating_screen_feed": len(vs_feed),
        "vibrating_screen_middle": len(vs_mid),
        "vibrating_screen_outlet": len(vs_outlet),
        "vibrating_screen_deck": len(vs_deck),
        "vibrating_screen_item": len(vs_item),
        "drum_filter_frame": len(df_frame),
        "drum_filter_drum": len(df_drum),
        "drum_filter_cake": len(df_cake),
        "drum_filter_pinion": len(df_pinion),
        "drum_filter_item": len(df_item),
        "hearth_roaster_top": len(hr_top),
        "hearth_roaster_middle": len(hr_mid),
        "hearth_roaster_base": len(hr_base),
        "hearth_roaster_bed": len(hr_bed),
        "hearth_roaster_embers": len(hr_embers),
        "hearth_roaster_arms": len(hr_arms),
        "hearth_roaster_item": len(hr_item),
    }
    print(f"Generated {len(counts)} machine models:")
    for k, v in counts.items():
        print(f"  {k}: {v} elements")


if __name__ == "__main__":
    main()
