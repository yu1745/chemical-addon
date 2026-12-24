"""Unified Create brass/bronze/steel/copper pixel-art generator for the core process machine blocks.

Generates:
  - cube_all casings: electrolyzer, settling_basin
  - instrument faces: hydrogen_burner, hydrogen_burner_lit, seawater_intake
  - hydrochloric acid furnace textures + animated chlorine flame strips (.mcmeta)
  - rotary sprayer textures (copper tank, sight glass, gearbox, bearing, pipes, nozzles, marker)
"""
import json
import math
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
TEX = ROOT / "src/main/resources/assets/chemicaladdon/textures/block"


def clamp(v):
    return max(0, min(255, int(round(v))))


def hex_rgba(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def mix(c1, c2, t):
    t = max(0.0, min(1.0, t))
    return tuple(clamp(c1[i] + (c2[i] - c1[i]) * t) for i in range(4))


def hash2(x, y, seed=0):
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


# Shared Create palette matching filter_press & vessel_hardware
BR_DEEP = hex_rgba("#5c3f14")
BR_DARK = hex_rgba("#8e6422")
BR_MID = hex_rgba("#c4933b")
BR_HI = hex_rgba("#e6be68")
BR_SPEC = hex_rgba("#fae4a5")

BZ_DEEP = hex_rgba("#1f1914")
BZ_DARK = hex_rgba("#382f27")
BZ_MID = hex_rgba("#524538")
BZ_HI = hex_rgba("#705e4a")

ST_DEEP = hex_rgba("#2b3440")
ST_DARK = hex_rgba("#424f5e")
ST_MID = hex_rgba("#5c6c7d")
ST_HI = hex_rgba("#7c8ea0")
ST_SPEC = hex_rgba("#a4b4c4")

CU_DEEP = hex_rgba("#592b1d")
CU_DARK = hex_rgba("#85442d")
CU_MID = hex_rgba("#b56241")
CU_HI = hex_rgba("#d88660")
CU_SPEC = hex_rgba("#f0b08a")

SEA_DEEP = hex_rgba("#123646")
SEA_MID = hex_rgba("#1f6478")
SEA_HI = hex_rgba("#4499ad")
SEA_FOAM = hex_rgba("#8fd1dc")

SLATE_DARK = hex_rgba("#3a4249")
SLATE_MID = hex_rgba("#535d66")
SLATE_HI = hex_rgba("#727d87")


def save(name, img):
    TEX.mkdir(parents=True, exist_ok=True)
    img.save(TEX / name)


def draw_brass_bezel(px, n=16, rivet_corners=True):
    """Crisp 2px beveled Create brass frame with recessed dark-bronze interior."""
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                px[x, y] = BR_DEEP if (x == n - 1 or y == n - 1) else BR_DARK
            elif b == 1:
                px[x, y] = BR_SPEC if (x == 1 or y == 1) and (x < n - 2 and y < n - 2) else BR_MID
                if x == n - 2 or y == n - 2:
                    px[x, y] = BR_DARK
            elif b == 2:
                px[x, y] = BZ_DEEP if (x == 2 or y == 2) else BZ_DARK
            else:
                v = (hash2(x, y, 13) - 0.5) * 0.14
                px[x, y] = mix(BZ_DEEP, BZ_MID, 0.35 + v)
    if rivet_corners:
        for rx, ry in ((1, 1), (n - 2, 1), (1, n - 2), (n - 2, n - 2)):
            px[rx, ry] = BR_SPEC


def draw_casing_frame(px, outer_dark, outer_mid, outer_hi, n=16):
    """Riveted industrial casing border with subtle directional bevel."""
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                if x == 0 or y == 0:
                    px[x, y] = outer_hi if (x + y < n - 1) else outer_dark
                else:
                    px[x, y] = outer_dark
            elif b == 1:
                px[x, y] = BR_MID if (x == 1 or y == 1) else BR_DARK
            else:
                noise = (hash2(x, y, 21) - 0.5) * 0.12
                px[x, y] = mix(outer_dark, outer_mid, 0.55 + noise)
    for rx, ry in ((1, 1), (n - 2, 1), (1, n - 2), (n - 2, n - 2)):
        px[rx, ry] = BR_SPEC


def make_electrolyzer():
    """Slate-steel electrolyzer housing with twin sight chambers, copper/graphite electrodes & busbars."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    draw_casing_frame(px, ST_DEEP, hex_rgba("#3b5568"), hex_rgba("#64869c"), n)

    # Top heavy copper/brass DC busbar header
    for x in range(3, 13):
        px[x, 2] = CU_MID if x % 2 == 0 else CU_HI
        px[x, 3] = CU_DEEP
    # Twin terminal posts
    px[4, 2] = BR_SPEC
    px[11, 2] = BR_SPEC

    # Twin recessed electrolyte glass windows (x=3..6 and x=9..12, y=5..11)
    for x0 in (3, 9):
        is_anode = x0 == 3
        for y in range(5, 12):
            for x in range(x0, x0 + 4):
                if y == 5 or x == x0:
                    px[x, y] = BZ_DEEP
                else:
                    # Shimmering aqueous cyan electrolyte
                    t = (y - 5) / 6.0
                    c = mix(SEA_HI, SEA_DEEP, t * 0.7)
                    if (x == x0 + 1 and y == 6) or (x == x0 + 2 and y == 7):
                        c = mix(c, SEA_FOAM, 0.55)
                    px[x, y] = c
        # Vertical electrode rod inside window
        rod_col = CU_MID if is_anode else hex_rgba("#3a3e44")
        rod_hi = CU_HI if is_anode else hex_rgba("#5d6570")
        for y in range(5, 12):
            px[x0 + 2, y] = rod_hi if y % 3 == 0 else rod_col

    # Center dividing bronze pillar with polarity indicator
    for y in range(4, 13):
        px[7, y] = BZ_DARK
        px[8, y] = BZ_MID if y % 2 == 0 else BZ_DARK
    px[7, 6] = hex_rgba("#d9483b")  # + terminal dot
    px[8, 6] = hex_rgba("#3f94d6")  # - terminal dot

    # Bottom drain bar
    for x in range(3, 13):
        px[x, 12] = BZ_DEEP
        px[x, 13] = BR_DARK if x % 3 == 0 else ST_DARK
    save("electrolyzer.png", img)


def make_settling_basin():
    """Concrete/slate industrial clarifier basin with brass corner straps and calm sediment sight window."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    draw_casing_frame(px, SLATE_DARK, SLATE_MID, SLATE_HI, n)

    # Recessed calm clarifier window showing clear supernatant above settling silt
    for y in range(4, 13):
        for x in range(3, 13):
            if y == 4 or x == 3:
                px[x, y] = BZ_DEEP
            elif y <= 8:
                t = (y - 4) / 4.0
                c = mix(SEA_HI, SEA_MID, t)
                if y == 5 and x in (5, 6, 9):
                    c = mix(c, SEA_FOAM, 0.45)
                px[x, y] = c
            elif y == 9:
                # Suspended floc transition band
                px[x, y] = mix(SEA_DEEP, BZ_MID, 0.45 + (hash2(x, y, 5) - 0.5) * 0.25)
            else:
                # Dense settled mineral sludge gradient
                t = (y - 9) / 3.0
                c = mix(hex_rgba("#524a3f"), hex_rgba("#2f2922"), t)
                px[x, y] = mix(c, hex_rgba("#6c6254"), (hash2(x, y, 17) - 0.5) * 0.35)

    # Brass weir divider line near top
    for x in range(4, 12):
        px[x, 3] = BR_MID if x % 2 == 0 else BR_HI
    # Subtle sludge level indicator tick on right edge
    px[12, 10] = BR_SPEC
    px[12, 11] = BR_MID
    save("settling_basin.png", img)


def make_hydrogen_burner(lit=False):
    """Brass-bezel circular cast-iron burner grate (unlit / seething blue-white H2 flame)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    draw_brass_bezel(px, n, rivet_corners=True)
    cx = cy = 7.5
    for y in range(3, 13):
        for x in range(3, 13):
            dist = math.hypot(x - cx, y - cy)
            if not lit:
                # Concentric cast-iron burner nozzle slots
                if dist < 1.2:
                    px[x, y] = BZ_DEEP
                elif 2.0 <= dist < 2.9:
                    px[x, y] = BZ_DEEP if (x + y) % 2 == 0 else BZ_DARK
                elif 3.5 <= dist < 4.4:
                    px[x, y] = ST_DEEP if (x * 2 + y) % 2 == 0 else BZ_DEEP
                else:
                    px[x, y] = mix(ST_DEEP, ST_DARK, 0.4 + (hash2(x, y, 2) - 0.5) * 0.2)
            else:
                # Seething blue-white hydrogen plasma flame
                if dist < 1.55:
                    px[x, y] = hex_rgba("#f5fcff")
                elif dist < 2.75:
                    px[x, y] = hex_rgba("#8ee3ff")
                elif dist < 3.85:
                    px[x, y] = hex_rgba("#3b9eff")
                elif dist < 4.75:
                    px[x, y] = hex_rgba("#1e54c4")
                else:
                    px[x, y] = mix(BZ_DEEP, hex_rgba("#1c3f8a"), 0.55)
    if lit:
        # Cool cyan bounce glow on inner bezel lip
        for i in range(4, 12):
            px[i, 2] = mix(BZ_DEEP, hex_rgba("#5ec4ff"), 0.35)
            px[i, 13] = mix(BZ_DARK, hex_rgba("#5ec4ff"), 0.30)
            px[2, i] = mix(BZ_DEEP, hex_rgba("#5ec4ff"), 0.35)
            px[13, i] = mix(BZ_DARK, hex_rgba("#5ec4ff"), 0.30)
    save("hydrogen_burner_lit.png" if lit else "hydrogen_burner.png", img)


def make_seawater_intake():
    """Brass-bezel seawater strainer grille with deep ocean-teal flow behind horizontal bronze bars."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    draw_brass_bezel(px, n, rivet_corners=True)
    for y in range(3, 13):
        for x in range(3, 13):
            if y in (4, 7, 10):
                # Heavy chamfered brass strainer bars
                px[x, y] = BR_HI if x in (4, 5, 9, 10) else BR_MID
            elif y in (5, 8, 11):
                px[x, y] = BR_DEEP
            else:
                # Shimmering ocean water depth behind bars
                c = mix(SEA_DEEP, SEA_MID, 0.55 + (hash2(x, y, 31) - 0.5) * 0.35)
                if (x + y) % 5 == 0 and y < 10:
                    c = mix(c, SEA_FOAM, 0.38)
                px[x, y] = c
    save("seawater_intake.png", img)


# Graphite & industrial iron palette matching Create's industrial_iron_block (#514f50) & dark_metal_block (#3d3d3e)
GR_DEEP = hex_rgba("#181b20")
GR_DARK = hex_rgba("#242931")
GR_MID = hex_rgba("#323944")
GR_HI = hex_rgba("#454e5c")
GR_SPEC = hex_rgba("#5c6778")

IR_DEEP = hex_rgba("#282728")
IR_DARK = hex_rgba("#3b393a")
IR_MID = hex_rgba("#525051")
IR_HI = hex_rgba("#6c696b")
IR_SPEC = hex_rgba("#8e8a8c")

# Muted Create-style red valve-handle accent for sprayer directional marker
RD_DEEP = hex_rgba("#521b18")
RD_DARK = hex_rgba("#7a2822")
RD_MID = hex_rgba("#a43a31")
RD_HI = hex_rgba("#c8584b")

# Chlorine-hydrogen flame palette (pale blue-white -> icy cyan -> chlorine green-teal)
FL_WHITE = hex_rgba("#f2fffe")
FL_CYAN = hex_rgba("#9cf7f0")
FL_AQUA = hex_rgba("#4be0cc")
FL_GREEN = hex_rgba("#30b584")
FL_DEEP = hex_rgba("#1d7a62")


def save_mcmeta(name, frametime=2, interpolate=False, frames=None):
    meta = {"animation": {"frametime": frametime}}
    if interpolate:
        meta["animation"]["interpolate"] = True
    if frames is not None:
        meta["animation"]["frames"] = frames
    (TEX / (name + ".mcmeta")).write_text(json.dumps(meta, indent=2) + "\n")


def make_acid_graphite():
    """Machined dark graphite tower stave texture with vertical sheen, seam lines and subtle rivets."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    # Slight cylindrical horizontal curve shading across width (dark edges, satin highlight slightly left of center)
    col_shade = [0.12, 0.25, 0.42, 0.60, 0.78, 0.90, 0.85, 0.72, 0.62, 0.54, 0.46, 0.38, 0.30, 0.24, 0.18, 0.10]
    for y in range(n):
        for x in range(n):
            s = col_shade[x]
            # Vertical stave seams
            if x in (0, 15):
                px[x, y] = GR_DEEP
            elif x == 1:
                px[x, y] = GR_DARK
            else:
                v = (hash2(x, y, 71) - 0.5) * 0.10
                # Horizontal block-segment machined seams
                if y in (0, 8):
                    c = mix(GR_DEEP, GR_DARK, s * 0.5)
                elif y in (1, 9):
                    c = mix(GR_MID, GR_SPEC, s * 0.65)
                elif y in (7, 15):
                    c = mix(GR_DEEP, GR_DARK, s * 0.3)
                else:
                    c = mix(GR_DARK, GR_HI, max(0.0, min(1.0, s + v)))
                px[x, y] = c
    # Small corner/seam fasteners
    for bx, by in ((2, 2), (13, 2), (2, 10), (13, 10), (2, 6), (13, 6), (2, 14), (13, 14)):
        px[bx, by] = IR_HI if bx == 2 else IR_DARK
    save("acid_graphite.png", img)


def make_acid_graphite_ribbed():
    """Lower absorber graphite body with crisp horizontal cooling-jacket fins and recessed shadow channels."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    col_shade = [0.15, 0.30, 0.48, 0.66, 0.82, 0.92, 0.86, 0.74, 0.62, 0.52, 0.44, 0.36, 0.28, 0.22, 0.16, 0.10]
    for y in range(n):
        row = y % 4
        for x in range(n):
            s = col_shade[x]
            if x in (0, 15):
                px[x, y] = GR_DEEP
                continue
            v = (hash2(x, y, 83) - 0.5) * 0.08
            if row == 0:
                # Top bevel of cooling fin
                px[x, y] = mix(GR_MID, GR_SPEC, s * 0.85 + v)
            elif row == 1:
                # Fin face
                px[x, y] = mix(GR_DARK, GR_HI, s * 0.75 + v)
            elif row == 2:
                # Fin underside shadow
                px[x, y] = mix(GR_DEEP, GR_DARK, s * 0.4)
            else:
                # Deep recessed channel
                px[x, y] = mix(GR_DEEP, GR_DARK, s * 0.15)
    # Subtle vertical tie-bar studs
    for y in (1, 5, 9, 13):
        px[2, y] = IR_HI
        px[13, y] = IR_MID
    save("acid_graphite_ribbed.png", img)


def make_acid_flange_side():
    """Industrial iron bolted flange collar side with crisp bevels and evenly spaced hex bolts."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 91) - 0.5) * 0.08
            if y in (0, 15):
                px[x, y] = IR_DEEP
            elif y in (1, 2):
                px[x, y] = mix(IR_HI, IR_SPEC, 0.5 + v)
            elif y in (13, 14):
                px[x, y] = mix(IR_DEEP, IR_DARK, 0.45 + v)
            elif y == 7:
                # Machined center mating seam
                px[x, y] = IR_DEEP
            elif y == 8:
                px[x, y] = IR_HI
            else:
                px[x, y] = mix(IR_DARK, IR_MID, 0.55 + v)
    # Evenly spaced bolt heads on upper and lower flange halves
    for bx in (1, 4, 7, 10, 13):
        for by in (4, 11):
            px[bx, by] = IR_SPEC
            px[bx + 1, by] = IR_HI
            px[bx, by + 1] = IR_MID
            px[bx + 1, by + 1] = IR_DEEP
    save("acid_flange_side.png", img)


def make_acid_flange_top():
    """Industrial iron flange shoulder/top plate with chamfered rim and recessed bolt ring."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 97) - 0.5) * 0.08
            if b == 0:
                px[x, y] = IR_HI if (x == 0 or y == 0) else IR_DEEP
            elif b == 1:
                px[x, y] = mix(IR_MID, IR_HI, 0.5 + v)
            elif b == 2:
                px[x, y] = mix(IR_DARK, IR_MID, 0.45 + v)
            else:
                px[x, y] = mix(GR_DEEP, IR_DARK, 0.55 + v)
    # Perimeter bolt dots
    for bx, by in ((2, 2), (7, 1), (8, 1), (13, 2), (1, 7), (14, 7), (2, 13), (7, 14), (8, 14), (13, 13)):
        px[bx, by] = IR_SPEC
    save("acid_flange_top.png", img)


def make_copper_band():
    """Warm Create-matching riveted copper strap/cooling band."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    col_shade = [0.22, 0.36, 0.54, 0.72, 0.88, 0.96, 0.90, 0.78, 0.66, 0.56, 0.48, 0.40, 0.34, 0.28, 0.22, 0.16]
    for y in range(n):
        for x in range(n):
            s = col_shade[x]
            v = (hash2(x, y, 103) - 0.5) * 0.08
            if y == 0:
                px[x, y] = CU_DEEP
            elif y in (1, 2):
                px[x, y] = mix(CU_HI, CU_SPEC, s * 0.75 + v)
            elif y in (13, 14):
                px[x, y] = mix(CU_DEEP, CU_DARK, s * 0.7 + v)
            elif y == 15:
                px[x, y] = CU_DEEP
            else:
                px[x, y] = mix(CU_DARK, CU_HI, max(0.0, min(1.0, s * 0.82 + v)))
    # Crisp copper/brass rivets
    for bx in (2, 6, 10, 13):
        px[bx, 4] = CU_SPEC
        px[bx, 5] = CU_DEEP
        px[bx, 11] = CU_SPEC
        px[bx, 12] = CU_DEEP
    save("copper_band.png", img)


def make_acid_brass_trim(lit=False):
    """Muted Create brass sight-window trim; lit version adds subtle cyan-green inner bounce glow."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 109) - 0.5) * 0.08
            if b == 0:
                px[x, y] = BR_DEEP if (x == n - 1 or y == n - 1) else BR_DARK
            elif b == 1:
                px[x, y] = BR_HI if (x == 1 or y == 1) else BR_MID
            else:
                px[x, y] = mix(BR_DARK, BR_HI, 0.55 + v)
            if lit and b == 0:
                px[x, y] = mix(px[x, y], FL_AQUA, 0.32)
            elif lit and b == 1:
                px[x, y] = mix(px[x, y], FL_CYAN, 0.16)
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[rx, ry] = FL_WHITE if lit else BR_SPEC
    save("acid_brass_trim_lit.png" if lit else "acid_brass_trim.png", img)


def make_acid_sight_glass(lit=False):
    """Cutout sight-glass pane (alpha-0 interior) with slim 1px brass/iron frame, single thin crossbar & glints."""
    n = 16
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                if lit:
                    px[x, y] = mix(BR_MID, FL_AQUA, 0.55) if (x < n - 1 and y < n - 1) else mix(IR_DARK, FL_GREEN, 0.45)
                else:
                    px[x, y] = BR_HI if (x == 0 or y == 0) else BR_DARK
            elif b == 1 and lit and (x in (1, 14) or y in (1, 14)):
                # Soft cyan-green inner bounce glow hugging the window edge
                if (x + y) % 2 == 0:
                    px[x, y] = mix(FL_GREEN, FL_AQUA, 0.7)
    # Single sleek thin iron glazing bar across middle-low
    for x in range(1, 15):
        px[x, 9] = mix(IR_DARK, FL_AQUA, 0.35) if lit else IR_DARK
    # Crisp subtle diagonal specular glints
    glints = [(2, 2), (3, 2), (2, 3), (11, 5), (12, 4), (12, 5), (13, 12), (12, 13)]
    for gx, gy in glints:
        px[gx, gy] = hex_rgba("#e2fffd", 255) if lit else hex_rgba("#bcd2d8", 255)
    # Corner rivets
    for rx, ry in ((0, 0), (15, 0), (0, 15), (15, 15)):
        px[rx, ry] = FL_WHITE if lit else BR_SPEC
    save("acid_sight_glass_lit.png" if lit else "acid_sight_glass.png", img)


def make_acid_nozzle(lit=False):
    """Concentric graphite/cast-iron burner nozzle (readable cold brass/steel vs glowing cyan tip)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    cx = cy = 7.5
    for y in range(n):
        for x in range(n):
            d = math.hypot(x - cx, y - cy)
            v = (hash2(x, y, 127) - 0.5) * 0.10
            if not lit:
                if d < 1.8:
                    px[x, y] = GR_DEEP
                elif d < 3.4:
                    px[x, y] = mix(IR_MID, IR_SPEC, 0.55 + v)
                elif d < 4.5:
                    px[x, y] = GR_DARK if (x + y) % 2 == 0 else IR_DEEP
                elif d < 6.4:
                    px[x, y] = mix(BR_MID, BR_HI, 0.6 + v)
                else:
                    px[x, y] = mix(GR_DARK, IR_MID, 0.45 + v)
            else:
                if d < 2.4:
                    px[x, y] = FL_WHITE
                elif d < 4.0:
                    px[x, y] = FL_CYAN
                elif d < 5.5:
                    px[x, y] = FL_AQUA
                elif d < 6.8:
                    px[x, y] = mix(BR_HI, FL_GREEN, 0.45)
                else:
                    px[x, y] = mix(GR_DARK, FL_DEEP, 0.55)
    save("acid_nozzle_lit.png" if lit else "acid_nozzle.png", img)


def make_acid_chimney_inner():
    """Dark sooty inner flue lining for open top chimney."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 131) - 0.5) * 0.12
            t = (y / 15.0) * 0.5 + v
            c = mix(hex_rgba("#121418"), GR_DARK, max(0.0, min(1.0, t)))
            if y % 5 == 0:
                c = mix(c, hex_rgba("#0d0e11"), 0.5)
            px[x, y] = c
    save("acid_chimney_inner.png", img)


def make_chlorine_flame():
    """12-frame smooth looping H2+Cl2 flame vertical strip (16x192) for cutout rendering."""
    w, h = 16, 16
    frames = 12
    img = Image.new("RGBA", (w, h * frames), (0, 0, 0, 0))
    px = img.load()
    for f in range(frames):
        phase = 2.0 * math.pi * f / frames
        y0 = f * h
        for y in range(h):
            # v = 0 at base of flame (bottom y=15), v = 1 at tip (top y=0)
            v = 1.0 - y / (h - 1.0)
            # Symmetric gentle sway centered in 16px frame so tips never clip UV borders
            sway = math.sin(phase - v * 3.8) * (0.30 + 0.78 * v) + math.cos(phase * 2.0 - v * 5.6) * (0.25 * v)
            cx = 7.5 + sway
            base_w = 5.6 * ((1.0 - v) ** 0.52)
            lick = math.sin(phase * 2.0 - v * 7.2) * 0.55 * v
            half_w = max(0.0, base_w + lick)
            # Occasional rising spark/wisp above the tip
            for x in range(w):
                dx = abs(x - cx)
                # Pixel edge ripple for classic MC flame look
                rip = (hash2(x, (y + f) % h, 211) - 0.5) * 0.45
                rn = (dx + rip) / max(0.35, half_w)
                if y == 15 and 4 <= x <= 11:
                    # Solid glowing anchor at burner nozzle
                    px[x, y0 + y] = FL_WHITE if 6 <= x <= 9 else FL_CYAN
                elif half_w > 0.35 and rn <= 1.0 and v < 0.96:
                    if rn < 0.34 and v < 0.62:
                        col = FL_WHITE
                    elif rn < 0.56 and v < 0.78:
                        col = FL_CYAN
                    elif rn < 0.78:
                        col = FL_AQUA
                    elif rn < 0.92:
                        col = FL_GREEN
                    else:
                        col = FL_DEEP
                    # Tip transitions toward greenish chlorine halo
                    if v > 0.78 and col in (FL_CYAN, FL_WHITE):
                        col = FL_AQUA
                    px[x, y0 + y] = col
        # Rising detached ember wisps near top
        for k in range(2):
            t = (f / frames + k * 0.5) % 1.0
            ey = int(round(12 - t * 11))
            ex = int(round(7.5 + math.sin(phase + k * 3.1 + t * 5.0) * 2.8))
            if 0 <= ey <= 13 and 2 <= ex <= 13 and px[ex, y0 + ey][3] == 0:
                px[ex, y0 + ey] = FL_CYAN if t < 0.55 else FL_GREEN
    save("chlorine_flame.png", img)
    save_mcmeta("chlorine_flame.png", frametime=2, interpolate=False)


def make_chlorine_flame_core():
    """8-frame bright white-cyan inner flame column (16x128) for solid/cutout core."""
    w, h = 16, 16
    frames = 8
    img = Image.new("RGBA", (w, h * frames), (0, 0, 0, 0))
    px = img.load()
    for f in range(frames):
        phase = 2.0 * math.pi * f / frames
        y0 = f * h
        for y in range(h):
            v = 1.0 - y / (h - 1.0)
            cx = 7.5 + math.sin(phase - v * 3.8) * (0.4 + 0.7 * v)
            hw = 4.6 * ((1.0 - v * 0.85) ** 0.55)
            for x in range(w):
                rn = abs(x - cx) / max(0.3, hw)
                if rn <= 1.0:
                    if rn < 0.45 and v < 0.75:
                        px[x, y0 + y] = FL_WHITE
                    elif rn < 0.75:
                        px[x, y0 + y] = FL_CYAN
                    else:
                        px[x, y0 + y] = FL_AQUA
    save("chlorine_flame_core.png", img)
    save_mcmeta("chlorine_flame_core.png", frametime=2, interpolate=False)


def make_pipe_flange_face():
    """16x16 cutout circular/octagonal copper-rimmed bolted pipe flange face (alpha-0 corners!) with dark bore."""
    n = 16
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    cx = cy = 7.5
    for y in range(n):
        for x in range(n):
            d = math.hypot(x - cx, y - cy)
            v = (hash2(x, y, 139) - 0.5) * 0.08
            if d > 7.75:
                continue  # round alpha-0 corners!
            elif d < 3.8:
                px[x, y] = hex_rgba("#111215", 255)
            elif d < 4.9:
                px[x, y] = mix(CU_DEEP, CU_MID, 0.25 if (x + y < 15) else 0.78)
            elif d < 6.0:
                px[x, y] = mix(CU_MID, CU_SPEC, 0.72 if (x + y < 15) else 0.22)
            elif d < 7.1:
                px[x, y] = mix(IR_DARK, IR_HI, (0.68 if (x + y < 15) else 0.30) + v)
            else:
                px[x, y] = IR_HI if (x + y < 15) else IR_DEEP
    # 8 radial rivets/bolts around the circular flange rim
    for rx, ry in ((3, 3), (12, 3), (3, 12), (12, 12), (7, 1), (8, 14), (1, 7), (14, 8)):
        px[rx, ry] = IR_SPEC
    save("pipe_flange_face.png", img)


def make_sprayer_copper_tank():
    """Hammered, riveted Create copper tank sheet with warm bevel & subtle vertical seam."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 149) - 0.5) * 0.12
            if b == 0:
                px[x, y] = CU_HI if (x == 0 or y == 0) else CU_DEEP
            elif b == 1:
                px[x, y] = CU_MID if (x == 1 or y == 1) else CU_DARK
            else:
                # Subtle brushed/hammered copper variation with gentle diagonal sheen
                sheen = 0.22 if abs((x - y) + 2) <= 2 else 0.0
                px[x, y] = mix(CU_DARK, CU_HI, max(0.0, min(1.0, 0.52 + sheen + v)))
    # Vertical panel seam
    for y in range(2, 14):
        px[7, y] = CU_DEEP
        px[8, y] = CU_HI
    # Rivet rows along top/bottom
    for rx in (2, 5, 10, 13):
        px[rx, 2] = CU_SPEC
        px[rx, 13] = CU_DEEP
    for ry in (5, 10):
        px[2, ry] = CU_SPEC
        px[13, ry] = CU_DEEP
    save("sprayer_copper_tank.png", img)


def make_sprayer_glass():
    """Cutout sight glass for rotary sprayer tank (alpha-0 interior) with crisp slim 1px brass bezel & glints."""
    n = 16
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                px[x, y] = BR_HI if (x == 0 or y == 0) else CU_DEEP
    # Crisp thin glazing glints (leave massive clear view of liquid!)
    for gx, gy in ((2, 2), (3, 2), (2, 3), (10, 4), (11, 3), (11, 4), (13, 12), (12, 13)):
        px[gx, gy] = hex_rgba("#eaf7fa", 255)
    # Corner rivets
    for rx, ry in ((0, 0), (15, 0), (0, 15), (15, 15)):
        px[rx, ry] = BR_SPEC
    save("sprayer_glass.png", img)


def make_sprayer_iron_housing():
    """Chunky Create industrial iron gearbox casing with beveled border, panel groove and hex bolts."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 157) - 0.5) * 0.09
            if b == 0:
                px[x, y] = IR_HI if (x == 0 or y == 0) else IR_DEEP
            elif b == 1:
                px[x, y] = mix(IR_MID, IR_HI, 0.55 if (x == 1 or y == 1) else 0.25)
            elif b == 2:
                px[x, y] = IR_DEEP if (x == 2 or y == 2) else IR_DARK
            else:
                px[x, y] = mix(IR_DARK, IR_MID, 0.52 + v)
    # Subtle center seam
    for x in range(3, 13):
        px[x, 7] = IR_DEEP
        px[x, 8] = IR_HI
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14), (7, 1), (8, 14)):
        px[rx, ry] = IR_SPEC
    save("sprayer_iron_housing.png", img)


