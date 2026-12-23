"""Unified Create brass/bronze/steel/copper pixel-art generator for the 8 core process machine blocks.

Redraws:
  - cube_all casings: compressor, electrolyzer, heat_exchanger, settling_basin
  - instrument faces: hydrogen_burner, hydrogen_burner_lit, seawater_intake, effluent_outfall
"""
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


def make_compressor():
    """Steel & brass gas compressor with horizontal cooling fins and micro pressure gauge."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    draw_casing_frame(px, ST_DEEP, ST_MID, ST_HI, n)

    # Horizontal cooling fins across middle
    for y in range(4, 13):
        for x in range(3, 13):
            if y in (5, 7, 9, 11):
                px[x, y] = BZ_DEEP
            elif y in (6, 8, 10):
                px[x, y] = mix(ST_MID, ST_HI, 0.45 + (hash2(x, y, 3) - 0.5) * 0.2)
            else:
                px[x, y] = ST_DARK

    # Vertical brass clamping ribs on both sides of the fin stack
    for y in range(3, 13):
        px[3, y] = BR_DARK
        px[4, y] = BR_MID if y not in (3, 12) else BR_SPEC
        px[11, y] = BR_MID if y not in (3, 12) else BR_SPEC
        px[12, y] = BR_DARK

    # Top-right micro dial gauge (brass rim + cream face + red high-pressure tick)
    px[11, 3] = BR_SPEC
    px[12, 3] = hex_rgba("#d9483b")
    px[11, 4] = hex_rgba("#f0e6ce")
    px[12, 4] = BR_DEEP

    # Center nameplate groove
    for x in range(6, 10):
        px[x, 3] = BZ_DEEP
        px[x, 12] = BZ_DEEP
    px[7, 3] = hex_rgba("#4fa36b")
    px[8, 3] = hex_rgba("#4fa36b")
    save("compressor.png", img)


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


def make_heat_exchanger():
    """Shell-and-tube heat exchanger with bold copper tube bundle and vertical brass tube sheets."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    draw_casing_frame(px, ST_DEEP, ST_DARK, ST_HI, n)

    # Dark interior recess behind the copper coil tubes
    for y in range(3, 13):
        for x in range(3, 13):
            px[x, y] = BZ_DEEP

    # Horizontal copper tube bundle (3 bold rounded tubes with specular highlights)
    for ty in (4, 7, 10):
        for x in range(4, 12):
            sh = (hash2(x, ty, 9) - 0.5) * 0.08
            px[x, ty] = mix(CU_HI, CU_SPEC, max(0, 0.55 + sh))
            px[x, ty + 1] = mix(CU_DEEP, CU_DARK, max(0, 0.6 + sh))
        # Subtle bend highlight near left/right manifolds
        px[4, ty] = CU_MID
        px[11, ty] = CU_MID

    # Vertical brass tube-sheet baffle plates
    for y in range(3, 13):
        px[3, y] = BR_HI if y in (4, 7, 10) else BR_MID
        px[7, y] = BR_DARK if y in (6, 9) else BR_MID
        px[8, y] = BR_DEEP if y in (6, 9) else BR_DARK
        px[12, y] = BR_HI if y in (4, 7, 10) else BR_MID

    # Top/bottom header bolt strips
    for x in (4, 6, 9, 11):
        px[x, 2] = BR_SPEC
        px[x, 13] = BR_DARK
    save("heat_exchanger.png", img)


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


def make_effluent_outfall():
    """Brass-bezel discharge port with dark riveted pipe flange and clear neutral effluent ring."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    draw_brass_bezel(px, n, rivet_corners=True)
    cx = cy = 7.5
    for y in range(3, 13):
        for x in range(3, 13):
            dist = math.hypot(x - cx, y - cy)
            if dist < 1.6:
                px[x, y] = hex_rgba("#122630")
            elif dist < 2.6:
                px[x, y] = SEA_MID
            elif dist < 3.6:
                px[x, y] = ST_MID if y < cy else ST_DEEP
            elif dist < 4.55:
                px[x, y] = BR_MID if (x < cx and y < cy) else BR_DARK
            else:
                px[x, y] = mix(BZ_DEEP, BZ_DARK, 0.5 + (hash2(x, y, 41) - 0.5) * 0.2)
    # Four flange bolts around the circular collar
    for bx, by in ((5, 4), (10, 4), (5, 11), (10, 11)):
        px[bx, by] = BR_SPEC
    save("effluent_outfall.png", img)


def main():
    make_compressor()
    make_electrolyzer()
    make_heat_exchanger()
    make_settling_basin()
    make_hydrogen_burner(lit=False)
    make_hydrogen_burner(lit=True)
    make_seawater_intake()
    make_effluent_outfall()
    print("Generated 8 core process machine textures in", TEX)


if __name__ == "__main__":
    main()
