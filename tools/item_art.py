"""Pixel-art item sprites for the chemical solids, their grains and the test papers.

Imported by tools/gen_species.py (the single entry point for item textures). Every
sprite is 16x16, lit from the top left like vanilla items, and coloured from a
five-step ramp derived from one base colour (outline, shadow, mid, light,
highlight; shadows drift towards blue, highlights towards warm white). Objects are
drawn back to front; each gets its own outline, so overlapping pieces stay
readable. Each solid draws in one of a handful of forms (crystals, rock lump,
powder heap, prills, flakes, filter cake, catalyst rings) chosen in FORMS.

Deterministic: every random choice comes from a Random seeded by the item id.
"""
import colorsys
import math
import random

from PIL import Image

N = 16
OUTLINE, SHADOW, MID, LIGHT, HIGH = range(5)


# ------------------------------------------------------------------ palette
def ramp(rgb, metallic=False):
	"""Five RGB tuples, darkest first, around the base colour."""
	r, g, b = ((rgb >> 16) & 255) / 255, ((rgb >> 8) & 255) / 255, (rgb & 255) / 255
	h, l, s = colorsys.rgb_to_hls(r, g, b)
	# leave head-room above near-white bases and foot-room below near-black ones
	l = min(max(l, 0.16), 0.78)
	steps = [-0.42, -0.19, 0.0, 0.10, 0.19] if not metallic else [-0.42, -0.22, 0.0, 0.16, 0.30]
	cool, warm = 0.62, 0.12  # hue targets for shadows / highlights
	out = []
	for i, dl in enumerate(steps):
		ll = min(0.97, max(0.05, l + dl))
		hh = h
		ss = s
		if s > 0.22:
			t = 0.06 if i <= 1 else (0.04 if i >= 3 else 0)
			target = cool if i <= 1 else warm
			d = (target - h + 0.5) % 1.0 - 0.5
			hh = (h + d * t) % 1.0
			ss = min(1.0, s + (0.06 if i <= 1 else -0.05 if i >= 3 else 0))
		else:
			# near-neutral bases keep their own faint tint, a little weaker in the shade
			if i <= 1:
				ss = min(s, 0.1)
		cr, cg, cb = colorsys.hls_to_rgb(hh, ll, ss)
		out.append((round(cr * 255), round(cg * 255), round(cb * 255)))
	return out