def make_sprayer_pipe_copper():
    """Directional cylindrical copper pipe texture (bright warm rounded crest for 10-block readability!)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    band = [0.22, 0.40, 0.62, 0.84, 0.98, 1.00, 0.94, 0.80, 0.68, 0.56, 0.46, 0.36, 0.28, 0.22, 0.16, 0.12]
    for y in range(n):
        for x in range(n):
            s = band[y]
            v = (hash2(x, y, 163) - 0.5) * 0.05
            c = mix(CU_DEEP, CU_SPEC, max(0.0, min(1.0, s * 0.95 + v)))
            if x in (0, 8):
                c = mix(c, CU_DEEP, 0.32)
            elif x in (1, 9):
                c = mix(c, CU_SPEC, 0.28)
            px[x, y] = c
    save("sprayer_pipe_copper.png", img)


def make_sprayer_brass():
    """Smooth rounded Create brass coupling/collar/stay metal."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    band = [0.18, 0.35, 0.56, 0.76, 0.94, 0.98, 0.88, 0.74, 0.62, 0.52, 0.42, 0.34, 0.26, 0.20, 0.15, 0.12]
    for y in range(n):
        for x in range(n):
            s = band[y]
            v = (hash2(x, y, 173) - 0.5) * 0.06
            c = mix(BR_DEEP, BR_SPEC, max(0.0, min(1.0, s * 0.90 + v)))
            if x in (0, 15):
                c = mix(c, BR_DEEP, 0.4)
            px[x, y] = c
    for rx in (3, 12):
        px[rx, 4] = BR_SPEC
        px[rx, 11] = BR_DEEP
    save("sprayer_brass.png", img)


