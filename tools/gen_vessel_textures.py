"""Create-style reaction vessel casing pixel-art generator.

Generates:
  - textures/block/vessel_copper.png
  - textures/block/vessel_steel.png
  - textures/block/vessel_acid_brick.png
  - textures/block/vessel_rust_1..3.png  (refined dripping rust/corrosion overlays)
  - textures/block/vessel_etch_1..3.png  (refined frosted acid-etch overlays)
"""
import math
import random
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
TEX = ROOT / "src/main/resources/assets/chemicaladdon/textures/block"
N = 16


def clamp(v):
    return max(0, min(255, int(round(v))))


def hex_rgba(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def mix(c1, c2, t):
    return tuple(clamp(c1[i] + (c2[i] - c1[i]) * t) for i in range(4))


def hash2(x, y, seed=0):
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def save(name, img):
    TEX.mkdir(parents=True, exist_ok=True)
    img.save(TEX / name)


def draw_rivet(px, x, y, hi, lo, mid):
    px[x, y] = hi
    if y + 1 < N:
        px[x, y + 1] = lo
    if x + 1 < N:
        px[x + 1, y] = mid


def gen_copper():
    c_deep = hex_rgba("#5a2916")
    c_dark = hex_rgba("#8a4224")
    c_mid = hex_rgba("#ba6438")
    c_hi = hex_rgba("#d98752")
    c_spec = hex_rgba("#f4bd86")

    img = Image.new("RGBA", (N, N))
    px = img.load()
    for y in range(N):
        for x in range(N):
            # Subtle hammered diagonal sheen + faint organic noise
            diag = 1.0 - abs((x + y) / 30.0 - 0.36) * 0.85
            hammer = math.sin(x * 0.9 + y * 0.6) * 0.08
            n = (hash2(x, y, 101) - 0.5) * 0.14
            t = max(0.0, min(1.0, diag * 0.72 + hammer + n + 0.16))
            c = mix(c_dark, c_hi, t)
            # Crisp industrial riveted boiler plate seam
            border = min(x, y, N - 1 - x, N - 1 - y)
            if border == 0:
                c = c_deep if (x == N - 1 or y == N - 1) else c_dark
            elif border == 1:
                if x == 1 or y == 1:
                    c = mix(c, c_spec, 0.38)
                elif x == N - 2 or y == N - 2:
                    c = mix(c, c_deep, 0.35)
            # Subtle mid horizontal lap seam
            if y == 7:
                c = mix(c, c_deep, 0.30)
            elif y == 8:
                c = mix(c, c_spec, 0.22)
            px[x, y] = c
    for rx, ry in ((2, 2), (12, 2), (2, 12), (12, 12)):
        draw_rivet(px, rx, ry, c_spec, c_deep, c_mid)
    save("vessel_copper.png", img)


def gen_steel():
    s_deep = hex_rgba("#2b3038")
    s_dark = hex_rgba("#434b57")
    s_mid = hex_rgba("#5d6777")
    s_hi = hex_rgba("#7d899c")
    s_spec = hex_rgba("#aeb9c9")

    img = Image.new("RGBA", (N, N))
    px = img.load()
    for y in range(N):
        row = (hash2(0, y, 202) - 0.5) * 0.14
        for x in range(N):
            diag = 1.0 - abs((x + y) / 30.0 - 0.38) * 0.80
            brush = row + (hash2(x, y, 207) - 0.5) * 0.10
            t = max(0.0, min(1.0, diag * 0.65 + brush + 0.18))
            c = mix(s_dark, s_hi, t)
            border = min(x, y, N - 1 - x, N - 1 - y)
            if border == 0:
                c = s_deep
            elif border == 1:
                if x == 1 or y == 1:
                    c = mix(c, s_spec, 0.42)
                elif x == N - 2 or y == N - 2:
                    c = mix(c, s_deep, 0.42)
            # Subtle inner recessed plate frame groove
            if (x in (3, 12) and 3 <= y <= 12) or (y in (3, 12) and 3 <= x <= 12):
                c = mix(c, s_deep, 0.24)
            px[x, y] = c
    for rx, ry in ((2, 2), (12, 2), (2, 12), (12, 12), (7, 2), (7, 12)):
        draw_rivet(px, rx, ry, s_spec, s_deep, s_mid)
    save("vessel_steel.png", img)


def gen_acid_brick():
    # Acid-proof vitrified stoneware brick + silicate mortar
    mortar_lo = hex_rgba("#a8a090")
    mortar_hi = hex_rgba("#cfc7b8")
    b_deep = hex_rgba("#52261c")
    b_dark = hex_rgba("#763a2a")
    b_mid = hex_rgba("#9c5139")
    b_hi = hex_rgba("#bb6a4b")
    b_glaze = hex_rgba("#d48a68")

    img = Image.new("RGBA", (N, N))
    px = img.load()
    rows = [(0, 3), (4, 7), (8, 11), (12, 15)]
    offsets = [0, 4, 2, 6]
    for ri, (y0, y1) in enumerate(rows):
        off = offsets[ri]
        for y in range(y0, y1 + 1):
            is_mortar_y = (y == y1)
            for x in range(N):
                sx = (x + off) % N
                is_mortar_x = (sx % 8 == 7)
                if is_mortar_y or is_mortar_x:
                    n = hash2(x, y, 303)
                    px[x, y] = mix(mortar_lo, mortar_hi, 0.25 + n * 0.65)
                else:
                    brick_id = ri * 10 + (sx // 8)
                    tone = (hash2(brick_id, 7, 309) - 0.5) * 0.35
                    n = (hash2(x, y, 311) - 0.5) * 0.14
                    t = max(0.0, min(1.0, 0.48 + tone + n))
                    c = mix(b_dark, b_hi, t)
                    # Subtle vitrified kiln highlight on top edge, dark shadow on bottom-right
                    if y == y0:
                        c = mix(c, b_glaze, 0.32)
                    elif y == y1 - 1:
                        c = mix(c, b_deep, 0.36)
                    if sx % 8 == 0:
                        c = mix(c, b_glaze, 0.18)
                    elif sx % 8 == 6:
                        c = mix(c, b_deep, 0.30)
                    px[x, y] = c
    save("vessel_acid_brick.png", img)


def gen_overlay(palette, prefix, seed):
    for stage, cover in ((1, 0.11), (2, 0.28), (3, 0.50)):
        rnd = random.Random(seed)
        scores = [[rnd.random() for _ in range(N)] for _ in range(N)]
        for y in range(N):
            for x in range(N):
                # Pull corrosion downward like dripping condensate streaks
                if y > 0:
                    scores[y][x] = min(scores[y][x], scores[y - 1][x] + 0.20)
                # Slightly bias toward plate seams & corner rivets
                if min(x, y, N - 1 - x, N - 1 - y) <= 2:
                    scores[y][x] -= 0.14
        img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        px = img.load()
        for y in range(N):
            for x in range(N):
                v = scores[y][x]
                if v < cover:
                    t = max(0.0, min(0.999, v / cover))
                    px[x, y] = palette[int(t * len(palette))]
        save(f"{prefix}_{stage}.png", img)


if __name__ == "__main__":
    gen_copper()
    gen_steel()
    gen_acid_brick()
    gen_overlay(
        [hex_rgba("#4c2110", 240), hex_rgba("#823b18", 230), hex_rgba("#b85d26", 205), hex_rgba("#d98b3e", 170)],
        "vessel_rust",
        17,
    )
    gen_overlay(
        [hex_rgba("#c8c2b4", 145), hex_rgba("#dfdacf", 185), hex_rgba("#f0ece2", 215)],
        "vessel_etch",
        41,
    )
    print("Generated vessel casing textures and corrosion overlays.")
