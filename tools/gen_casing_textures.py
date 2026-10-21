#!/usr/bin/env python3
"""Vessel shell textures (plans/near-term.md, 壳体材质): the connected brass frame overlay
and the reactor controller face. Casing bases are vanilla textures.

Original pixel art drawn from code in the Create brass/metal idiom -- no Create or
vanilla texture is copied. The frame set matches the vendored Mantle
"cornerless_full" connected loader: vessel_frame.png is framed on all four sides and
vessel_frame/<suffix>.png drops the frame on each connected side (u/d/l/r).

    python3 tools/gen_casing_textures.py [--preview out.png [--vanilla a.png b.png]]
"""
import math
import argparse
import itertools
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
TEX = ROOT / "src/main/resources/assets/chemicaladdon/textures/block"
N = 16

# 5-step ramps, dark -> light
BRASS = [(92, 56, 22), (150, 98, 36), (204, 150, 58), (236, 196, 96), (252, 232, 160)]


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


FIRE = [(60, 20, 8), (150, 60, 16), (230, 140, 40), (255, 220, 120)]
CRYSTAL = [(30, 40, 60), (90, 120, 170), (170, 200, 240), (240, 250, 255)]


def controller(glass=GLASS):
	"""Controller face overlay: riveted porthole up top and a brass nameplate with a
	status lamp below, laid over the tinted iron housing. The porthole glass tells
	reactor (teal), furnace (fire) and crystallizer (crystal) apart."""
	px = grid(CLEAR)
	frame(px, (True, True, True, True), FRAME_SHADOW)
	cx, cy = 7.5, 6.5                              # porthole
	for y in range(2, 12):
		for x in range(2, 14):
			d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
			if d <= 2.6:
				px[y][x] = glass[1]
			elif d <= 3.6:
				px[y][x] = BRASS[2] if (x + y) % 2 else BRASS[3]
			elif d <= 4.3:
				px[y][x] = BRASS[0]
	px[5][6] = glass[3]; px[5][7] = glass[2]; px[6][6] = glass[2]   # glint
	px[8][9] = glass[0]; px[8][8] = glass[0]                        # depth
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


DARK = (24, 22, 20, 255)
SCREEN = [(18, 40, 30), (40, 120, 70), (120, 220, 140)]
RED = [(90, 20, 16), (200, 50, 40)]
PAPER = [(200, 196, 180), (240, 236, 222)]


SALT = [(196, 170, 168), (226, 208, 204), (246, 238, 234), (255, 255, 255)]


def salt_ore():
	"""Ore overlay over vanilla stone: a few blocky halite clusters, lit from the top left."""
	px = grid(CLEAR)
	clusters = ((3, 3, 3), (10, 2, 2), (11, 9, 3), (4, 10, 2), (7, 6, 2))
	for cx, cy, r in clusters:
		for y in range(cy, min(16, cy + r)):
			for x in range(cx, min(16, cx + r)):
				px[y][x] = SALT[1]
		for x in range(cx, min(16, cx + r)):
			px[cy][x] = SALT[3] if x == cx else SALT[2]
		for y in range(cy, min(16, cy + r)):
			px[y][cx] = SALT[2] if y != cy else SALT[3]
		if cy + r < 16:
			for x in range(cx, min(16, cx + r)):
				px[cy + r][x] = SALT[0]
		if cx + r < 16:
			for y in range(cy + 1, min(16, cy + r + 1)):
				px[y][cx + r] = SALT[0]
	return to_image(px)


def niter_crust(stage):
	"""Niter bed overlay: white efflorescence spreading over coarse dirt as the crust grows (0 = bare)."""
	import random
	px = grid(CLEAR)
	rnd = random.Random(23)
	cells = [(x, y) for y in range(16) for x in range(16)]
	rnd.shuffle(cells)
	for x, y in cells[:stage * 34]:
		px[y][x] = SALT[3] if rnd.random() < 0.35 else SALT[2] if rnd.random() < 0.6 else SALT[1]
	return to_image(px)


