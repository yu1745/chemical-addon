"""Unified Create brass/bronze/steel/copper pixel-art generator for Step 2:
  - tower_jacket (transparent overlay on steel/iron casing)
  - tower_tray (riveted sieve tray cube_all)
  - plc_io (brass-bezel industrial I/O terminal face)
  - stirring_impeller (machined steel/bronze impeller blade)
  - stirring_shaft (machined cylindrical drive shaft)
  - decant_hose (copper/brass suction hose flange face)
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

CLEAR = (0, 0, 0, 0)


def save(name, img):
    TEX.mkdir(parents=True, exist_ok=True)
    img.save(TEX / name)


def make_tower_jacket():
    """Transparent overlay: twin rounded horizontal copper cooling/heating coils with dark-bronze clamps."""
    n = 16
    img = Image.new("RGBA", (n, n), CLEAR)
    px = img.load()

    # Horizontal copper coil bands wrapping cleanly across full width (x=0..15) so adjacent blocks connect
    for band_y in (2, 9):
        for x in range(n):
            sh = (hash2(x, band_y, 7) - 0.5) * 0.10
            px[x, band_y] = mix(CU_HI, CU_SPEC, 0.55 + sh)
            px[x, band_y + 1] = mix(CU_MID, CU_HI, 0.35 + sh)
            px[x, band_y + 2] = mix(CU_DARK, CU_MID, 0.45 + sh)
            px[x, band_y + 3] = CU_DEEP
        # Drop shadow under each coil onto the casing
        for x in range(n):
            px[x, band_y + 4] = hex_rgba("#18130e", 110)

    # Twin vertical brass mounting clamps strapping the coils to the tower wall
    for cx in (2, 13):
        for y in range(1, 15):
            if y in (7, 8):
                continue
            px[cx, y] = BR_MID if y in (2, 3, 9, 10) else BR_DARK
            if y in (2, 9):
                px[cx, y] = BR_SPEC
            if y in (5, 12):
                px[cx, y] = BR_DEEP

    # Subtle vertical header manifold tube connecting upper and lower coil on the right edge
    for y in range(5, 10):
        px[14, y] = CU_DARK
        px[15, y] = CU_MID if y % 2 == 0 else CU_DEEP
    save("tower_jacket.png", img)


def make_tower_tray():
    """Riveted industrial steel sieve-tray plate with brass perimeter rim and 3x3 beveled perforations."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                px[x, y] = ST_HI if (x == 0 or y == 0) else ST_DEEP
            elif b == 1:
                px[x, y] = BR_MID if (x == 1 or y == 1) else BR_DARK
            else:
                v = (hash2(x, y, 11) - 0.5) * 0.14
                px[x, y] = mix(ST_DARK, ST_MID, 0.52 + v)
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[rx, ry] = BR_SPEC

    # 3x3 clean beveled sieve-tray holes with dark throat and bright bottom lip
    for cy in (3, 7, 11):
        for cx in (3, 7, 11):
            for dy in range(2):
                for dx in range(2):
                    px[cx + dx, cy + dy] = BZ_DEEP
            # Inner highlight rim along bottom edge catching overhead light
            px[cx, cy + 2] = ST_SPEC
            px[cx + 1, cy + 2] = ST_HI
            # Subtle shadow along top edge
            px[cx, cy] = hex_rgba("#14181e")
            px[cx + 1, cy] = hex_rgba("#1c222a")
    save("tower_tray.png", img)