def make_sprayer_nozzle():
    """Dark machined iron nozzle with subtle brass rim accent."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    col_shade = [0.15, 0.32, 0.55, 0.78, 0.92, 0.84, 0.68, 0.52, 0.40, 0.32, 0.26, 0.22, 0.18, 0.14, 0.12, 0.10]
    for y in range(n):
        for x in range(n):
            s = col_shade[x]
            if y in (0, 1, 2):
                px[x, y] = mix(BR_DEEP, BR_SPEC, s * 0.85)
            elif y == 3:
                px[x, y] = IR_DEEP
            elif y >= 13:
                px[x, y] = mix(hex_rgba("#161516"), IR_DARK, s * 0.5)
            else:
                px[x, y] = mix(IR_DEEP, IR_SPEC, s * 0.80)
    save("sprayer_nozzle.png", img)


def make_sprayer_marker():
    """Muted Create valve-handle crimson marker band with cream/brass trim to make spin direction read afar."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    band = [0.28, 0.48, 0.70, 0.88, 1.00, 0.96, 0.84, 0.70, 0.58, 0.48, 0.38, 0.30, 0.24, 0.20, 0.16, 0.12]
    for y in range(n):
        for x in range(n):
            s = band[y]
            if x in (0, 15):
                px[x, y] = mix(BR_DEEP, BR_SPEC, s * 0.95)
            elif x in (1, 2, 13, 14):
                px[x, y] = hex_rgba("#f0e3c6") if s > 0.38 else hex_rgba("#bca882")
            else:
                px[x, y] = mix(RD_DARK, hex_rgba("#d95948"), s * 0.95)
    save("sprayer_marker.png", img)


