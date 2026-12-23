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
    print("Generated machine textures in", TEX)


if __name__ == "__main__":
    main()
