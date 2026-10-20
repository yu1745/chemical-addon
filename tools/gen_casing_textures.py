#!/usr/bin/env python3
"""Vessel shell casing textures, one set per shell material (plans/near-term.md §3).

Original pixel art drawn from code in the Create brass/metal idiom -- no Create
texture is copied (Create assets are All Rights Reserved). Every material shares the
same brass frame; only the fill differs. Output matches the vendored Mantle
"cornerless_full" connected loader: <name>.png is framed on all four sides and
<name>/<suffix>.png drops the frame on each connected side (suffix letters u/d/l/r).

    python3 tools/gen_casing_textures.py [--preview out.png]
"""
import argparse
import itertools
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
TEX = ROOT / "src/main/resources/assets/chemicaladdon/textures/block"
N = 16

# 5-step ramps, dark -> light
BRASS = [(92, 56, 22), (150, 98, 36), (204, 150, 58), (236, 196, 96), (252, 232, 160)]
COPPER = [(84, 40, 28), (134, 66, 42), (180, 96, 60), (214, 130, 84), (240, 172, 124)]
BRICK = [(52, 24, 20), (96, 44, 34), (132, 62, 44), (162, 84, 58), (196, 122, 92)]
MORTAR = [(104, 98, 90), (132, 126, 116)]
STEEL = [(36, 38, 42), (56, 60, 66), (76, 81, 88), (98, 104, 112), (130, 137, 146)]


def grid(c):
	return [[c] * N for _ in range(N)]


def rivet(px, x, y):
	px[y][x] = BRASS[4]
	px[y + 1][x] = BRASS[0]


def fill_copper(px):
	"""One riveted copper plate per block, broad diagonal sheen."""
	for y in range(N):
		for x in range(N):
			d = (x + y) % 16
			c = COPPER[3] if 5 <= d <= 7 else COPPER[2]   # sheen band
			if x == 0 or y == 0:
				c = COPPER[0]                     # plate lap seam
			elif x == 1 or y == 1:
				c = COPPER[4] if d in (5, 6, 7) else COPPER[3]
			elif d == 8:
				c = COPPER[1]
			px[y][x] = c
	for x, y in ((4, 2), (11, 2), (2, 7), (2, 12)):   # rivets along the laps
		px[y][x] = COPPER[4]
		px[y + 1][x] = COPPER[1]
	return {"inner": COPPER}


def fill_brick(px):
	"""Glazed acid-proof brick, running bond: 4 courses of 8x4 bricks, dark mortar."""
	for y in range(N):
		course, row = divmod(y, 4)
		off = 4 if course % 2 else 0
		for x in range(N):
			col = (x + off) % 8
			if row == 3 or col == 7:
				c = MORTAR[0]
			elif row == 0 or col == 0:
				c = BRICK[4] if (row == 0 and col == 0) else BRICK[3]   # glaze lip
			elif row == 2 or col == 6:
				c = BRICK[1]                      # shade toward the joint
			else:
				c = BRICK[2]
			px[y][x] = c
	return {"inner": STEEL}                   # rim backing: cast-iron angle


def fill_steel(px):
	"""Dark rolled steel: one weld seam across, staggered plate joint, sparse rivets."""
	for y in range(N):
		for x in range(N):
			c = STEEL[2]
			if y == 7:
				c = STEEL[0]                      # weld groove
			elif y == 8:
				c = STEEL[3] if x % 2 else STEEL[4]   # weld bead
			elif (y < 7 and x == 5) or (y > 8 and x == 12):
				c = STEEL[0]                      # plate joints
			elif (y < 7 and x == 6) or (y > 8 and x == 13):
				c = STEEL[3]
			elif (x + 2 * y) % 17 == 0:
				c = STEEL[1]                      # mill scale
			px[y][x] = c
	for x, y in ((3, 3), (10, 3), (3, 11), (9, 11)):
		px[y][x] = STEEL[4]
		px[y + 1][x] = STEEL[0]
	return {"inner": STEEL}


MATERIALS = {
	"vessel_copper": fill_copper,
	"vessel_acid_brick": fill_brick,
	"vessel_steel": fill_steel,
}
# the currently registered shell block uses the entry material until per-material blocks land
ALIASES = {"chemical_brick": "vessel_copper"}


def frame(px, sides, inner):
	"""Shared brass frame: 2 px rim (lit outer, mid inner) + 1 px material backing; corner rivets."""
	up, down, left, right = sides
	for i in range(N):
		if up:
			px[2][i] = inner[0]
		if left:
			px[i][2] = inner[0]
		if down:
			px[N - 3][i] = inner[1]
		if right:
			px[i][N - 3] = inner[1]
	for i in range(N):
		if up:
			px[0][i] = BRASS[3]; px[1][i] = BRASS[2]
		if left:
			px[i][0] = BRASS[3]; px[i][1] = BRASS[2]
		if down:
			px[N - 2][i] = BRASS[2]; px[N - 1][i] = BRASS[1]
		if right:
			px[i][N - 2] = BRASS[2]; px[i][N - 1] = BRASS[1]
	if up and right:
		px[0][N - 1] = BRASS[2]
	if down and left:
		px[N - 1][0] = BRASS[2]
	for cond, x, y in ((up and left, 3, 3), (up and right, N - 4, 3),
					   (down and left, 3, N - 5), (down and right, N - 4, N - 5)):
		if cond:
			rivet(px, x, y)


def to_image(px):
	img = Image.new("RGBA", (N, N))
	for y in range(N):
		for x in range(N):
			img.putpixel((x, y), px[y][x] + (255,))
	return img


def variants(fill):
	"""All 16 connection variants: {suffix: Image}; '' is the fully framed base."""
	out = {}
	for u, d, l, r in itertools.product((0, 1), repeat=4):
		suffix = ("u" if u else "") + ("d" if d else "") + ("l" if l else "") + ("r" if r else "")
		px = grid((0, 0, 0))
		info = fill(px)
		frame(px, (not u, not d, not l, not r), info["inner"])
		out[suffix] = to_image(px)
	return out


def write(name, vs):
	vs[""].save(TEX / f"{name}.png")
	d = TEX / name
	d.mkdir(exist_ok=True)
	for s, img in vs.items():
		if s:
			img.save(d / f"{s}.png")


def face(vs, w, h):
	img = Image.new("RGBA", (w * N, h * N))
	for gy in range(h):
		for gx in range(w):
			s = ("u" if gy > 0 else "") + ("d" if gy < h - 1 else "") \
				+ ("l" if gx > 0 else "") + ("r" if gx < w - 1 else "")
			img.paste(vs[s], (gx * N, gy * N))
	return img


def preview(sets, path, w=4, h=4, scale=8):
	"""Each material as one flat w*h connected face plus a single unconnected block."""
	gap = 8
	cell = w * N + gap + N + gap * 3
	sheet = Image.new("RGBA", (cell * len(sets), h * N), (120, 130, 140, 255))
	for i, vs in enumerate(sets):
		sheet.paste(face(vs, w, h), (i * cell, 0))
		sheet.paste(vs[""], (i * cell + w * N + gap, 0))
	sheet.resize((sheet.width * scale, sheet.height * scale), Image.NEAREST).save(path)


if __name__ == "__main__":
	ap = argparse.ArgumentParser()
	ap.add_argument("--preview")
	a = ap.parse_args()
	sets = {name: variants(fill) for name, fill in MATERIALS.items()}
	for name, vs in sets.items():
		write(name, vs)
	for alias, src in ALIASES.items():
		write(alias, sets[src])
	if a.preview:
		preview(list(sets.values()), a.preview)