# ==============================================================================
# Heavy Rotating Drums: Rotary Kiln, Ball Mill, Rod Mill
# ==============================================================================

# Kiln heat-stained boiler steel palette
KS_DEEP = hex_rgba("#222428")
KS_DARK = hex_rgba("#36393f")
KS_MID = hex_rgba("#4e525a")
KS_HI = hex_rgba("#696e77")
KS_SPEC = hex_rgba("#8a9099")
KS_RUST = hex_rgba("#6c4b36")
KS_SCORCH = hex_rgba("#48382e")

# Refractory firebrick palette (cold)
FB_MORTAR = hex_rgba("#2a2019")
FB_DEEP = hex_rgba("#5d412e")
FB_DARK = hex_rgba("#7e583d")
FB_MID = hex_rgba("#9c704f")
FB_HI = hex_rgba("#b78a64")

# Polished forged steel (tyre track & roller tread)
PL_DEEP = hex_rgba("#4d5661")
PL_DARK = hex_rgba("#6c7784")
PL_MID = hex_rgba("#8f9ba8")
PL_HI = hex_rgba("#b4c0cc")
PL_SPEC = hex_rgba("#d4dee8")

# Cooler manganese-steel mill shell palette
MS_DEEP = hex_rgba("#20262e")
MS_DARK = hex_rgba("#333c46")
MS_MID = hex_rgba("#485462")
MS_HI = hex_rgba("#647282")
MS_SPEC = hex_rgba("#8896a6")

# Cast-iron girth gear palette (greasy dark root + worn metallic flank)
GG_OIL = hex_rgba("#1b1a1b")
GG_DEEP = hex_rgba("#2c2a2c")
GG_DARK = hex_rgba("#413e40")
GG_MID = hex_rgba("#595457")
GG_HI = hex_rgba("#767073")
GG_SPEC = hex_rgba("#9e989c")


def make_kiln_shell():
    """Heavy riveted boiler-steel kiln shell (seamless tiling along Z/U and V) with subtle heat-stain patina."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 307) - 0.5) * 0.11
            # Smooth circumferential heat-oxidation & soot mottling (less noisy!)
            scorch = max(0.0, math.sin(x * 0.39 + y * 0.18) * 0.45 + (hash2(x // 4, y // 4, 311) - 0.48) * 0.65)
            base = mix(KS_DEEP, KS_MID, 0.56 + v)
            if scorch > 0.25:
                base = mix(base, KS_RUST if (y in range(3, 13)) else KS_SCORCH, min(0.42, (scorch - 0.25) * 0.65))
            # Staggered boiler-plate seams (horizontal at y=0,8; subtle vertical weld at x=0 or x=8)
            if y in (0, 8):
                base = mix(KS_DEEP, base, 0.22)
            elif y in (1, 9):
                base = mix(base, KS_HI, 0.30)
            elif y in (7, 15):
                base = mix(KS_DEEP, base, 0.55)
            elif (y < 8 and x == 0) or (y >= 8 and x == 8):
                base = mix(KS_DEEP, base, 0.32)
            elif (y < 8 and x == 1) or (y >= 8 and x == 9):
                base = mix(base, KS_HI, 0.22)
            px[x, y] = base
    # Subtle, crisp 1-pixel warm-steel rivet bumps (avoid harsh black/white polka-dot contrast!)
    for rx in (3, 7, 11, 14):
        px[rx, 2] = mix(px[rx, 2], KS_SPEC, 0.48)
        px[rx, 10] = mix(px[rx, 10], KS_SPEC, 0.48)
        px[rx, 6] = mix(px[rx, 6], KS_HI, 0.35)
        px[rx, 14] = mix(px[rx, 14], KS_HI, 0.35)
    save("kiln_shell.png", img)


def make_kiln_shell_hatch():
    """Bolted inspection manway hatch plate for rotary kiln shell so rotation reads clearly."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 317) - 0.5) * 0.10
            if b == 0:
                px[x, y] = KS_DEEP
            elif b == 1:
                px[x, y] = mix(KS_MID, KS_SPEC, 0.65 if (x == 1 or y == 1) else 0.15)
            elif b == 2:
                px[x, y] = mix(KS_DEEP, KS_DARK, 0.45)
            elif b == 3:
                px[x, y] = mix(KS_DARK, KS_HI, 0.58 + v)
            else:
                # Raised center door panel with slight warm scorch
                c = mix(KS_MID, KS_RUST, 0.22 + v)
                if y == 7:
                    c = KS_DEEP
                elif y == 8:
                    c = KS_HI
                px[x, y] = c
    # Perimeter hex bolts
    for bx, by in ((2, 2), (7, 2), (8, 2), (13, 2), (2, 7), (13, 7), (2, 13), (7, 13), (8, 13), (13, 13)):
        px[bx, by] = KS_SPEC
    # Brass latch handle accent in center
    px[6, 6] = BR_HI
    px[7, 6] = BR_SPEC
    px[8, 6] = BR_MID
    px[9, 6] = BR_DARK
    save("kiln_shell_hatch.png", img)


def _firebrick_grid(x, y):
    """Returns (is_mortar, brick_id, local_x, local_y) for a crisp staggered 16x16 firebrick pattern."""
    row = y // 4
    ly = y % 4
    offset = 4 if (row % 2 == 1) else 0
    sx = (x + offset) % 16
    col = sx // 8
    lx = sx % 8
    is_mortar = (ly == 3) or (lx == 7)
    return is_mortar, (row * 3 + col * 5), lx, ly