# ------------------------------------------------------------------ canvas
class Sprite:
	def __init__(self):
		self.px = [[None] * N for _ in range(N)]

	def put(self, x, y, rgb, a=255):
		if 0 <= x < N and 0 <= y < N:
			self.px[y][x] = (*rgb, a)

	def stamp(self, layer, pal, alpha=255):
		"""Draw a shade-index layer (dict (x,y)->index) with an outline round its edge."""
		for (x, y), i in layer.items():
			edge = any((x + dx, y + dy) not in layer for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
			self.put(x, y, pal[OUTLINE] if edge else pal[i], alpha)

	def image(self):
		img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
		for y in range(N):
			for x in range(N):
				if self.px[y][x]:
					img.putpixel((x, y), self.px[y][x])
		return img


def poly_cells(pts):
	"""Pixels whose centres lie inside the polygon (even-odd)."""
	cells = set()
	for y in range(N):
		for x in range(N):
			cx, cy = x + 0.5, y + 0.5
			inside = False
			j = len(pts) - 1
			for i in range(len(pts)):
				xi, yi = pts[i]
				xj, yj = pts[j]
				if (yi > cy) != (yj > cy) and cx < (xj - xi) * (cy - yi) / (yj - yi) + xi:
					inside = not inside
				j = i
			if inside:
				cells.add((x, y))
	return cells


def face_shade(a, b, c):
	"""Shade index for a triangle facet from its 2D 'normal' (edge winding) vs a top-left light."""
	# pseudo-normal: the facet's centroid offset from the polygon centre is set by the caller;
	# here we use the direction of the edge b->c rotated outward
	nx, ny = (c[1] - b[1]), -(c[0] - b[0])
	ln = math.hypot(nx, ny) or 1
	dot = (-nx - ny) / (ln * 1.414)
	return LIGHT if dot > 0.45 else MID if dot > -0.2 else SHADOW


def auto_shade(cells, rng, speckle=0.0, grain=0.0):
	"""Shade a blob: lit along its top-left rim, shaded along its bottom-right rim."""
	layer = {}
	for x, y in cells:
		i = MID
		up = (x, y - 1) in cells and (x - 1, y) in cells
		down = (x, y + 1) in cells and (x + 1, y) in cells
		up2 = (x, y - 2) in cells and (x - 2, y) in cells
		down2 = (x, y + 2) in cells and (x + 2, y) in cells
		if not up:
			i = HIGH if rng.random() < 0.35 else LIGHT
		elif not up2:
			i = LIGHT
		elif not down:
			i = SHADOW
		elif not down2 and rng.random() < 0.5:
			i = SHADOW
		if grain and rng.random() < grain:
			i = max(SHADOW, min(HIGH, i + rng.choice((-1, 1))))
		if speckle and rng.random() < speckle:
			i = SHADOW
		layer[(x, y)] = i
	return layer


# ------------------------------------------------------------------ primitives
def cube(x, y, s, d):
	"""Oblique cube: front face s x s with its top-left corner at (x, y + d), receding d up-right."""
	layer = {}
	top = poly_cells([(x, y + d), (x + d, y), (x + s + d, y), (x + s, y + d)])
	side = poly_cells([(x + s, y + d), (x + s + d, y), (x + s + d, y + s), (x + s, y + s + d)])
	front = poly_cells([(x, y + d), (x + s, y + d), (x + s, y + s + d), (x, y + s + d)])
	for c in top:
		layer[c] = LIGHT
	for c in side:
		layer[c] = SHADOW
	for c in front:
		layer[c] = MID
	# a bright rim where the front meets the top
	for c in front:
		if (c[0], c[1] - 1) in top and c[0] < x + s - 1:
			layer[c] = HIGH
	return layer


def extrude(front, d, front_shade=MID):
	"""A solid made by pushing the front polygon back along d (up-right): the front face
	plus every side face turned towards d, each shaded by which way it faces."""
	layer = {}
	n = len(front)
	area = sum(front[i][0] * front[(i + 1) % n][1] - front[(i + 1) % n][0] * front[i][1] for i in range(n))
	sides = []
	for i in range(n):
		a, b = front[i], front[(i + 1) % n]
		ex, ey = b[0] - a[0], b[1] - a[1]
		nx, ny = (ey, -ex) if area > 0 else (-ey, ex)  # outward normal (screen coordinates, y down)
		if nx * d[0] + ny * d[1] > 0:
			ln = math.hypot(nx, ny) or 1
			up = -ny / ln
			shade = HIGH if up > 0.85 else LIGHT if up > 0.3 else SHADOW if nx > 0 else MID
			sides.append(([a, b, (b[0] + d[0], b[1] + d[1]), (a[0] + d[0], a[1] + d[1])], shade))
	for pts, shade in sides:
		for c in poly_cells(pts):
			layer[c] = shade
	tops = {c for c, i in layer.items() if i in (HIGH, LIGHT)}
	for c in poly_cells(front):
		layer[c] = front_shade
	for x, y in poly_cells(front):  # the bright edge where the front meets a lit face
		if (x, y - 1) in tops:
			layer[(x, y)] = LIGHT if front_shade == MID else front_shade
	return layer


def prism(x0, y0, x1, y1, w, tip=2.0):
	"""Elongated crystal from base (x0,y0) to pointed tip (x1,y1), width w; split lit/unlit halves."""
	dx, dy = x1 - x0, y1 - y0
	ln = math.hypot(dx, dy)
	ux, uy = dx / ln, dy / ln
	px, py = -uy, ux  # perpendicular
	h = w / 2
	bx, by = x1 - ux * tip, y1 - uy * tip
	pts = [(x0 + px * h, y0 + py * h), (bx + px * h, by + py * h), (x1, y1),
		(bx - px * h, by - py * h), (x0 - px * h, y0 - py * h)]
	cells = poly_cells(pts)
	layer = {}
	for cx, cy in cells:
		side = ((cx + 0.5 - x0) * px + (cy + 0.5 - y0) * py)
		lit = side * (px + py) < 0  # the half facing the top-left
		along = ((cx + 0.5 - x0) * ux + (cy + 0.5 - y0) * uy) / ln
		i = LIGHT if lit else SHADOW if w >= 2.6 else MID
		if abs(side) < 0.6:
			i = HIGH if along > 0.15 else MID
		layer[(cx, cy)] = i
	return layer


def octahedron(cx, cy, r):
	"""Octahedron seen from a corner: four triangular faces around the centre."""
	layer = {}
	t, b, l, rt = (cx, cy - r), (cx, cy + r), (cx - r, cy), (cx + r, cy)
	c = (cx + 0.4, cy - 0.3)
	for pts, i in (([t, l, c], HIGH), ([t, rt, c], LIGHT), ([l, b, c], MID), ([rt, b, c], SHADOW)):
		for cell in poly_cells(pts):
			layer.setdefault(cell, i)
	return layer


def gem(cx, cy, sx, sy, rng):
	"""Triclinic slab (copper sulfate): a skewed hexagon with a bevelled top facet."""
	pts = [(cx - sx, cy - sy * 0.2), (cx - sx * 0.35, cy - sy), (cx + sx * 0.9, cy - sy * 0.75),
		(cx + sx, cy + sy * 0.3), (cx + sx * 0.35, cy + sy), (cx - sx * 0.85, cy + sy * 0.7)]
	cells = poly_cells(pts)
	inner = poly_cells([(cx - sx * 0.45, cy - sy * 0.15), (cx - sx * 0.1, cy - sy * 0.55),
		(cx + sx * 0.5, cy - sy * 0.4), (cx + sx * 0.5, cy + sy * 0.15), (cx + sx * 0.1, cy + sy * 0.5),
		(cx - sx * 0.45, cy + sy * 0.3)])
	layer = {}
	for x, y in cells:
		if (x, y) in inner:
			i = LIGHT
		else:
			i = HIGH if (x + 0.5 - cx) + (y + 0.5 - cy) * 1.2 < -sx * 0.5 else MID if (x - cx) < (y - cy) else SHADOW
		layer[(x, y)] = i
	# a sparkle on the table facet
	ix, iy = min(inner, key=lambda c: c[0] + c[1]) if inner else (int(cx), int(cy))
	layer[(ix + 1, iy + 1)] = HIGH
	return layer


def lump(cx, cy, r, rng, verts=7, rough=0.3):
	"""Faceted rock: an angular polygon split into facets around a ridge point above-left
	of centre; each facet is shaded by the way it faces, with a little surface grit."""
	pts = []
	for k in range(verts):
		a = 2 * math.pi * k / verts + rng.uniform(-0.25, 0.25)
		rr = r * (1 - rough / 2 + rng.random() * rough)
		pts.append((cx + math.cos(a) * rr * 1.1, cy + math.sin(a) * rr * 0.9))
	apex = (cx - r * 0.2, cy - r * 0.25)
	facing = []
	for k in range(verts):
		a, b = pts[k], pts[(k + 1) % verts]
		mx, my = (a[0] + b[0]) / 2 - apex[0], (a[1] + b[1]) / 2 - apex[1]
		facing.append(((-mx - my) / (math.hypot(mx, my) + 1e-6), k))
	# rank the facets towards the light: one highlight, two lit, two mid, the rest shaded
	shades = [HIGH, LIGHT, LIGHT, MID, MID] + [SHADOW] * verts
	layer = {}
	for rank, (_, k) in enumerate(sorted(facing, reverse=True)):
		for cell in poly_cells([apex, pts[k], pts[(k + 1) % verts]]):
			layer.setdefault(cell, shades[rank])
	for c, i in list(layer.items()):
		if rng.random() < 0.14:
			layer[c] = max(SHADOW, min(HIGH, i + rng.choice((-1, 1))))
	return layer


def heap(cx, base, w, h, rng):
	"""Powder heap: a dome on a flat base with a few loose grains around its foot."""
	cells = set()
	for x in range(N):
		for y in range(N):
			dx = (x + 0.5 - cx) / w
			if abs(dx) <= 1:
				top = base - h * (1 - dx * dx) ** 0.8
				if top <= y + 0.5 <= base:
					cells.add((x, y))
	layer = {}
	for x, y in cells:
		dx = (x + 0.5 - cx) / w
		dy = (base - y - 0.5) / h
		lit = -dx * 0.8 + dy * 0.9 + rng.uniform(-0.25, 0.25)
		i = HIGH if lit > 0.95 else LIGHT if lit > 0.45 else MID if lit > -0.1 else SHADOW
		layer[(x, y)] = i
	return layer


def bead(cx, cy, r):
	cells = {(x, y) for x in range(N) for y in range(N) if math.hypot(x + 0.5 - cx, y + 0.5 - cy) <= r}
	layer = {}
	for x, y in cells:
		dx, dy = x + 0.5 - cx, y + 0.5 - cy
		lit = -(dx + dy) / max(r, 1)
		layer[(x, y)] = HIGH if lit > 0.8 else LIGHT if lit > 0.1 else MID if lit > -0.6 else SHADOW
	return layer


def flake(pts, sheen):
	cells = poly_cells(pts)
	layer = {c: MID for c in cells}
	xs = [p[0] for p in pts]
	ys = [p[1] for p in pts]
	cx, cy = sum(xs) / len(xs), sum(ys) / len(ys)
	for x, y in cells:
		d = (x + 0.5 - cx) - (y + 0.5 - cy) * sheen
		if abs(d) < 0.8:
			layer[(x, y)] = HIGH
		elif x + y < cx + cy - 1:
			layer[(x, y)] = LIGHT
		elif x + y > cx + cy + 2:
			layer[(x, y)] = SHADOW
	return layer


def ring_pellet(x, y, w, h):
	"""Catalyst ring: a short cylinder (elliptical lit top, shaded wall) with a dark bore."""
	layer = {}
	ex, ey = x + w / 2, y + 1.5
	for cx in range(N):
		for cy in range(N):
			px, py = cx + 0.5, cy + 0.5
			in_wall = x <= px <= x + w and ey <= py <= ey + h
			in_bottom = ((px - ex) / (w / 2)) ** 2 + ((py - ey - h) / 1.5) ** 2 <= 1
			in_top = ((px - ex) / (w / 2)) ** 2 + ((py - ey) / 1.5) ** 2 <= 1
			if in_top:
				bore = ((px - ex) / (w / 4)) ** 2 + ((py - ey) / 0.8) ** 2 <= 1
				layer[(cx, cy)] = OUTLINE if bore else LIGHT
			elif in_wall or in_bottom:
				layer[(cx, cy)] = MID if px < ex - w / 6 else SHADOW
	return layer


def stamp_bore(sprite, layer, pal):
	sprite.stamp({c: (i if i != OUTLINE else SHADOW) for c, i in layer.items()}, pal)
	for c, i in layer.items():
		if i == OUTLINE:
			sprite.put(*c, pal[OUTLINE])


# ------------------------------------------------------------------ forms
def form_cubic(s, pal, rng, small=False):
	sq = lambda x, y, w: [(x, y), (x + w, y), (x + w, y + w), (x, y + w)]
	if small:
		s.stamp(extrude(sq(2, 8, 4), (2, -2)), pal)
		s.stamp(extrude(sq(8, 9, 3), (2, -2)), pal)
		return
	s.stamp(extrude(sq(5, 4, 6), (3, -3)), pal)
	s.stamp(extrude(sq(1, 8, 5), (2, -2)), pal)
	s.stamp(extrude(sq(8, 11, 4), (2, -2)), pal)


def form_prism(s, pal, rng, small=False, thin=False):
	w = 2.2 if thin else 3.2
	if small:
		s.stamp(prism(4, 13, 8, 4, 2.4), pal)
		s.stamp(prism(8, 13, 12, 7, 2.2), pal)
		return
	s.stamp(prism(3, 15, 4, 3, w), pal)
	s.stamp(prism(9, 15, 13, 4, w), pal)
	s.stamp(prism(6, 15, 8, 1, w + 0.6), pal)
	s.stamp(prism(2, 15, 0.5, 9, w - 0.4), pal) if not thin else None


def form_gem(s, pal, rng, small=False):
	"""Copper sulfate: skewed (triclinic) blocks."""
	if small:
		s.stamp(extrude([(3, 8), (9, 7), (10, 13), (4, 14)], (3, -3)), pal)
		return
	s.stamp(extrude([(1, 10), (6, 9), (7, 14), (2, 15)], (2, -2)), pal)
	s.stamp(extrude([(3, 5), (10, 4), (11, 12), (4, 13)], (4, -3)), pal)


def form_octa(s, pal, rng, small=False):
	if small:
		s.stamp(octahedron(7.5, 8.5, 4), pal)
		return
	s.stamp(octahedron(11, 10, 4), pal)
	s.stamp(octahedron(6.5, 7.5, 6), pal)


def form_lump(s, pal, rng, small=False):
	if small:
		s.stamp(lump(5, 11, 2.6, rng, verts=6), pal)
		s.stamp(lump(10, 10, 3.4, rng, verts=7), pal)
		return
	s.stamp(lump(11.5, 11.5, 3.2, rng, verts=7), pal)
	s.stamp(lump(7, 7.5, 6.2, rng), pal)


def form_coke(s, pal, rng, small=False):
	layer = lump(8, 8, 6.6, rng, verts=10, rough=0.4)
	for c in list(layer):
		if rng.random() < 0.16:
			layer[c] = SHADOW
	s.stamp(layer, pal)
	# pores: dark pits with a lit lower lip
	for _ in range(6):
		x, y = rng.randint(4, 11), rng.randint(4, 11)
		if (x, y) in layer and (x, y + 1) in layer:
			s.put(x, y, pal[OUTLINE])
			s.put(x, y + 1, pal[LIGHT])


def form_heap(s, pal, rng, small=False):
	if small:
		s.stamp(heap(8, 13, 6, 6, rng), pal)
		for x, y in ((2, 12), (13, 11), (12, 13)):
			s.put(x, y, pal[MID])
		return
	s.stamp(heap(8, 14, 7.5, 9, rng), pal)
	for _ in range(5):  # loose grains at the foot
		x = rng.choice((0, 1, 14, 15))
		s.put(x, rng.randint(12, 14), pal[rng.choice((MID, LIGHT))])


def form_prills(s, pal, rng, small=False):
	"""Prilled granules: a heap whose surface is all small beads."""
	layer = heap(8, 12 if small else 14, 5 if small else 7.5, 5 if small else 10, rng)
	for (x, y) in layer:
		layer[(x, y)] = MID
	for (x, y) in list(layer):
		row = y // 3
		if (x + (row % 2) * 2 + 1) % 4 == 0 and y % 3 == 1:
			for (dx, dy), i in (((-1, -1), HIGH), ((0, -1), LIGHT), ((-1, 0), LIGHT), ((1, 1), SHADOW),
					((1, 0), SHADOW), ((0, 1), SHADOW)):
				if (x + dx, y + dy) in layer:
					layer[(x + dx, y + dy)] = i
	s.stamp(layer, pal)


def form_flakes(s, pal, rng, small=False):
	if small:
		s.stamp(flake([(3, 9), (9, 6), (12, 9), (6, 12)], 0.6), pal)
		return
	s.stamp(flake([(1, 11), (7, 8), (10, 12), (4, 15)], 0.6), pal)
	s.stamp(flake([(6, 4), (14, 2), (15, 8), (8, 10)], 0.5), pal)
	s.stamp(flake([(1, 4), (6, 1), (9, 6), (3, 8)], 0.7), pal)


def form_cake(s, pal, rng, small=False):
	layer = extrude([(1, 9), (12, 9), (12, 14), (1, 14)], (3, -4))
	for (x, y), i in list(layer.items()):
		if i in (HIGH, LIGHT):  # the filter cloth's weave pressed into the top
			layer[(x, y)] = LIGHT if (x + 2 * y) % 4 else MID
		elif i == MID and y % 2 == 0:  # laminated, crumbly edge
			layer[(x, y)] = SHADOW if rng.random() < 0.5 else MID
	s.stamp(layer, pal)


def form_rings(s, pal, rng, small=False):
	for x, y in ((8, 1), (1, 3), (9, 8), (2, 10)):
		stamp_bore(s, ring_pellet(x, y, 6, 3), pal)


def form_sulfur(s, pal, rng, small=False):
	if small:
		s.stamp(lump(5.5, 11, 2.6, rng, verts=6), pal)
		s.stamp(lump(10.5, 10, 3.2, rng, verts=7), pal)
		return
	s.stamp(lump(8, 9, 6.4, rng, verts=8), pal)
	s.stamp(prism(5, 9, 6, 2, 2.6, tip=1.5), pal)
	s.stamp(prism(9, 8, 12, 2, 2.4, tip=1.5), pal)


FORMS = {
	"cubic": form_cubic, "prism": form_prism, "needles": lambda s, p, r, small=False: form_prism(s, p, r, small, thin=True),
	"gem": form_gem, "octa": form_octa, "lump": form_lump, "coke": form_coke, "heap": form_heap,
	"prills": form_prills, "flakes": form_flakes, "cake": form_cake, "rings": form_rings, "sulfur": form_sulfur,
}

# solid id -> (form, metallic shading, dirt speckle)
SOLID_FORMS = {
	"rock_salt": ("cubic", False), "potassium_chloride": ("cubic", False), "pyrite": ("cubic", True),
	"potassium_nitrate": ("prism", False), "crude_niter": ("prism", False), "ammonium_chloride": ("prism", False),
	"magnesium_sulfate": ("needles", False),
	"copper_sulfate": ("gem", False), "potassium_alum": ("octa", False),
	"limestone": ("lump", False), "bauxite": ("lump", False), "phosphate_rock": ("lump", False),
	"quicklime": ("lump", False), "manganese_dioxide": ("lump", True), "gypsum": ("lump", False),
	"coke": ("coke", True), "sulfur": ("sulfur", False),
	"slaked_lime": ("heap", False), "sodium_bicarbonate": ("heap", False), "soda_ash": ("heap", False),
	"natron": ("heap", False),
	"aluminium_hydroxide": ("heap", False), "alumina": ("heap", False), "bone_ash": ("heap", False),
	"plant_ash": ("heap", False), "phosphogypsum": ("heap", False), "calcium_sulfite": ("heap", False),
	"copper_carbonate": ("heap", False), "copper_oxide": ("heap", False),
	"caustic_soda": ("prills", False), "ferric_chloride": ("lump", False), "ferrous_sulfate": ("prism", False),
	"zinc_sulfate": ("needles", False), "silver_nitrate": ("flakes", False), "sodium_nitrate": ("cubic", False),
	"sodium_nitrite": ("heap", False), "sodium_sulfite": ("heap", False),
	"barium_carbonate": ("heap", False), "barium_sulfate": ("heap", False), "copper_hydroxide": ("heap", False),
	"iron_hydroxide": ("heap", False), "magnesium_carbonate": ("heap", False), "magnesium_hydroxide": ("heap", False),
	"ferrous_hydroxide": ("heap", False), "nickel_hydroxide": ("heap", False), "calcium_fluoride": ("heap", False),
	"silver_carbonate": ("heap", False), "silver_chloride": ("heap", False), "zinc_hydroxide": ("heap", False),
	"urea": ("prills", False), "ammonium_nitrate": ("prills", False), "superphosphate": ("prills", False),
	"ammonium_sulfate": ("prills", False), "calcium_chloride": ("prills", False),
	"iodine": ("flakes", True), "magnesium_chloride": ("flakes", False),
	"filter_cake": ("cake", False), "vanadium_pentoxide": ("rings", False),
}

# impure solids: a sprinkle of a second colour
DIRT = {"crude_niter": 0x8A7A5A, "phosphate_rock": 0x7A6648, "superphosphate": 0x8C8270, "plant_ash": 0x4A4640,
	"phosphogypsum": 0xA89C88, "bauxite": 0xE0A070}


# sprite colours that differ from the in-fluid tint (coke is silvery grey in hand)
ART_COLOR = {"coke": 0x5E6068, "rock_salt": 0xE6E2DA}


def solid(sid, rgb, small=False):
	form, metallic = SOLID_FORMS[sid]
	rgb = ART_COLOR.get(sid, rgb)
	rng = random.Random(sid + ("/grain" if small else ""))
	s = Sprite()
	FORMS[form](s, ramp(rgb, metallic), rng, small)
	if sid in DIRT:
		dirt = ramp(DIRT[sid])
		for y in range(N):
			for x in range(N):
				p = s.px[y][x]
				if p and p[:3] != ramp(rgb, metallic)[OUTLINE] and rng.random() < 0.12:
					s.put(x, y, dirt[MID if rng.random() < 0.6 else SHADOW])
	return s.image()


# ------------------------------------------------------------------ test papers
PAPER = ramp(0xEEEEEA)
CLIP = ramp(0x6E7480, metallic=True)


# the strip: from its lower end A to its upper end B, half-width W (pixels)
_A, _B, _W = (3.5, 15.0), (11.5, 1.0), 2.4


def _strip_frame():
	dx, dy = _B[0] - _A[0], _B[1] - _A[1]
	ln = math.hypot(dx, dy)
	return dx / ln, dy / ln, ln


def _strip_cells(t0=0.0, t1=1.0, w=_W):
	"""Cells of the strip between fractions t0..t1 of its length (square-cut ends)."""
	ux, uy, ln = _strip_frame()
	px, py = -uy, ux
	a = (_A[0] + ux * ln * t0, _A[1] + uy * ln * t0)
	b = (_A[0] + ux * ln * t1, _A[1] + uy * ln * t1)
	return poly_cells([(a[0] + px * w, a[1] + py * w), (b[0] + px * w, b[1] + py * w),
		(b[0] - px * w, b[1] - py * w), (a[0] - px * w, a[1] - py * w)])


def _coords(x, y):
	"""(along 0..1, across -1..1 with negative on the lit upper-left side) of a cell."""
	ux, uy, ln = _strip_frame()
	rx, ry = x + 0.5 - _A[0], y + 0.5 - _A[1]
	return (rx * ux + ry * uy) / ln, (rx * -uy + ry * ux) / _W


def _edge(cells, x, y):
	return any((x + dx, y + dy) not in cells for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))


