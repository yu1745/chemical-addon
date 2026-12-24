#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Chemical Addon species/resource generator (M0).
Single source of truth for the fluid/solid species tables (see the FLUIDS /
SOLIDS / GRAINS / SOLUTIONS / SLURRIES / BLOCKS tables below).
Only substances used by a process in plans/processes.md belong here. Generates:
  - fluid textures   (assets/chemicaladdon/textures/fluid/<id>_still.png + _flow.png)
  - item textures    (assets/chemicaladdon/textures/item/<id>.png, <id>_bucket.png)
  - atlas            (assets/minecraft/atlases/blocks.json — stitches fluid sprites
                      into the block atlas; Registrate datagen does NOT emit this)
  - lang             (zh_cn.json fully; lang/default/extra.json = English EXTRA keys
                      fed into Registrate datagen's lang provider — see ChemicalDataGen)
  - Java sources     (registry/AllFluids.java, registry/AllItems.java)

Model JSONs (blockstates / block models / item models / en_us lang) are produced
by Registrate datagen instead: ./gradlew runData writes them to
src/generated/resources. This file no longer writes those.

Re-run: python3 tools/gen_species.py   (regenerates everything deterministically)
"""
import os
import sys
import struct
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import item_art  # noqa: E402  (pixel-art solids, grains, test papers)
import gen_tab_icons  # noqa: E402  (upgraded non-bucket icons: solids, papers, flask, residue)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "src/main/resources/assets/chemicaladdon")
JAVA = os.path.join(ROOT, "src/main/java/com/yu1745/chemicaladdon/registry")

# ---------------------------------------------------------------- species data
# (id, cn, en, color, density, viscosity, temperature_K, is_gas)
FLUIDS = [
    # --- gases (negative density, low viscosity, translucent) ---
    ("hydrogen",           "氢气",     "Hydrogen",            0xD8E0F0, -100, 200, 293, True),
    ("oxygen",             "氧气",     "Oxygen",              0xB0C8E8, -200, 200, 293, True),
    ("chlorine",           "氯气",     "Chlorine",            0x9ED44D, -400, 200, 293, True),
    ("carbon_dioxide",     "二氧化碳", "Carbon Dioxide",      0xB8B8B0, -300, 200, 293, True),
    ("sulfur_dioxide",     "二氧化硫", "Sulfur Dioxide",      0xE0E0B0, -400, 200, 293, True),
    ("sulfur_trioxide",    "三氧化硫", "Sulfur Trioxide",     0xE8D8C8, -500, 200, 293, True),
    ("ammonia",            "氨气",     "Ammonia",             0xC8E0C8, -350, 200, 293, True),
    ("hydrogen_chloride",  "氯化氢",   "Hydrogen Chloride",   0xD8E8D0, -400, 200, 293, True),
    # --- liquids (pure fluids only; solutions/slurries are species "modes", not fluids) ---
    # water is vanilla minecraft:water (the aqueous solvent) — NOT registered here
    # --- heat transfer medium ---
    ("thermal_oil",                "导热油", "Thermal Oil",        0xC89030, 900, 1500, 400, False),
]

# (id, cn, en, color) — grouped by chemical family; the creative tab follows this order
SOLIDS = [
    # --- sodium ---
    ("rock_salt",              "岩盐",   "Rock Salt",       0xE8E0D0),
    ("caustic_soda", "烧碱", "Caustic Soda", 0xF4F4F0),
    ("soda_ash",               "纯碱",   "Soda Ash",        0xF0F0F0),
    ("natron",                 "十水碳酸钠", "Natron",        0xDEE8EA),
    ("sodium_bicarbonate",     "重碱",   "Sodium Bicarbonate", 0xE0E8E0),
    # --- potassium ---
    ("potassium_chloride",     "氯化钾", "Potassium Chloride", 0xE8E8E0),
    # --- ammonium / nitrogen fertilisers ---
    ("ammonium_chloride",      "氯化铵", "Ammonium Chloride", 0xE8F0E8),
    # --- calcium ---
    ("limestone",              "石灰石", "Limestone",       0xD0D0C0),
    ("quicklime",              "生石灰", "Quicklime",       0xE0E0E0),
    ("slaked_lime",            "熟石灰", "Slaked Lime",     0xE8E8E0),
    ("gypsum",                 "石膏",   "Gypsum",          0xE0E0D0),
    ("calcium_chloride",       "氯化钙", "Calcium Chloride", 0xE0E8F0),
    # --- magnesium ---
    ("magnesium_chloride",     "氯化镁", "Magnesium Chloride", 0xE8E8F0),
    ("magnesium_sulfate",      "泻盐",   "Epsom Salt",      0xF0F0F4),
    ("magnesium_hydroxide", "氢氧化镁", "Magnesium Hydroxide", 0xEEEEEE),
    ("magnesium_carbonate", "碳酸镁", "Magnesium Carbonate", 0xF0F0F0),
    # --- iron ---
    ("pyrite",                 "黄铁矿", "Pyrite",          0xC8A848),
    ("iron_hydroxide", "氢氧化铁", "Ferric Hydroxide", 0xA0522D),
    ("ferrous_hydroxide", "氢氧化亚铁", "Ferrous Hydroxide", 0xB7CDC0),
    # --- copper ---
    ("copper_carbonate",       "碱式碳酸铜", "Basic Copper Carbonate", 0x2FA896),
    ("copper_hydroxide", "氢氧化铜", "Copper Hydroxide", 0x5AA8D8),
    # --- elements, oxides, fuels and process solids ---
    ("sulfur",                 "硫磺",   "Sulfur",          0xD8D838),
    ("coke",                   "焦炭",   "Coke",            0x4A4A50),
    # B3 catalyst: contact-process vanadium catalyst carrier item (catalysts item tag)
    ("vanadium_pentoxide",      "五氧化二钒催化剂", "Vanadium Pentoxide Catalyst", 0xC8963C),
]

# Every solid with an engine phase gets a "grain" item variant (U15, plans/03 §5): a grain
# is the intermediate denomination across the item↔fluid boundary — 1/16 item =
# 62.5 mB — so seeding a metastable solution and small-batch dosing never hit the
# "either 0 or a whole bucket" cliff. 1 item -> 16 grains via Create crushing.
GRAINS = [
    "rock_salt",
    "caustic_soda",
    "soda_ash",
    "natron",
    "sodium_bicarbonate",
    "potassium_chloride",
    "ammonium_chloride",
    "limestone",
    "quicklime",
    "slaked_lime",
    "gypsum",
    "calcium_chloride",
    "magnesium_chloride",
    "magnesium_sulfate",
    "magnesium_hydroxide",
    "magnesium_carbonate",
    "iron_hydroxide",
    "ferrous_hydroxide",
    "copper_carbonate",
    "copper_hydroxide",
    "sulfur",
]

# (id, cn, en, color)
BLOCKS = [
    ("vessel_copper",     "铜釜壳", "Copper Vessel Casing", 0xB87333),
    ("vessel_acid_brick", "耐酸砖釜壳", "Acid-Proof Brick Vessel Casing", 0x8E3C2C),
    ("vessel_steel",      "钢釜壳", "Steel Vessel Casing", 0x50555C),
    ("decant_port",       "分液口", "Decant Port",       0x8E8478),
    ("decant_hose",       "分液软管", "Decant Hose",       0xB87333),
    ("reactor_controller", "反应釜控制器", "Reactor Controller", 0x6E6E6E),
    ("filter_press",      "压滤机动力头", "Filter Press Drive",      0x7A7A8A),
    ("filter_press_frame", "压滤机框架", "Filter Press Frame", 0x686874),
    ("filter_press_screen", "压滤机滤面", "Filter Press Screen", 0x8A7658),
    ("filter_press_manifold", "压滤机管汇端", "Filter Press Manifold", 0x526878),
    ("settling_basin",    "沉淀池控制器", "Settling Basin Controller", 0x5E6E7A),
    ("furnace_controller", "煅烧炉控制器", "Furnace Controller", 0xB05828),
    ("electrolyzer",      "电解槽", "Electrolyzer",     0x5E7A8A),
    ("thermometer_panel",  "温度计", "Thermometer", 0x6A6A72),
    ("pressure_gauge_panel", "压力表", "Pressure Gauge", 0x6A7282),
    ("ph_gauge_panel",         "pH 计", "pH Gauge",   0x6A6A82),
    ("baume_gauge_panel",      "波美计", "Baumé Gauge", 0x7E7262),
    ("turbidity_gauge_panel",  "浊度计", "Turbidity Gauge", 0x72786A),
    ("liquid_level_gauge_panel", "液位计", "Liquid Level Gauge", 0x6A7E8E),
    ("stirring_head",      "搅拌头", "Stirring Head",      0x707880),
    ("gas_distributor",    "气体分布器", "Gas Distributor",  0x68747A),
    ("catalyst_tray",      "催化托盘", "Catalyst Tray",    0x6E5A46),
    ("metering_inlet",     "计量投料口", "Metering Inlet",   0x5E6E8A),
]

# Consumable test papers / qualitative reagents (U17, plans/12 §2.2): one-time
# "what is in there" probes — the chemistry the continuous gauges never do.
# (id, cn, en, TestPaperItem.Kind, indicator colour)
TEST_PAPERS = [
    ("litmus_paper",               "石蕊试纸",     "Litmus Paper",                  "LITMUS", 0x9B4DCA),
    ("phenolphthalein_paper",      "酚酞试纸",     "Phenolphthalein Paper",         "PHENOLPHTHALEIN", 0xE89BB8),
    ("wide_ph_paper",              "广泛 pH 试纸", "Wide-Range pH Paper",           "WIDE_PH", 0x6BB86B),
    ("silver_nitrate_paper",       "硝酸银试纸",   "Silver Nitrate Paper",          "SILVER_NITRATE", 0xC8C8D8),
    ("barium_chloride_paper",      "氯化钡试纸",   "Barium Chloride Paper",         "BARIUM_CHLORIDE", 0xD8D8C0),
    ("hypochlorite_paper",          "有效氯试纸", "Effective Chlorine Paper", "HYPOCHLORITE", 0xD9E67A),
    ("ammonium_paper",              "铵离子试纸", "Ammonium Paper", "AMMONIUM", 0x78B7D0),
    ("hardness_paper",              "硬度试纸", "Hardness Paper", "HARDNESS", 0x77A8C8),
]

# Solution modes ("species = mode", plans/03 §4): NOT registered fluids — only a
# creative "packed mixture" bucket per mode. Ions/solventRatio live in the species
# JSON (data/chemistry/species/*.json); this table only drives the bucket item's
# model + lang (the item registration lives in registry/AllContainers.java).
# (id, cn, en)
SOLUTIONS = [
    ("sulfuric_acid",            "硫酸",   "Sulfuric Acid"),
    ("hydrochloric_acid",        "盐酸",   "Hydrochloric Acid"),
    ("brine",                    "饱和盐水", "Saturated Brine"),
    ("caustic_soda_solution",    "烧碱液", "Caustic Soda Solution"),
    ("soda_ash_solution",        "纯碱液", "Soda Ash Solution"),
    ("ammonium_chloride_solution", "氯化铵液", "Ammonium Chloride Solution"),
    ("calcium_chloride_solution",  "氯化钙液", "Calcium Chloride Solution"),
    ("ammonia_water",            "氨水",   "Ammonia Water"),
    ("potassium_chloride_solution", "氯化钾液", "Potassium Chloride Solution"),
    ("sodium_bicarbonate_solution", "重碱液", "Sodium Bicarbonate Solution"),
    ("sodium_hypochlorite", "次氯酸钠液", "Sodium Hypochlorite Solution"),
    ("limewater", "澄清石灰水", "Limewater"),
    ("magnesium_chloride_solution", "氯化镁液", "Magnesium Chloride Solution"),
    ("magnesium_sulfate_solution", "硫酸镁液", "Magnesium Sulfate Solution"),
]

# Slurry modes (plans/03 §12): water + a suspended solid (NOT dissolved ions).
# Same "packed mixture" bucket treatment as SOLUTIONS; the difference is only the
# species JSON (a "suspended" array instead of "ions").
# (id, cn, en)
SLURRIES = [
    ("milk_of_lime",             "石灰乳", "Milk of Lime"),
    ("gypsum_slurry",            "石膏浆", "Gypsum Slurry"),
    ("sodium_bicarbonate_slurry", "重碱浆", "Sodium Bicarbonate Slurry"),
]

# ---------------------------------------------------------------- png writer
def write_png(path, rgba_rows):
    def chunk(tag, data):
        c = tag + data
        return struct.pack(">I", len(data)) + c + struct.pack(">I", zlib.crc32(c) & 0xffffffff)
    w = len(rgba_rows[0]) // 4
    h = len(rgba_rows)
    raw = b"".join(b"\x00" + bytes(row) for row in rgba_rows)
    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw))
           + chunk(b"IEND", b""))
    with open(path, "wb") as f:
        f.write(png)

def hex_rgba(rgb, alpha):
    return ((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha)

def read_indexed_png(path):
    """Decode a paletted PNG (with optional tRNS alpha) into RGBA rows. Used to
    load the grayscale fluid base sprite (Create's potion texture)."""
    with open(path, "rb") as f:
        data = f.read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", "not a PNG"
    i = 8
    w = h = bd = ct = None
    plte = None
    trns = b""
    idat = b""
    while i < len(data):
        ln = struct.unpack(">I", data[i:i+4])[0]
        tag = data[i+4:i+8]
        body = data[i+8:i+8+ln]
        if tag == b"IHDR":
            w, h, bd, ct = struct.unpack(">IIBB", body[:10])
        elif tag == b"PLTE":
            plte = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        i += 12 + ln
    assert ct == 3 and plte is not None, "expected indexed (palette) PNG"
    raw = zlib.decompress(idat)
    stride = (w * bd + 7) // 8
    pos = 0
    prev = bytearray(stride)
    scanlines = []
    for _ in range(h):
        ft = raw[pos]; pos += 1
        line = bytearray(raw[pos:pos+stride]); pos += stride
        out = bytearray(stride)
        for x in range(stride):
            a = out[x-1] if x >= 1 else 0
            b = prev[x]
            c = prev[x-1] if x >= 1 else 0
            if ft == 0:
                v = line[x]
            elif ft == 1:
                v = (line[x] + a) & 255
            elif ft == 2:
                v = (line[x] + b) & 255
            elif ft == 3:
                v = (line[x] + ((a + b) >> 1)) & 255
            else:
                p = a + b - c
                pa, pb, pc = abs(p-a), abs(p-b), abs(p-c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                v = (line[x] + pr) & 255
            out[x] = v
        prev = out
        scanlines.append(out)
    mask = (1 << bd) - 1
    rgba_rows = []
    for scan in scanlines:
        row = []
        for x in range(w):
            if bd < 8:
                bit = x * bd
                idx = (scan[bit // 8] >> (8 - bd - (bit % 8))) & mask
            else:
                idx = scan[x]
            row += [plte[idx*3], plte[idx*3+1], plte[idx*3+2],
                    trns[idx] if idx < len(trns) else 255]
        rgba_rows.append(row)
    return w, h, rgba_rows


_FLUID_BASES = {}
def load_fluid_base(which):
    """Load the desaturated fluid base sprite (still/flow) shipped under tools/.
    This is Create's potion sprite — already neutral grey (R==G==B==luminance),
    seamlessly tileable, 32-frame animated — used as the neutral base we tint per
    species instead of hand-drawing gradients (which produced seam bands when
    stacked)."""
    if which not in _FLUID_BASES:
        _FLUID_BASES[which] = read_indexed_png(
            os.path.join(ROOT, "tools", f"fluid_base_{which}.png"))
    return _FLUID_BASES[which]


def tint_fluid(base, rgb, gas):
    """Multiply-tint the grayscale base by the species colour, preserving the
    base's luminance structure (waves/highlights/animation) and edge alpha. This
    is the same multiply blend Create applies at runtime to potion fluids, baked
    into the sprite so each species renders self-contained. Gases are made more
    translucent so they read as diffuse rather than liquid."""
    w, h, rows = base
    tr = (rgb >> 16) & 0xFF
    tg = (rgb >> 8) & 0xFF
    tb = rgb & 0xFF
    alpha_scale = 0.6 if gas else 1.0
    out = []
    for row in rows:
        new = []
        for x in range(w):
            i = x * 4
            lum = row[i]  # base is pure gray: R==G==B
            new += [lum * tr // 255, lum * tg // 255, lum * tb // 255,
                    int(row[i+3] * alpha_scale)]
        out.append(new)
    return out







def make_residue_texture(rgb):
    """Mixed-residue item: an irregular mottled lump (multi-species salt cake)
    in neutral grey — the real colour is a runtime blend of the NBT composition
    (see MixedResidueItem/ItemColor), the baked grey only shows without NBT."""
    rows = []
    import random as _rand
    rng = _rand.Random(1745)
    r, g, b = (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF
    for y in range(16):
        row = []
        for x in range(16):
            dx, dy = x - 7.5, y - 8.5
            d = (dx * dx + dy * dy) ** 0.5
            if x == 0 or y == 0 or x == 15 or y == 15:
                row += [0, 0, 0, 0]
            elif d <= 5.2:
                shade = 0.75 + rng.random() * 0.4
                row += [min(255, int(r * shade)), min(255, int(g * shade)), min(255, int(b * shade)), 255]
            else:
                row += [0, 0, 0, 0]
        rows.append(row)
    return rows




def make_sack_texture(fill_rgb):
    """16x16 burlap sack tied at the neck, a few pink-white granules on the label (fertilizer)."""
    sack = [(0x8A, 0x6A, 0x3E), (0xB0, 0x8A, 0x52), (0xC9, 0xA4, 0x68)]
    fr, fg, fb = (fill_rgb >> 16) & 0xFF, (fill_rgb >> 8) & 0xFF, fill_rgb & 0xFF
    shape = [
        "................",
        "......3333......",
        ".....322223.....",
        "......2112......",
        ".....111111.....",
        "....12222221....",
        "...1222222221...",
        "..122222222221..",
        "..12223333221...",
        "..1223FFFF3221..",
        "..1223FGFF3221..",
        "..1223FFGF3221..",
        "..122233332221..",
        "..122222222221..",
        "...1111111111...",
        "................",
    ]
    rows = []
    for line in shape:
        row = []
        for ch in line.ljust(16, ".")[:16]:
            if ch in "123":
                row += [*sack[int(ch) - 1], 255]
            elif ch == "F":
                row += [fr, fg, fb, 255]
            elif ch == "G":
                row += [min(255, fr + 40), min(255, fg + 40), min(255, fb + 40), 255]
            else:
                row += [0, 0, 0, 0]
        rows.append(row)
    return rows


def make_vial_texture():
    """16x16 glass sample-vial base: a translucent beaker outline (rim + walls +
    floor), transparent interior where the fluid tint shows through. Paired with
    make_vial_mask_texture() for the DynamicFluidContainerModel."""
    glass = (170, 185, 205, 210)  # semi-transparent glass
    rows = []
    for y in range(16):
        row = []
        for x in range(16):
            if y == 3 and 2 <= x <= 13:                    # rim (top bar)
                row += [glass[0], glass[1], glass[2], 255]
            elif y == 14 and 2 <= x <= 13:                 # floor
                row += [glass[0], glass[1], glass[2], 255]
            elif 4 <= y <= 13 and (x == 2 or x == 13):     # walls
                row += [glass[0], glass[1], glass[2], 255]
            else:
                row += [0, 0, 0, 0]                        # transparent interior
        rows.append(row)
    return rows


def make_vial_mask_texture():
    """16x16 fluid-region mask: opaque where the liquid fills the vial body,
    transparent elsewhere. The DynamicFluidContainerModel bakes this region with
    the fluid's tinted still sprite."""
    rows = []
    for y in range(16):
        row = []
        for x in range(16):
            if 4 <= y <= 13 and 3 <= x <= 12:
                row += [255, 255, 255, 255]                # opaque mask
            else:
                row += [0, 0, 0, 0]
        rows.append(row)
    return rows

# ---------------------------------------------------------------- generators
def gen_textures():
    still_base = load_fluid_base("still")
    flow_base = load_fluid_base("flow")
    d = os.path.join(ASSETS, "textures/fluid")
    os.makedirs(d, exist_ok=True)
    anim_mcmeta = '{"animation": {"frametime": 1}}\n'
    for sid, _, _, color, _, _, _, gas in FLUIDS:
        write_png(os.path.join(d, f"{sid}_still.png"), tint_fluid(still_base, color, gas))
        write_png(os.path.join(d, f"{sid}_flow.png"), tint_fluid(flow_base, color, gas))
        # animation metadata: base sprite is a vertical sheet of 32 frames (16x512
        # still / 32x1024 flow); without this Minecraft would render the whole
        # strip as one tall image. Mirrors Create's potion_still.png.mcmeta.
        for kind in ("still", "flow"):
            with open(os.path.join(d, f"{sid}_{kind}.png.mcmeta"), "w", encoding="utf-8") as f:
                f.write(anim_mcmeta)
    # mixture fluid: raw neutral base (no baked colour — the colour comes from
    # the per-stack NBT tint blended from components, see MixtureFluidType).
    # Animated like the species sprites (same vertical-sheet base).
    write_png(os.path.join(d, "mixture_still.png"), still_base[2])
    write_png(os.path.join(d, "mixture_flow.png"), flow_base[2])
    for kind in ("still", "flow"):
        with open(os.path.join(d, f"mixture_{kind}.png.mcmeta"), "w", encoding="utf-8") as f:
            f.write(anim_mcmeta)
    d = os.path.join(ASSETS, "textures/item")
    os.makedirs(d, exist_ok=True)
    for sid, _, _, color in SOLIDS:
        gen_tab_icons.render_solid(sid, color).save(os.path.join(d, f"{sid}.png"))
    # grain variants (U15): 1/16 denomination of the crystallisable solids
    solid_colors = {sid: color for sid, _, _, color in SOLIDS}
    for sid in GRAINS:
        gen_tab_icons.render_solid(sid, solid_colors[sid], small=True).save(os.path.join(d, f"{sid}_grain.png"))
    # test papers: paper strip + distinct reagent pad
    for pid, _, _, _, color in TEST_PAPERS:
        gen_tab_icons.render_paper(pid, color).save(os.path.join(d, f"{pid}.png"))
    # special non-bucket icons: flask vial + mask, mixed residue, bleaching powder, raw/washed salt, debug stick
    gen_tab_icons.generate_specials()

def gen_atlas():
    """Register every fluid still/flow texture as a sprite source for the block
    atlas. In 1.20.1 the block atlas (minecraft:blocks) is composed from sprite
    sources in assets/minecraft/atlases/blocks.json — block-model texture refs
    alone do NOT get fluid textures stitched, so without this the in-world fluid
    renders as the missing-texture sprite (purple/black). Forge's fluid renderer
    resolves still/flow sprites via getTextureAtlas(LOCATION_BLOCKS).apply(...),
    which returns the missing sprite for any unstitched texture.

    Registrate datagen does NOT emit this file; Create and createaddition both
    hand-author their assets/minecraft/atlases/blocks.json for the same reason."""
    d = os.path.join(ROOT, "src/main/resources/assets/minecraft/atlases")
    os.makedirs(d, exist_ok=True)
    import json as _json
    sources = []
    for sid, *_ in FLUIDS:
        sources.append({"type": "single", "resource": f"chemicaladdon:fluid/{sid}_still"})
        sources.append({"type": "single", "resource": f"chemicaladdon:fluid/{sid}_flow"})
    # the mixture fluid's neutral base textures must be stitched too
    for kind in ("still", "flow"):
        sources.append({"type": "single", "resource": f"chemicaladdon:fluid/mixture_{kind}"})
    with open(os.path.join(d, "blocks.json"), "w", encoding="utf-8") as f:
        _json.dump({"sources": sources}, f, indent=2)
        f.write("\n")


def gen_bucket_models():
    """Write the per-species bucket item models as forge:fluid_container
    (DynamicFluidContainerModel). The fluid is rendered from the still sprite +
    per-stack tint, so no hand-drawn <fluid>_bucket.png is needed — just vanilla's
    empty-bucket base + Forge's bucket_fluid mask. The .bucket() registration is
    told to skip its default item/generated model (see fluid_entry)."""
    d = os.path.join(ASSETS, "models/item")
    os.makedirs(d, exist_ok=True)
    import json as _json
    for sid, _, _, _, _, _, _, is_gas in FLUIDS:
        model = {
            "parent": "forge:item/default",
            "loader": "forge:fluid_container",
            "textures": {
                "base": "minecraft:item/bucket",
                "fluid": "forge:item/mask/bucket_fluid"
            },
            "fluid": f"chemicaladdon:{sid}"
        }
        if is_gas:
            # lighter-than-air fluids render flipped (upside-down) in the bucket
            model["flip_gas"] = True
        with open(os.path.join(d, f"{sid}_bucket.json"), "w", encoding="utf-8") as f:
            _json.dump(model, f, indent=2)
            f.write("\n")
    # the mixture meta-fluid's auto-registered bucket item needs a model too
    # (creative-only: the mixture fluid has no block, so it can never be scooped;
    # the .bucket() build in gen_fluids_java suppresses registrate's default
    # item/generated model, which would demand a hand-drawn texture)
    with open(os.path.join(d, "mixture_bucket.json"), "w", encoding="utf-8") as f:
        _json.dump({
            "parent": "forge:item/default",
            "loader": "forge:fluid_container",
            "textures": {
                "base": "minecraft:item/bucket",
                "fluid": "forge:item/mask/bucket_fluid"
            },
            "fluid": "chemicaladdon:mixture"
        }, f, indent=2)
        f.write("\n")

def gen_solution_bucket_models():
    """Write the per-solution creative "packed mixture" bucket models. They use
    Forge's DynamicFluidContainerModel (the same bucket base + fluid mask as the
    species buckets) with `fluid: minecraft:empty` — the actual mixture is read
    from the item's FluidHandlerItemStack NBT and tinted by the per-stack colour
    (see ChemicalAddonClient's colour-provider registration)."""
    d = os.path.join(ASSETS, "models/item")
    os.makedirs(d, exist_ok=True)
    import json as _json
    for sid, *_ in SOLUTIONS + SLURRIES:
        model = {
            "parent": "forge:item/default",
            "loader": "forge:fluid_container",
            "textures": {
                "base": "minecraft:item/bucket",
                "fluid": "forge:item/mask/bucket_fluid"
            },
            "fluid": "minecraft:empty"
        }
        with open(os.path.join(d, f"{sid}_bucket.json"), "w", encoding="utf-8") as f:
            _json.dump(model, f, indent=2)
            f.write("\n")

# Extra lang keys added by hand (GUIs, goggles, diagnostics, assemble messages).
# These survive regeneration; edit them here, never in the generated json.
EXTRA_LANG_ZH = {
    "itemGroup.chemicaladdon": "化学附属",
    "itemGroup.chemicaladdon.equipment": "化学设备",
    "itemGroup.chemicaladdon.substances": "化学物质",
    "item.chemicaladdon.fluid_vial": "样品瓶",
    "item.chemicaladdon.mixture_bucket": "混合液桶",
    "item.chemicaladdon.temperature_debug": "温度调试棒",
    "item.chemicaladdon.bleaching_powder": "漂白粉",
    "item.chemicaladdon.bleaching_powder.tooltip": "右键已染色的羊毛、地毯、床、混凝土、陶瓦、玻璃、蜡烛：褪回原色",
    "block.chemicaladdon.chemical_glass": "化学玻璃",
    "block.chemicaladdon.chemical_glass_pane": "化学玻璃板",
    "block.chemicaladdon.seawater_intake": "海水取水口",
    "block.chemicaladdon.tower_controller": "分段塔控制器",
    "block.chemicaladdon.tower_tray": "塔板",
    "block.chemicaladdon.tower_jacket": "冷却夹套壳",
    # Create-style short Hold-Shift summaries for equipment & lab tools
    "block.chemicaladdon.reactor_controller.tooltip.summary": "多方块_反应釜_核心，自动进行液相与气液反应。",
    "block.chemicaladdon.settling_basin.tooltip.summary": "露天_沉淀池_核心，日晒浓缩并按波美度分批出清液。",
    "block.chemicaladdon.furnace_controller.tooltip.summary": "多方块_煅烧炉_核心，用于高温固相煅烧与炼焦。",
    "block.chemicaladdon.tower_controller.tooltip.summary": "分段_吸收塔_核心，与塔板和夹套壳组成气液逆流塔。",
    "block.chemicaladdon.vessel_steel.tooltip.summary": "耐碱、耐氨、耐热 600°C 的_釜壳_，怕酸腐蚀。",
    "block.chemicaladdon.tower_jacket.tooltip.summary": "为分段塔提供散热冷却的外壳。",
    "block.chemicaladdon.tower_tray.tooltip.summary": "把塔内空间分隔为多个独立反应段。",
    "block.chemicaladdon.chemical_glass.tooltip.summary": "透明连接纹理_釜壁_，可直接观察液位与沉淀。",
    "block.chemicaladdon.stirring_head.tooltip.summary": "装于釜顶，输入_竖轴动力_加速混合与气液吸收。",
    "block.chemicaladdon.gas_distributor.tooltip.summary": "釜壁单向_进气口_，出口须浸没在液面下。",
    "block.chemicaladdon.metering_inlet.tooltip.summary": "釜壁_定量投料口_，滚动设置单批进液量。",
    "block.chemicaladdon.decant_port.tooltip.summary": "釜壁单向排液口，只抽出密度最大的底相。",
    "block.chemicaladdon.catalyst_tray.tooltip.summary": "装入_催化剂_后为反应釜提供催化加速。",
    "block.chemicaladdon.filter_press.tooltip.summary": "丝杆压滤机前端动力头，接_旋转动力_压紧卸饼。",
    "block.chemicaladdon.filter_press_frame.tooltip.summary": "压滤机的三层木质结构框架。",
    "block.chemicaladdon.filter_press_screen.tooltip.summary": "压滤机中央滤面（1×1 / 3×3 / 5×5）。",
    "block.chemicaladdon.filter_press_manifold.tooltip.summary": "压滤机后端管汇，连接浆料、洗水与滤液管道。",
    "block.chemicaladdon.jaw_crusher.tooltip.summary": "3×3×2 _粗破机_，只出主产物，侧轴驱动。",
    "block.chemicaladdon.rod_mill.tooltip.summary": "把岩石破碎为块状料与副产物，_外齿圈_驱动。",
    "block.chemicaladdon.ball_mill.tooltip.summary": "把块状料研磨为_晶粒_，外齿圈驱动。",
    "block.chemicaladdon.vibrating_screen.tooltip.summary": "2～6 段一排，按_晶粒_或过滤物品筛分物料。",
    "block.chemicaladdon.bucket_elevator.tooltip.summary": "叠放 2～32 段，把物品垂直提升并向前抛出。",
    "block.chemicaladdon.rotary_kiln.tooltip.summary": "3～9 段滚筒窑，下方放燃烧室连续煅烧物料。",
    "block.chemicaladdon.hearth_roaster.tooltip.summary": "立式_焙烧炉_，焙烧黄铁矿和硫磺产生二氧化硫。",
    "block.chemicaladdon.drum_filter.tooltip.summary": "连续过滤并洗涤_浆液_，前端落下晶粒。",
    "block.chemicaladdon.drum_flaker.tooltip.summary": "加热烘干碱液，刮下_烧碱晶粒_与残留盐粒。",
    "block.chemicaladdon.electrolyzer.tooltip.summary": "耗费 _FE_ 电解盐水，产氢气、氯气和碱液。",
    "block.chemicaladdon.sprayer.tooltip.summary": "悬于传送带上方，喷淋_漂白液_或_盐酸_。",
    "block.chemicaladdon.acid_synthesizer.tooltip.summary": "通入氢气、氯气和水，直接合成_盐酸_。",
    "block.chemicaladdon.hydrogen_burner.tooltip.summary": "通入_氢气_提供超高热级，可替代烈焰人燃烧室。",
    "block.chemicaladdon.seawater_intake.tooltip.summary": "放在海洋或海滩贴着水源，用泵抽取_海水_。",
    "block.chemicaladdon.salt_rake.tooltip.summary": "挂在移动结构横梁下，把池底盐推过池壁。",
    "block.chemicaladdon.thermometer_panel.tooltip.summary": "贴面读出_温度_，超阈值输出红石信号。",
    "block.chemicaladdon.pressure_gauge_panel.tooltip.summary": "贴面读出_气压_，超阈值输出红石信号。",
    "block.chemicaladdon.liquid_level_gauge_panel.tooltip.summary": "贴面读出_液位百分比_，高液位输出红石。",
    "block.chemicaladdon.ph_gauge_panel.tooltip.summary": "贴面读出 _pH_，到达终点阈值输出红石。",
    "block.chemicaladdon.baume_gauge_panel.tooltip.summary": "贴面读出_波美度_，在晒池上控制分批出料。",
    "block.chemicaladdon.turbidity_gauge_panel.tooltip.summary": "贴面读出_浊度_，初浑时输出红石报警。",
    "item.chemicaladdon.fluid_vial.tooltip.summary": "保留_温度_与_完整成分_的 1000 mB 采样瓶。",
    "goggles.chemicaladdon.tower_stage": "第 %s 段：%s/%s mB，%s°C，pH %s",
    "goggles.chemicaladdon.tower_flooding": "液泛：气量超过塔板通气上限，加大塔截面或减少进气",
    "block.chemicaladdon.salt_ore": "盐矿石",
    "item.chemicaladdon.mixed_residue": "混合盐渣",
    "goggles.chemicaladdon.temperature": "温度：%s°C",
    "goggles.chemicaladdon.shell": "壳体：%s",
    "goggles.chemicaladdon.shell.rating": "耐温 %s°C",
    "goggles.chemicaladdon.shell.weak": "怕：%s",
    "goggles.chemicaladdon.shell.overheated": "超过壳体耐温 %s°C！",
    "goggles.chemicaladdon.boiling": "沸腾中：多余热量在蒸发水分",
    "goggles.chemicaladdon.basin_sun.sunny": "日晒蒸发：%s mB/分钟",
    "goggles.chemicaladdon.basin_sun.night": "夜间：不蒸发",
    "goggles.chemicaladdon.basin_sun.rain": "下雨：不蒸发",
    "goggles.chemicaladdon.basin_sun.covered": "池面被遮挡：晒不到太阳",
    "goggles.chemicaladdon.basin_sun.dry": "池中没有可晒的溶液",
    "goggles.chemicaladdon.basin_scoop_empty": "池底沉淀不足一份，铲不出来",
    "jei.chemicaladdon.info.sea_salt": "晒海盐：两口晒池都在池壁上贴波美计。第一口设 24°Bé，泵入海水晒，石膏在 8°Bé 左右析出并留在池底；到 24°Bé 自动分出一批清液，侧面用泵抽到第二口池。第二口设 34°Bé，26°Bé 以上析出食盐，到 34°Bé 左右手持铲子右键控制器铲出岩盐。晒过 36°Bé 会混入镁盐和钾盐，只能铲出盐渣。",
    "jei.chemicaladdon.info.salt_pond": "晒池：用铜块或红砖砌池底和一圈以上池壁（3×3 到 15×15，深 1 到 4），控制器嵌在池壁中，右键成型。池面必须露天。白天晴天时蒸发，池面越大、气候越热越快；侧面随时可用管道进料。贴上波美计后，达到设定浓度并沉清才分批出料；不贴则沉清就能抽。底面出污泥。",
    "block.chemicaladdon.salt_rake": "盐耙",
    "item.chemicaladdon.raw_salt": "粗海盐",
    "item.chemicaladdon.washed_salt": "洗涤海盐",
    "jei.chemicaladdon.info.salt_rake": "装在活塞等移动结构的横梁下方，朝前进方向推动池底的盐，到池壁时扬到墙外，可用传送带接住。只有朝向与前进方向一致时工作。粗海盐经风扇水洗、粉碎成岩盐晶粒，16 粒可压成 1 块岩盐。",
    "block.chemicaladdon.rotary_kiln": "回转窑",
    "block.chemicaladdon.drum_filter": "转鼓过滤机",
    "goggles.chemicaladdon.drum_filter.empty": "槽里没有浆液",
    "goggles.chemicaladdon.drum_filter.no_rotation": "滚筒没有转动",
    "goggles.chemicaladdon.drum_filter.no_wash": "缺洗涤水：从后侧接水管",
    "goggles.chemicaladdon.drum_filter.filtrate_full": "滤液没有抽走：从后侧用泵抽",
    "goggles.chemicaladdon.drum_filter.blocked": "出口落料堆积，用传送带接走",
    "goggles.chemicaladdon.drum_filter.running": "正在过滤",
    "goggles.chemicaladdon.drum_filter.slurry": "浆液：%s / %s mB",
    "goggles.chemicaladdon.drum_filter.wash": "洗涤水：%s / %s mB",
    "goggles.chemicaladdon.drum_filter.filtrate": "待抽滤液：%s mB",
    "jei.chemicaladdon.info.drum_filter": "把浆液里的晶体连续滤出来，洗净后成晶粒，从前端整排落下，用横向传送带接走。传动轴横穿后部。后侧任意位置接管：浆液和清水泵入，滤液用另一台泵抽走。每 1 mol 晶体用 100 mB 洗涤水，洗涤水并入滤液。",
    "jei.chemicaladdon.info.sulfuric_acid": "接触法制硫酸。① 黄铁矿或硫磺在多层焙烧炉里烧，用泵抽走二氧化硫。② 泵进煅烧炉，炉壁装催化托盘并放入五氧化二钒，炉温 450 °C 以上；出来的只有三氧化硫。③ 三氧化硫经气体分布器通进釜里的水，得到硫酸，放热很多。五氧化二钒由粉碎玄武岩偶尔得到。",
    "jei.chemicaladdon.info.soda": "索尔维法制纯碱。① 盐水通入氨（气体分布器）。② 从塔顶细流加入碳化塔，塔底通二氧化碳，盐水太急会来不及碳化。③ 塔底的浆液泵进转鼓过滤机，小苏打晶粒进回转窑，出纯碱和二氧化碳，二氧化碳送回塔里。④ 滤液加熟石灰，在密闭搅拌釜里加热到约 95 °C，氨放出来，送回第①步；釜壁多装几个浸在液面下的气体分布器，放得快得多。剩下的氯化钙液可以给喷淋器化雪。首批氨由骨头或腐肉干馏得到。",
    "jei.chemicaladdon.info.kettle_pipes": "密闭釜里有气体时，管道接在液面以上只抽气，接在液面以下抽液；最底一圈总能把釜抽空。",
    "block.chemicaladdon.hearth_roaster": "多层焙烧炉",
    "goggles.chemicaladdon.hearth_roaster.no_rotation": "耙臂没有转动",
    "goggles.chemicaladdon.hearth_roaster.empty": "没有料：从顶上加入黄铁矿或硫磺",
    "goggles.chemicaladdon.hearth_roaster.cold": "没点着：在炉底正下方放燃烧室",
    "goggles.chemicaladdon.hearth_roaster.gas_full": "炉气没有抽走：从顶层用管道抽",
    "goggles.chemicaladdon.hearth_roaster.blocked": "出口落料堆积，用传送带接走",
    "goggles.chemicaladdon.hearth_roaster.raw": "转得太快，生料没烧透就落下",
    "goggles.chemicaladdon.hearth_roaster.running": "正在焙烧",
    "goggles.chemicaladdon.hearth_roaster.heat": "炉温 %s °C",
    "jei.chemicaladdon.info.hearth_roaster": "焙烧黄铁矿和硫磺，得二氧化硫；黄铁矿另出粗铁渣。高四格，传动轴从顶面正中接入，耙臂把料逐层往下扒。炉底正下方放燃烧室点火，烧起来以后靠矿石自己维持，火可以撤掉。顶层侧面用管道抽气，抽不走就停。16 到 24 RPM 为宜，太快会落生料。",
    "block.chemicaladdon.jaw_crusher": "颚式破碎机",
    "block.chemicaladdon.bucket_elevator": "斗式提升机",
    "block.chemicaladdon.vibrating_screen": "振动筛",
    "goggles.chemicaladdon.jaw_crusher.no_rotation": "飞轮没有转动",
    "goggles.chemicaladdon.jaw_crusher.empty": "没有料：从顶上加入整块岩石或矿石",
    "goggles.chemicaladdon.jaw_crusher.blocked": "出口落料堆积，用传送带接走",
    "goggles.chemicaladdon.jaw_crusher.running": "正在破碎",
    "goggles.chemicaladdon.bucket_elevator.too_short": "太矮：至少叠两段",
    "goggles.chemicaladdon.bucket_elevator.no_rotation": "链斗没有转动",
    "goggles.chemicaladdon.bucket_elevator.blocked": "顶端出口堵住了",
    "goggles.chemicaladdon.bucket_elevator.running": "正在提升",
    "goggles.chemicaladdon.vibrating_screen.too_short": "太短：至少连续两段",
    "goggles.chemicaladdon.vibrating_screen.no_rotation": "筛面没有振动",
    "goggles.chemicaladdon.vibrating_screen.blocked": "落料堆积，用传送带接走",
    "goggles.chemicaladdon.vibrating_screen.running": "正在筛分",
    "goggles.chemicaladdon.vibrating_screen.grains": "筛下：晶粒",
    "goggles.chemicaladdon.vibrating_screen.filter": "筛下：%s",
    "jei.chemicaladdon.info.jaw_crusher": "把整块岩石和矿石咬碎，只出主产物，没有副产物；要副产物用棒磨机或粉碎轮。传动轴横穿后部，从两侧飞轮的轴心接入。顶上加料，前端下方落料，用传送带接走。",
    "jei.chemicaladdon.info.bucket_elevator": "把物品垂直提升。从下往上叠放二到三十二段，传动轴从最底段或最顶段的侧面接入。底段接受传送带、漏斗和靠近的掉落物，顶段从正面抛出。转得越快运得越多。",
    "jei.chemicaladdon.info.vibrating_screen": "二到六段朝同一方向排成一排，传动轴从首段或末段的侧面接入。物品落在首段筛面上，边跳边往前走：默认晶粒漏到下方，其余从前端落出。首段背面可放过滤物品，改为只漏下该物品。下方和前端都要用传送带接走。",
    "block.chemicaladdon.ball_mill": "球磨机",
    "block.chemicaladdon.rod_mill": "棒磨机",
    "subtitles.chemicaladdon.ball_mill": "球磨机：钢球撞击",
    "subtitles.chemicaladdon.rod_mill": "棒磨机：钢棒撞击",
    "subtitles.chemicaladdon.jaw_crusher_crunch": "颚式破碎机：石块破碎",
    "subtitles.chemicaladdon.jaw_crusher_thump": "颚式破碎机：空转沉闷撞击",
    "subtitles.chemicaladdon.jaw_crusher_hum": "颚式破碎机：飞轮运转",
    "subtitles.chemicaladdon.rotary_kiln_rumble": "回转窑：窑筒滚转",
    "subtitles.chemicaladdon.rotary_kiln_tumble": "回转窑：物料翻滚",
    "subtitles.chemicaladdon.rotary_kiln_fire": "回转窑：炉火低吼",
    "subtitles.chemicaladdon.bucket_elevator_chain": "斗式提升机：链条运转",
    "subtitles.chemicaladdon.bucket_elevator_dump": "斗式提升机：料斗卸料",
    "subtitles.chemicaladdon.vibrating_screen_shake": "振动筛：筛体振动",
    "subtitles.chemicaladdon.vibrating_screen_grains": "振动筛：颗粒跳动",
    "subtitles.chemicaladdon.drum_filter_rumble": "转鼓过滤机：鼓体滚转",
    "subtitles.chemicaladdon.drum_filter_flow": "转鼓过滤机：抽滤滴流",
    "subtitles.chemicaladdon.drum_filter_scrape": "转鼓过滤机：刮刀剥饼",
    "subtitles.chemicaladdon.hearth_roaster_fire": "多层焙烧炉：闷火低鸣",
    "subtitles.chemicaladdon.hearth_roaster_scrape": "多层焙烧炉：耙臂扫料",
    "subtitles.chemicaladdon.hearth_roaster_grate": "多层焙烧炉：主轴轻响",
    "goggles.chemicaladdon.drum_mill.no_rotation": "滚筒没有转动",
    "goggles.chemicaladdon.drum_mill.empty_ball": "没有料：从后端加入块状料，磨成晶粒",
    "goggles.chemicaladdon.drum_mill.empty_rod": "没有料：从后端加入矿石或岩石，破碎成块",
    "goggles.chemicaladdon.drum_mill.blocked": "出口落料堆积，用传送带接走",
    "goggles.chemicaladdon.drum_mill.running": "正在研磨",
    "jei.chemicaladdon.info.rotary_kiln": "三到九段摆成一排，在任意一段旁边放同方向的小齿轮就能带动，窑筒转速是小齿轮的三分之一。石灰石从后端顶上加入，翻滚着走到前端落出。窑轴正下方两格放燃烧室：五个普通火焰或三个超级加热可到 900 °C。小齿轮 16 RPM 左右为宜：转得越快产量越高，但受热不足的会生着出来。窑气从后端用管道抽走，否则排空。骨头和腐肉在 450 °C 就能干馏出氨。",
    "jei.chemicaladdon.info.ball_mill": "把块状料磨成晶粒。后端外圈是齿圈，旁边放同方向的小齿轮带动。后端加料，前端落料，用传送带接走。",
    "jei.chemicaladdon.info.rod_mill": "把石灰岩、方解石、滴水石、煤等破碎成块状料和副产物。后端外圈是齿圈，旁边放同方向的小齿轮带动。后端加料，前端落料，用传送带接走。",
    "goggles.chemicaladdon.rotary_kiln.too_short": "窑筒太短：至少连续三段",
    "goggles.chemicaladdon.rotary_kiln.no_rotation": "窑筒没有转动",
    "goggles.chemicaladdon.rotary_kiln.empty": "没有料：从高端加入",
    "goggles.chemicaladdon.rotary_kiln.cold": "温度不够：窑下多放几个燃烧室，或用超级加热",
    "goggles.chemicaladdon.rotary_kiln.blocked": "窑口落料堆积，用传送带接走",
    "goggles.chemicaladdon.rotary_kiln.raw": "有生料没烧透就出来了：转慢些，或加长受热段",
    "goggles.chemicaladdon.rotary_kiln.running": "正在煅烧",
    "goggles.chemicaladdon.rotary_kiln.heat": "%s °C，受热 %s / %s 段",
    "goggles.chemicaladdon.rotary_kiln.gas": "窑气 %s / %s mB",
    "block.chemicaladdon.drum_flaker": "转鼓刮片机",
    "goggles.chemicaladdon.electrolyzer.conversion": "盐已转化 %s%%，到 %s%% 出一批碱液",
    "goggles.chemicaladdon.electrolyzer.liquor": "底面可抽碱液 %s mB",
    "goggles.chemicaladdon.drum_flaker.empty": "没有碱液：从背面用泵送入",
    "goggles.chemicaladdon.drum_flaker.no_rotation": "滚筒没有转动",
    "goggles.chemicaladdon.drum_flaker.no_heat": "下方需要点燃的烈焰人燃烧室或氢燃烧器",
    "goggles.chemicaladdon.drum_flaker.impure": "碱液杂质超过 2%，刮不下来：换用洗净的盐配盐水",
    "goggles.chemicaladdon.drum_flaker.not_caustic": "液体里几乎没有烧碱：先送电解槽",
    "goggles.chemicaladdon.drum_flaker.blocked": "前方落料堆积，用传送带接走",
    "goggles.chemicaladdon.drum_flaker.running": "正在刮片",
    "jei.chemicaladdon.info.electrolyzer": "通入盐水和 FE（Create 本体不发电，需要能输出 FE 的模组），得到三种产物：氢气从顶面出，氯气从侧面出，盐转化到 60% 时分出一批碱液，从底面抽走，里面还带着没反应的盐。手持铁板右键可加电极板，最多 8 块。",
    "jei.chemicaladdon.info.drum_flaker": "滚筒在碱液里转动，液膜烤干后由刮刀铲下，从正面落出烧碱晶粒，同时落出没电解掉的岩盐晶粒，可用漏斗分拣后送回化盐水。背面进液，下方放烈焰人燃烧室或氢燃烧器，两端接传动轴。并排摆放时只需给一台供液。",
    "jei.chemicaladdon.info.caustic_soda": "岩盐晶粒加水化成盐水 → 电解槽 → 转鼓刮片机 → 烧碱晶粒，16 粒可压成 1 块烧碱。",
    "block.chemicaladdon.sprayer": "旋转喷淋器",
    "block.chemicaladdon.acid_synthesizer": "盐酸合成炉",
    "goggles.chemicaladdon.sprayer.empty": "没有药液：从顶面或侧面泵入漂白液、酸或氯化钙液",
    "goggles.chemicaladdon.sprayer.no_rotation": "喷臂没有转动",
    "goggles.chemicaladdon.sprayer.weak": "药液太稀，不起作用",
    "goggles.chemicaladdon.sprayer.ready": "待命",
    "goggles.chemicaladdon.sprayer.spraying": "正在喷淋",
    "goggles.chemicaladdon.sprayer.bleach": "可漂白 %s 个",
    "goggles.chemicaladdon.sprayer.acid": "可酸洗 %s 个",
    "goggles.chemicaladdon.sprayer.deicer": "可化雪除冰 %s 格",
    "goggles.chemicaladdon.acid_synthesizer.no_hydrogen": "缺氢气",
    "goggles.chemicaladdon.acid_synthesizer.no_chlorine": "缺氯气",
    "goggles.chemicaladdon.acid_synthesizer.no_water": "缺水",
    "goggles.chemicaladdon.acid_synthesizer.full": "盐酸已满：从底面抽走",
    "goggles.chemicaladdon.acid_synthesizer.burning": "氢气正在氯气中燃烧",
    "goggles.chemicaladdon.acid_synthesizer.contents": "氢 %s  氯 %s  水 %s  盐酸 %s mB",
    "jei.chemicaladdon.info.sprayer": "架在传送带或置物台上方，中间空一格。泵入漂白液，染色的羊毛、地毯、混凝土、玻璃等经过时褪成本色；泵入盐酸，生锈的铜块恢复光亮。每个物品消耗 0.02 mol，用过的药液直接排掉。泵入氯化钙液（蒸氨后的废液就行），周围 4 格内的积雪和冰会化掉，下面不需要传送带。",
    "jei.chemicaladdon.info.acid_synthesizer": "从侧面或顶面通入氢气、氯气和水，点燃后当场吸收成盐酸，从底面抽走。电解槽产出的氢气和氯气正好一比一。",
    "jei.chemicaladdon.info.bleach": "漂白液：反应釜里用水化开烧碱晶粒，再从气体分布器通入氯气。通到烧碱用完为止，之后不再吸收。",
    "jei.chemicaladdon.info.seawater_intake": "放在海洋或海滩生物群系中，紧贴水源方块，用泵抽取即得海水。",
    "jei.chemicaladdon.info.baume": "贴在池壁或釜壁外侧，读出溶液浓度。海水约 2°Bé，石膏 8°Bé 起析出，食盐 26°Bé 起析出，36°Bé 以上混入镁盐和钾盐。贴在晒池上时，设定点就是出料浓度。达到设定点时输出红石信号。",
    "mixture.chemicaladdon.water": "水",
    "mixture.chemicaladdon.mixed": "混合溶液",
    "mixture.chemicaladdon.na_cl": "盐水",
    "mixture.chemicaladdon.k_cl": "氯化钾溶液",
    "mixture.chemicaladdon.ca_cl": "氯化钙溶液",
    "mixture.chemicaladdon.mg_cl": "苦卤",
    "mixture.chemicaladdon.nh4_cl": "氯化铵溶液",
    "mixture.chemicaladdon.h_cl": "盐酸",
    "mixture.chemicaladdon.na_so4": "硫酸钠溶液",
    "mixture.chemicaladdon.mg_so4": "硫酸镁溶液",
    "mixture.chemicaladdon.cu_so4": "硫酸铜溶液",
    "mixture.chemicaladdon.h_so4": "硫酸",
    "mixture.chemicaladdon.na_oh": "烧碱液",
    "mixture.chemicaladdon.ca_oh": "石灰水",
    "mixture.chemicaladdon.na_co3": "纯碱溶液",
    "mixture.chemicaladdon.na_hco3": "小苏打溶液",
    "mixture.chemicaladdon.bleach": "漂白液",
    "mixture.chemicaladdon.strength": "%s %s°Bé",
    "mixture.chemicaladdon.cloudy": "%s（浑浊）",
    "goggles.chemicaladdon.basin_sun.drawing": "正在抽液：暂停日晒",
    "goggles.chemicaladdon.basin_sun.spent": "母液已晒到极限：剩下的是富镁苦卤，可抽出另作他用",
    "goggles.chemicaladdon.seawater_intake.ok": "正在取海水",
    "goggles.chemicaladdon.electrolyzer.plates": "电极板 %s / %s（铁板右键加装，每块多跑一批）",
    "block.chemicaladdon.hydrogen_burner": "氢燃烧器",
    "goggles.chemicaladdon.hydrogen_burner.lit": "燃烧中：超高热",
    "goggles.chemicaladdon.hydrogen_burner.out": "熄灭：需持续通入氢气",
    "goggles.chemicaladdon.hydrogen_burner.fuel": "氢气 %s / %s mB",
    "goggles.chemicaladdon.seawater_intake.not_sea": "不在海洋或海滩生物群系，取不到海水",
    "goggles.chemicaladdon.seawater_intake.not_submerged": "需紧贴海水水源方块",
    "goggles.chemicaladdon.gas_escaping": "气体正从开口逸散（未溶解的气体会损失，可封顶或加强搅拌）",
    "goggles.chemicaladdon.heating": "升温中：净热量 +%s kW",
    "goggles.chemicaladdon.cooling": "降温中：净散热 %s kW",
    "goggles.chemicaladdon.shell.corroding": "壳体腐蚀中：%s 块受损，最重 %s/3 级（%s）",
    "goggles.chemicaladdon.shell.corrosion": "壳体受损：%s 块，最重 %s/3 级（可修补）",
    "shell.chemicaladdon.material.copper": "铜",
    "shell.chemicaladdon.material.acid_brick": "耐酸砖",
    "shell.chemicaladdon.material.steel": "钢",
    "shell.chemicaladdon.hazard.acid": "酸",
    "shell.chemicaladdon.hazard.alkali": "碱",
    "shell.chemicaladdon.hazard.ammonia": "氨",
    "shell.chemicaladdon.hazard.chlorine": "氯",
    "goggles.chemicaladdon.heat.none": "无热级",
    "goggles.chemicaladdon.heat.heated": "加热",
    "goggles.chemicaladdon.heat.superheated": "超级加热",
    "goggles.chemicaladdon.contents": "釜内：",
    "goggles.chemicaladdon.solution": "溶液",
    "goggles.chemicaladdon.suspended": "混悬",
    "goggles.chemicaladdon.sediment": "沉底",
    "goggles.chemicaladdon.bucket_empty": "空",
    "goggles.chemicaladdon.items": "物品：",
    "goggles.chemicaladdon.progress": "进度：%s%%（%s）",
    "goggles.chemicaladdon.status": "状态：",
    "goggles.chemicaladdon.filter_press_incomplete": "结构不完整：三层框架，中央滤面 1×1 / 3×3 / 5×5；前动力头、后管汇",
    "goggles.chemicaladdon.filter_press_size": "滤面：%s×%s，有效面积 %s",
    "goggles.chemicaladdon.filter_press_phase_idle": "待机：等待浆料和输出空间",
    "goggles.chemicaladdon.filter_press_phase_closing": "丝杆压紧",
    "goggles.chemicaladdon.filter_press_phase_hold_filtering": "保持压紧，过滤 / 洗涤",
    "goggles.chemicaladdon.filter_press_phase_opening": "丝杆退回",
    "goggles.chemicaladdon.filter_press_phase_discharging": "卸饼",
    "goggles.chemicaladdon.filter_press_speed": "压紧转速：%s RPM",
    "goggles.chemicaladdon.filter_press_feed": "浆料：%s / %s mB",
    "goggles.chemicaladdon.filter_press_wash": "洗水：%s / %s mB",
    "goggles.chemicaladdon.filter_press_filtrate": "滤液：%s / %s mB",
    "goggles.chemicaladdon.filter_press_progress": "压滤进度：%s%%",
    "goggles.chemicaladdon.filter_press_no_power": "停机：未接入旋转动力",
    "goggles.chemicaladdon.filter_press_overstressed": "停机：动力网络过应力",
    "goggles.chemicaladdon.filter_press_no_slurry": "等待：输入含悬浮固体的浆料",
    "goggles.chemicaladdon.filter_press_need_solids": "等待更多固体：%s / %s mB（每块滤饼）",
    "goggles.chemicaladdon.filter_press_cake_blocked": "停机：请先取走滤饼",
    "goggles.chemicaladdon.filter_press_filtrate_blocked": "停机：滤液空间不足（需要 %s，可用 %s mB）",
    "goggles.chemicaladdon.basin_not_assembled": "结构未成型",
    "goggles.chemicaladdon.basin_volume": "池内液体：%s / %s mB",
    "goggles.chemicaladdon.basin_clarification": "澄清速度：%s mB/步",
    "goggles.chemicaladdon.basin_clear_credit": "可抽清液：%s mB",
    "goggles.chemicaladdon.basin_suspended": "悬浮固体：%s 单位",
    "goggles.chemicaladdon.basin_sludge": "池底污泥：%s / %s 单位",
    "goggles.chemicaladdon.basin_sludge_contents": "化验—底泥组成：",
    "goggles.chemicaladdon.basin_release_weak": "未到出料点：浓度 %s / %s°Bé（由波美计设定）",
    "goggles.chemicaladdon.basin_release_settling": "浓度已够，等固体沉完再出料",
    "goggles.chemicaladdon.basin_release_none": "清液已抽完，剩下的留在沉淀里",
    "goggles.chemicaladdon.basin_ports": "端口：侧面进料、出清液，底面出污泥",
    "goggles.chemicaladdon.thermometer_threshold": "报警阈值：%s°C",
    "goggles.chemicaladdon.thermometer_alarm": "报警：超温",
    "goggles.chemicaladdon.thermometer_no_vessel": "未连接反应釜",
    "goggles.chemicaladdon.pressure": "压力：%s kPa",
    "goggles.chemicaladdon.pressure_ambient": "开口容器 · 常压",
    "goggles.chemicaladdon.pressure_gauge_threshold": "报警阈值：%s kPa",
    "goggles.chemicaladdon.pressure_gauge_alarm": "报警：超压",
    "goggles.chemicaladdon.pressure_gauge_no_vessel": "未连接反应釜",
    # U17 instrument trio + M08 crystalliser + test papers
    "goggles.chemicaladdon.ph": "pH：%s",
    "goggles.chemicaladdon.ph_gauge_threshold": "阈值：pH %s（%s报警）",
    "goggles.chemicaladdon.ph_gauge_below": "跌破",
    "goggles.chemicaladdon.ph_gauge_above": "升破",
    "goggles.chemicaladdon.ph_gauge_no_vessel": "未连接反应釜",
    "goggles.chemicaladdon.ph_gauge_endpoint": "报警：终点到达",
    "goggles.chemicaladdon.baume": "波美度：%s°Bé",
    "goggles.chemicaladdon.baume_gauge_threshold": "设定点：%s°Bé",
    "goggles.chemicaladdon.baume_gauge_no_vessel": "未连接反应釜",
    "goggles.chemicaladdon.baume_gauge_endpoint": "报警：已达设定浓度",
    "goggles.chemicaladdon.turbidity": "浊度：%s",
    "goggles.chemicaladdon.turbidity_bin_0": "清",
    "goggles.chemicaladdon.turbidity_bin_1": "微浑",
    "goggles.chemicaladdon.turbidity_bin_2": "浑",
    "goggles.chemicaladdon.turbidity_bin_3": "浆",
    "goggles.chemicaladdon.turbidity_gauge_threshold": "报警阈值：%s",
    "goggles.chemicaladdon.turbidity_gauge_no_vessel": "未连接反应釜",
    "goggles.chemicaladdon.turbidity_gauge_alarm": "报警：初浑",
    # S11 liquid-level gauge
    "goggles.chemicaladdon.liquid_level": "液位：%s%%",
    "goggles.chemicaladdon.liquid_level_gauge_threshold": "报警阈值：%s%%",
    "goggles.chemicaladdon.liquid_level_gauge_no_vessel": "未连接反应釜",
    "goggles.chemicaladdon.liquid_level_gauge_alarm": "报警：高液位",
    "paper.chemicaladdon.target_positive": "%s：检出",
    "paper.chemicaladdon.target_negative": "%s：未检出",
    "paper.chemicaladdon.target.hypochlorite": "有效氯",
    "paper.chemicaladdon.target.ammonium": "铵离子",
    "paper.chemicaladdon.target.hardness": "钙镁硬度",
    "goggles.chemicaladdon.metering_inlet": "计量投料口",
    "goggles.chemicaladdon.metering_inlet.progress": "本批：%s/%s mB（余 %s mB）",
    "metering_inlet.chemicaladdon.dose": "投料量",
    "metering_inlet.chemicaladdon.status.unbound": "未绑定反应釜",
    "metering_inlet.chemicaladdon.status.misplaced": "位置或朝向错误（需侧壁、朝内）",
    "metering_inlet.chemicaladdon.status.non_liquid": "仅接受液体流体（气体走分布器）",
    "metering_inlet.chemicaladdon.status.done": "本批已达投料量",
    "metering_inlet.chemicaladdon.status.no_capacity": "反应釜无容量",
    "metering_inlet.chemicaladdon.status.metering": "计量投料中",
    "metering_inlet.chemicaladdon.status.ready": "待投料（空手右键重置批次）",
    "paper.chemicaladdon.litmus_red": "石蕊试纸：变红（酸性）",
    "paper.chemicaladdon.litmus_blue": "石蕊试纸：变蓝（碱性）",
    "paper.chemicaladdon.litmus_purple": "石蕊试纸：紫色（中性）",
    "paper.chemicaladdon.phenolphthalein_pink": "酚酞试纸：粉红（pH ≥ 8，碱性）",
    "paper.chemicaladdon.phenolphthalein_clear": "酚酞试纸：无色（非碱性）",
    "paper.chemicaladdon.wide_ph": "广泛pH试纸：pH ≈ %s",
    "paper.chemicaladdon.agno3_positive": "硝酸银试纸：白色浑浊——检出氯离子",
    "paper.chemicaladdon.agno3_negative": "硝酸银试纸：无变化——未检出氯离子",
    "paper.chemicaladdon.bacl2_positive": "氯化钡试纸：白色沉淀——检出硫酸根",
    "paper.chemicaladdon.bacl2_negative": "氯化钡试纸：无变化——未检出硫酸根",
    "paper.chemicaladdon.hint": "%s：对反应釜控制器或壁砖右键蘸取",
    "goggles.chemicaladdon.saturation": "饱和态：",
    "thermometer.chemicaladdon.threshold": "报警阈值",
    "pressure_gauge.chemicaladdon.threshold": "报警阈值",
    "ph_gauge.chemicaladdon.threshold": "报警阈值",
    "baume_gauge.chemicaladdon.threshold": "设定点",
    "turbidity_gauge.chemicaladdon.threshold": "报警阈值",
    "liquid_level_gauge.chemicaladdon.threshold": "报警阈值",
    "status.chemicaladdon.underheated": "欠烧（温度不足）",
    "status.chemicaladdon.calcining": "煅烧中",
    "status.chemicaladdon.overheated": "过热警告",
    "goggles.chemicaladdon.energy": "储能：%s / %s FE",
    "status.chemicaladdon.cell_idle": "待料",
    "status.chemicaladdon.cell_no_recipe": "无匹配电解配方",
    "status.chemicaladdon.cell_no_power": "断电",
    "status.chemicaladdon.cell_running": "电解中",
    "status.chemicaladdon.cell_output_full": "输出已满",
    "status.chemicaladdon.not_assembled": "未成型",
    "status.chemicaladdon.reacting": "反应中",
    "status.chemicaladdon.temperature": "温度不满足",
    "status.chemicaladdon.output_full": "输出已满",
    "status.chemicaladdon.no_recipe": "无匹配配方",
    "assemble.chemicaladdon.ok": "§a反应釜结构成型！右键打开面板存取物品",
    "assemble.chemicaladdon.fail": "§c结构不完整（%s）：%s",
    "assemble.chemicaladdon.bottom_gap": "底面缺少化工砖",
    "assemble.chemicaladdon.top_gap": "顶面缺少化工砖",
    "assemble.chemicaladdon.ring_gap": "壁层缺少化工砖",
    "assemble.chemicaladdon.interior_blocked": "内部空间被占用",
    "assemble.chemicaladdon.too_short": "壁层至少需要 1 层（总高 3）",
    "assemble.chemicaladdon.partial_top": "顶面必须全封（9 块砖）或全开（0 块砖）",
    "assemble.chemicaladdon.north_side": "北侧",
    "assemble.chemicaladdon.south_side": "南侧",
    "assemble.chemicaladdon.east_side": "东侧",
    "assemble.chemicaladdon.west_side": "西侧",
    "goggles.chemicaladdon.gas_distributor": "气体分布器",
    "goggles.chemicaladdon.gas_distributor.rate": "窗口流量：%s/%s mB",
    "gas_distributor.chemicaladdon.status.unbound": "未绑定反应釜",
    "gas_distributor.chemicaladdon.status.wrong_position_or_facing": "位置或朝向错误",
    "gas_distributor.chemicaladdon.status.not_submerged": "出口未浸没（至少需要 0.25 格）",
    "gas_distributor.chemicaladdon.status.non_gas": "仅接受气体流体",
    "gas_distributor.chemicaladdon.status.no_capacity": "反应釜无容量",
    "gas_distributor.chemicaladdon.status.rate_limited": "达到 250 mB/10 tick 限流",
    "gas_distributor.chemicaladdon.status.accepting": "可接受气体",
    # wiring editor of the reactor controller
    "control.chemicaladdon.title": "反应釜控制",
    "control.chemicaladdon.status.running": "运行中",
    "control.chemicaladdon.status.stopped": "已停机，受控部件全部关闭",
    "control.chemicaladdon.status.fault": "接线图出错，受控部件全部关闭",
    "control.chemicaladdon.status.broken": "釜体不完整，等待修复",
    "control.chemicaladdon.none": "无信号",
    "control.chemicaladdon.none.tip": "仪表缺失，或上游没有接好。\n无信号的部件一律保持关闭。",
    "control.chemicaladdon.on": "开",
    "control.chemicaladdon.off": "关",
    "control.chemicaladdon.comma": "、",
    "control.chemicaladdon.seconds": "%s 秒",
    "control.chemicaladdon.now": "当前：%s",
    "control.chemicaladdon.unwired": "未接线",
    "control.chemicaladdon.missing": "缺失：%s",
    "control.chemicaladdon.missing_reading": "已拆除",
    "control.chemicaladdon.missing.tip": "这个部件已被拆走。连线还在，\n在原位置装回同种部件就恢复。",
    "control.chemicaladdon.device_stays": "釜上的部件不能删除，已断开它的连线",
    "control.chemicaladdon.start_stopped": "先按运行再启动步序",
    "control.chemicaladdon.refused": "服务器没有接受这次修改：%s",
    "control.chemicaladdon.empty": "这个釜上还没有仪表或阀口",
    "control.chemicaladdon.peek": "松开 V 回到接线图",
    "control.chemicaladdon.signal.number": "数值（圆形引脚）",
    "control.chemicaladdon.signal.bool": "开关（方形引脚）",
    "control.chemicaladdon.wire.tip": "右键断开",
    "control.chemicaladdon.reject.no_such_card": "卡片已不存在",
    "control.chemicaladdon.reject.no_such_pin": "没有可接的引脚",
    "control.chemicaladdon.reject.self": "不能接到自己",
    "control.chemicaladdon.reject.type": "类型不符：数值要先经过「比较」才能变成开关",
    "control.chemicaladdon.reject.loop": "会形成回路。需要记住状态时，中间加一张「锁存」",
    "control.chemicaladdon.reject.too_many": "卡片或连线已达上限",
    "control.chemicaladdon.reject.bad_card": "设定值无效",
    "control.chemicaladdon.reject.duplicate": "这个部件已经有卡片了",
    "control.chemicaladdon.hint.first": "从仪表右侧的引脚拖出一根线，在空白处松手；或点右上角「模板」",
    "control.chemicaladdon.hint.idle": "拖动引脚连线，按 H 看全部操作",
    "control.chemicaladdon.hint.wire": "拖到绿框引脚或卡片上松手；松在空白处可新建卡片",
    "control.chemicaladdon.hint.release": "松手接上",
    "control.chemicaladdon.hint.unplug": "松手断开这根线",
    "control.chemicaladdon.button.run": "运行",
    "control.chemicaladdon.button.run.tip": "按接线图控制部件",
    "control.chemicaladdon.button.stop": "停机",
    "control.chemicaladdon.button.stop.tip": "关闭所有受控部件，步序和计时归零",
    "control.chemicaladdon.button.undo": "撤销",
    "control.chemicaladdon.button.undo.tip": "Ctrl+Z",
    "control.chemicaladdon.button.redo": "重做",
    "control.chemicaladdon.button.redo.tip": "Ctrl+Y",
    "control.chemicaladdon.button.arrange": "整理",
    "control.chemicaladdon.button.arrange.tip": "仪表在左，逻辑居中，阀口在右（L）",
    "control.chemicaladdon.button.fit": "看到全部",
    "control.chemicaladdon.button.fit.tip": "快捷键 F",
    "control.chemicaladdon.button.templates": "模板",
    "control.chemicaladdon.button.templates.tip": "常用接法，自动接到釜上已有的部件",
    "control.chemicaladdon.button.help": "操作说明",
    "control.chemicaladdon.button.help.tip": "快捷键 H",
    "control.chemicaladdon.button.close": "关闭",
    "control.chemicaladdon.button.close.tip": "改动已即时生效",
    "control.chemicaladdon.template.thermostat": "到温度打开出口",
    "control.chemicaladdon.template.decant": "浓度够且清液就放液",
    "control.chemicaladdon.template.batch": "一批：投料、搅拌、排空",
    "control.chemicaladdon.template.overflow": "液位过高停进料",
    "control.chemicaladdon.template.done": "模板已接好，按需要改数值",
    "control.chemicaladdon.template.missing": "釜上没有空闲的%s，这部分没有接线",
    "control.chemicaladdon.menu.rename": "改名",
    "control.chemicaladdon.menu.duplicate": "复制一份",
    "control.chemicaladdon.menu.unwire": "断开全部连线",
    "control.chemicaladdon.menu.delete": "删除",
    "control.chemicaladdon.card.thermometer": "温度计",
    "control.chemicaladdon.card.pressure": "压力表",
    "control.chemicaladdon.card.ph": "pH 计",
    "control.chemicaladdon.card.baume": "波美计",
    "control.chemicaladdon.card.level": "液位计",
    "control.chemicaladdon.card.turbidity": "浊度计",
    "control.chemicaladdon.card.catalyst": "催化托盘",
    "control.chemicaladdon.card.port": "管口",
    "control.chemicaladdon.card.decant_port": "分液口",
    "control.chemicaladdon.card.hose": "分液软管",
    "control.chemicaladdon.card.gas": "气体分布器",
    "control.chemicaladdon.card.inlet": "计量投料口",
    "control.chemicaladdon.card.stirrer": "搅拌头",
    "control.chemicaladdon.card.burner": "底部燃烧器",
    "control.chemicaladdon.card.port.tip": "接了管道的壳板。不接线时一直开着。",
    "control.chemicaladdon.card.decant_port.tip": "放出最下层清液。不接线时一直开着。",
    "control.chemicaladdon.card.hose.tip": "从液面抽取或注入。不接线时一直开着。",
    "control.chemicaladdon.card.gas.tip": "不接线时一直开着。",
    "control.chemicaladdon.card.inlet.tip": "投料量在世界里用滚轮设置。",
    "control.chemicaladdon.card.stirrer.tip": "关闭时叶轮停转，外面的轴照常转。",
    "control.chemicaladdon.card.burner.tip": "关闭时釜底不再受热，火焰不会熄灭。",
    "control.chemicaladdon.card.compare": "比较",
    "control.chemicaladdon.card.compare.tip": "把读数变成开关。两个数值之间\n保持原样，避免反复开关。",
    "control.chemicaladdon.card.and": "与",
    "control.chemicaladdon.card.and.tip": "所有输入都开才开",
    "control.chemicaladdon.card.or": "或",
    "control.chemicaladdon.card.or.tip": "任一输入开就开",
    "control.chemicaladdon.card.not": "非",
    "control.chemicaladdon.card.not.tip": "开变关，关变开",
    "control.chemicaladdon.card.latch": "锁存",
    "control.chemicaladdon.card.latch.tip": "「置位」来过一次就一直开，\n直到「复位」。同时到来时复位优先。",
    "control.chemicaladdon.card.timer": "延时",
    "control.chemicaladdon.card.timer.tip": "晚一点开、晚一点关，或只开一段时间",
    "control.chemicaladdon.card.sequence": "步序",
    "control.chemicaladdon.card.sequence.tip": "一步接一步。每步接了「完成」就等信号，\n没接就按秒数走。",
    "control.chemicaladdon.card.switch": "开关",
    "control.chemicaladdon.card.switch.tip": "在这里手动拨动",
    "control.chemicaladdon.card.redstone_in": "红石输入",
    "control.chemicaladdon.card.redstone_in.tip": "控制器正面的红石信号，\n或装在同一面壁上的拉杆、按钮",
    "control.chemicaladdon.card.redstone_out": "红石输出",
    "control.chemicaladdon.card.redstone_out.tip": "从控制器正面输出。使用后正面不再读取输入。",
    "control.chemicaladdon.pin.temperature": "温度",
    "control.chemicaladdon.pin.pressure": "压力",
    "control.chemicaladdon.pin.ph": "酸碱度",
    "control.chemicaladdon.pin.baume": "波美度",
    "control.chemicaladdon.pin.level": "液位",
    "control.chemicaladdon.pin.turbidity": "浊度",
    "control.chemicaladdon.pin.clear": "清澈",
    "control.chemicaladdon.pin.loaded": "有催化剂",
    "control.chemicaladdon.pin.open": "打开",
    "control.chemicaladdon.pin.clear_dose": "清零",
    "control.chemicaladdon.pin.clear_dose.tip": "由关变开时，重新开始计一批投料",
    "control.chemicaladdon.pin.dosed": "已加够",
    "control.chemicaladdon.pin.run": "转动",
    "control.chemicaladdon.pin.heat": "加热",
    "control.chemicaladdon.pin.value": "读数",
    "control.chemicaladdon.pin.result": "结果",
    "control.chemicaladdon.pin.in": "输入",
    "control.chemicaladdon.pin.set": "置位",
    "control.chemicaladdon.pin.reset": "复位",
    "control.chemicaladdon.pin.start": "启动",
    "control.chemicaladdon.pin.start.tip": "由关变开时开始一批，也可以点按钮",
    "control.chemicaladdon.pin.next": "完成",
    "control.chemicaladdon.pin.next.tip": "接上信号：信号打开时进入下一步。\n不接：到秒数进入下一步。",
    "control.chemicaladdon.pin.step": "步骤",
    "control.chemicaladdon.pin.powered": "有信号",
    "control.chemicaladdon.pin.strength": "强度",
    "control.chemicaladdon.pin.emit": "输出",
    "control.chemicaladdon.step_n": "第%s步",
    "control.chemicaladdon.steps": "步数",
    "control.chemicaladdon.timer.0": "延迟接通",
    "control.chemicaladdon.timer.1": "延迟断开",
    "control.chemicaladdon.timer.2": "单脉冲",
    "control.chemicaladdon.sequence.start": "▶ 开始",
    "control.chemicaladdon.sequence.busy": "第%s步",
    "control.chemicaladdon.sequence.paused": "暂停",
    "control.chemicaladdon.sequence.loop": "循环",
    "control.chemicaladdon.sequence.once": "单次",
    "control.chemicaladdon.sequence.signal": "等信号",
    "control.chemicaladdon.state.free": "不受控",
    "control.chemicaladdon.state.valve.on": "已打开",
    "control.chemicaladdon.state.valve.off": "已关闭",
    "control.chemicaladdon.state.run.on": "运行",
    "control.chemicaladdon.state.run.off": "停止",
    "control.chemicaladdon.param.mode": "比较方向",
    "control.chemicaladdon.param.mode.tip": "点击切换：≥ 高于时开，≤ 低于时开",
    "control.chemicaladdon.param.on": "打开的数值",
    "control.chemicaladdon.param.off": "关闭的数值",
    "control.chemicaladdon.param.timer_mode": "计时方式",
    "control.chemicaladdon.param.timer_mode.tip": "延迟接通：输入开满时间才开\n延迟断开：输入关后再开一段时间\n单脉冲：输入打开时只开一段时间",
    "control.chemicaladdon.param.seconds": "时间",
    "control.chemicaladdon.param.steps": "步数",
    "control.chemicaladdon.param.loop": "做完之后",
    "control.chemicaladdon.param.loop.tip": "单次：停下等下一次启动\n循环：从第1步重来",
    "control.chemicaladdon.param.switch": "手动开关",
    "control.chemicaladdon.param.trigger": "开始一批",
    "control.chemicaladdon.param.trigger.tip": "只在待机时有效",
    "control.chemicaladdon.param.number": "滚轮调节，Shift 加快，点击输入",
    "control.chemicaladdon.place.front": "正面 %s层%s列",
    "control.chemicaladdon.place.back": "背面 %s层%s列",
    "control.chemicaladdon.place.left": "左侧 %s层%s列",
    "control.chemicaladdon.place.right": "右侧 %s层%s列",
    "control.chemicaladdon.place.roof": "顶部 %s排%s列",
    "control.chemicaladdon.place.floor": "底部 %s排%s列",
    "control.chemicaladdon.place.above": "釜口上方",
    "control.chemicaladdon.place.below": "釜底下方",
    "control.chemicaladdon.help.wire.key": "拖动引脚",
    "control.chemicaladdon.help.wire": "连线，绿框是能接的引脚",
    "control.chemicaladdon.help.drop.key": "线松在空白处",
    "control.chemicaladdon.help.drop": "新建一张能接上的卡片",
    "control.chemicaladdon.help.unplug.key": "右键线或引脚",
    "control.chemicaladdon.help.unplug": "断开；拖走输入端也可以",
    "control.chemicaladdon.help.move.key": "拖动卡片 / 空白",
    "control.chemicaladdon.help.move": "移动卡片 / 平移画面",
    "control.chemicaladdon.help.box.key": "Shift+拖动",
    "control.chemicaladdon.help.box": "框选；Ctrl+A 全选",
    "control.chemicaladdon.help.zoom.key": "滚轮",
    "control.chemicaladdon.help.zoom": "缩放",
    "control.chemicaladdon.help.value.key": "数值上滚轮 / 点击",
    "control.chemicaladdon.help.value": "调节 / 直接输入",
    "control.chemicaladdon.help.rename.key": "双击标题、F2",
    "control.chemicaladdon.help.rename": "改名",
    "control.chemicaladdon.help.delete.key": "Delete",
    "control.chemicaladdon.help.delete": "删除所选；右键卡片有菜单",
    "control.chemicaladdon.help.undo.key": "Ctrl+Z / Ctrl+Y",
    "control.chemicaladdon.help.undo": "撤销 / 重做",
    "control.chemicaladdon.help.copy.key": "Ctrl+D",
    "control.chemicaladdon.help.copy": "复制所选逻辑卡",
    "control.chemicaladdon.help.view.key": "F / L",
    "control.chemicaladdon.help.view": "看到全部 / 整理",
    "control.chemicaladdon.help.peek.key": "按住 V",
    "control.chemicaladdon.help.peek": "看世界里描边的部件",
    "control.chemicaladdon.help.clipboard.key": "剪贴板",
    "control.chemicaladdon.help.clipboard": "右键控制器复制，左键另一台粘贴",
    "goggles.chemicaladdon.control.running": "接线图运行中（%s/%s 个部件打开）",
    "goggles.chemicaladdon.control.stopped": "接线图已停机，受控部件全部关闭",
    "goggles.chemicaladdon.control.fault": "接线图出错，受控部件全部关闭",
    "goggles.chemicaladdon.control.heat.off": "加热已由控制器停止",
    "goggles.chemicaladdon.control.valve.on": "由控制器打开",
    "goggles.chemicaladdon.control.valve.off": "由控制器关闭",
    "goggles.chemicaladdon.control.stirrer.on": "由控制器启动搅拌",
    "goggles.chemicaladdon.control.stirrer.off": "由控制器停止搅拌",
    "gas_distributor.chemicaladdon.status.closed": "控制器已关闭",
    "metering_inlet.chemicaladdon.status.closed": "控制器已关闭",
    "goggles.chemicaladdon.catalyst_tray": "催化托盘",
    "goggles.chemicaladdon.catalyst_tray.charge": "催化剂：%s ×%s（剩余 %s 批）",
    "goggles.chemicaladdon.catalyst_tray.empty": "催化剂槽空",
    "catalyst_tray.chemicaladdon.status.unbound": "未绑定反应釜",
    "catalyst_tray.chemicaladdon.status.wrong_position_or_facing": "位置或朝向错误（需侧壁、朝内）",
    "catalyst_tray.chemicaladdon.status.empty": "未装催化剂",
    "catalyst_tray.chemicaladdon.status.active": "催化床工作中",
}

EXTRA_LANG_EN = {
    "itemGroup.chemicaladdon": "Chemical Addon",
    "itemGroup.chemicaladdon.equipment": "Chemical Equipment",
    "itemGroup.chemicaladdon.substances": "Chemical Substances",
    # Create-style short Hold-Shift summaries for equipment & lab tools
    "block.chemicaladdon.reactor_controller.tooltip.summary": "Core of a multiblock _reactor_ for liquid and gas-liquid reactions.",
    "block.chemicaladdon.settling_basin.tooltip.summary": "Core of an open _settling pond_; evaporates by sun and releases by Baumé.",
    "block.chemicaladdon.furnace_controller.tooltip.summary": "Core of a multiblock _calcining furnace_ for roasting and coking.",
    "block.chemicaladdon.tower_controller.tooltip.summary": "Core of a staged _absorption tower_ built with trays and jackets.",
    "block.chemicaladdon.vessel_steel.tooltip.summary": "_Vessel casing_ resistant to alkali, ammonia and 600°C; weak to acid.",
    "block.chemicaladdon.tower_jacket.tooltip.summary": "Cooling jacket casing for staged absorption towers.",
    "block.chemicaladdon.tower_tray.tooltip.summary": "Divides a tower interior into separate reaction stages.",
    "block.chemicaladdon.chemical_glass.tooltip.summary": "Connected clear _vessel wall_ for watching levels and solids.",
    "block.chemicaladdon.stirring_head.tooltip.summary": "Roof mount driven from above; speeds mixing and gas absorption.",
    "block.chemicaladdon.gas_distributor.tooltip.summary": "One-way wall _gas inlet_; outlet must be submerged.",
    "block.chemicaladdon.metering_inlet.tooltip.summary": "Wall _batch inlet_; scroll to set the liquid dose.",
    "block.chemicaladdon.decant_port.tooltip.summary": "One-way wall drain for the densest bottom phase.",
    "block.chemicaladdon.catalyst_tray.tooltip.summary": "Holds a _catalyst_ inside a vessel wall to accelerate reactions.",
    "block.chemicaladdon.filter_press.tooltip.summary": "Front drive head for a screw _filter press_; takes rotational power.",
    "block.chemicaladdon.filter_press_frame.tooltip.summary": "Three-layer wooden structural frame of a filter press.",
    "block.chemicaladdon.filter_press_screen.tooltip.summary": "Central filter screen plane (1×1, 3×3 or 5×5).",
    "block.chemicaladdon.filter_press_manifold.tooltip.summary": "Rear manifold connecting slurry, wash water and filtrate pipes.",
    "block.chemicaladdon.jaw_crusher.tooltip.summary": "3×3×2 _primary crusher_; main product only, driven at the flywheel.",
    "block.chemicaladdon.rod_mill.tooltip.summary": "Breaks rock into lumps and by-products; _ring-gear_ driven.",
    "block.chemicaladdon.ball_mill.tooltip.summary": "Grinds lumps down to _grains_; ring-gear driven.",
    "block.chemicaladdon.vibrating_screen.tooltip.summary": "2–6 sections in a row; separates _grains_ or a filtered item.",
    "block.chemicaladdon.bucket_elevator.tooltip.summary": "Stack 2–32 sections to lift items vertically and throw them out.",
    "block.chemicaladdon.rotary_kiln.tooltip.summary": "3–9 rotating tube sections; place burners below to calcine.",
    "block.chemicaladdon.hearth_roaster.tooltip.summary": "Vertical _roaster_ that burns pyrite or sulfur to SO₂.",
    "block.chemicaladdon.drum_filter.tooltip.summary": "Filters and washes _slurries_ continuously into front-drop grains.",
    "block.chemicaladdon.drum_flaker.tooltip.summary": "Dries caustic liquor on a heated drum into _grains_.",
    "block.chemicaladdon.electrolyzer.tooltip.summary": "Uses _FE_ to split brine into hydrogen, chlorine and caustic liquor.",
    "block.chemicaladdon.sprayer.tooltip.summary": "Hangs over a belt to spray _bleach_ or _hydrochloric acid_.",
    "block.chemicaladdon.acid_synthesizer.tooltip.summary": "Burns hydrogen and chlorine with water into _hydrochloric acid_.",
    "block.chemicaladdon.hydrogen_burner.tooltip.summary": "Burns _hydrogen_ for superheated heat, like a Blaze Burner.",
    "block.chemicaladdon.seawater_intake.tooltip.summary": "Place in ocean or beach touching water to pump _seawater_.",
    "block.chemicaladdon.salt_rake.tooltip.summary": "Hangs under a moving beam to push pond salt over the wall.",
    "block.chemicaladdon.thermometer_panel.tooltip.summary": "Reads vessel _temperature_; emits redstone past the threshold.",
    "block.chemicaladdon.pressure_gauge_panel.tooltip.summary": "Reads vessel _pressure_; emits redstone past the threshold.",
    "block.chemicaladdon.liquid_level_gauge_panel.tooltip.summary": "Reads liquid _fill level_; emits redstone above the threshold.",
    "block.chemicaladdon.ph_gauge_panel.tooltip.summary": "Reads solution _pH_; emits redstone at the endpoint.",
    "block.chemicaladdon.baume_gauge_panel.tooltip.summary": "Reads _Baumé density_; sets pond batch release strength.",
    "block.chemicaladdon.turbidity_gauge_panel.tooltip.summary": "Reads _turbidity_; emits redstone when solids cloud up.",
    "item.chemicaladdon.fluid_vial.tooltip.summary": "1000 mB sample flask that keeps _temperature_ and full _composition_.",
    # NOTE: no "item.chemicaladdon.mixed_residue" here — the registrate .lang()
    # call on the item already emits the en_us key; a duplicate crashes datagen.
    # The zh name lives in EXTRA_LANG_ZH (zh_cn.json is fully py-generated).
    "goggles.chemicaladdon.temperature": "Temperature: %s°C",
    "goggles.chemicaladdon.shell": "Shell: %s",
    "goggles.chemicaladdon.shell.rating": "Rated %s°C",
    "goggles.chemicaladdon.shell.weak": "Vulnerable to: %s",
    "goggles.chemicaladdon.shell.overheated": "Above shell rating %s°C!",
    "goggles.chemicaladdon.boiling": "Boiling: surplus heat is evaporating water",
    "goggles.chemicaladdon.basin_sun.sunny": "Evaporating in the sun: %s mB/min",
    "goggles.chemicaladdon.basin_sun.night": "Night: no evaporation",
    "goggles.chemicaladdon.basin_sun.rain": "Raining: no evaporation",
    "goggles.chemicaladdon.basin_sun.covered": "Surface covered: no sunlight",
    "goggles.chemicaladdon.basin_sun.dry": "No solution to evaporate",
    "goggles.chemicaladdon.tower_stage": "Stage %s: %s/%s mB, %s°C, pH %s",
    "goggles.chemicaladdon.tower_flooding": "Flooding: more gas than the trays can pass; widen the tower or cut the gas feed",
    "item.chemicaladdon.bleaching_powder.tooltip": "Use on dyed wool, carpet, beds, concrete, terracotta, glass or candles to strip the dye",
    "goggles.chemicaladdon.basin_scoop_empty": "Not enough settled solid on the floor to shovel out",
    "jei.chemicaladdon.info.sea_salt": "Sea salt: put a Baumé gauge on the wall of two ponds. Set the first to 24°Bé and feed it seawater: gypsum drops out from about 8°Bé and stays behind, and at 24°Bé a batch of clear brine separates, which a pump draws from the side into the second pond. Set that one to 34°Bé: rock salt grows above 26°Bé, and at about 34°Bé use a shovel on the controller. Past 36°Bé magnesium and potassium salts mix in and you only get residue.",
    "jei.chemicaladdon.info.salt_pond": "Pond: a floor and at least one ring of walls made of copper blocks or bricks (3×3 to 15×15, 1 to 4 deep), with the controller in a wall; right-click it to form. The surface needs open sky. It evaporates on clear days, faster with more surface and in hotter biomes, and takes feed at the sides at any time. With a Baumé gauge on the wall it releases clear liquor in batches at the set strength; without one, whatever has settled clear can be drawn. Sludge leaves at the bottom.",
    "jei.chemicaladdon.info.salt_rake": "Hang it under the beam of a moving contraption such as a piston. It pushes the salt on a pond floor ahead of it and throws it over the wall, where a belt can catch it. It only works while moving the way it faces. Wash raw sea salt with a fan, crush it into rock salt grains, and compact 16 grains into 1 rock salt.",
    "goggles.chemicaladdon.electrolyzer.conversion": "Salt converted: %s%%, liquor is let out at %s%%",
    "goggles.chemicaladdon.electrolyzer.liquor": "Liquor ready at the bottom: %s mB",
    "goggles.chemicaladdon.drum_filter.empty": "No slurry in the trough",
    "goggles.chemicaladdon.drum_filter.no_rotation": "The drum is not turning",
    "goggles.chemicaladdon.drum_filter.no_wash": "No wash water: pipe water in at the back",
    "goggles.chemicaladdon.drum_filter.filtrate_full": "The filtrate is waiting: pump it off at the back",
    "goggles.chemicaladdon.drum_filter.blocked": "The outlet is piling up: carry the product off on a belt",
    "goggles.chemicaladdon.drum_filter.running": "Filtering",
    "goggles.chemicaladdon.drum_filter.slurry": "Slurry: %s / %s mB",
    "goggles.chemicaladdon.drum_filter.wash": "Wash water: %s / %s mB",
    "goggles.chemicaladdon.drum_filter.filtrate": "Filtrate waiting: %s mB",
    "jei.chemicaladdon.info.drum_filter": "Takes the crystals out of a slurry without a pause, washes them and drops them as grains along its whole front; a belt running across catches them. A shaft runs across the back. Pipes connect anywhere at the back: pump slurry and water in, and the filtrate off with another pump. A mole of crystals takes 100 mB of wash water, which leaves with the filtrate.",
    "jei.chemicaladdon.info.sulfuric_acid": "Sulfuric acid by the contact process. 1. Burn pyrite or sulfur in the hearth roaster and pump the sulfur dioxide off. 2. Pump it into a calcining furnace with a catalyst tray in its wall, loaded with vanadium pentoxide and hotter than 450 °C; only sulfur trioxide comes out again. 3. Pass the trioxide into water through a gas distributor in a kettle: this makes sulfuric acid and a lot of heat. Vanadium pentoxide turns up now and then when basalt is crushed.",
    "jei.chemicaladdon.info.soda": "Soda ash by the Solvay process. 1. Pass ammonia into brine through a gas distributor. 2. Trickle it in at the top of the carbonating tower and feed carbon dioxide at the foot; poured in too fast it will not carbonate. 3. Pump the slurry from the foot into the rotary drum filter; the bicarbonate grains go to the rotary kiln, which gives soda ash and carbon dioxide for the tower. 4. Heat the filtrate with slaked lime to about 95 °C in a sealed, stirred kettle: the ammonia comes off and goes back to step 1, much faster with a few submerged gas distributors in the wall. The calcium chloride left over thaws snow in the sprayer. The first ammonia comes from bones or rotten flesh.",
    "jei.chemicaladdon.info.kettle_pipes": "On a sealed kettle with gas in it, a pipe above the liquid surface draws only gas, one below it draws liquid; the lowest ring can always empty the kettle.",
    "goggles.chemicaladdon.hearth_roaster.no_rotation": "The arms are not turning",
    "goggles.chemicaladdon.hearth_roaster.empty": "Nothing in it: drop pyrite or sulfur in at the top",
    "goggles.chemicaladdon.hearth_roaster.cold": "Not alight: put a burner right below it",
    "goggles.chemicaladdon.hearth_roaster.gas_full": "The gas is not drawn off: pipe it away at the top storey",
    "goggles.chemicaladdon.hearth_roaster.blocked": "The outlet is piling up: carry the product off on a belt",
    "goggles.chemicaladdon.hearth_roaster.raw": "Too fast: ore drops out before it has burnt",
    "goggles.chemicaladdon.hearth_roaster.running": "Roasting",
    "goggles.chemicaladdon.hearth_roaster.heat": "%s °C inside",
    "jei.chemicaladdon.info.hearth_roaster": "Roasts pyrite and sulfur to sulfur dioxide; pyrite leaves crushed iron as well. It is four blocks high; a shaft comes in at the middle of the top and the arms rake the ore down from hearth to hearth. A burner right below lights it; once alight the ore keeps it going and the burner may go. Pipe the gas off at the sides of the top storey, or it stops. 16 to 24 RPM suits it; faster, and raw ore drops out.",
    "goggles.chemicaladdon.jaw_crusher.no_rotation": "The flywheels are not turning",
    "goggles.chemicaladdon.jaw_crusher.empty": "Nothing in it: drop whole rock or ore in at the top",
    "goggles.chemicaladdon.jaw_crusher.blocked": "The outlet is piling up: carry the product off on a belt",
    "goggles.chemicaladdon.jaw_crusher.running": "Crushing",
    "goggles.chemicaladdon.bucket_elevator.too_short": "Too short: stack at least two sections",
    "goggles.chemicaladdon.bucket_elevator.no_rotation": "The buckets are not moving",
    "goggles.chemicaladdon.bucket_elevator.blocked": "The outlet at the top is blocked",
    "goggles.chemicaladdon.bucket_elevator.running": "Lifting",
    "goggles.chemicaladdon.vibrating_screen.too_short": "Too short: needs at least two sections in a row",
    "goggles.chemicaladdon.vibrating_screen.no_rotation": "The deck is not shaking",
    "goggles.chemicaladdon.vibrating_screen.blocked": "The product is piling up: carry it off on belts",
    "goggles.chemicaladdon.vibrating_screen.running": "Screening",
    "goggles.chemicaladdon.vibrating_screen.grains": "Falls through: grains",
    "goggles.chemicaladdon.vibrating_screen.filter": "Falls through: %s",
    "jei.chemicaladdon.info.jaw_crusher": "Bites whole rock and ore to pieces. It gives the main product only; for by-products use a rod mill or crushing wheels. A shaft runs across the back and connects at the hub of either flywheel. Feed it at the top; the product falls out low at the front, carry it off on a belt.",
    "jei.chemicaladdon.info.bucket_elevator": "Lifts items straight up. Stack two to thirty-two sections and connect a shaft at the side of the bottom or the top one. The bottom takes items from belts, funnels and the ground beside it; the top throws them out at the front. The faster it turns, the more it carries.",
    "jei.chemicaladdon.info.vibrating_screen": "Two to six sections in a row facing the same way, with a shaft at the side of the first or the last. Items landing on the first section hop along the deck: grains fall through and the rest drops off the front. Put a filter on the back of the first section to let that item through instead. Carry both off on belts, below and in front.",
    "subtitles.chemicaladdon.ball_mill": "Steel balls clatter",
    "subtitles.chemicaladdon.rod_mill": "Steel rods clang",
    "subtitles.chemicaladdon.jaw_crusher_crunch": "Jaw crusher crunches stone",
    "subtitles.chemicaladdon.jaw_crusher_thump": "Jaw crusher thumps",
    "subtitles.chemicaladdon.jaw_crusher_hum": "Jaw crusher hums",
    "subtitles.chemicaladdon.rotary_kiln_rumble": "Rotary kiln rumbles",
    "subtitles.chemicaladdon.rotary_kiln_tumble": "Stones tumble in kiln",
    "subtitles.chemicaladdon.rotary_kiln_fire": "Rotary kiln fire roars",
    "subtitles.chemicaladdon.bucket_elevator_chain": "Bucket elevator chain runs",
    "subtitles.chemicaladdon.bucket_elevator_dump": "Bucket empties into chute",
    "subtitles.chemicaladdon.vibrating_screen_shake": "Vibrating screen shakes",
    "subtitles.chemicaladdon.vibrating_screen_grains": "Grains rattle on screen",
    "subtitles.chemicaladdon.drum_filter_rumble": "Drum filter rumbles",
    "subtitles.chemicaladdon.drum_filter_flow": "Filter draws and trickles",
    "subtitles.chemicaladdon.drum_filter_scrape": "Filter cake scrapes off",
    "subtitles.chemicaladdon.hearth_roaster_fire": "Roaster fire murmurs inside",
    "subtitles.chemicaladdon.hearth_roaster_scrape": "Rabble arms rake ore",
    "subtitles.chemicaladdon.hearth_roaster_grate": "Roaster shaft creaks",
    "goggles.chemicaladdon.drum_mill.no_rotation": "The drum is not turning",
    "goggles.chemicaladdon.drum_mill.empty_ball": "Nothing in it: feed lumps at the back to grind them to grains",
    "goggles.chemicaladdon.drum_mill.empty_rod": "Nothing in it: feed rock at the back to break it to lumps",
    "goggles.chemicaladdon.drum_mill.blocked": "The mouth is piling up: carry the product off on a belt",
    "goggles.chemicaladdon.drum_mill.running": "Grinding",
    "jei.chemicaladdon.info.rotary_kiln": "Three to nine sections in a row, driven by a cogwheel of the same axis beside any of them; the tube turns at a third of its speed. Limestone goes in on top of the back end and tumbles out at the front. Put burners two blocks below the axis: five ordinary flames or three superheated ones reach 900 °C. About 16 RPM suits it: a faster turn carries more, but what has not had enough heat comes out raw. Pipe the kiln gas off at the back end, or it escapes. Bones and rotten flesh give off ammonia at 450 °C already.",
    "jei.chemicaladdon.info.ball_mill": "Grinds lumps to grains. A cogwheel of the same axis beside the ring gear at the back drives it. Feed it at the back; the product falls out at the front, carry it off on a belt.",
    "jei.chemicaladdon.info.rod_mill": "Breaks limestone, calcite, dripstone, coal and the like to lumps and by-products. A cogwheel of the same axis beside the ring gear at the back drives it. Feed it at the back; the product falls out at the front, carry it off on a belt.",
    "goggles.chemicaladdon.rotary_kiln.too_short": "Too short: needs at least three sections in a row",
    "goggles.chemicaladdon.rotary_kiln.no_rotation": "The tube is not turning",
    "goggles.chemicaladdon.rotary_kiln.empty": "Nothing in it: feed the high end",
    "goggles.chemicaladdon.rotary_kiln.cold": "Not hot enough: put more burners below, or superheat them",
    "goggles.chemicaladdon.rotary_kiln.blocked": "The mouth is piling up: carry the product off on a belt",
    "goggles.chemicaladdon.rotary_kiln.raw": "Some of it comes out raw: turn slower or heat more sections",
    "goggles.chemicaladdon.rotary_kiln.running": "Calcining",
    "goggles.chemicaladdon.rotary_kiln.heat": "%s °C, %s of %s sections heated",
    "goggles.chemicaladdon.rotary_kiln.gas": "Kiln gas %s / %s mB",
    "goggles.chemicaladdon.drum_flaker.empty": "No liquor: pump it in at the back",
    "goggles.chemicaladdon.drum_flaker.no_rotation": "The drum is not turning",
    "goggles.chemicaladdon.drum_flaker.no_heat": "Needs a lit Blaze Burner or hydrogen burner below",
    "goggles.chemicaladdon.drum_flaker.impure": "Over 2% impurities, the film will not come off: make the brine from washed salt",
    "goggles.chemicaladdon.drum_flaker.not_caustic": "Hardly any caustic soda in it: electrolyse it first",
    "goggles.chemicaladdon.drum_flaker.blocked": "Flakes are piling up in front: carry them off on a belt",
    "goggles.chemicaladdon.drum_flaker.running": "Peeling flakes",
    "jei.chemicaladdon.info.electrolyzer": "Give it brine and FE (Create alone makes no FE, so another mod must supply it). Hydrogen leaves at the top, chlorine at the sides, and once 60% of the salt is converted a batch of caustic liquor, still carrying the unused salt, at the bottom. Right-click with iron sheets to add electrode plates, up to 8.",
    "jei.chemicaladdon.info.drum_flaker": "The drum turns in caustic liquor, the film dries and a blade peels it off at the front as caustic soda grains, along with grains of the salt the cell left over. Sort them with a filtered funnel and send the salt back to make brine. Liquor goes in at the back, a Blaze Burner or hydrogen burner below, shafts at both ends. Drums side by side need only one feed pipe.",
    "jei.chemicaladdon.info.caustic_soda": "Dissolve rock salt grains in water, run the brine through an electrolyzer, then dry the liquor on a drum flaker. Compact 16 grains into 1 caustic soda.",
    "goggles.chemicaladdon.sprayer.empty": "No liquor: pump bleach, acid or calcium chloride in at the top or sides",
    "goggles.chemicaladdon.sprayer.no_rotation": "The arms are not turning",
    "goggles.chemicaladdon.sprayer.weak": "The liquor is too weak to work",
    "goggles.chemicaladdon.sprayer.ready": "Ready",
    "goggles.chemicaladdon.sprayer.spraying": "Spraying",
    "goggles.chemicaladdon.sprayer.bleach": "Enough to bleach %s",
    "goggles.chemicaladdon.sprayer.acid": "Enough to pickle %s",
    "goggles.chemicaladdon.sprayer.deicer": "Enough to thaw %s blocks",
    "goggles.chemicaladdon.acid_synthesizer.no_hydrogen": "Needs hydrogen",
    "goggles.chemicaladdon.acid_synthesizer.no_chlorine": "Needs chlorine",
    "goggles.chemicaladdon.acid_synthesizer.no_water": "Needs water",
    "goggles.chemicaladdon.acid_synthesizer.full": "Full of acid: draw it off at the bottom",
    "goggles.chemicaladdon.acid_synthesizer.burning": "Hydrogen is burning in chlorine",
    "goggles.chemicaladdon.acid_synthesizer.contents": "H2 %s  Cl2 %s  water %s  acid %s mB",
    "jei.chemicaladdon.info.sprayer": "Mount it above a belt or depot with one block of space between. With bleach, dyed wool, carpet, concrete, glass and the like lose their dye as they pass; with hydrochloric acid, weathered copper turns bright again. Each item uses 0.02 mol, and spent liquor drains away. With calcium chloride (spent liquor from the ammonia still will do) it clears snow and ice within 4 blocks; no belt is needed.",
    "jei.chemicaladdon.info.acid_synthesizer": "Pipe hydrogen, chlorine and water in at the sides or top. The gases burn and are absorbed into hydrochloric acid on the spot; draw it off at the bottom. An electrolyzer gives the two gases one to one.",
    "jei.chemicaladdon.info.bleach": "Bleach: dissolve caustic soda grains in a reactor, then blow chlorine in through a gas distributor until the caustic soda is used up.",
    "jei.chemicaladdon.info.seawater_intake": "Place it in an ocean or beach biome touching a water source, then pump seawater out of it.",
    "jei.chemicaladdon.info.baume": "Attach it to the outside of a pond or vessel wall to read how concentrated the liquid is. Seawater reads about 2°Bé, gypsum drops from 8°Bé, rock salt from 26°Bé, and magnesium and potassium salts mix in past 36°Bé. On a pond the setpoint is the strength at which liquor is released. Emits redstone at its setpoint.",
    "mixture.chemicaladdon.water": "Water",
    "mixture.chemicaladdon.mixed": "Mixed Solution",
    "mixture.chemicaladdon.na_cl": "Brine",
    "mixture.chemicaladdon.k_cl": "Potassium Chloride Solution",
    "mixture.chemicaladdon.ca_cl": "Calcium Chloride Solution",
    "mixture.chemicaladdon.mg_cl": "Bittern",
    "mixture.chemicaladdon.nh4_cl": "Ammonium Chloride Solution",
    "mixture.chemicaladdon.h_cl": "Hydrochloric Acid",
    "mixture.chemicaladdon.na_so4": "Sodium Sulfate Solution",
    "mixture.chemicaladdon.mg_so4": "Magnesium Sulfate Solution",
    "mixture.chemicaladdon.cu_so4": "Copper Sulfate Solution",
    "mixture.chemicaladdon.h_so4": "Sulfuric Acid",
    "mixture.chemicaladdon.na_oh": "Caustic Soda Solution",
    "mixture.chemicaladdon.ca_oh": "Limewater",
    "mixture.chemicaladdon.na_co3": "Soda Ash Solution",
    "mixture.chemicaladdon.na_hco3": "Sodium Bicarbonate Solution",
    "mixture.chemicaladdon.bleach": "Bleach",
    "mixture.chemicaladdon.strength": "%s %s°Bé",
    "mixture.chemicaladdon.cloudy": "%s (cloudy)",
    "goggles.chemicaladdon.basin_sun.drawing": "Being pumped: not evaporating",
    "goggles.chemicaladdon.basin_sun.spent": "Mother liquor fully concentrated: draw off the magnesium-rich bittern",
    "goggles.chemicaladdon.seawater_intake.ok": "Drawing seawater",
    "goggles.chemicaladdon.electrolyzer.plates": "Electrode plates %s / %s (right-click an iron sheet to add; one more batch each)",
    "goggles.chemicaladdon.hydrogen_burner.lit": "Burning: superheated",
    "goggles.chemicaladdon.hydrogen_burner.out": "Out: pipe in hydrogen to keep it lit",
    "goggles.chemicaladdon.hydrogen_burner.fuel": "Hydrogen %s / %s mB",
    "goggles.chemicaladdon.seawater_intake.not_sea": "Not in an ocean or beach biome: no seawater here",
    "goggles.chemicaladdon.seawater_intake.not_submerged": "Must touch a seawater source block",
    "goggles.chemicaladdon.gas_escaping": "Gas escaping through the open top (seal it or stir harder to keep it)",
    "goggles.chemicaladdon.heating": "Heating: net +%s kW",
    "goggles.chemicaladdon.cooling": "Cooling: losing %s kW",
    "goggles.chemicaladdon.shell.corroding": "Shell corroding: %s casings damaged, worst %s/3 (%s)",
    "goggles.chemicaladdon.shell.corrosion": "Shell damaged: %s casings, worst %s/3 (repairable)",
    "shell.chemicaladdon.material.copper": "Copper",
    "shell.chemicaladdon.material.acid_brick": "Acid-proof brick",
    "shell.chemicaladdon.material.steel": "Steel",
    "shell.chemicaladdon.hazard.acid": "acid",
    "shell.chemicaladdon.hazard.alkali": "alkali",
    "shell.chemicaladdon.hazard.ammonia": "ammonia",
    "shell.chemicaladdon.hazard.chlorine": "chlorine",
    "goggles.chemicaladdon.heat.none": "No heat",
    "goggles.chemicaladdon.heat.heated": "Heated",
    "goggles.chemicaladdon.heat.superheated": "Superheated",
    "goggles.chemicaladdon.contents": "Contents:",
    "goggles.chemicaladdon.solution": "Solution",
    "goggles.chemicaladdon.suspended": "suspended",
    "goggles.chemicaladdon.sediment": "sediment",
    "goggles.chemicaladdon.bucket_empty": "Empty",
    "goggles.chemicaladdon.items": "Items:",
    "goggles.chemicaladdon.progress": "Progress: %s%% (%s)",
    "goggles.chemicaladdon.status": "Status:",
    "goggles.chemicaladdon.filter_press_incomplete": "Incomplete: three frame planes; 1x1 / 3x3 / 5x5 screen; front drive and rear manifold",
    "goggles.chemicaladdon.filter_press_size": "Screen: %sx%s, effective area %s",
    "goggles.chemicaladdon.filter_press_phase_idle": "Idle: waiting for slurry and output room",
    "goggles.chemicaladdon.filter_press_phase_closing": "Closing leadscrew",
    "goggles.chemicaladdon.filter_press_phase_hold_filtering": "Clamped: filtering / washing",
    "goggles.chemicaladdon.filter_press_phase_opening": "Retracting leadscrew",
    "goggles.chemicaladdon.filter_press_phase_discharging": "Discharging cake",
    "goggles.chemicaladdon.filter_press_speed": "Clamping speed: %s RPM",
    "goggles.chemicaladdon.filter_press_feed": "Slurry: %s / %s mB",
    "goggles.chemicaladdon.filter_press_wash": "Wash water: %s / %s mB",
    "goggles.chemicaladdon.filter_press_filtrate": "Filtrate: %s / %s mB",
    "goggles.chemicaladdon.filter_press_progress": "Pressing: %s%%",
    "goggles.chemicaladdon.filter_press_no_power": "Stopped: no rotational power",
    "goggles.chemicaladdon.filter_press_overstressed": "Stopped: kinetic network overstressed",
    "goggles.chemicaladdon.filter_press_no_slurry": "Waiting for slurry with suspended solids",
    "goggles.chemicaladdon.filter_press_need_solids": "Waiting for solids: %s / %s mB per cake",
    "goggles.chemicaladdon.filter_press_cake_blocked": "Stopped: remove the filter cake",
    "goggles.chemicaladdon.filter_press_filtrate_blocked": "Stopped: filtrate needs %s mB, only %s mB free",
    "goggles.chemicaladdon.basin_not_assembled": "Structure not assembled",
    "goggles.chemicaladdon.basin_volume": "Liquid: %s / %s mB",
    "goggles.chemicaladdon.basin_clarification": "Clarification: %s mB/step",
    "goggles.chemicaladdon.basin_clear_credit": "Clear withdrawal credit: %s mB",
    "goggles.chemicaladdon.basin_suspended": "Suspended solids: %s units",
    "goggles.chemicaladdon.basin_sludge": "Settled sludge: %s / %s units",
    "goggles.chemicaladdon.basin_sludge_contents": "Assay — sludge composition:",
    "goggles.chemicaladdon.basin_release_weak": "Not ready: %s / %s°Bé (set on the Baumé gauge)",
    "goggles.chemicaladdon.basin_release_settling": "Strong enough, waiting for solids to settle",
    "goggles.chemicaladdon.basin_release_none": "Clear liquor drawn off; the rest stays in the bed",
    "goggles.chemicaladdon.basin_ports": "Ports: feed and clear liquid at the sides, sludge below",
    "goggles.chemicaladdon.thermometer_threshold": "Threshold: %s°C",
    "goggles.chemicaladdon.thermometer_alarm": "ALARM",
    "goggles.chemicaladdon.thermometer_no_vessel": "Not attached to a reactor",
    "goggles.chemicaladdon.pressure": "Pressure: %s kPa",
    "goggles.chemicaladdon.pressure_ambient": "Open vessel — ambient pressure",
    "goggles.chemicaladdon.pressure_gauge_threshold": "Threshold: %s kPa",
    "goggles.chemicaladdon.pressure_gauge_alarm": "ALARM",
    "goggles.chemicaladdon.pressure_gauge_no_vessel": "Not attached to a reactor",
    # U17 instrument trio + M08 crystalliser + test papers
    "goggles.chemicaladdon.ph": "pH: %s",
    "goggles.chemicaladdon.ph_gauge_threshold": "Threshold: pH %s (alarm when reading %s)",
    "goggles.chemicaladdon.ph_gauge_below": "falls below",
    "goggles.chemicaladdon.ph_gauge_above": "rises above",
    "goggles.chemicaladdon.ph_gauge_no_vessel": "Not attached to a reactor",
    "goggles.chemicaladdon.ph_gauge_endpoint": "ALARM: endpoint reached",
    "goggles.chemicaladdon.baume": "Density: %s°Bé",
    "goggles.chemicaladdon.baume_gauge_threshold": "Setpoint: %s°Bé",
    "goggles.chemicaladdon.baume_gauge_no_vessel": "Not attached to a reactor",
    "goggles.chemicaladdon.baume_gauge_endpoint": "ALARM: setpoint density reached",
    "goggles.chemicaladdon.turbidity": "Turbidity: %s",
    "goggles.chemicaladdon.turbidity_bin_0": "clear",
    "goggles.chemicaladdon.turbidity_bin_1": "slight haze",
    "goggles.chemicaladdon.turbidity_bin_2": "turbid",
    "goggles.chemicaladdon.turbidity_bin_3": "slurry",
    "goggles.chemicaladdon.turbidity_gauge_threshold": "Threshold: %s",
    "goggles.chemicaladdon.turbidity_gauge_no_vessel": "Not attached to a reactor",
    "goggles.chemicaladdon.turbidity_gauge_alarm": "ALARM: first clouding",
    # S11 liquid-level gauge
    "goggles.chemicaladdon.liquid_level": "Level: %s%%",
    "goggles.chemicaladdon.liquid_level_gauge_threshold": "Threshold: %s%%",
    "goggles.chemicaladdon.liquid_level_gauge_no_vessel": "Not attached to a reactor",
    "goggles.chemicaladdon.liquid_level_gauge_alarm": "ALARM: high level",
    "paper.chemicaladdon.target_positive": "%s: detected",
    "paper.chemicaladdon.target_negative": "%s: not detected",
    "paper.chemicaladdon.target.hypochlorite": "effective chlorine",
    "paper.chemicaladdon.target.ammonium": "ammonium",
    "paper.chemicaladdon.target.hardness": "calcium/magnesium hardness",
    "goggles.chemicaladdon.metering_inlet": "Metering Inlet",
    "goggles.chemicaladdon.metering_inlet.progress": "Batch: %s/%s mB (%s mB left)",
    "metering_inlet.chemicaladdon.dose": "Batch Dose",
    "metering_inlet.chemicaladdon.status.unbound": "Not bound to a vessel",
    "metering_inlet.chemicaladdon.status.misplaced": "Wrong position or facing (side wall, inward)",
    "metering_inlet.chemicaladdon.status.non_liquid": "Liquids only (gases go to the distributor)",
    "metering_inlet.chemicaladdon.status.done": "Batch dose reached",
    "metering_inlet.chemicaladdon.status.no_capacity": "Vessel has no capacity",
    "metering_inlet.chemicaladdon.status.metering": "Metering batch",
    "metering_inlet.chemicaladdon.status.ready": "Ready (empty-hand click resets)",
    "paper.chemicaladdon.litmus_red": "Litmus paper: red (acidic)",
    "paper.chemicaladdon.litmus_blue": "Litmus paper: blue (alkaline)",
    "paper.chemicaladdon.litmus_purple": "Litmus paper: purple (neutral)",
    "paper.chemicaladdon.phenolphthalein_pink": "Phenolphthalein paper: pink (pH ≥ 8)",
    "paper.chemicaladdon.phenolphthalein_clear": "Phenolphthalein paper: colourless",
    "paper.chemicaladdon.wide_ph": "Wide-range pH paper: pH ≈ %s",
    "paper.chemicaladdon.agno3_positive": "AgNO₃ paper: white turbidity — chloride detected",
    "paper.chemicaladdon.agno3_negative": "AgNO₃ paper: no change — no chloride",
    "paper.chemicaladdon.bacl2_positive": "BaCl₂ paper: white precipitate — sulfate detected",
    "paper.chemicaladdon.bacl2_negative": "BaCl₂ paper: no change — no sulfate",
    "paper.chemicaladdon.hint": "%s: right-click a reactor controller or wall brick to dip",
    "goggles.chemicaladdon.saturation": "Saturation:",
    "thermometer.chemicaladdon.threshold": "Alarm Threshold",
    "pressure_gauge.chemicaladdon.threshold": "Alarm Threshold",
    "ph_gauge.chemicaladdon.threshold": "Alarm Threshold",
    "baume_gauge.chemicaladdon.threshold": "Setpoint",
    "turbidity_gauge.chemicaladdon.threshold": "Alarm Threshold",
    "liquid_level_gauge.chemicaladdon.threshold": "Alarm Threshold",
    "status.chemicaladdon.underheated": "Underheated (raw charge)",
    "status.chemicaladdon.calcining": "Calcining",
    "status.chemicaladdon.overheated": "Overheated",
    "goggles.chemicaladdon.energy": "Energy: %s / %s FE",
    "status.chemicaladdon.cell_idle": "Idle",
    "status.chemicaladdon.cell_no_recipe": "No electrolysis recipe",
    "status.chemicaladdon.cell_no_power": "No power",
    "status.chemicaladdon.cell_running": "Running",
    "status.chemicaladdon.cell_output_full": "Output full",
    "status.chemicaladdon.not_assembled": "Not assembled",
    "status.chemicaladdon.reacting": "Reacting",
    "status.chemicaladdon.temperature": "Temperature not met",
    "status.chemicaladdon.output_full": "Output full",
    "status.chemicaladdon.no_recipe": "No matching recipe",
    "assemble.chemicaladdon.ok": "§aReactor assembled! Right-click to open the panel",
    "assemble.chemicaladdon.fail": "§cStructure incomplete (%s): %s",
    "assemble.chemicaladdon.bottom_gap": "brick missing in the bottom layer",
    "assemble.chemicaladdon.top_gap": "brick missing in the top layer",
    "assemble.chemicaladdon.ring_gap": "brick missing in the wall",
    "assemble.chemicaladdon.interior_blocked": "interior is blocked",
    "assemble.chemicaladdon.too_short": "need at least 1 wall layer (height 3)",
    "goggles.chemicaladdon.gas_distributor": "Gas Distributor",
    "goggles.chemicaladdon.gas_distributor.rate": "Window flow: %s/%s mB",
    "gas_distributor.chemicaladdon.status.unbound": "Not bound to a vessel",
    "gas_distributor.chemicaladdon.status.wrong_position_or_facing": "Wrong position or facing",
    "gas_distributor.chemicaladdon.status.not_submerged": "Outlet not submerged (0.25 block required)",
    "gas_distributor.chemicaladdon.status.non_gas": "Gas fluids only",
    "gas_distributor.chemicaladdon.status.no_capacity": "Vessel has no capacity",
    "gas_distributor.chemicaladdon.status.rate_limited": "Rate limit reached: 250 mB/10 ticks",
    "gas_distributor.chemicaladdon.status.accepting": "Accepting gas",
    # wiring editor of the reactor controller
    "control.chemicaladdon.title": "Reactor Control",
    "control.chemicaladdon.status.running": "Running",
    "control.chemicaladdon.status.stopped": "Stopped: controlled parts are shut",
    "control.chemicaladdon.status.fault": "Graph fault: controlled parts are shut",
    "control.chemicaladdon.status.broken": "Vessel broken, waiting for repair",
    "control.chemicaladdon.none": "No data",
    "control.chemicaladdon.none.tip": "The gauge is missing or something upstream is not wired.\nParts without a signal stay shut.",
    "control.chemicaladdon.on": "On",
    "control.chemicaladdon.off": "Off",
    "control.chemicaladdon.comma": ", ",
    "control.chemicaladdon.seconds": "%s s",
    "control.chemicaladdon.now": "Now: %s",
    "control.chemicaladdon.unwired": "Not connected",
    "control.chemicaladdon.missing": "Missing: %s",
    "control.chemicaladdon.missing_reading": "Missing",
    "control.chemicaladdon.missing.tip": "This part was removed. Its wires are kept:\nput the same part back to restore them.",
    "control.chemicaladdon.device_stays": "Parts on the vessel cannot be deleted; their wires were removed",
    "control.chemicaladdon.start_stopped": "Press Run before starting a sequence",
    "control.chemicaladdon.refused": "The server refused this edit: %s",
    "control.chemicaladdon.empty": "No gauges or ports on this vessel yet",
    "control.chemicaladdon.peek": "Release V to return to the graph",
    "control.chemicaladdon.signal.number": "Number (round pin)",
    "control.chemicaladdon.signal.bool": "On/off (square pin)",
    "control.chemicaladdon.wire.tip": "Right-click to remove",
    "control.chemicaladdon.reject.no_such_card": "That card is gone",
    "control.chemicaladdon.reject.no_such_pin": "No pin to connect to",
    "control.chemicaladdon.reject.self": "A card cannot feed itself",
    "control.chemicaladdon.reject.type": "Types differ: a number needs a Compare card to become on/off",
    "control.chemicaladdon.reject.loop": "That closes a loop. Put a Latch in between to remember a state",
    "control.chemicaladdon.reject.too_many": "Too many cards or wires",
    "control.chemicaladdon.reject.bad_card": "Invalid setting",
    "control.chemicaladdon.reject.duplicate": "That part already has a card",
    "control.chemicaladdon.hint.first": "Drag a gauge's right-hand pin onto empty space, or pick a template",
    "control.chemicaladdon.hint.idle": "Drag pins to wire. H: all controls",
    "control.chemicaladdon.hint.wire": "Drop on a green-framed pin or a card; drop on empty space to add a card",
    "control.chemicaladdon.hint.release": "Release to connect",
    "control.chemicaladdon.hint.unplug": "Release to unplug",
    "control.chemicaladdon.button.run": "Run",
    "control.chemicaladdon.button.run.tip": "Let the graph control its parts",
    "control.chemicaladdon.button.stop": "Stop",
    "control.chemicaladdon.button.stop.tip": "Shut all controlled parts and reset sequences and timers",
    "control.chemicaladdon.button.undo": "Undo",
    "control.chemicaladdon.button.undo.tip": "Ctrl+Z",
    "control.chemicaladdon.button.redo": "Redo",
    "control.chemicaladdon.button.redo.tip": "Ctrl+Y",
    "control.chemicaladdon.button.arrange": "Tidy up",
    "control.chemicaladdon.button.arrange.tip": "Gauges left, logic in the middle, valves right (L)",
    "control.chemicaladdon.button.fit": "Fit view",
    "control.chemicaladdon.button.fit.tip": "Key: F",
    "control.chemicaladdon.button.templates": "Templates",
    "control.chemicaladdon.button.templates.tip": "Common jobs, wired to the parts this vessel has",
    "control.chemicaladdon.button.help": "Controls",
    "control.chemicaladdon.button.help.tip": "Key: H",
    "control.chemicaladdon.button.close": "Close",
    "control.chemicaladdon.button.close.tip": "Changes are already in effect",
    "control.chemicaladdon.template.thermostat": "Open outlet when hot",
    "control.chemicaladdon.template.decant": "Decant clear, strong liquor",
    "control.chemicaladdon.template.batch": "Batch: dose, stir, drain",
    "control.chemicaladdon.template.overflow": "Stop feed when too full",
    "control.chemicaladdon.template.done": "Template wired; adjust the values as needed",
    "control.chemicaladdon.template.missing": "This vessel has no free %s; that part was left unwired",
    "control.chemicaladdon.menu.rename": "Rename",
    "control.chemicaladdon.menu.duplicate": "Duplicate",
    "control.chemicaladdon.menu.unwire": "Remove its wires",
    "control.chemicaladdon.menu.delete": "Delete",
    "control.chemicaladdon.card.thermometer": "Thermometer",
    "control.chemicaladdon.card.pressure": "Pressure Gauge",
    "control.chemicaladdon.card.ph": "pH Gauge",
    "control.chemicaladdon.card.baume": "Baumé Gauge",
    "control.chemicaladdon.card.level": "Level Gauge",
    "control.chemicaladdon.card.turbidity": "Turbidity Gauge",
    "control.chemicaladdon.card.catalyst": "Catalyst Tray",
    "control.chemicaladdon.card.port": "Pipe Port",
    "control.chemicaladdon.card.decant_port": "Decant Port",
    "control.chemicaladdon.card.hose": "Decant Hose",
    "control.chemicaladdon.card.gas": "Gas Distributor",
    "control.chemicaladdon.card.inlet": "Metering Inlet",
    "control.chemicaladdon.card.stirrer": "Stirring Head",
    "control.chemicaladdon.card.burner": "Burners Below",
    "control.chemicaladdon.card.port.tip": "A casing with a pipe. Always open while unwired.",
    "control.chemicaladdon.card.decant_port.tip": "Drains the bottom liquid. Always open while unwired.",
    "control.chemicaladdon.card.hose.tip": "Draws from or fills at the surface. Always open while unwired.",
    "control.chemicaladdon.card.gas.tip": "Always open while unwired.",
    "control.chemicaladdon.card.inlet.tip": "Set the dose in the world by scrolling.",
    "control.chemicaladdon.card.stirrer.tip": "When off the impeller stops; the shaft outside keeps turning.",
    "control.chemicaladdon.card.burner.tip": "When off the vessel takes no heat; the flames stay lit.",
    "control.chemicaladdon.card.compare": "Compare",
    "control.chemicaladdon.card.compare.tip": "Turns a reading into on/off. Between the two\nvalues it keeps its state, so it does not flicker.",
    "control.chemicaladdon.card.and": "And",
    "control.chemicaladdon.card.and.tip": "On when every input is on",
    "control.chemicaladdon.card.or": "Or",
    "control.chemicaladdon.card.or.tip": "On when any input is on",
    "control.chemicaladdon.card.not": "Not",
    "control.chemicaladdon.card.not.tip": "Turns on into off and off into on",
    "control.chemicaladdon.card.latch": "Latch",
    "control.chemicaladdon.card.latch.tip": "Stays on once Set was on,\nuntil Reset. Reset wins.",
    "control.chemicaladdon.card.timer": "Timer",
    "control.chemicaladdon.card.timer.tip": "Switch on later, switch off later, or stay on for a while",
    "control.chemicaladdon.card.sequence": "Sequence",
    "control.chemicaladdon.card.sequence.tip": "One step after another. A step waits for its Done\nsignal, or runs for its seconds if Done is not wired.",
    "control.chemicaladdon.card.switch": "Switch",
    "control.chemicaladdon.card.switch.tip": "Flip it here by hand",
    "control.chemicaladdon.card.redstone_in": "Redstone In",
    "control.chemicaladdon.card.redstone_in.tip": "Redstone at the controller's front, or a lever or button\non the same wall",
    "control.chemicaladdon.card.redstone_out": "Redstone Out",
    "control.chemicaladdon.card.redstone_out.tip": "Powers the controller's front, which then no longer reads input",
    "control.chemicaladdon.pin.temperature": "Temp.",
    "control.chemicaladdon.pin.pressure": "Pressure",
    "control.chemicaladdon.pin.ph": "Acidity",
    "control.chemicaladdon.pin.baume": "Density",
    "control.chemicaladdon.pin.level": "Level",
    "control.chemicaladdon.pin.turbidity": "Turbidity",
    "control.chemicaladdon.pin.clear": "Clear",
    "control.chemicaladdon.pin.loaded": "Loaded",
    "control.chemicaladdon.pin.open": "Open",
    "control.chemicaladdon.pin.clear_dose": "Restart",
    "control.chemicaladdon.pin.clear_dose.tip": "Starts a new dose each time it switches on",
    "control.chemicaladdon.pin.dosed": "Dosed",
    "control.chemicaladdon.pin.run": "Turn",
    "control.chemicaladdon.pin.heat": "Heat",
    "control.chemicaladdon.pin.value": "Value",
    "control.chemicaladdon.pin.result": "Result",
    "control.chemicaladdon.pin.in": "In",
    "control.chemicaladdon.pin.set": "Set",
    "control.chemicaladdon.pin.reset": "Reset",
    "control.chemicaladdon.pin.start": "Start",
    "control.chemicaladdon.pin.start.tip": "Starts a batch each time it switches on; the button works too",
    "control.chemicaladdon.pin.next": "Done",
    "control.chemicaladdon.pin.next.tip": "Wired: go on when the signal is on.\nNot wired: go on after the seconds.",
    "control.chemicaladdon.pin.step": "Step",
    "control.chemicaladdon.pin.powered": "Powered",
    "control.chemicaladdon.pin.strength": "Strength",
    "control.chemicaladdon.pin.emit": "Emit",
    "control.chemicaladdon.step_n": "Step %s",
    "control.chemicaladdon.steps": "Steps",
    "control.chemicaladdon.timer.0": "Delay on",
    "control.chemicaladdon.timer.1": "Delay off",
    "control.chemicaladdon.timer.2": "Pulse",
    "control.chemicaladdon.sequence.start": "▶ Start",
    "control.chemicaladdon.sequence.busy": "Step %s",
    "control.chemicaladdon.sequence.paused": "Paused",
    "control.chemicaladdon.sequence.loop": "Repeat",
    "control.chemicaladdon.sequence.once": "Once",
    "control.chemicaladdon.sequence.signal": "Signal",
    "control.chemicaladdon.state.free": "Free",
    "control.chemicaladdon.state.valve.on": "Open",
    "control.chemicaladdon.state.valve.off": "Shut",
    "control.chemicaladdon.state.run.on": "On",
    "control.chemicaladdon.state.run.off": "Off",
    "control.chemicaladdon.param.mode": "Direction",
    "control.chemicaladdon.param.mode.tip": "Click to switch: ≥ on when high, ≤ on when low",
    "control.chemicaladdon.param.on": "Switch-on value",
    "control.chemicaladdon.param.off": "Switch-off value",
    "control.chemicaladdon.param.timer_mode": "Timer mode",
    "control.chemicaladdon.param.timer_mode.tip": "Delay on: on after the input was on this long\nDelay off: stays on this long after the input\nPulse: on for this long when the input switches on",
    "control.chemicaladdon.param.seconds": "Time",
    "control.chemicaladdon.param.steps": "Number of steps",
    "control.chemicaladdon.param.loop": "After the last step",
    "control.chemicaladdon.param.loop.tip": "Once: wait for the next start\nRepeat: go back to step 1",
    "control.chemicaladdon.param.switch": "Manual switch",
    "control.chemicaladdon.param.trigger": "Start a batch",
    "control.chemicaladdon.param.trigger.tip": "Works while idle",
    "control.chemicaladdon.param.number": "Scroll to adjust, Shift for faster, click to type",
    "control.chemicaladdon.place.front": "Front %s-%s",
    "control.chemicaladdon.place.back": "Back %s-%s",
    "control.chemicaladdon.place.left": "Left %s-%s",
    "control.chemicaladdon.place.right": "Right %s-%s",
    "control.chemicaladdon.place.roof": "Top %s-%s",
    "control.chemicaladdon.place.floor": "Bottom %s-%s",
    "control.chemicaladdon.place.above": "Above the vessel",
    "control.chemicaladdon.place.below": "Under the floor",
    "control.chemicaladdon.help.wire.key": "Drag a pin",
    "control.chemicaladdon.help.wire": "Connect; green frames accept the wire",
    "control.chemicaladdon.help.drop.key": "Drop on space",
    "control.chemicaladdon.help.drop": "Add a card that fits",
    "control.chemicaladdon.help.unplug.key": "Right-click wire",
    "control.chemicaladdon.help.unplug": "Remove it; dragging its input end works too",
    "control.chemicaladdon.help.move.key": "Drag card / space",
    "control.chemicaladdon.help.move": "Move the card / the view",
    "control.chemicaladdon.help.box.key": "Shift+drag",
    "control.chemicaladdon.help.box": "Select a group; Ctrl+A selects all",
    "control.chemicaladdon.help.zoom.key": "Scroll",
    "control.chemicaladdon.help.zoom": "Zoom",
    "control.chemicaladdon.help.value.key": "Scroll / click value",
    "control.chemicaladdon.help.value": "Adjust / type",
    "control.chemicaladdon.help.rename.key": "Double-click, F2",
    "control.chemicaladdon.help.rename": "Rename",
    "control.chemicaladdon.help.delete.key": "Delete",
    "control.chemicaladdon.help.delete": "Delete selection; right-click a card for a menu",
    "control.chemicaladdon.help.undo.key": "Ctrl+Z / Ctrl+Y",
    "control.chemicaladdon.help.undo": "Undo / redo",
    "control.chemicaladdon.help.copy.key": "Ctrl+D",
    "control.chemicaladdon.help.copy": "Duplicate selected logic cards",
    "control.chemicaladdon.help.view.key": "F / L",
    "control.chemicaladdon.help.view": "Fit view / tidy up",
    "control.chemicaladdon.help.peek.key": "Hold V",
    "control.chemicaladdon.help.peek": "See the outlined parts in the world",
    "control.chemicaladdon.help.clipboard.key": "Clipboard",
    "control.chemicaladdon.help.clipboard": "Right-click copies, left-click pastes on another",
    "goggles.chemicaladdon.control.running": "Graph running (%s of %s parts open)",
    "goggles.chemicaladdon.control.stopped": "Graph stopped: controlled parts are shut",
    "goggles.chemicaladdon.control.fault": "Graph fault: controlled parts are shut",
    "goggles.chemicaladdon.control.heat.off": "Heating stopped by the controller",
    "goggles.chemicaladdon.control.valve.on": "Opened by the controller",
    "goggles.chemicaladdon.control.valve.off": "Shut by the controller",
    "goggles.chemicaladdon.control.stirrer.on": "Stirring started by the controller",
    "goggles.chemicaladdon.control.stirrer.off": "Stirring stopped by the controller",
    "gas_distributor.chemicaladdon.status.closed": "Shut by the controller",
    "metering_inlet.chemicaladdon.status.closed": "Shut by the controller",
    "goggles.chemicaladdon.catalyst_tray": "Catalyst Tray",
    "goggles.chemicaladdon.catalyst_tray.charge": "Catalyst: %s x%s (%s batches left)",
    "goggles.chemicaladdon.catalyst_tray.empty": "Catalyst slot empty",
    "catalyst_tray.chemicaladdon.status.unbound": "Not bound to a vessel",
    "catalyst_tray.chemicaladdon.status.wrong_position_or_facing": "Wrong position or facing (side wall, inward)",
    "catalyst_tray.chemicaladdon.status.empty": "No catalyst loaded",
    "catalyst_tray.chemicaladdon.status.active": "Catalyst bed active",
}


def gen_lang():
    # zh_cn stays fully py-generated (single source of truth, survives regeneration).
    zh = dict(EXTRA_LANG_ZH)
    for sid, cn, _, _, _, _, _, _ in FLUIDS:
        zh[f"fluid.chemicaladdon.{sid}"] = cn
        zh[f"item.chemicaladdon.{sid}_bucket"] = cn + "桶"
    for sid, cn, _, _ in SOLIDS:
        zh[f"item.chemicaladdon.{sid}"] = cn
    solid_names = {sid: cn for sid, cn, _, _ in SOLIDS}
    for sid in GRAINS:
        zh[f"item.chemicaladdon.{sid}_grain"] = solid_names[sid] + "晶粒"
    for sid, cn, _ in SOLUTIONS + SLURRIES:
        zh[f"item.chemicaladdon.{sid}_bucket"] = cn + "桶"
    for sid, cn, _, _ in BLOCKS:
        zh[f"block.chemicaladdon.{sid}"] = cn
    for pid, cn, _, _, _ in TEST_PAPERS:
        zh[f"item.chemicaladdon.{pid}"] = cn
    import json as _json
    with open(os.path.join(ASSETS, "lang/zh_cn.json"), "w", encoding="utf-8") as f:
        _json.dump(zh, f, ensure_ascii=False, indent=2)

    # en_us is owned by Registrate datagen (generated -> src/generated/resources).
    # The English EXTRA keys (goggles/status/assemble/gui/itemGroup) have no
    # `.lang()` call anywhere, so they are exported here and fed into datagen's
    # lang provider via ChemicalDataGen (Create's lang/default/ pattern).
    # NOTE: en_us must NOT exist in src/main/resources or it would collide with
    # the datagen output on the runtime classpath.
    default_dir = os.path.join(ASSETS, "lang/default")
    os.makedirs(default_dir, exist_ok=True)
    with open(os.path.join(default_dir, "extra.json"), "w", encoding="utf-8") as f:
        _json.dump(EXTRA_LANG_EN, f, ensure_ascii=False, indent=2)

def fluid_entry(sid, en_name, density, viscosity, temp, gas):
    return ("\n\tpublic static final FluidEntry<ForgeFlowingFluid.Flowing> "
            f"{sid.upper()} = REGISTRATE.standardFluid(\"{sid}\",\n"
            f"\t\t\t(props, still, flow) -> new ChemFluidType(props, still, flow, {str(gas).lower()}))\n"
            f"\t\t.lang(\"{en_name}\")\n"
            f"\t\t.properties(b -> b.density({density})\n"
            f"\t\t\t.viscosity({viscosity})\n"
            f"\t\t\t.temperature({temp}))\n"
            "\t\t.source(ForgeFlowingFluid.Source::new)\n"
            "\t\t.block()\n"
            f"\t\t.lang(\"{en_name}\")\n"
            "\t\t.build()\n"
            f"\t\t.bucket().lang(\"{en_name} Bucket\").model((ctx, prov) -> {{}}).build()\n"
            "\t\t.register();")

def gen_fluids_java():
    parts = ["package com.yu1745.chemicaladdon.registry;",
             "",
             "import com.simibubi.create.foundation.data.CreateRegistrate;",
             "import com.tterrag.registrate.util.entry.FluidEntry;",
             "import com.yu1745.chemicaladdon.ChemicalAddon;",
             "import com.yu1745.chemicaladdon.fluid.ChemFluidType;",
             "import com.yu1745.chemicaladdon.fluid.MixtureFluidType;",
             "import net.minecraftforge.fluids.ForgeFlowingFluid;",
             "",
             "public class AllFluids {",
             "\tpublic static final CreateRegistrate REGISTRATE = ChemicalAddon.registrate();",
             ""]
    for sid, _, en_name, _, density, viscosity, temp, gas in FLUIDS:
        parts.append(fluid_entry(sid, en_name, density, viscosity, temp, gas))
    # the mixture meta-fluid: a single registered Forge fluid whose FluidStack
    # NBT carries the component composition + blended colour (see Mixture /
    # MixtureFluidType). No block — it lives in tanks/pipes only; the auto bucket
    # item stays (suppressed default model, see gen_bucket_models).
    parts.append(
        "\n\tpublic static final FluidEntry<ForgeFlowingFluid.Flowing> MIXTURE = REGISTRATE.standardFluid(\"mixture\",\n"
        "\t\t\t(props, still, flow) -> new MixtureFluidType(props, still, flow))\n"
        "\t\t.lang(\"Mixture\")\n"
        "\t\t.properties(b -> b.density(1000)\n"
        "\t\t\t.viscosity(1000)\n"
        "\t\t\t.temperature(300))\n"
        "\t\t.source(ForgeFlowingFluid.Source::new)\n"
        "\t\t.bucket().lang(\"Mixture Bucket\").model((ctx, prov) -> {}).build()\n"
        "\t\t.register();")
    parts += ["", "\tpublic static void register() {", "\t}", "}", ""]
    with open(os.path.join(JAVA, "AllFluids.java"), "w", encoding="utf-8") as f:
        f.write("\n".join(parts))

def gen_fluid_colors_java():
    """Emit FluidColors.java: the per-species RGB colour (same source column as
    the texture tint) so Java can blend mixture colours at runtime. Without this
    Java has no access to species colours (they're otherwise only baked into the
    PNGs by tint_fluid)."""
    parts = ["package com.yu1745.chemicaladdon.fluid;",
             "",
             "import java.util.HashMap;",
             "import java.util.Map;",
             "import net.minecraft.resources.ResourceLocation;",
             "import com.yu1745.chemicaladdon.ChemicalAddon;",
             "",
             "/** Species colour table (single source of truth: tools/gen_species.py FLUIDS).",
             " *  Used to weight-blend mixture colours at runtime. ARGB, fully opaque. */",
             "public final class FluidColors {",
             "\tprivate FluidColors() {}",
             "\tprivate static final Map<ResourceLocation, Integer> COLORS = new HashMap<>();",
             "\tstatic {"]
    for sid, _, _, color, *_ in FLUIDS:
        argb = 0xFF000000 | color  # fully opaque alpha over the 0xRRGGBB value
        parts.append(f'\t\tCOLORS.put(new ResourceLocation(ChemicalAddon.MODID, "{sid}"), 0x{argb:08X});')
    parts += ["\t}", "",
              "\t/** @return the species' ARGB colour, or -1 (white) if unknown. */",
              "\tpublic static int of(ResourceLocation id) {",
              "\t\treturn COLORS.getOrDefault(id, 0xFFFFFFFF);",
              "\t}", "}", ""]
    with open(os.path.join(JAVA, "..", "fluid", "FluidColors.java"), "w", encoding="utf-8") as f:
        f.write("\n".join(parts))

def gen_solid_colors_java():
    """Emit SolidColors.java: the per-species RGB colour of SOLIDS (single source
    of truth, same column as the item texture tint) so Java can weight-blend the
    tint of suspended solids in a mixture at runtime."""
    parts = ["package com.yu1745.chemicaladdon.fluid;",
             "",
             "import java.util.HashMap;",
             "import java.util.Map;",
             "import net.minecraft.resources.ResourceLocation;",
             "import com.yu1745.chemicaladdon.ChemicalAddon;",
             "",
             "/** Solid species colour table (single source of truth: tools/gen_species.py SOLIDS).",
             " *  Used to weight-blend suspended-solid tint in a mixture. ARGB, fully opaque. */",
             "public final class SolidColors {",
             "\tprivate SolidColors() {}",
             "\tprivate static final Map<ResourceLocation, Integer> COLORS = new HashMap<>();",
             "\tstatic {"]
    for sid, _, _, color in SOLIDS:
        argb = 0xFF000000 | color
        parts.append(f'\t\tCOLORS.put(new ResourceLocation(ChemicalAddon.MODID, "{sid}"), 0x{argb:08X});')
    parts += ["\t}", "",
              "\t/** @return the solid's ARGB colour, or -1 (white) if unknown. */",
              "\tpublic static int of(ResourceLocation id) {",
              "\t\treturn COLORS.getOrDefault(id, 0xFFFFFFFF);",
              "\t}", "",
              "\t/** Whether {@code id} is one of the solid items (the creative tab groups them). */",
              "\tpublic static boolean isSolid(ResourceLocation id) {",
              "\t\treturn COLORS.containsKey(id);",
              "\t}", "}", ""]
    with open(os.path.join(JAVA, "..", "fluid", "SolidColors.java"), "w", encoding="utf-8") as f:
        f.write("\n".join(parts))

def gen_items_java():
    parts = ["package com.yu1745.chemicaladdon.registry;",
             "",
             "import com.simibubi.create.foundation.data.CreateRegistrate;",
             "import com.tterrag.registrate.util.entry.ItemEntry;",
             "import com.yu1745.chemicaladdon.ChemicalAddon;",
             "import com.yu1745.chemicaladdon.item.MixedResidueItem;",
             "import com.yu1745.chemicaladdon.item.TestPaperItem;",
             "import net.minecraft.world.item.Item;",
             "",
             "public class AllItems {",
             "\tpublic static final CreateRegistrate REGISTRATE = ChemicalAddon.registrate();",
             ""]
    for sid, _, en_name, _ in SOLIDS:
        parts.append(f"\tpublic static final ItemEntry<Item> {sid.upper()} =\n"
                     f"\t\tREGISTRATE.item(\"{sid}\", Item::new)\n"
                     f"\t\t\t.lang(\"{en_name}\")\n"
                     "\t\t\t.register();")
    solid_names = {sid: en for sid, _, en, _ in SOLIDS}
    for sid in GRAINS:
        parts.append(f"\tpublic static final ItemEntry<Item> {sid.upper()}_GRAIN =\n"
                     f"\t\tREGISTRATE.item(\"{sid}_grain\", Item::new)\n"
                     f"\t\t\t.lang(\"{solid_names[sid]} Grains\")\n"
                     "\t\t\t.register();")
    # the mixed-solid item (U15, plans/03 §12): NBT composition ratio, unified
    # name, runtime colour blend, whole-lump extraction target for any solid
    # domain that holds more than one species ("mixed salt is the default; pure
    # is what the player earns")
    parts.append("\tpublic static final ItemEntry<MixedResidueItem> MIXED_RESIDUE =\n"
                 "\t\tREGISTRATE.item(\"mixed_residue\", MixedResidueItem::new)\n"
                 "\t\t\t.lang(\"Mixed Salt Residue\")\n"
                 "\t\t\t.register();")
    # test papers / qualitative reagents (U17, plans/12 §2.2): consumable
    # "what is in there" probes — dip on a reactor, read the colour, lose the paper
    for pid, _, en, kind, _ in TEST_PAPERS:
        parts.append(f"\tpublic static final ItemEntry<TestPaperItem> {pid.upper()} =\n"
                     f"\t\tREGISTRATE.item(\"{pid}\", p -> new TestPaperItem(p, TestPaperItem.Kind.{kind}))\n"
                     f"\t\t\t.lang(\"{en}\")\n"
                     "\t\t\t.register();")
    parts += ["", "\tpublic static void register() {", "\t}", "}", ""]
    with open(os.path.join(JAVA, "AllItems.java"), "w", encoding="utf-8") as f:
        f.write("\n".join(parts))

def gen_grain_crushing_recipes():
    """1 item -> 16 grains on Create millstone/crushing wheels, one recipe per GRAINS entry
    (the ore/vanilla source recipes in the same folder stay hand-written)."""
    d = os.path.join(ROOT, "src/main/resources/data/chemicaladdon/recipes/crushing")
    os.makedirs(d, exist_ok=True)
    for sid in GRAINS:
        with open(os.path.join(d, f"{sid}.json"), "w", encoding="utf-8") as f:
            f.write("{\n"
                    '  "type": "create:crushing",\n'
                    '  "ingredients": [\n'
                    f'    {{ "item": "chemicaladdon:{sid}" }}\n'
                    "  ],\n"
                    '  "processingTime": 250,\n'
                    '  "results": [\n'
                    f'    {{ "item": "chemicaladdon:{sid}_grain", "count": 16 }}\n'
                    "  ]\n"
                    "}\n")

if __name__ == "__main__":
    gen_textures()
    gen_atlas()
    gen_bucket_models()
    gen_solution_bucket_models()
    gen_lang()
    gen_fluids_java()
    gen_fluid_colors_java()
    gen_solid_colors_java()
    gen_items_java()
    gen_grain_crushing_recipes()
    print(f"OK: {len(FLUIDS)} fluids, {len(SOLIDS)} solids, {len(SOLUTIONS)} solutions, {len(SLURRIES)} slurries, {len(BLOCKS)} blocks -> fluid+item textures/atlas/lang/Java generated")