def make_kiln_firebrick():
    """Refractory alumina/magnesia firebrick lining (warm ochre-buff bricks, dark sooty mortar)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            is_mortar, bid, lx, ly = _firebrick_grid(x, y)
            if is_mortar:
                v = (hash2(x, y, 331) - 0.5) * 0.14
                px[x, y] = mix(FB_MORTAR, FB_DEEP, 0.25 + v)
            else:
                b_tone = hash2(bid, 7, 337)
                v = (hash2(x, y, 347) - 0.5) * 0.12
                c = mix(FB_DARK, FB_HI, 0.25 + b_tone * 0.55 + v)
                if ly == 0 or lx == 0:
                    c = mix(c, FB_HI, 0.30)
                elif ly == 2 or lx == 6:
                    c = mix(c, FB_DEEP, 0.35)
                px[x, y] = c
    save("kiln_firebrick.png", img)


def make_kiln_firebrick_hot():
    """Animated 8-frame incandescent glowing firebrick lining (16x128 vertical strip)."""
    n = 16
    frames = 8
    img = Image.new("RGBA", (n, n * frames))
    px = img.load()
    GL_DARK = hex_rgba("#521407")
    GL_RED = hex_rgba("#a82c0b")
    GL_ORG = hex_rgba("#eb6814")
    GL_YEL = hex_rgba("#ffb833")
    GL_HOT = hex_rgba("#fff2ad")
    for f in range(frames):
        phase = 2.0 * math.pi * f / frames
        y0 = f * n
        for y in range(n):
            for x in range(n):
                is_mortar, bid, lx, ly = _firebrick_grid(x, y)
                pulse = 0.5 + 0.5 * math.sin(phase + bid * 0.9 + x * 0.35 + y * 0.28)
                v = (hash2(x, y, 353) - 0.5) * 0.10
                if is_mortar:
                    # Darker glowing mortar seams so brick pattern stays super readable!
                    px[x, y0 + y] = mix(GL_DARK, GL_RED, 0.35 + 0.30 * pulse + v)
                else:
                    heat = 0.42 + 0.38 * pulse + (hash2(bid, 3, 359) - 0.5) * 0.24 + v
                    if lx in (2, 3, 4) and ly == 1:
                        heat += 0.18
                    if ly == 2 or lx == 6:
                        heat -= 0.16
                    if heat < 0.35:
                        c = mix(GL_RED, GL_ORG, max(0.0, heat / 0.35))
                    elif heat < 0.68:
                        c = mix(GL_ORG, GL_YEL, (heat - 0.35) / 0.33)
                    else:
                        c = mix(GL_YEL, GL_HOT, min(1.0, (heat - 0.68) / 0.32))
                    px[x, y0 + y] = c
    save("kiln_firebrick_hot.png", img)
    save_mcmeta("kiln_firebrick_hot.png", frametime=3, interpolate=True)


def make_tyre_track():
    """Machined oiled forged-steel riding-ring running face (clear contrast vs dark flanges, never chalk-white)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    # Groove shading across width (V): dark oil edge at flange contact, satin machined center track
    prof = [0.14, 0.30, 0.52, 0.68, 0.78, 0.84, 0.80, 0.72, 0.76, 0.84, 0.80, 0.66, 0.50, 0.28, 0.14, 0.10]
    for y in range(n):
        for x in range(n):
            s = prof[y]
            streak = (hash2(x // 3, y, 367) - 0.5) * 0.12
            v = (hash2(x, y, 373) - 0.5) * 0.06
            c = mix(PL_DEEP, PL_SPEC, max(0.0, min(1.0, s + streak + v)))
            if y in (0, 15):
                c = mix(c, GG_OIL, 0.52)
            elif x == 0:
                c = mix(c, PL_DEEP, 0.28)
            px[x, y] = c
    save("tyre_track.png", img)


def make_tyre_flange():
    """Dark forged steel riding-ring side flanges with crisp rim bevel highlight to frame the groove."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 379) - 0.5) * 0.12
            if y in (0, 15):
                px[x, y] = GG_OIL
            elif y in (1, 2):
                px[x, y] = mix(KS_MID, PL_HI, 0.52 + v)
            elif y in (13, 14):
                px[x, y] = mix(GG_DEEP, KS_DARK, 0.55 + v)
            else:
                c = mix(KS_DEEP, KS_DARK, 0.58 + v)
                if (x + y) % 7 == 0:
                    c = mix(c, KS_RUST, 0.20)
                px[x, y] = c
    # Subtle forged clamping key notches
    for kx in (3, 11):
        px[kx, 6] = KS_HI
        px[kx, 7] = KS_DEEP
        px[kx, 8] = KS_DEEP
    save("tyre_flange.png", img)


def make_ring_gear_iron():
    """Heavy cast-iron girth gear rim/web with bolted rim pattern and dark greasy recesses."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 383) - 0.5) * 0.12
            if y in (0, 15):
                px[x, y] = GG_OIL
            elif y in (1, 14):
                px[x, y] = mix(GG_DARK, GG_SPEC, 0.55 if y == 1 else 0.15)
            elif y in (7, 8):
                # Bold cast split-ring flange seam!
                px[x, y] = GG_OIL if y == 7 else GG_SPEC
            else:
                px[x, y] = mix(GG_OIL, GG_MID, 0.52 + v)
    # Chunky hex flange bolts with deeper contrast
    for bx in (2, 6, 10, 14):
        px[bx, 4] = GG_SPEC
        px[bx, 5] = GG_OIL
        px[bx, 11] = GG_SPEC
        px[bx, 12] = GG_OIL
    save("ring_gear_iron.png", img)


def make_ring_gear_tooth():
    """Chunky cast-iron gear tooth with greasy root, worn bright pitch-flank band and steel tip bevel."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        t = y / 15.0  # 0=tip (bright worn), 1=root (dark greasy)
        for x in range(n):
            v = (hash2(x, y, 389) - 0.5) * 0.09
            if x in (0, 15):
                c = mix(GG_DEEP, GG_HI, 0.55 if x == 0 else 0.15)
            elif t < 0.20:
                c = mix(GG_HI, GG_SPEC, 0.72 + v)
            elif t < 0.65:
                # Shiny worn contact pitch strip across tooth flank
                c = mix(GG_MID, GG_SPEC, 0.35 + v)
                if 0.32 <= t <= 0.50:
                    c = mix(c, PL_HI, 0.25)
            else:
                c = mix(GG_OIL, GG_DARK, max(0.0, 1.0 - (t - 0.65) * 2.2) + v)
            px[x, y] = c
    save("ring_gear_tooth.png", img)


def make_drum_roller_face():
    """Forged steel carrying-roller running tread with bright wear center and beveled rims."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    prof = [0.22, 0.45, 0.72, 0.88, 0.96, 1.00, 0.95, 0.86, 0.90, 0.98, 0.94, 0.80, 0.60, 0.38, 0.24, 0.15]
    for y in range(n):
        for x in range(n):
            s = prof[y]
            v = (hash2(x, y, 397) - 0.5) * 0.08
            c = mix(PL_DEEP, PL_SPEC, max(0.0, min(1.0, s * 0.92 + v)))
            if y in (0, 15):
                c = mix(GG_DEEP, PL_DARK, 0.35)
            elif x in (0, 8):
                # Faint machined rotation tick mark
                c = mix(c, PL_DEEP, 0.28)
            px[x, y] = c
    save("drum_roller_face.png", img)


def make_drum_roller_side():
    """Roller end face with radial cast-iron hub, recessed web, 6 bright bolts & spin-indicator notch."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    cx = cy = 7.5
    for y in range(n):
        for x in range(n):
            d = math.hypot(x - cx, y - cy)
            v = (hash2(x, y, 401) - 0.5) * 0.08
            if d > 6.8:
                px[x, y] = mix(PL_DARK, PL_HI, 0.72 if (x + y < 15) else 0.25)
            elif d > 4.6:
                px[x, y] = mix(KS_DEEP, KS_MID, 0.42 + v)
            elif d > 2.6:
                px[x, y] = mix(GG_DARK, GG_HI, 0.65 if (x + y < 15) else 0.30)
            else:
                px[x, y] = BR_HI if (x + y < 15) else BR_DARK
    # 6 bright bolts arranged around the web + 1 brass index mark so spin is unmistakable
    for i in range(6):
        ang = i * math.pi / 3.0
        bx = int(round(cx + math.cos(ang) * 5.2))
        by = int(round(cy + math.sin(ang) * 5.2))
        px[bx, by] = BR_SPEC if i == 0 else PL_SPEC
    save("drum_roller_side.png", img)


def make_heavy_frame_iron():
    """Chunky riveted structural cast-iron girder plate matching Create industrial iron."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 409) - 0.5) * 0.10
            if b == 0:
                px[x, y] = IR_HI if (x == 0 or y == 0) else IR_DEEP
            elif b == 1:
                px[x, y] = mix(IR_MID, IR_HI, 0.52 if (x == 1 or y == 1) else 0.18)
            elif b == 2:
                px[x, y] = IR_DEEP if (x == 2 or y == 2) else IR_DARK
            else:
                c = mix(IR_DARK, IR_MID, 0.48 + v)
                # Subtle vertical rust/grease drip near bottom
                if y >= 10 and (x in (4, 11)):
                    c = mix(c, KS_RUST, 0.25)
                if y == 7:
                    c = mix(c, IR_DEEP, 0.45)
                elif y == 8:
                    c = mix(c, IR_HI, 0.35)
                px[x, y] = c
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14), (7, 1), (8, 14)):
        px[rx, ry] = IR_SPEC
    save("heavy_frame_iron.png", img)