STEEL = [(60, 64, 72), (96, 102, 112), (140, 146, 156), (180, 186, 194)]


def tower_tray():
	"""Sieve tray: steel plate with a rim and a 3x3 lattice of holes (cutout), so stages show through."""
	px = grid(STEEL[1])
	for i in range(16):
		px[0][i] = px[i][0] = STEEL[3]
		px[15][i] = px[i][15] = STEEL[0]
	for cy in (3, 7, 11):
		for cx in (3, 7, 11):
			for y in range(cy, cy + 2):
				for x in range(cx, cx + 2):
					px[y][x] = CLEAR
			px[cy + 2][cx] = px[cy + 2][cx + 1] = STEEL[2]
	return to_image(px)


def tower_jacket():
	"""Cooling jacket overlay: copper coolant coil wound round the steel casing (three horizontal runs)."""
	copper = [(110, 54, 30), (190, 104, 64), (232, 150, 104)]
	px = grid(CLEAR)
	for y0 in (3, 8, 13):
		for x in range(1, 15):
			px[y0 - 1][x] = copper[2]
			px[y0][x] = copper[1]
			px[y0 + 1][x] = copper[0] if y0 + 1 < 16 else copper[0]
	for y in range(3, 14):
		px[y][14] = copper[1] if y % 5 else copper[2]
		px[y][1] = copper[1]
	return to_image(px)


def instrument(kind):
	"""Instrument face overlay (transparent): full brass frame plus a device glyph.
	Laid over the tinted vanilla iron block like the steel casing."""
	px = grid(CLEAR)
	frame(px, (True, True, True, True), FRAME_SHADOW)

	def box(x0, y0, x1, y1, c):
		for y in range(y0, y1 + 1):
			for x in range(x0, x1 + 1):
				px[y][x] = c

	def bezel(x0, y0, x1, y1):
		box(x0 - 1, y0 - 1, x1 + 1, y1 + 1, BRASS[1])
		box(x0 - 1, y0 - 1, x1 + 1, y0 - 1, BRASS[3])
		box(x0 - 1, y0 - 1, x0 - 1, y1 + 1, BRASS[3])
		box(x0, y0, x1, y1, DARK)

	if kind == "plc_controller":              # status screen + key row
		bezel(4, 4, 11, 8)
		box(5, 5, 9, 5, SCREEN[2]); box(5, 7, 7, 7, SCREEN[1])
		for x in (4, 7, 10):
			box(x, 11, x + 1, 11, BRASS[3]); box(x, 12, x + 1, 12, BRASS[1])
	elif kind == "plc_io":                    # terminal block: two rows of screw terminals
		bezel(4, 5, 11, 10)
		for x in (5, 7, 9):
			for y in (6, 9):
				box(x, y, x + 1, y, BRASS[4]); px[y][x + 1] = BRASS[2]
		px[7][10] = SCREEN[2]; px[8][10] = RED[1]
	elif kind == "process_state_transmitter":  # three status lamps
		bezel(4, 6, 11, 9)
		for x, c in ((5, RED[1]), (7, (220, 180, 40)), (9, SCREEN[2])):
			box(x, 7, x + 1, 8, c)
	elif kind == "test_paper_detector":       # paper slot with a test strip
		bezel(4, 4, 11, 6)
		box(7, 2, 8, 5, PAPER[1]); box(7, 5, 8, 5, (200, 60, 120))
		bezel(5, 10, 10, 11); box(6, 10, 9, 10, SCREEN[1])
	elif kind == "flow_meter":                # turbine window + flow arrow
		bezel(5, 4, 10, 9)
		for y in range(4, 10):
			px[y][7 + (y % 2)] = BRASS[3]
		box(4, 12, 10, 12, BRASS[4]); px[11][10] = BRASS[4]; px[13][10] = BRASS[4]; px[12][11] = BRASS[4]
	elif kind == "solid_bed_gauge":           # sight glass with settled layers
		bezel(6, 3, 9, 12)
		box(6, 3, 9, 6, GLASS[1]); box(6, 7, 9, 9, (150, 130, 100)); box(6, 10, 9, 12, (100, 84, 64))
		for y in (5, 8, 11):
			px[y][11] = BRASS[4]
	elif kind == "seawater_intake":           # intake grille over a dark throat
		bezel(4, 4, 11, 11)
		for y in (5, 7, 9):
			box(5, y, 10, y, BRASS[3])
		for y in (6, 8, 10):
			box(5, y, 10, y, (30, 70, 110, 255))
	elif kind == "effluent_outfall":          # open pipe mouth with a drip
		bezel(4, 4, 11, 11)
		for y in range(4, 12):
			for x in range(4, 12):
				d = math.hypot(x - 7.5, y - 7.5)
				px[y][x] = BRASS[3] if d > 3.2 else (40, 60, 70) if d > 1.5 else (90, 140, 160)
	elif kind.startswith("hydrogen_burner"):  # burner throat; lit = pale blue hydrogen flame
		bezel(4, 4, 11, 11)
		lit = kind.endswith("_lit")
		for y in range(4, 12):
			for x in range(4, 12):
				d = abs(x - 7.5) + abs(y - 7.5)
				if lit:
					px[y][x] = (235, 245, 255) if d < 2 else (150, 200, 255) if d < 4 else (60, 110, 200) if d < 6 else DARK
				elif (x + y) % 3 == 0:
					px[y][x] = (70, 74, 80)
	return to_image(px)