def paper(pid, rgb, gas=False):
	"""Indicator strip: pale paper with the reagent pad near its upper end. Wide-range pH
	paper shows its colour scale; gas papers sit in a metal holder at the lower end."""
	s = Sprite()
	strip = _strip_cells()
	layer = {}
	for x, y in strip:
		_, across = _coords(x, y)
		layer[(x, y)] = HIGH if across < -0.25 else LIGHT if across < 0.45 else MID
	s.stamp(layer, PAPER)
	pal = ramp(rgb)
	pad = _strip_cells(0.5, 0.88)
	for x, y in pad:
		if (x, y) not in strip or _edge(strip, x, y):
			continue
		along, across = _coords(x, y)
		if pid == "wide_ph_paper":
			band = [0xD84030, 0xE8A030, 0xE8D040, 0x6BB86B, 0x3070C0][min(4, int((along - 0.5) / 0.38 * 5))]
			s.put(x, y, ramp(band)[LIGHT if across < 0 else MID])
		else:
			s.put(x, y, pal[LIGHT if across < -0.25 else MID if across < 0.45 else SHADOW])
	if gas:
		holder = _strip_cells(-0.02, 0.36, _W + 1.1)
		hl = {}
		for x, y in holder:
			_, across = _coords(x, y)
			hl[(x, y)] = HIGH if -0.9 < across < -0.4 else LIGHT if across < 0 else MID if across < 0.6 else SHADOW
		s.stamp(hl, CLIP)
	return s.image()


def cobalt_glass():
	"""Flame scope: a round cobalt-blue lens in a dark iron ring, on a short handle."""
	s = Sprite()
	iron = ramp(0x4A4E58, metallic=True)
	glass = ramp(0x3A5AC8)
	handle = {}
	for c in prism(2, 14, 7, 9, 2.6, tip=0.01):
		handle[c] = LIGHT if c[0] + c[1] < 16 else SHADOW
	s.stamp(handle, ramp(0x7A5A38))
	cx, cy, r = 9.5, 6.5, 5.6
	ring = {}
	for x in range(N):
		for y in range(N):
			d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
			if d <= r:
				ring[(x, y)] = (LIGHT if (x + y) < cx + cy - 1 else SHADOW) if d > r - 1.6 else None
	s.stamp({c: i for c, i in ring.items() if i is not None} | {c: MID for c, i in ring.items() if i is None}, iron)
	for (x, y), i in ring.items():
		if i is None:
			d = (x + 0.5 - cx) + (y + 0.5 - cy)
			s.put(x, y, glass[HIGH if -5 < d < -3.2 else LIGHT if d < -1 else MID if d < 2.5 else SHADOW], 225)
	return s.image()