def make_heavy_frame_top():
    """Machined cast-iron bedplate top surface with recessed oil trough and perimeter anchor bolts."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 419) - 0.5) * 0.10
            if b == 0:
                px[x, y] = IR_HI if (x == 0 or y == 0) else IR_DEEP
            elif b == 1:
                px[x, y] = mix(IR_MID, IR_SPEC, 0.35 + v)
            elif b == 2:
                px[x, y] = GG_OIL
            else:
                # Subtle diamond tread / brushed bedplate
                tread = 0.14 if (x + y) % 4 == 0 else -0.06
                px[x, y] = mix(IR_DEEP, IR_MID, 0.46 + tread + v)
    for bx, by in ((1, 1), (5, 1), (10, 1), (14, 1), (1, 14), (5, 14), (10, 14), (14, 14)):
        px[bx, by] = IR_SPEC
    save("heavy_frame_top.png", img)


def make_bearing_block():
    """Cast-iron pillow-block bearing housing with split cap seam, clamping bolts and brass grease rim."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 421) - 0.5) * 0.10
            if b == 0:
                px[x, y] = IR_HI if (x == 0 or y == 0) else IR_DEEP
            elif y == 7:
                px[x, y] = GG_OIL
            elif y == 8:
                px[x, y] = IR_SPEC
            else:
                px[x, y] = mix(IR_DARK, IR_HI, 0.45 + v)
    # Clamping bolts
    for bx, by in ((2, 3), (13, 3), (2, 12), (13, 12)):
        px[bx, by] = IR_SPEC
        px[bx, by + 1] = IR_DEEP
    # Brass bearing bushing ring in center
    cx = cy = 7.5
    for y in range(4, 12):
        for x in range(4, 12):
            d = math.hypot(x - cx, y - cy)
            if 2.2 <= d <= 3.6:
                px[x, y] = BR_HI if (x + y < 15) else BR_DARK
            elif d < 2.2:
                px[x, y] = GG_OIL
    save("bearing_block.png", img)


def make_mill_ball_shell():
    """Ball mill armor plate: cooler slate-iron with chunky recessed liner-bolt rows!"""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 431) - 0.5) * 0.12
            c = mix(MS_DARK, MS_HI, 0.48 + v)
            if y in (0, 8):
                c = mix(MS_DEEP, c, 0.25)
            elif y in (1, 9):
                c = mix(c, MS_SPEC, 0.35)
            elif x in (0, 15):
                c = mix(MS_DEEP, c, 0.45)
            px[x, y] = c
    # Dense unmistakable liner-bolt heads (bright square washer + dark nut shadow)
    for by in (3, 11):
        for bx in (2, 6, 10, 13):
            px[bx, by] = MS_SPEC
            px[bx + 1 if bx < 15 else bx, by] = MS_HI
            px[bx, by + 1] = MS_DEEP
            px[bx + 1 if bx < 15 else bx, by + 1] = MS_DEEP
    save("mill_ball_shell.png", img)


def make_mill_rod_shell():
    """Rod mill stave shell: bold lengthwise steel wear-ribs running strictly along Z (vertical/horizontal strips)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    # Strong repeating 4-pixel lengthwise rib profile along X (maps cleanly to axial Z!)
    rib = [0.12, 0.85, 0.55, 0.22]
    for y in range(n):
        for x in range(n):
            s = rib[x % 4]
            v = (hash2(x, y, 439) - 0.5) * 0.08
            c = mix(MS_DEEP, MS_SPEC, max(0.0, min(1.0, s * 0.88 + v)))
            # Circumferential clamping strap seams at y=0, 8
            if y == 0:
                c = mix(c, GG_OIL, 0.55)
            elif y == 1:
                c = mix(c, KS_HI, 0.30)
            elif y in (8,):
                c = mix(c, GG_OIL, 0.35)
            px[x, y] = c
    # Strap bolts along ribs
    for rx in (1, 5, 9, 13):
        px[rx, 2] = BR_HI if rx % 8 == 1 else MS_SPEC
        px[rx, 10] = MS_SPEC
    save("mill_rod_shell.png", img)


def make_mill_end_plate():
    """Heavy cast-iron mill end-head / discharge mouth plate with radial stiffness shading & perimeter bolts."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 443) - 0.5) * 0.10
            if b == 0:
                px[x, y] = MS_DEEP
            elif b == 1:
                px[x, y] = mix(MS_MID, MS_SPEC, 0.65 if (x == 1 or y == 1) else 0.18)
            else:
                rib = 0.22 if ((x - y) % 5 == 0) else 0.0
                px[x, y] = mix(MS_DARK, MS_HI, 0.44 + rib + v)
    for bx in (2, 7, 13):
        px[bx, 2] = MS_SPEC
        px[bx, 13] = MS_DEEP
    save("mill_end_plate.png", img)


def make_mill_charge_ball():
    """What a polished ball mirrors, from its top to its bottom: sky, horizon, a glimmer from below."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    tone = [1, .97, .86, .74, .66, .58, .5, .4, .28, .2, .16, .18, .24, .3, .32, .3]
    for y in range(n):
        for x in range(n):
            px[x, y] = mix(MS_DEEP, PL_SPEC, max(0.0, min(1.0, tone[y] + (hash2(x, y, 449) - 0.5) * 0.09)))
    save("mill_charge_ball.png", img)


def make_mill_charge_rod():
    """Burnished high-carbon steel grinding rod with bold cylindrical highlight along the rod axis."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    band = [0.16, 0.34, 0.58, 0.82, 0.98, 1.00, 0.88, 0.70, 0.54, 0.42, 0.34, 0.28, 0.22, 0.18, 0.14, 0.12]
    for y in range(n):
        for x in range(n):
            s = band[x]
            v = (hash2(x, y, 457) - 0.5) * 0.08
            c = mix(MS_DEEP, PL_SPEC, max(0.0, min(1.0, s * 0.95 + v)))
            if y in (0, 15):
                c = mix(c, BR_MID, 0.18)  # subtle ground end-ring warmth
            elif y % 5 == 0:
                c = mix(c, MS_DEEP, 0.16)
            px[x, y] = c
    save("mill_charge_rod.png", img)


def make_kiln_hood_steel():
    """Soot-darkened static steel feed hood with warm refractory rust/dust patina & heavy bevel frame."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 461) - 0.5) * 0.12
            if b == 0:
                px[x, y] = KS_HI if (x == 0 or y == 0) else GG_OIL
            elif b == 1:
                px[x, y] = mix(KS_DARK, KS_MID, 0.55 if (x == 1 or y == 1) else 0.15)
            else:
                # Subtle soot-gradient and dust streaks
                c = mix(GG_DEEP, KS_MID, 0.38 + (1.0 - y / 15.0) * 0.18 + v)
                if hash2(x, y, 463) > 0.72:
                    c = mix(c, KS_RUST, 0.28)
                px[x, y] = c
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[rx, ry] = KS_SPEC
    save("kiln_hood_steel.png", img)


# ==============================================================================
# Solids Handling: Jaw Crusher, Bucket Elevator, Vibrating Screen
# ==============================================================================


def make_crusher_jaw_plate():
    """Corrugated manganese-steel jaw crusher liner with polished horizontal teeth and dark troughs."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    # Strong 4px repeating sawtooth/corrugated tooth profile along Y
    # 0=bright polished crest, 1=worn upper flank, 2=shadowed lower flank, 3=deep dust trough
    tooth = [0.98, 0.62, 0.24, 0.08]
    for y in range(n):
        row = y % 4
        s = tooth[row]
        for x in range(n):
            v = (hash2(x, y, 503) - 0.5) * 0.10
            if x in (0, 15):
                # Slight cast side border wear
                c = mix(MS_DEEP, MS_MID, s * 0.55)
            elif x in (7, 8) and row in (1, 2):
                # Subtle center vertical split/casting line between wear segments
                c = mix(GG_OIL, MS_DARK, 0.35 + v)
            else:
                c = mix(GG_DEEP, PL_SPEC, max(0.0, min(1.0, s * 0.92 + v)))
                # Faint limestone dust settled in deep troughs
                if row == 3 and hash2(x, y, 509) > 0.55:
                    c = mix(c, hex_rgba("#8e877a"), 0.25)
            px[x, y] = c
    # Recessed mounting bolt pockets
    for bx, by in ((3, 2), (12, 2), (3, 10), (12, 10)):
        px[bx, by] = GG_OIL
        px[bx, by + 1] = MS_HI
    save("crusher_jaw_plate.png", img)


def make_crusher_flywheel_rim():
    """Plain mid-grey machined steel flywheel outer tread (no glaring white highlights or segment stripes)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    # Flat satin mid-grey band with subtle dark bevel shoulders at top/bottom edges only
    prof = [0.16, 0.34, 0.56, 0.62, 0.65, 0.66, 0.64, 0.62, 0.64, 0.66, 0.65, 0.62, 0.56, 0.34, 0.16, 0.12]
    for y in range(n):
        s = prof[y]
        for x in range(n):
            # Subtle circumferential brushed grain along X (no vertical dark ticks separating segments!)
            v = (hash2(x, y, 521) - 0.5) * 0.05
            if y in (0, 15):
                c = IR_DEEP
            elif y in (1, 14):
                c = mix(IR_DARK, MS_MID, 0.55 if y == 1 else 0.35)
            else:
                c = mix(MS_DEEP, MS_HI, max(0.0, min(1.0, s + v)))
            px[x, y] = c
    save("crusher_flywheel_rim.png", img)


def make_crusher_counterweight():
    """Muted Create industrial crimson counterweight block with brass corner rivets for unmistakable spin."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 523) - 0.5) * 0.10
            if b == 0:
                px[x, y] = BR_HI if (x == 0 or y == 0) else BR_DEEP
            elif b == 1:
                px[x, y] = mix(BR_DARK, BR_MID, 0.65 if (x == 1 or y == 1) else 0.25)
            else:
                # Subtle brushed muted red cast paint
                band = 0.16 if y in (5, 6, 7) else 0.0
                px[x, y] = mix(RD_DEEP, RD_HI, max(0.0, min(1.0, 0.52 + band + v)))
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[rx, ry] = BR_SPEC
    save("crusher_counterweight.png", img)


