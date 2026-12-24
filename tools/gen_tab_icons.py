#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Deterministic 16x16 pixel-art item icons for chemical-addon (non-bucket items).

Imported by tools/gen_species.py so regenerating species preserves these icons.
Buckets are intentionally NOT touched here: they stay dynamic forge:fluid_container
models using the vanilla bucket silhouette.

Design rules:
  - 16x16 RGBA, lit from top-left like vanilla Minecraft & Create items.
  - Solids & grains use distinct silhouettes as well as distinct tints so white
    powders, salts, and beige minerals are readable at 16x16.
  - Test papers keep the diagonal strip silhouette with distinct reagent pads.
  - Sample vial is drawn as an Erlenmeyer flask with a matching interior fluid mask.
"""
import colorsys
import math
import os
import random

from PIL import Image

import item_art

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src/main/resources/assets/chemicaladdon")
TEX_ITEM = os.path.join(ASSETS, "textures/item")

N = 16
OUTLINE, SHADOW, MID, LIGHT, HIGH = item_art.OUTLINE, item_art.SHADOW, item_art.MID, item_art.LIGHT, item_art.HIGH


# ------------------------------------------------------------------ palettes
def _ramp(rgb, metallic=False):
    return item_art.ramp(rgb, metallic=metallic)


def _soft_ramp(rgb, shadow_hue_bias=0.0):
    """Low-saturation ramp for near-white / pastel chemicals so they stay true
    to their natural colour (white stays white, not blue/yellow/olive!)."""
    r, g, b = ((rgb >> 16) & 255) / 255, ((rgb >> 8) & 255) / 255, (rgb & 255) / 255
    h, l, s = colorsys.rgb_to_hls(r, g, b)
    l = min(max(l, 0.35), 0.84)
    s = min(s, 0.30)
    out = []
    for dl, ds in ((-0.40, 0.04), (-0.19, 0.02), (0.0, 0.0), (0.09, -0.05), (0.16, -0.10)):
        hh = (h + shadow_hue_bias) % 1.0 if dl < 0 else h
        cr, cg, cb = colorsys.hls_to_rgb(hh, min(0.98, max(0.18, l + dl)), max(0.0, min(0.45, s + ds)))
        out.append((round(cr * 255), round(cg * 255), round(cb * 255)))
    return out


def _bright_yellow_ramp(rgb=0xF2DA24):
    """Avoid olive-green drift on sulfur yellows by warming shadows towards ochre/amber."""
    r, g, b = ((rgb >> 16) & 255) / 255, ((rgb >> 8) & 255) / 255, (rgb & 255) / 255
    h, l, s = colorsys.rgb_to_hls(r, g, b)
    out = []
    specs = [
        (-0.06, -0.34, 0.05),   # outline: warm dark ochre-brown
        (-0.03, -0.17, 0.08),   # shadow: golden ochre
        (0.00, 0.00, 0.00),     # mid: pure lemon sulfur
        (0.01, 0.14, -0.05),    # light
        (0.02, 0.30, -0.20),    # highlight
    ]
    for dh, dl, ds in specs:
        cr, cg, cb = colorsys.hls_to_rgb((h + dh) % 1.0, min(0.97, max(0.08, l + dl)), min(1.0, max(0.0, s + ds)))
        out.append((round(cr * 255), round(cg * 255), round(cb * 255)))
    return out


# ------------------------------------------------------------------ special items
def make_flask_vial():
    """Erlenmeyer / round-bottom chemical sample flask + matching interior liquid mask."""
    glass = _ramp(0xCFE4EE)
    cork = _ramp(0x9E7A50)
    flask_px = [
        "................",
        "......cccc......",
        ".....cooooc.....",
        ".....oggogo.....",
        "......oggo......",
        "......oggo......",
        ".....oggggo.....",
        "....ogxxxxgo....",
        "...ogxxxxxxgo...",
        "..ogxxxxxxxxgo..",
        "..ogxxxxxxxxgo..",
        "..ogxxxxxxxxgo..",
        "...ogxxxxxxgo...",
        "....oggggggo....",
        ".....oooooo.....",
        "................",
    ]
    base = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    mask = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    for y, row in enumerate(flask_px):
        for x, ch in enumerate(row):
            if ch == "c":
                base.putpixel((x, y), (*cork[LIGHT if x < 8 else MID], 255))
            elif ch == "o":
                base.putpixel((x, y), (*glass[OUTLINE], 255))
            elif ch == "g":
                c = glass[HIGH] if x <= 5 and y <= 10 else glass[LIGHT] if x <= 7 else glass[MID]
                base.putpixel((x, y), (*c, 225))
            elif ch == "x":
                if x == 4 and y in (9, 10):
                    base.putpixel((x, y), (255, 255, 255, 190))
                mask.putpixel((x, y), (255, 255, 255, 255))
    base.putpixel((6, 4), (*glass[HIGH], 255))
    base.putpixel((6, 5), (*glass[HIGH], 255))
    base.putpixel((5, 6), (*glass[HIGH], 255))
    for x in (5, 10):
        base.putpixel((x, 2), (*glass[OUTLINE], 255))
    for x in (6, 9):
        base.putpixel((x, 2), (*glass[HIGH if x == 6 else LIGHT], 255))
    base.putpixel((7, 2), (*cork[SHADOW], 255))
    base.putpixel((8, 2), (*cork[SHADOW], 255))
    return base, mask


def make_mixed_residue():
    """Crusted multi-salt cake lump in neutral grey (tinted at runtime by NBT)."""
    rng = random.Random("mixed_residue_v2")
    s = item_art.Sprite()
    pal = _ramp(0xA6A6A0)
    layer = item_art.lump(8.0, 9.0, 5.6, rng, verts=8, rough=0.35)
    for c, i in list(layer.items()):
        if rng.random() < 0.25:
            layer[c] = max(SHADOW, min(HIGH, i + rng.choice((-1, 1))))
    s.stamp(layer, pal)
    s.stamp(item_art.lump(12.2, 12.2, 1.9, rng, verts=5), pal)
    s.stamp(item_art.lump(3.2, 12.0, 1.6, rng, verts=5), pal)
    return s.image()


def make_bleaching_powder():
    """Crisp tied burlap sack with pale-aqua bleaching label & sparkle cue."""
    sack = _ramp(0xB89056)
    rope = _ramp(0x6E5030)
    label = _ramp(0xE8F8F4)
    shape = [
        "................",
        "......3333......",
        ".....342223.....",
        "......RRRR......",
        ".....342223.....",
        "....34222223....",
        "...3422222213...",
        "..342222222113..",
        "..322LLLLLL113..",
        "..322LFFFFL113..",
        "..322LFGFFL113..",
        "..322LFFGFL113..",
        "..322LLLLLL113..",
        "..321111111113..",
        "...3333333333...",
        "................",
    ]
    img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    for y, line in enumerate(shape):
        for x, ch in enumerate(line):
            if ch == "3":
                img.putpixel((x, y), (*sack[OUTLINE], 255))
            elif ch == "1":
                img.putpixel((x, y), (*sack[SHADOW], 255))
            elif ch == "2":
                img.putpixel((x, y), (*sack[MID], 255))
            elif ch == "4":
                img.putpixel((x, y), (*sack[LIGHT], 255))
            elif ch == "R":
                img.putpixel((x, y), (*rope[OUTLINE if x in (6, 9) else LIGHT if x == 7 else MID], 255))
            elif ch == "L":
                img.putpixel((x, y), (*label[SHADOW], 255))
            elif ch == "F":
                img.putpixel((x, y), (*label[LIGHT], 255))
            elif ch == "G":
                img.putpixel((x, y), (0x7A, 0xE6, 0xDC, 255))
    return img


def make_temperature_debug():
    """Clean debug thermometer icon (hidden from creative tabs)."""
    s = item_art.Sprite()
    glass = _ramp(0xD8E2EA)
    red = _ramp(0xE03A34)
    stem = item_art.poly_cells([(6.0, 2.0), (10.0, 2.0), (10.0, 10.5), (6.0, 10.5)])
    bulb = {(x, y) for x in range(N) for y in range(N) if math.hypot(x + 0.5 - 8.0, y + 0.5 - 11.8) <= 3.1}
    body = {c: (LIGHT if c[0] < 8 else MID) for c in stem | bulb}
    s.stamp(body, glass)
    for y in range(4, 12):
        s.put(7, y, red[LIGHT])
        s.put(8, y, red[MID])
    for x, y in bulb:
        if math.hypot(x + 0.5 - 8.0, y + 0.5 - 11.8) <= 1.9:
            s.put(x, y, red[LIGHT if x < 8 else MID])
    s.put(7, 11, red[HIGH])
    return s.image()


# ------------------------------------------------------------------ custom distinct solid forms
def _form_slab(s, pal, rng, small=False):
    """Layered sedimentary limestone slab with horizontal strata lines."""
    if small:
        layer = item_art.extrude([(3, 9), (11, 9), (12, 12), (2, 12)], (2, -2))
        for (x, y), i in list(layer.items()):
            if y == 10 and i == MID:
                layer[(x, y)] = SHADOW
        s.stamp(layer, pal)
        return
    layer = item_art.extrude([(1, 9), (11, 8), (13, 13), (2, 14)], (3, -4))
    for (x, y), i in list(layer.items()):
        if i == MID and y in (10, 12):
            layer[(x, y)] = SHADOW
        elif i == LIGHT and (x + y) % 5 == 0:
            layer[(x, y)] = MID
    s.stamp(layer, pal)


def _form_clinker(s, pal, rng, small=False):
    """Porous roasted quicklime cobble with dark heat cracks."""
    layer = item_art.lump(8.0, 9.0, 3.6 if small else 5.8, rng, verts=7, rough=0.35)
    s.stamp(layer, pal)
    pits = [(6, 8), (9, 9)] if small else [(6, 6), (9, 7), (7, 10), (10, 10)]
    for x, y in pits:
        if (x, y) in layer:
            s.put(x, y, pal[OUTLINE])
            if (x + 1, y) in layer:
                s.put(x + 1, y, pal[SHADOW])
            if (x, y + 1) in layer:
                s.put(x, y + 1, pal[HIGH])


def _form_blades(s, pal, rng, small=False):
    """Translucent bladed gypsum selenite crystal cluster."""
    if small:
        s.stamp(item_art.prism(3, 12, 11, 7, 2.8, tip=2.0), pal)
        s.stamp(item_art.prism(5, 13, 13, 10, 2.4, tip=1.5), pal)
        return
    s.stamp(item_art.prism(2, 13, 11, 3, 3.6, tip=2.4), pal)
    s.stamp(item_art.prism(5, 14, 15, 7, 3.4, tip=2.2), pal)
    s.stamp(item_art.prism(1, 10, 7, 2, 2.6, tip=1.8), pal)


def _form_tall_peak(s, pal, rng, small=False):
    """Tall soft peaked fluffy mound (distinct from broad flat powder heaps)."""
    if small:
        s.stamp(item_art.heap(8, 13, 4.2, 6.8, rng), pal)
        return
    s.stamp(item_art.heap(8, 14, 5.2, 11.2, rng), pal)
    for x, y in ((2, 13), (13, 13), (14, 12)):
        s.put(x, y, pal[MID])


def _form_flat_powder(s, pal, rng, small=False):
    """Wide flat-topped soda ash powder mound."""
    h = 4.2 if small else 7.2
    w = 5.5 if small else 7.5
    base = 13 if small else 14
    layer = item_art.heap(8, base, w, h, rng)
    cut = base - (h - 1.2)
    layer = {c: i for c, i in layer.items() if c[1] + 0.5 >= cut}
    for x, y in list(layer):
        if y + 0.5 < cut + 1.2:
            layer[(x, y)] = HIGH if x < 9 else LIGHT
    s.stamp(layer, pal)


def _form_chalk_blocks(s, pal, rng, small=False):
    """Two matte rectangular magnesium carbonate chalk blocks."""
    sq = lambda x, y, w, h: [(x, y), (x + w, y), (x + w, y + h), (x, y + h)]
    if small:
        s.stamp(item_art.extrude(sq(3, 9, 5, 3), (2, -2)), pal)
        return
    s.stamp(item_art.extrude(sq(5, 4, 7, 4), (3, -2)), pal)
    s.stamp(item_art.extrude(sq(1, 9, 8, 4), (2, -2)), pal)


def _form_floc_pad(s, pal, rng, small=False):
    """Soft rounded stacked precipitate wafers (magnesium hydroxide)."""
    if small:
        cells = item_art.poly_cells([(4, 9), (11, 8), (12, 12), (5, 13)])
        s.stamp({c: LIGHT if c[1] < 11 else MID for c in cells}, pal)
        return

    def wafer(cx, cy, rx, ry):
        cells = {(x, y) for x in range(N) for y in range(N)
                 if ((x + 0.5 - cx) / rx) ** 2 + ((y + 0.5 - cy) / ry) ** 2 <= 1.0}
        layer = {}
        for x, y in cells:
            dy = y + 0.5 - cy
            dx = x + 0.5 - cx
            layer[(x, y)] = HIGH if dy < -0.8 and dx < 0.8 else LIGHT if dy < 0.5 else MID if dy < 1.5 else SHADOW
        return layer

    s.stamp(wafer(9.5, 6.2, 4.3, 2.7), pal)
    s.stamp(wafer(6.5, 10.6, 5.2, 3.1), pal)


def _form_gel_blob(s, pal, rng, small=False):
    """Damp rounded gelatinous floc cluster (hydroxides)."""
    if small:
        for cx, cy, r in ((6, 10, 2.5), (10, 10, 2.1)):
            s.stamp(item_art.bead(cx, cy, r), pal)
        return
    for cx, cy, r in ((5.5, 10.5, 3.3), (10.5, 10.5, 3.0), (8.0, 6.8, 3.5)):
        s.stamp(item_art.bead(cx, cy, r), pal)


def _form_sulfur_crystals(s, pal, rng, small=False):
    """Irregular lemon-yellow orthorhombic sulfur crystal chunks."""
    if small:
        s.stamp(item_art.lump(5.8, 10.8, 2.7, rng, verts=6, rough=0.35), pal)
        s.stamp(item_art.lump(10.5, 9.6, 3.1, rng, verts=6, rough=0.35), pal)
        return
    s.stamp(item_art.lump(11.6, 10.6, 3.1, rng, verts=5, rough=0.32), pal)
    s.stamp(item_art.lump(6.8, 9.0, 5.4, rng, verts=7, rough=0.38), pal)
    s.stamp(item_art.prism(5.0, 10.5, 10.2, 3.4, 3.0, tip=2.0), pal)


def _form_diamonds(s, pal, rng, small=False):
    """Tabular/diamond crystals (sylvite KCl, natron)."""
    if small:
        s.stamp(item_art.octahedron(6, 10, 3.0), pal)
        s.stamp(item_art.octahedron(10.5, 9, 2.5), pal)
        return
    s.stamp(item_art.octahedron(10.5, 10.0, 3.6), pal)
    s.stamp(item_art.octahedron(5.8, 7.6, 5.0), pal)
    s.stamp(item_art.octahedron(11.5, 5.0, 2.4), pal)


def _form_salt_scoop(s, pal, rng, small=False):
    """Bright sparkling washed sea salt pyramid scoop."""
    layer = item_art.heap(8, 13 if small else 14, 5.0 if small else 6.8, 5.5 if small else 8.8, rng)
    for (x, y) in list(layer):
        if (x + y) % 3 == 0:
            layer[(x, y)] = HIGH
    s.stamp(layer, pal)


def _form_raw_salt(s, pal, rng, small=False):
    """Rough damp crusted sea salt lumps."""
    if small:
        s.stamp(item_art.lump(6, 11, 2.5, rng, verts=6, rough=0.4), pal)
        s.stamp(item_art.lump(10, 10, 2.2, rng, verts=5, rough=0.4), pal)
        return
    s.stamp(item_art.lump(11.0, 11.2, 3.2, rng, verts=6, rough=0.4), pal)
    s.stamp(item_art.lump(6.5, 8.2, 5.2, rng, verts=7, rough=0.4), pal)
    s.stamp(item_art.lump(10.5, 5.5, 2.6, rng, verts=5, rough=0.35), pal)


def _form_banded_mound(s, pal, rng, small=False):
    """Malachite-banded nodular crust (copper carbonate)."""
    layer = item_art.lump(8.0, 9.0, 3.5 if small else 5.8, rng, verts=8, rough=0.28)
    for (x, y), i in list(layer.items()):
        if (x + 2 * y) % 4 == 0:
            layer[(x, y)] = max(SHADOW, i - 1)
        elif (x + 2 * y) % 4 == 2:
            layer[(x, y)] = min(HIGH, i + 1)
    s.stamp(layer, pal)


# tuple: (form_fn, rgb, ramp_mode)  ramp_mode in ("default", "soft", "yellow")
CUSTOM_SOLIDS = {
    "rock_salt":            (None,                  0xEFE8D6, "default"),
    "raw_salt":             (_form_raw_salt,        0xB6966C, "default"),
    "washed_salt":          (_form_salt_scoop,      0xEEF4F8, "soft"),
    "potassium_chloride":   (_form_diamonds,        0xECCAD4, "default"),
    "limestone":            (_form_slab,            0xB8B8A4, "default"),
    "quicklime":            (_form_clinker,         0xCFC8B6, "default"),
    "gypsum":               (_form_blades,          0xE8D8BE, "default"),
    "slaked_lime":          (None,                  0xF0EDE0, "default"),
    "soda_ash":             (_form_flat_powder,     0xECF0F4, "soft"),
    "sodium_bicarbonate":   (_form_tall_peak,       0xEAF2EE, "soft"),
    "natron":               (_form_diamonds,        0xB4E2EE, "default"),
    "magnesium_carbonate":  (_form_chalk_blocks,    0xE4E2DC, "soft"),
    "magnesium_hydroxide":  (_form_floc_pad,        0xECEFF4, "soft"),
    "ferrous_hydroxide":    (_form_gel_blob,        0x8CB89C, "default"),
    "iron_hydroxide":       (_form_gel_blob,        0xB85428, "default"),
    "copper_carbonate":     (_form_banded_mound,    0x20AA8C, "default"),
    "copper_hydroxide":     (_form_gel_blob,        0x3BA2EA, "default"),
    "sulfur":               (_form_sulfur_crystals, 0xF2DA24, "yellow"),
}


def render_solid(sid, default_rgb, small=False):
    if sid in CUSTOM_SOLIDS:
        fn, rgb, mode = CUSTOM_SOLIDS[sid]
        pal = _bright_yellow_ramp(rgb) if mode == "yellow" else _soft_ramp(rgb) if mode == "soft" else _ramp(rgb)
        if fn is None:
            return item_art.solid(sid, rgb, small=small)
        s = item_art.Sprite()
        rng = random.Random(sid + ("/grain" if small else ""))
        fn(s, pal, rng, small=small)
        return s.image()
    return item_art.solid(sid, default_rgb, small=small)


# ------------------------------------------------------------------ test papers
TEST_PAPER_SPECS = {
    "litmus_paper":          (0x8838C8, "split_rb"),
    "phenolphthalein_paper": (0xEC5AA0, "solid"),
    "wide_ph_paper":         (0x6BB86B, "rainbow"),
    "silver_nitrate_paper":  (0x464B58, "band_white"),
    "barium_chloride_paper": (0xCCA856, "double_white"),
    "hypochlorite_paper":    (0xC8F036, "solid"),
    "ammonium_paper":        (0x28A888, "double_dark"),
    "hardness_paper":        (0x4478D8, "dual_pink"),
}


def render_paper(pid, default_rgb):
    rgb, style = TEST_PAPER_SPECS.get(pid, (default_rgb, "solid"))
    img = item_art.paper(pid if style == "rainbow" else "_custom", rgb, gas=False)
    if style in ("solid", "rainbow"):
        return img
    strip = item_art._strip_cells()
    pad = item_art._strip_cells(0.5, 0.88)
    for x, y in pad:
        if (x, y) not in strip or item_art._edge(strip, x, y):
            continue
        along, across = item_art._coords(x, y)
        if style == "split_rb":
            if along < 0.62:
                img.putpixel((x, y), (*_ramp(0xD84040)[LIGHT if across < 0 else MID], 255))
            elif along > 0.76:
                img.putpixel((x, y), (*_ramp(0x3868D8)[LIGHT if across < 0 else MID], 255))
        elif style == "band_white":
            if 0.64 <= along <= 0.74:
                img.putpixel((x, y), (244, 246, 250, 255))
        elif style == "double_white":
            if (0.58 <= along <= 0.64) or (0.74 <= along <= 0.80):
                img.putpixel((x, y), (248, 248, 242, 255))
        elif style == "double_dark":
            if 0.66 <= along <= 0.72:
                img.putpixel((x, y), (*_ramp(0x165E4E)[LIGHT if across < 0 else SHADOW], 255))
        elif style == "dual_pink":
            if along > 0.69:
                img.putpixel((x, y), (*_ramp(0xD04A86)[LIGHT if across < 0 else MID], 255))
    return img


def generate_specials():
    os.makedirs(TEX_ITEM, exist_ok=True)
    base, mask = make_flask_vial()
    base.save(os.path.join(TEX_ITEM, "fluid_vial.png"))
    mask.save(os.path.join(TEX_ITEM, "fluid_vial_mask.png"))
    make_mixed_residue().save(os.path.join(TEX_ITEM, "mixed_residue.png"))
    make_bleaching_powder().save(os.path.join(TEX_ITEM, "bleaching_powder.png"))
    make_temperature_debug().save(os.path.join(TEX_ITEM, "temperature_debug.png"))
    render_solid("raw_salt", 0xB6966C).save(os.path.join(TEX_ITEM, "raw_salt.png"))
    render_solid("washed_salt", 0xEEF4F8).save(os.path.join(TEX_ITEM, "washed_salt.png"))


if __name__ == "__main__":
    import gen_species
    gen_species.gen_textures()
