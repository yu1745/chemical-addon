#!/usr/bin/env python3
"""Vessel shell textures (plans/near-term.md §3): the connected brass frame overlay
and the reactor controller face. Casing bases are vanilla textures.

Original pixel art drawn from code in the Create brass/metal idiom -- no Create or
vanilla texture is copied. The frame set matches the vendored Mantle
"cornerless_full" connected loader: vessel_frame.png is framed on all four sides and
vessel_frame/<suffix>.png drops the frame on each connected side (u/d/l/r).

    python3 tools/gen_casing_textures.py [--preview out.png [--vanilla a.png b.png]]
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
STEEL = [(36, 38, 42), (56, 60, 66), (76, 81, 88), (98, 104, 112), (130, 137, 146)]


def grid(c):
	return [[c] * N for _ in range(N)]


def rivet(px, x, y):
	px[y][x] = BRASS[4]
	px[y + 1][x] = BRASS[0]


# Casings show vanilla textures under the frame (models/block/vessel_casing*.json):
# copper, bricks, and the iron block tinted dark for steel.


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


GLASS = [(20, 34, 40), (34, 62, 70), (64, 110, 118), (150, 200, 196)]
LAMP = [(40, 70, 30), (110, 190, 70), (200, 240, 140)]


def controller():
	"""Reactor controller face: steel backplate in the shared brass frame, a riveted
	porthole up top and a brass nameplate with a status lamp below."""
	px = grid(STEEL[1])
	for y in range(N):
		for x in range(N):
			if (x + 2 * y) % 17 == 0:
				px[y][x] = STEEL[0]
	frame(px, (True, True, True, True), STEEL)
	cx, cy = 7.5, 6.5                              # porthole
	for y in range(2, 12):
		for x in range(2, 14):
			d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
			if d <= 2.6:
				px[y][x] = GLASS[1]
			elif d <= 3.6:
				px[y][x] = BRASS[2] if (x + y) % 2 else BRASS[3]
			elif d <= 4.3:
				px[y][x] = BRASS[0]
	px[5][6] = GLASS[3]; px[5][7] = GLASS[2]; px[6][6] = GLASS[2]   # glint
	px[8][9] = GLASS[0]; px[8][8] = GLASS[0]                        # depth
	for x in range(4, 12):                         # nameplate
		px[11][x] = BRASS[3]
		px[12][x] = BRASS[2]
	px[12][4] = BRASS[1]; px[12][11] = BRASS[1]
	px[11][5] = BRASS[4]; px[11][10] = BRASS[4]
	px[12][7] = LAMP[1]; px[12][8] = LAMP[2]; px[11][7] = LAMP[0]  # status lamp
	return to_image(px)


def to_image(px):
	img = Image.new("RGBA", (N, N))
	for y in range(N):
		for x in range(N):
			c = px[y][x]
			img.putpixel((x, y), c if len(c) == 4 else c + (255,))
	return img


CLEAR = (0, 0, 0, 0)
FRAME_SHADOW = [(46, 30, 16), (46, 30, 16)]


def frame_variants():
	"""Transparent brass frame overlay, all 16 connection variants: {suffix: Image};
	'' is framed on all four sides. Laid over the casing's base texture."""
	out = {}
	for u, d, l, r in itertools.product((0, 1), repeat=4):
		suffix = ("u" if u else "") + ("d" if d else "") + ("l" if l else "") + ("r" if r else "")
		px = grid(CLEAR)
		frame(px, (not u, not d, not l, not r), FRAME_SHADOW)
		out[suffix] = to_image(px)
	return out


RUST = [(74, 34, 16, 255), (128, 62, 24, 255), (176, 96, 38, 230), (206, 132, 60, 200)]
ETCH = [(196, 190, 176, 150), (226, 222, 210, 190), (244, 242, 234, 220)]


def stain(palette, stage, seed):
	"""Corrosion overlay for stage 1..3: speckles at stage 1 spreading into patches
	and streaks running down by stage 3. Deterministic per seed so stages nest."""
	import random
	rnd = random.Random(seed)
	cover = {1: 0.10, 2: 0.26, 3: 0.48}[stage]
	px = grid(CLEAR)
	scores = [[rnd.random() for _ in range(N)] for _ in range(N)]
	for y in range(N):                            # streaks: patches pull the score down below them
		for x in range(N):
			if y > 0:
				scores[y][x] = min(scores[y][x], scores[y - 1][x] + 0.22)
	for y in range(N):
		for x in range(N):
			v = scores[y][x]
			if v < cover:
				t = v / cover                         # 0 = core of a patch
				px[y][x] = palette[min(len(palette) - 1, int(t * len(palette)))]
	return to_image(px)


def write(name, vs):
	vs[""].save(TEX / f"{name}.png")
	d = TEX / name
	d.mkdir(exist_ok=True)
	for s, img in vs.items():
		if s:
			img.save(d / f"{s}.png")


def face(base, frames, w, h):
	img = Image.new("RGBA", (w * N, h * N))
	for gy in range(h):
		for gx in range(w):
			s = ("u" if gy > 0 else "") + ("d" if gy < h - 1 else "") \
				+ ("l" if gx > 0 else "") + ("r" if gx < w - 1 else "")
			img.paste(base, (gx * N, gy * N))
			img.alpha_composite(frames[s], (gx * N, gy * N))
	return img


def preview(bases, frames, path, controller_img, w=4, h=4, scale=8):
	"""Each base as one flat w*h connected face with the controller set into it."""
	gap = 8
	cell = w * N + gap * 3
	sheet = Image.new("RGBA", (cell * len(bases), h * N), (120, 130, 140, 255))
	for i, base in enumerate(bases):
		f = face(base, frames, w, h)
		f.paste(controller_img, (N, (h - 2) * N))
		sheet.paste(f, (i * cell, 0))
	sheet.resize((sheet.width * scale, sheet.height * scale), Image.NEAREST).save(path)


if __name__ == "__main__":
	ap = argparse.ArgumentParser()
	ap.add_argument("--preview", help="output png")
	ap.add_argument("--vanilla", nargs="*", default=[],
		help="vanilla block pngs (e.g. extracted copper_block.png) to preview under the frame")
	a = ap.parse_args()
	frames = frame_variants()
	write("vessel_frame", frames)
	for name, pal, seed in (("vessel_rust", RUST, 7), ("vessel_etch", ETCH, 11)):
		for stage in (1, 2, 3):
			stain(pal, stage, seed).save(TEX / f"{name}_{stage}.png")
	ctrl = controller()
	ctrl.save(TEX / "reactor_controller.png")
	if a.preview:
		bases = [Image.open(v).convert("RGBA") for v in a.vanilla]
		preview(bases, frames, a.preview, ctrl)