def make_elevator_casing_panel():
    """Dark riveted sheet-steel bucket elevator casing panel with vertical stiffening ribs."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 541) - 0.5) * 0.09
            if x in (0, 15):
                px[x, y] = IR_DEEP
            elif x == 1:
                px[x, y] = mix(IR_MID, IR_HI, 0.55 + v)
            elif x == 14:
                px[x, y] = mix(IR_DEEP, IR_DARK, 0.5 + v)
            elif x in (7, 8):
                # Subtle pressed center stiffener crease
                px[x, y] = IR_DEEP if x == 7 else mix(IR_MID, IR_HI, 0.5)
            else:
                px[x, y] = mix(IR_DARK, IR_MID, 0.44 + v)
            # Subtle horizontal flange seam at top/bottom to tile seamlessly
            if y == 0:
                px[x, y] = mix(px[x, y], IR_HI, 0.25)
            elif y == 15:
                px[x, y] = mix(px[x, y], GG_OIL, 0.35)
    for ry in (3, 7, 11):
        px[2, ry] = IR_SPEC
        px[13, ry] = IR_HI
    save("elevator_casing_panel.png", img)


def make_elevator_bucket():
    """Bright galvanised steel elevator scoop with warm brass/copper wear lip so buckets pop against dark casing."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    GV_DARK = hex_rgba("#6e7a86")
    GV_MID = hex_rgba("#99a6b3")
    GV_HI = hex_rgba("#bcc8d4")
    GV_SPEC = hex_rgba("#dce5ee")
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 557) - 0.5) * 0.09
            if y == 0:
                px[x, y] = BR_SPEC if 1 <= x <= 14 else BR_HI
            elif y == 1:
                px[x, y] = BR_HI if (x % 3 != 0) else BR_MID
            elif y == 2:
                px[x, y] = BR_DARK
            elif b == 0:
                px[x, y] = GV_DARK
            elif b == 1:
                px[x, y] = mix(GV_MID, GV_SPEC, 0.65 if (x == 1 or y == 1) else 0.20)
            else:
                # Subtle galvanised spangle sheen (clearly bright vs dark casing!)
                spangle = (hash2(x // 2, y // 2, 563) - 0.5) * 0.16
                grad = (1.0 - y / 15.0) * 0.18
                px[x, y] = mix(GV_MID, GV_SPEC, max(0.0, min(1.0, 0.42 + grad + spangle + v)))
    # Crisp dark rivet heads along corners for scale
    for rx, ry in ((2, 4), (13, 4), (2, 12), (13, 12), (7, 13), (8, 13)):
        px[rx, ry] = MS_DEEP
    save("elevator_bucket.png", img)


def make_elevator_chain():
    """Heavy dark greased steel roller-chain links tiling vertically along Y with brass pin heads."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        # 4px vertical pitch -> 4 crisp links per 16px tile
        ly = y % 4
        for x in range(n):
            v = (hash2(x, y, 569) - 0.5) * 0.08
            if x in (0, 15):
                px[x, y] = GG_OIL
            elif x in (1, 2, 13, 14):
                # Side link plates
                c = mix(GG_DARK, GG_HI, 0.55 if ly in (0, 1) else 0.18)
                if ly == 1 and x in (2, 13):
                    c = BR_HI  # brass pin end!
                px[x, y] = c
            elif ly in (0, 2):
                # Cross roller barrel
                px[x, y] = mix(MS_DARK, PL_HI, 0.72 + v) if ly == 0 else GG_OIL
            elif ly == 1:
                px[x, y] = mix(MS_MID, MS_HI, 0.55 + v)
            else:
                # Deep gap between rollers
                px[x, y] = GG_OIL
    save("elevator_chain.png", img)


def make_screen_mesh():
    """Cutout woven steel/brass vibrating wire screen mesh (alpha-0 holes for clear see-through!)."""
    n = 16
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    # 4px pitch -> 1px thick crisp wire, 3x3 open square hole (very readable & see-through!)
    for y in range(n):
        for x in range(n):
            wx = (x % 4 == 0)
            wy = (y % 4 == 0)
            if not wx and not wy:
                continue  # transparent cutout hole!
            if wx and wy:
                # Over-under weave crossing highlight
                over_x = ((x // 4) + (y // 4)) % 2 == 0
                px[x, y] = PL_SPEC if over_x else BR_HI
            elif wx:
                v = (hash2(x, y, 577) - 0.5) * 0.12
                px[x, y] = mix(MS_MID, PL_HI, 0.55 + v)
            else:
                v = (hash2(x, y, 587) - 0.5) * 0.12
                px[x, y] = mix(MS_DARK, PL_SPEC, 0.45 + v)
    save("screen_mesh.png", img)


def make_screen_spring():
    """Heavy industrial coil-spring texture with crisp bright coils and deep dark recesses."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        # 4px pitch -> 4 thick stacked helical coils
        row = y % 4
        for x in range(n):
            # Subtle diagonal coil slant across cylinder
            phase = (y + x * 0.18) % 4.0
            cyl = 0.25 + 0.75 * math.sin(math.pi * (x + 0.5) / n)
            if phase < 1.0:
                c = mix(BR_DARK, BR_SPEC, cyl * 0.92)
            elif phase < 2.2:
                c = mix(BR_DEEP, BR_HI, cyl * 0.75)
            elif phase < 3.0:
                c = mix(GG_OIL, BR_DEEP, cyl * 0.35)
            else:
                c = GG_OIL
            px[x, y] = c
    save("screen_spring.png", img)


# ==============================================================================
# Rotary Drum Vacuum Filter
# ==============================================================================


def make_filter_cloth():
    """Medium damp woven canvas vacuum filter cloth so snow-white crystal cake pops clearly against it."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    CL_LO = hex_rgba("#7a7063")
    CL_MID = hex_rgba("#94897a")
    CL_HI = hex_rgba("#afa392")
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 601) - 0.5) * 0.09
            weave = 0.12 if ((x + y) % 2 == 0) else -0.06
            # Subtle underlying drainage grid lines every 4px
            if x % 4 == 0 or y % 4 == 0:
                c = mix(CL_LO, CL_MID, 0.25 + v)
            else:
                c = mix(CL_MID, CL_HI, max(0.0, min(1.0, 0.45 + weave + v)))
            px[x, y] = c
    save("filter_cloth.png", img)


def make_filter_cloth_seam():
    """Filter cloth division-bar seam with darker canvas flap and brass caulking studs so spin reads clearly."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    CL_DARK = hex_rgba("#595045")
    CL_MID = hex_rgba("#8e8374")
    CL_HI = hex_rgba("#a89c8b")
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 607) - 0.5) * 0.08
            if y in (6, 7, 8, 9):
                # Darker stitched division seam bar running horizontally across full drum width
                if y in (6, 9):
                    c = mix(BZ_DEEP, CL_DARK, 0.35)
                else:
                    c = mix(CL_DARK, BZ_MID, 0.55 + v)
            else:
                weave = 0.10 if ((x + y) % 2 == 0) else -0.05
                c = mix(CL_MID, CL_HI, max(0.0, min(1.0, 0.45 + weave + v)))
            px[x, y] = c
    # Brass caulking studs along the division seam
    for rx in (2, 6, 10, 14):
        px[rx, 7] = BR_HI
        px[rx, 8] = BR_DARK
    save("filter_cloth_seam.png", img)


def make_filter_cake():
    """Nearly white sparkling crystalline filter cake (tinted by renderer's cakeColor)."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = hash2(x, y, 613)
            # Subtle cool-grey micro-facets among bright snow-white crystal grains
            if v > 0.72:
                px[x, y] = hex_rgba("#ffffff")
            elif v > 0.32:
                px[x, y] = hex_rgba("#f0f2f4")
            elif v > 0.12:
                px[x, y] = hex_rgba("#e2e6ea")
            else:
                px[x, y] = hex_rgba("#d4d9df")
    save("filter_cake.png", img)


def _make_colored_pipe_flange(name, rim_dark, rim_mid, rim_hi):
    """Bolted circular cutout-style industrial pipe flange with color-coded rim ring."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    cx = cy = 7.5
    for y in range(n):
        for x in range(n):
            d = math.hypot(x - cx, y - cy)
            v = (hash2(x, y, 619) - 0.5) * 0.08
            if d < 3.4:
                px[x, y] = hex_rgba("#121316")
            elif d < 5.2:
                px[x, y] = mix(rim_dark, rim_hi, (0.72 if (x + y < 15) else 0.25) + v)
            elif d < 6.8:
                px[x, y] = mix(rim_dark, rim_mid, 0.55 + v)
            else:
                px[x, y] = mix(IR_DEEP, IR_MID, 0.45 + v)
    for rx, ry in ((3, 3), (12, 3), (3, 12), (12, 12), (7, 1), (8, 14), (1, 7), (14, 8)):
        px[rx, ry] = IR_SPEC
    save(name, img)


def make_filter_pipe_flanges():
    # Slurry in: warm copper/amber
    _make_colored_pipe_flange("filter_flange_slurry.png", CU_DARK, CU_MID, CU_SPEC)
    # Wash water in: crisp ocean teal/blue
    _make_colored_pipe_flange("filter_flange_water.png", SEA_DEEP, SEA_MID, SEA_FOAM)
    # Vacuum filtrate out: muted industrial crimson
    _make_colored_pipe_flange("filter_flange_filtrate.png", RD_DEEP, RD_MID, RD_HI)


# ==============================================================================
# Multiple Hearth Roaster (Herreshoff Pyrite Furnace)
# ==============================================================================