DIAL = [(214, 206, 184), (238, 232, 214)]
GAUGES = {
	"thermometer": (196, 44, 44), "pressure_gauge": (72, 108, 188), "ph_gauge": (170, 60, 120),
	"baume_gauge": (196, 124, 44), "conductivity_gauge": (62, 158, 110),
	"turbidity_gauge": (150, 133, 78), "liquid_level_gauge": (60, 160, 190),
}


def dial(accent):
	"""Gauge face overlay over the tinted iron housing: a full-face brass-bezelled dial
	centred on the needle pivot (block centre), 7 scale ticks over the 270 deg sweep
	(12 o'clock clockwise to 9 o'clock), the top of the range banded in the gauge's
	colour, a type plate in the unused upper-left quadrant and corner bolts.
	The needle itself is rendered by VesselGaugeRenderer, not drawn here."""
	import math
	px = grid(CLEAR)
	c = 7.5
	face_hi, face_lo = (244, 238, 222), (222, 214, 194)
	ar, ag, ab = accent
	dark_accent = (ar * 3 // 5, ag * 3 // 5, ab * 3 // 5)
	for y in range(N):
		for x in range(N):
			d = math.hypot(x - c, y - c)
			ang = math.degrees(math.atan2(x - c, c - y)) % 360   # 0 = 12 o'clock, clockwise
			if d <= 5.2:
				px[y][x] = face_hi if x + y < 16 else face_lo
				if d > 4.1 and 200 <= ang <= 270:
					px[y][x] = accent if d < 4.7 else dark_accent
			elif d <= 6.3:
				shade = (x - c) + (y - c)                           # lit from the top left
				px[y][x] = BRASS[4] if shade < -4 else BRASS[3] if shade < 0 else BRASS[2] if shade < 4 else BRASS[1]
			elif d <= 7.0:
				px[y][x] = BRASS[0]
	for a in range(0, 271, 45):                                       # scale ticks
		r = math.radians(a)
		x = round(c + 4.4 * math.sin(r)); y = round(c - 4.4 * math.cos(r))
		px[y][x] = DARK
	px[5][5] = px[5][6] = px[6][5] = accent                          # type mark in the unused upper-left quadrant
	for x in (7, 8):
		for y in (7, 8):
			px[y][x] = BRASS[3] if (x, y) == (7, 7) else BRASS[1]       # hub
	for x, y in ((0, 0), (15, 0), (0, 15), (15, 15)):
		px[y][x] = BRASS[2]
	return to_image(px)


def part_face(kind):
	"""Shell-part faces over the tinted iron housing. back = outside of the vessel
	(the pipe or hatch the player connects), front = facing the interior."""
	px = grid(CLEAR)
	frame(px, (True, True, True, True), FRAME_SHADOW)
	import math

	def ring(r_hole, r_in, r_out, hole):
		for y in range(N):
			for x in range(N):
				d = math.hypot(x - 7.5, y - 7.5)
				if d <= r_hole:
					px[y][x] = hole
				elif d <= r_in:
					px[y][x] = BRASS[3] if x + y < 15 else BRASS[1]
				elif d <= r_out:
					px[y][x] = BRASS[0]

	if kind == "side":
		pass
	elif kind == "port":                      # pipe flange with bolt heads
		ring(2.2, 3.8, 4.4, DARK)
		for x, y in ((7, 3), (12, 7), (8, 12), (3, 8)):
			px[y][x] = BRASS[4]
	elif kind == "sparger":                   # perforated plate, holes on a grid
		ring(4.2, 4.9, 5.4, (70, 74, 80))
		for y in range(5, 11, 2):
			for x in range(5, 11, 2):
				px[y][x] = DARK
	elif kind == "nozzle":                    # small dosing nozzle
		ring(1.4, 2.6, 3.2, DARK)
	elif kind == "tray":                      # mesh basket with catalyst pellets
		for y in range(3, 13):
			for x in range(3, 13):
				px[y][x] = BRASS[1] if (x % 3 == 0 or y % 3 == 0) else (60, 70, 50)
		for x, y in ((4, 4), (8, 5), (5, 8), (10, 10), (11, 4), (7, 11)):
			px[y][x] = (200, 170, 70)
	elif kind == "hatch":                     # bolted inspection hatch
		for y in range(4, 12):
			for x in range(4, 12):
				px[y][x] = BRASS[2] if y < 5 or x < 5 else BRASS[1]
		for x, y in ((5, 5), (10, 5), (5, 10), (10, 10)):
			px[y][x] = BRASS[4]
	return to_image(px)


PARTS = {
	"gas_distributor": ("port", "sparger"),
	"metering_inlet": ("port", "nozzle"),
	"catalyst_tray": ("hatch", "tray"),
}


INSTRUMENTS = ("seawater_intake", "plc_controller", "plc_io", "process_state_transmitter",
			   "test_paper_detector", "flow_meter", "solid_bed_gauge", "hydrogen_burner", "hydrogen_burner_lit", "effluent_outfall")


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
	for name, accent in GAUGES.items():
		dial(accent).save(TEX / f"{name}.png")
	for name, (back, front) in PARTS.items():
		part_face("side").save(TEX / f"{name}_side.png")
		part_face(back).save(TEX / f"{name}_back.png")
		part_face(front).save(TEX / f"{name}_front.png")
	for kind in INSTRUMENTS:
		instrument(kind).save(TEX / f"{kind}.png")
	ctrl = controller()
	ctrl.save(TEX / "reactor_controller.png")
	controller(FIRE).save(TEX / "furnace_controller.png")
	controller(CRYSTAL).save(TEX / "crystallizer_controller.png")
	part_face("port").save(TEX / "decant_port.png")
	salt_ore().save(TEX / "salt_ore.png")
	tower_tray().save(TEX / "tower_tray.png")
	tower_jacket().save(TEX / "tower_jacket.png")
	for stage in range(5):
		niter_crust(stage).save(TEX / f"niter_crust_{stage}.png")
	if a.preview:
		bases = [Image.open(v).convert("RGBA") for v in a.vanilla]
		preview(bases, frames, a.preview, ctrl)