def make_plc_io():
    """Create brass-bezel industrial PLC I/O terminal block with copper screw strips & status LEDs."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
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
                px[x, y] = BZ_DEEP
            else:
                v = (hash2(x, y, 23) - 0.5) * 0.12
                px[x, y] = mix(hex_rgba("#232924"), hex_rgba("#303832"), 0.5 + v)
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[rx, ry] = BR_SPEC

    # Upper & lower copper/brass screw terminal bars
    for x in range(3, 13):
        is_screw = x % 2 == 1
        px[x, 4] = BR_SPEC if is_screw else BZ_DARK
        px[x, 5] = CU_MID if is_screw else BZ_DEEP
        px[x, 10] = CU_MID if is_screw else BZ_DEEP
        px[x, 11] = BR_SPEC if is_screw else BZ_DARK

    # Center status busbar + LED bank (green RUN, amber TX, red FAULT, cyan LINK)
    for x in range(4, 12):
        px[x, 7] = ST_DARK
        px[x, 8] = ST_DEEP
    px[4, 7] = hex_rgba("#4ad674")
    px[5, 7] = hex_rgba("#a8f5be")
    px[7, 7] = hex_rgba("#f0b53e")
    px[9, 7] = hex_rgba("#e05246")
    px[11, 7] = hex_rgba("#52c6e8")
    save("plc_io.png", img)


def make_stirring_impeller():
    """Machined brushed-steel/dark-bronze impeller blade with beveled leading edge and rivets."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 19) - 0.5) * 0.12 + math.sin(y * 0.8) * 0.04
            px[x, y] = mix(ST_DARK, ST_MID, 0.5 + v)
    # Leading bright beveled edge (top/bottom) and subtle bronze hub band (left)
    for x in range(n):
        px[x, 0] = ST_SPEC
        px[x, 1] = ST_HI
        px[x, 14] = ST_DEEP
        px[x, 15] = BZ_DEEP
    for y in range(n):
        px[0, y] = BR_DARK
        px[1, y] = BR_MID if y % 4 != 0 else BR_SPEC
        px[2, y] = ST_DEEP
    # Rivets along blade root
    for ry in (3, 7, 11):
        px[4, ry] = ST_SPEC
        px[4, ry + 1] = ST_DEEP
    save("stirring_impeller.png", img)


def make_stirring_shaft():
    """Machined cylindrical brushed-steel drive shaft with specular stripe and bronze collar marks."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    for y in range(n):
        for x in range(n):
            # Subtle cylindrical shading across U
            t = abs(x - 6.0) / 8.0
            base = mix(ST_SPEC, ST_DEEP, min(1.0, t * 1.15))
            v = (hash2(x, y, 29) - 0.5) * 0.08
            px[x, y] = mix(base, ST_MID, max(0, v + 0.1))
    # Machined keyway groove
    for y in range(3, 13):
        px[10, y] = BZ_DEEP
        px[11, y] = ST_HI
    # Subtle bronze bearing ring bands
    for by in (1, 14):
        for x in range(n):
            px[x, by] = BR_MID if abs(x - 6) < 4 else BR_DARK
    save("stirring_shaft.png", img)


def make_decant_hose():
    """Dark-bronze housing face with riveted circular copper/brass suction hose flange and dark bore."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    cx = cy = 7.5
    for y in range(n):
        for x in range(n):
            v = (hash2(x, y, 37) - 0.5) * 0.12
            px[x, y] = mix(BZ_DEEP, BZ_DARK, 0.55 + v)
            dist = math.hypot(x - cx, y - cy)
            if dist < 2.1:
                px[x, y] = hex_rgba("#11100e")
            elif dist < 3.4:
                px[x, y] = CU_DEEP if (x + y) > 15 else CU_MID
            elif dist < 4.9:
                px[x, y] = mix(CU_HI, CU_MID, (x + y) / 30.0)
            elif dist < 6.0:
                px[x, y] = BR_MID if (x < cx and y < cy) else BR_DARK
            elif dist < 6.8:
                px[x, y] = BR_DEEP
    # 4 bright flange bolts
    for bx, by in ((4, 4), (11, 4), (4, 11), (11, 11)):
        px[bx, by] = BR_SPEC
    save("decant_hose.png", img)


def main():
    make_tower_jacket()
    make_tower_tray()
    make_plc_io()
    make_stirring_impeller()
    make_stirring_shaft()
    make_decant_hose()
    print("Generated 6 Step-2 textures in", TEX)


if __name__ == "__main__":
    main()