def make_roaster_brick():
    """Industrial red-brown refractory masonry brick with soot weathering and crisp recessed mortar."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    RB_MORTAR = hex_rgba("#231915")
    RB_DEEP = hex_rgba("#4a251a")
    RB_DARK = hex_rgba("#643222")
    RB_MID = hex_rgba("#7f412c")
    RB_HI = hex_rgba("#995238")
    for y in range(n):
        row = y // 4
        ly = y % 4
        offset = 4 if (row % 2 == 1) else 0
        for x in range(n):
            sx = (x + offset) % 16
            col = sx // 8
            lx = sx % 8
            if ly == 3 or lx == 7:
                v = (hash2(x, y, 701) - 0.5) * 0.14
                px[x, y] = mix(RB_MORTAR, RB_DEEP, 0.25 + v)
            else:
                bid = row * 3 + col * 5
                bt = hash2(bid, 11, 709)
                v = (hash2(x, y, 719) - 0.5) * 0.12
                c = mix(RB_DARK, RB_HI, 0.22 + bt * 0.58 + v)
                if ly == 0 or lx == 0:
                    c = mix(c, RB_HI, 0.28)
                elif ly == 2 or lx == 6:
                    c = mix(c, RB_DEEP, 0.36)
                # Subtle furnace soot patchiness
                if hash2(x // 2, y // 2, 727) > 0.72:
                    c = mix(c, hex_rgba("#2a1c17"), 0.28)
                px[x, y] = c
    save("roaster_brick.png", img)


def make_roaster_bed_cold():
    """Dark cold pyrite ore & iron-oxide cinder bed with sparse metallic brassy pyrite flecks."""
    n = 32  # stretched over a slab of about 38 units
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = hash2(x, y, 733)
            clump = hash2(x // 2, y // 2, 739)
            c = mix(hex_rgba("#1c1715"), hex_rgba("#4a3e37"), clump * 0.65 + v * 0.35)
            # Sparse unburned brass-gold pyrite specks
            if v > 0.90:
                c = mix(c, hex_rgba("#a88b3a"), 0.72)
            elif v < 0.12:
                c = mix(c, hex_rgba("#6a3b2a"), 0.45)  # reddish ferric oxide cinder hint
            px[x, y] = c
    save("roaster_bed_cold.png", img)


def make_roaster_bed_embers():
    """Incandescent roasting pyrite bed (deep red/orange glowing veins on black cinder, NOT plain magma)."""
    n = 32  # stretched over a slab of about 38 units
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            # Smooth branching glowing patch field with sharp dark charred islands
            f1 = math.sin(x * 0.62 + y * 0.45) * 0.5 + 0.5
            f2 = math.cos(x * 0.41 - y * 0.73 + 1.2) * 0.5 + 0.5
            n1 = hash2(x // 2, y // 2, 743)
            n2 = hash2(x, y, 751)
            heat = f1 * 0.36 + f2 * 0.34 + n1 * 0.22 + (n2 - 0.5) * 0.22
            if heat < 0.46:
                # Cool black/dark-charred cinder crust (leaves strong dark contrast!)
                px[x, y] = mix(hex_rgba("#160d09"), hex_rgba("#2d160e"), max(0.0, heat / 0.46))
            elif heat < 0.66:
                # Deep smouldering cherry red
                t = (heat - 0.46) / 0.20
                px[x, y] = mix(hex_rgba("#521208"), hex_rgba("#b8290b"), t)
            elif heat < 0.84:
                # Fiery roasting orange
                t = (heat - 0.66) / 0.18
                px[x, y] = mix(hex_rgba("#d4470c"), hex_rgba("#f58319"), t)
            else:
                # Sparse golden-amber hotspots
                t = min(1.0, (heat - 0.84) / 0.16)
                px[x, y] = mix(hex_rgba("#ff9f24"), hex_rgba("#ffe07d"), t)
    save("roaster_bed_embers.png", img)


def make_roaster_grate():
    """Cutout cast-iron burner grate (alpha-0 slots) for center of base hearth floor."""
    n = 16
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b <= 1:
                px[x, y] = IR_HI if (x <= 1 or y <= 1) else IR_DEEP
            elif x % 4 == 0 or y in (7, 8):
                v = (hash2(x, y, 757) - 0.5) * 0.10
                px[x, y] = mix(IR_DEEP, IR_MID, 0.55 + v)
    save("roaster_grate.png", img)


def make_roaster_glass():
    """Cutout heat-resistant furnace observation glass (32x32, mostly alpha-0) with slim frame,
    subtle corner soot, and crisp diagonal glints so glowing beds & arms stay clearly readable."""
    n = 32
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                px[x, y] = IR_HI if (x == 0 or y == 0) else IR_DEEP
            elif b == 1:
                px[x, y] = IR_DARK if (x % 6 == 0 or y % 6 == 0) else IR_MID
            else:
                # Subtle opaque soot flecks strictly hugging the outer corners (no translucency!)
                d_corner = min(
                    math.hypot(x - 1, y - 1),
                    math.hypot(x - (n - 2), y - 1),
                    math.hypot(x - 1, y - (n - 2)),
                    math.hypot(x - (n - 2), y - (n - 2)),
                )
                if d_corner < 4.2 and (x + y) % 2 == 0 and hash2(x, y, 761) > 0.35:
                    px[x, y] = hex_rgba("#2b231e", 255)
    # Corner brass glazing rivets
    for rx, ry in ((1, 1), (n - 2, 1), (1, n - 2), (n - 2, n - 2)):
        px[rx, ry] = BR_HI
    # Crisp slender diagonal specular glints (leave massive clear view!)
    glints = [
        (5, 4), (6, 4), (4, 5), (5, 5), (4, 6),
        (7, 5), (6, 6), (5, 7),
        (22, 10), (23, 9), (23, 10), (22, 11), (24, 11),
        (25, 25), (26, 24), (26, 25), (24, 26),
    ]
    for gx, gy in glints:
        px[gx, gy] = hex_rgba("#d8e6ea", 255)
    save("roaster_glass.png", img)


def make_roaster_peephole():
    """Cutout cast-iron & brass peephole bezel (16x16, alpha-0 center) for side inspection doors."""
    n = 16
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    cx = cy = 7.5
    for y in range(n):
        for x in range(n):
            d = math.hypot(x - cx, y - cy)
            if d > 5.0:
                if min(x, y, n - 1 - x, n - 1 - y) == 0:
                    px[x, y] = IR_DEEP
                elif d > 6.2:
                    px[x, y] = mix(IR_DARK, IR_HI, 0.55 if (x + y < 15) else 0.25)
                else:
                    px[x, y] = BR_HI if (x + y < 15) else BR_DARK
    # Corner mounting bolts
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[rx, ry] = IR_SPEC
    # Crisp diagonal glass glint inside the peephole aperture
    for gx, gy in ((5, 5), (6, 5), (5, 6), (10, 10)):
        px[gx, gy] = hex_rgba("#dce8ec", 255)
    save("roaster_peephole.png", img)


def make_roaster_door():
    """Heavy cast-iron gas-tight furnace inspection door with sealing rim, dog bolts & soot patina."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            v = (hash2(x, y, 769) - 0.5) * 0.10
            if b == 0:
                px[x, y] = GG_OIL
            elif b == 1:
                px[x, y] = mix(IR_MID, IR_SPEC, 0.5 if (x == 1 or y == 1) else 0.15)
            elif b == 2:
                px[x, y] = IR_DEEP
            else:
                c = mix(IR_DARK, IR_MID, 0.44 + v)
                if hash2(x, y, 773) > 0.72:
                    c = mix(c, KS_RUST, 0.24)
                px[x, y] = c
    for rx, ry in ((2, 2), (7, 2), (8, 2), (13, 2), (2, 13), (7, 13), (8, 13), (13, 13)):
        px[rx, ry] = IR_SPEC
    save("roaster_door.png", img)


def main():
    make_electrolyzer()
    make_settling_basin()
    make_hydrogen_burner(lit=False)
    make_hydrogen_burner(lit=True)
    make_seawater_intake()
    make_acid_graphite()
    make_acid_graphite_ribbed()
    make_acid_flange_side()
    make_acid_flange_top()
    make_copper_band()
    make_acid_brass_trim(lit=False)
    make_acid_brass_trim(lit=True)
    make_acid_sight_glass(lit=False)
    make_acid_sight_glass(lit=True)
    make_acid_nozzle(lit=False)
    make_acid_nozzle(lit=True)
    make_acid_chimney_inner()
    make_chlorine_flame()
    make_chlorine_flame_core()
    make_pipe_flange_face()
    make_sprayer_copper_tank()
    make_sprayer_glass()
    make_sprayer_iron_housing()
    make_sprayer_pipe_copper()
    make_sprayer_brass()
    make_sprayer_nozzle()
    make_sprayer_marker()
    make_kiln_shell()
    make_kiln_shell_hatch()
    make_kiln_firebrick()
    make_kiln_firebrick_hot()
    make_tyre_track()
    make_tyre_flange()
    make_ring_gear_iron()
    make_ring_gear_tooth()
    make_drum_roller_face()
    make_drum_roller_side()
    make_heavy_frame_iron()
    make_heavy_frame_top()
    make_bearing_block()
    make_mill_ball_shell()
    make_mill_rod_shell()
    make_mill_end_plate()
    make_mill_charge_ball()
    make_mill_charge_rod()
    make_kiln_hood_steel()
    make_crusher_jaw_plate()
    make_crusher_flywheel_rim()
    make_crusher_counterweight()
    make_elevator_casing_panel()
    make_elevator_bucket()
    make_elevator_chain()
    make_screen_mesh()
    make_screen_spring()
    make_filter_cloth()
    make_filter_cloth_seam()
    make_filter_cake()
    make_filter_pipe_flanges()
    make_roaster_brick()
    make_roaster_bed_cold()
    make_roaster_bed_embers()
    make_roaster_grate()
    make_roaster_glass()
    make_roaster_peephole()
    make_roaster_door()
    print("Generated machine textures in", TEX)


if __name__ == "__main__":
    main()
