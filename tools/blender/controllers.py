"""Vessel controller models (reactor / furnace / crystallizer / tower / PLC).

    blender -b -P tools/blender/controllers.py [-- --preview DIR]

Each controller is a vanilla-style block model: axis-aligned boxes in 1/16 units with
16 texels per block, so it sits with the gauges, shell parts and vanilla casings. The
front faces north in the model; the blockstate turns it to FACING.

Blender builds the boxes, lays every face out on one texture atlas (1 texel = 1 unit)
and ray-casts ambient occlusion for every texel (mathutils BVH), so recesses, the bezel lip and raised details get
real contact shading. The atlas is then painted per texel from the shared palettes
(brass / iron / glass, as in tools/gen_casing_textures.py) with a pixel-art bevel: no
gradients, every colour comes from a palette ramp. Output:

    models/block/<name>.json            elements + explicit uvs
    textures/block/controller/<name>.png
"""
import json
import math
import pathlib
import sys

import bpy
import numpy as np

ROOT = pathlib.Path(bpy.path.abspath("//")) if bpy.data.filepath else pathlib.Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/chemicaladdon"
MODELS = ASSETS / "models/block"
TEX = ASSETS / "textures/block/controller"
ATLAS = 64  # grown to 128 by pack() when a design does not fit

# ---------------------------------------------------------------- palettes (dark -> light)
IRON = [(52, 56, 64), (78, 84, 94), (108, 114, 124), (140, 146, 156), (174, 180, 188), (206, 210, 216)]
BRASS = [(92, 56, 22), (150, 98, 36), (204, 150, 58), (236, 196, 96), (252, 232, 160)]
DARK = [(16, 16, 18), (28, 28, 32), (42, 42, 48), (58, 58, 66)]
GLASS = [(16, 28, 34), (24, 46, 54), (40, 78, 86), (64, 110, 118), (150, 200, 196)]
LIQUID = [(20, 60, 70), (34, 96, 104), (60, 140, 140), (120, 196, 180)]
SCREEN = [(14, 30, 22), (24, 56, 38), (40, 120, 70), (120, 220, 140)]
FIRE = [(60, 20, 8), (150, 60, 16), (230, 140, 40), (255, 220, 120)]
CRYSTAL = [(30, 40, 60), (90, 120, 170), (170, 200, 240), (240, 250, 255)]
COPPER = [(96, 46, 28), (150, 78, 48), (196, 112, 74), (226, 150, 108)]
LAMP_G = [(30, 60, 24), (90, 170, 60), (190, 240, 140)]
LAMP_A = [(80, 50, 10), (210, 150, 40), (255, 220, 120)]
LAMP_R = [(70, 16, 12), (190, 48, 36), (250, 130, 110)]

# material: (ramp, base index, bevel) -- bevel = lighter top/left texel row, darker bottom/right
MATERIALS = {
	"iron": (IRON, 3, True),
	"brass": (BRASS, 2, True),
	"dark": (DARK, 2, True),
	"glass": (GLASS, 1, False),
	"screen": (SCREEN, 0, False),
	"fire": (FIRE, 1, False),
	"copper": (COPPER, 2, True),
	"lamp_g": (LAMP_G, 1, False),
	"lamp_a": (LAMP_A, 1, False),
	"lamp_r": (LAMP_R, 1, False),
}


class Box:
	def __init__(self, a, b, mat, paint=None):
		self.a, self.b, self.mat = a, b, mat
		self.paint = paint or {}  # face -> fn(s, t, w, h) -> (ramp, index) | None


# ---------------------------------------------------------------- face geometry
# For each face: the corner order and a map from a point to (s, t), s left->right and
# t top->bottom as seen from outside -- the vanilla uv convention, so explicit uvs in
# the JSON need no rotation.
def face_frame(face, a, b):
	(x1, y1, z1), (x2, y2, z2) = a, b
	return {
		"north": ((x2 - x1, y2 - y1), [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)]),
		"south": ((x2 - x1, y2 - y1), [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)]),
		"west": ((z2 - z1, y2 - y1), [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)]),
		"east": ((z2 - z1, y2 - y1), [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)]),
		"up": ((x2 - x1, z2 - z1), [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)]),
		"down": ((x2 - x1, z2 - z1), [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)]),
	}[face]


FACES = ("north", "south", "west", "east", "up", "down")
CULL = {"north": ("z", 0, 0), "south": ("z", 1, 16), "west": ("x", 0, 0), "east": ("x", 1, 16),
		"up": ("y", 1, 16), "down": ("y", 0, 0)}


def on_boundary(face, a, b):
	axis, side, value = CULL[face]
	i = "xyz".index(axis)
	return (b if side else a)[i] == value


# ---------------------------------------------------------------- atlas packing
def pack(boxes):
	global ATLAS
	for size in (64, 128):
		ATLAS = size
		rects = pack_into(boxes)
		if rects:
			return rects
	raise SystemExit("atlas overflow")


def pack_into(boxes):
	"""Shelf-pack every face (1 px padding) into an ATLAS square; returns {(box, face): (x, y, w, h)} or None."""
	items = []
	for bi, box in enumerate(boxes):
		for face in FACES:
			(w, h), _ = face_frame(face, box.a, box.b)
			w, h = math.ceil(w), math.ceil(h)
			if w and h:
				items.append(((bi, face), w, h))
	items.sort(key=lambda it: (-it[2], -it[1]))
	rects, x, y, shelf = {}, 0, 0, 0
	for key, w, h in items:
		if x + w + 2 > ATLAS:
			x, y, shelf = 0, y + shelf, 0
		if y + h + 2 > ATLAS:
			return None
		rects[key] = (x + 1, y + 1, w, h)
		x += w + 2
		shelf = max(shelf, h + 2)
	return rects


# ---------------------------------------------------------------- blender: mesh + AO bake
def mc_to_bl(p):
	x, y, z = p
	return (x / 16, -z / 16, y / 16)


def hemisphere(n=48):
	"""Fixed cosine-weighted directions about +Z (golden-angle spiral): deterministic AO."""
	dirs = []
	for i in range(n):
		r = math.sqrt((i + 0.5) / n)
		a = i * 2.399963229728653
		dirs.append((r * math.cos(a), r * math.sin(a), math.sqrt(max(0.0, 1 - r * r))))
	return dirs


def bake_ao(name, boxes, rects, reach=4.0):
	"""Per-texel ambient occlusion (0 = enclosed, 1 = open) by ray casting against every box
	(mathutils BVH), 2x2 subsamples per texel, rays up to {@code reach} pixels long.
	Also builds the Blender mesh used for the preview render."""
	from mathutils import Vector
	from mathutils.bvhtree import BVHTree
	bpy.ops.wm.read_factory_settings(use_empty=True)
	verts, faces, uvs, info = [], [], [], []
	for bi, box in enumerate(boxes):
		for face in FACES:
			if (bi, face) not in rects:
				continue
			rx, ry, w, h = rects[(bi, face)]
			_, corners = face_frame(face, box.a, box.b)
			idx = []
			for p, (s, t) in zip(corners, [(0, 0), (w, 0), (w, h), (0, h)]):  # TL, TR, BR, BL
				verts.append(mc_to_bl(p))
				uvs.append(((rx + s) / ATLAS, 1 - (ry + t) / ATLAS))
				idx.append(len(verts) - 1)
			faces.append(idx[::-1])  # TL,TR,BR,BL is clockwise from outside -> reverse
			info.append((bi, face, [Vector(mc_to_bl(p)) * 16 for p in corners]))
	tree = BVHTree.FromPolygons([Vector(v) * 16 for v in verts], faces)
	dirs = hemisphere()
	ao = np.ones((ATLAS, ATLAS), dtype=np.float32)
	for bi, face, (tl, tr, br, bl) in info:
		rx, ry, w, h = rects[(bi, face)]
		normal = (bl - tl).cross(tr - tl).normalized()  # right x down points into the face
		tangent = (tr - tl).normalized()
		bitangent = normal.cross(tangent)
		basis = [tangent * d[0] + bitangent * d[1] + normal * d[2] for d in dirs]
		for t in range(h):
			for s in range(w):
				open_rays = 0
				for ss, tt in ((0.25, 0.25), (0.75, 0.25), (0.25, 0.75), (0.75, 0.75)):
					u, v = (s + ss) / w, (t + tt) / h
					p = tl + (tr - tl) * u + (bl - tl) * v + normal * 0.01
					for d in basis:
						hit = tree.ray_cast(p, d, reach)
						open_rays += hit[0] is None
				ao[ry + t, rx + s] = open_rays / (4 * len(basis))
	mesh = bpy.data.meshes.new(name)
	mesh.from_pydata(verts, [], faces)
	uv = mesh.uv_layers.new()
	for poly in mesh.polygons:
		for li in poly.loop_indices:
			uv.data[li].uv = uvs[mesh.loops[li].vertex_index]
	ob = bpy.data.objects.new(name, mesh)
	bpy.context.scene.collection.objects.link(ob)
	mat = bpy.data.materials.new(name)
	mat.use_nodes = True
	ob.data.materials.append(mat)
	return ao, ob


# ---------------------------------------------------------------- painting
def noise(x, y, seed):
	h = (x * 374761393 + y * 668265263 + seed * 2147483647) & 0xFFFFFFFF
	h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
	return (h >> 16) / 65536.0


def paint_atlas(boxes, rects, ao, seed):
	out = np.zeros((ATLAS, ATLAS, 4), dtype=np.uint8)
	for (bi, face), (rx, ry, w, h) in rects.items():
		box = boxes[bi]
		ramp, base, bevel = MATERIALS[box.mat]
		painter = box.paint.get(face) or box.paint.get("*")
		for t in range(-1, h + 1):  # padding ring repeats the edge texel
			for s in range(-1, w + 1):
				cs, ct = min(max(s, 0), w - 1), min(max(t, 0), h - 1)
				picked = painter(cs, ct, w, h) if painter else None
				if picked is not None:
					r, i = picked
				else:
					r, i = ramp, base
					if bevel and w > 2 and h > 2:
						if ct == 0 or cs == 0:
							i += 1
						elif ct == h - 1 or cs == w - 1:
							i -= 1
					if box.mat == "iron" and noise(rx + cs, ry + ct, seed) > 0.94:
						i -= 1
				a = ao[ry + ct, rx + cs]
				i -= 0 if a > 0.7 else 1 if a > 0.45 else 2
				c = r[max(0, min(len(r) - 1, i))]
				out[ry + t, rx + s] = (*c, 255)
	return out


# ---------------------------------------------------------------- design helpers
def housing():
	"""Iron body with a 1 px deep recessed front panel (x/y 2..14) inside a brass bezel."""
	rivet = lambda s, t, w, h: (BRASS, 3) if (s in (1, w - 2) and t in (1, h - 2)) else None
	return [
		Box((0, 0, 1), (16, 16, 16), "iron", {"west": rivet, "east": rivet, "south": rivet}),
		Box((0, 14, 0), (16, 16, 1), "brass", {"north": bezel_bolts}),
		Box((0, 0, 0), (16, 2, 1), "brass", {"north": bezel_bolts}),
		Box((0, 2, 0), (2, 14, 1), "brass"),
		Box((14, 2, 0), (16, 14, 1), "brass"),
	]


def bezel_bolts(s, t, w, h):
	return (DARK, 3) if t == 1 and s in (1, w - 2) else None


def lamp(x, y, mat):
	return Box((x, y, 0), (x + 1, y + 1, 1), mat)


def window(a, b, fill):
	"""A glass pane flush with the bezel, ringed by a 1 px brass frame painted on its border."""
	def paint(s, t, w, h):
		if s == 0 or t == 0 or s == w - 1 or t == h - 1:
			corner = (s in (0, w - 1)) and (t in (0, h - 1))
			return (BRASS, 1 if corner else (3 if t == 0 or s == 0 else 2))
		return fill(s - 1, t - 1, w - 2, h - 2)
	return Box(a, b, "brass", {"north": paint})


# ---------------------------------------------------------------- the five controllers
def reactor():
	def contents(s, t, w, h):
		if (s, t) in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)):
			return (BRASS, 1)               # round the porthole off
		if t >= h // 2:
			return (LIQUID, 2 if t == h // 2 else 1)
		if s == 1 and t == 1:
			return (GLASS, 4)               # glint
		if s == w // 2 and t >= 2:
			return (IRON, 1)                # stirrer shaft
		return (GLASS, 1)
	return housing() + [
		window((4, 5, 0), (12, 13, 1), contents),
		lamp(5, 3, "lamp_g"), lamp(8, 3, "lamp_a"), lamp(11, 3, "lamp_r"),
	]


def furnace():
	def door(s, t, w, h):
		if t in (2, 4, 6) and 1 <= s <= w - 2:
			return (FIRE, 2 if s % 3 else 3)  # glowing vents
		return None
	return housing() + [
		Box((3, 4, 0.5), (13, 12, 1), "dark", {"north": door}),   # door set half a pixel in
		Box((10, 7, 0), (12, 8, 0.5), "brass"),                  # handle
		Box((4, 2, 0), (12, 3, 1), "brass"),                 # ash-pit sill
	]


def crystallizer():
	def frost(s, t, w, h):
		shards = {(1, 5), (1, 4), (2, 3), (2, 4), (2, 5), (2, 2), (4, 5), (4, 4), (4, 3), (3, 5)}
		if (s, t) in shards:
			return (CRYSTAL, 3 if t <= 3 else 2)
		if t == h - 1:
			return (CRYSTAL, 1)
		return (GLASS, 1 if (s + t) % 5 else 2)
	clamp = lambda s, t, w, h: (BRASS, 2) if t in (2, h - 3) else None
	return housing() + [
		window((6, 4, 0), (13, 13, 1), frost),
		Box((3, 3, 0), (5, 13, 1), "copper", {"north": clamp}),  # cooling-water riser with clamps
		lamp(8, 2, "lamp_g"), lamp(10, 2, "lamp_a"),
	]


def tower():
	def stages(s, t, w, h):
		if t in (3, 7):
			return (BRASS, 2)                # tray marks
		if t >= 9:
			return (LIQUID, 1)
		if t in (5, 6) or t == 2:
			return (LIQUID, 2 if t != 2 else 3)
		return (GLASS, 1)
	return housing() + [
		window((6, 2, 0), (10, 14, 1), stages),
		lamp(3, 11, "lamp_g"), lamp(3, 8, "lamp_g"), lamp(3, 5, "lamp_a"),
		lamp(12, 11, "lamp_g"), lamp(12, 8, "lamp_a"), lamp(12, 5, "lamp_r"),
	]


def plc():
	def screen(s, t, w, h):
		if s == 0 or t == 0 or s == w - 1 or t == h - 1:
			return (DARK, 1)
		if t in (2, 4) and 1 <= s <= (w - 3 if t == 2 else w - 5):
			return (SCREEN, 3)
		return (SCREEN, 1 if (s + t) % 7 else 2)
	keys = [lamp(x, y, m) for y, row in ((5, "brass brass brass lamp_g"), (3, "brass brass brass lamp_r"))
			for x, m in zip((4, 6, 8, 11), row.split())]
	return housing() + [Box((3, 7, 0), (13, 13, 1), "dark", {"north": screen})] + keys


DESIGNS = {
	"reactor_controller": reactor,
	"furnace_controller": furnace,
	"crystallizer_controller": crystallizer,
	"tower_controller": tower,
	"plc_controller": plc,
}


# ---------------------------------------------------------------- output
def model_json(name, boxes, rects):
	k = 16 / ATLAS
	elements = []
	for bi, box in enumerate(boxes):
		faces = {}
		for face in FACES:
			if (bi, face) not in rects:
				continue
			rx, ry, w, h = rects[(bi, face)]
			f = {"uv": [rx * k, ry * k, (rx + w) * k, (ry + h) * k], "texture": "#atlas"}
			if on_boundary(face, box.a, box.b):
				f["cullface"] = face
			faces[face] = f
		elements.append({"from": list(box.a), "to": list(box.b), "faces": faces})
	tex = f"chemicaladdon:block/controller/{name}"
	return {"parent": "minecraft:block/block", "textures": {"particle": tex, "atlas": tex}, "elements": elements}


def save_png(path, rgba):
	img = bpy.data.images.new(path.stem, ATLAS, ATLAS, alpha=True)
	img.pixels[:] = (rgba[::-1].astype(np.float32) / 255).ravel()
	img.filepath_raw = str(path)
	img.file_format = "PNG"
	img.save()


def preview(name, ob, png, out_dir):
	"""Nearest-filtered render with Minecraft face shading (up 1.0, N/S 0.8, E/W 0.6, down 0.5)."""
	scene = bpy.context.scene
	img = bpy.data.images.load(str(png))
	mat = ob.data.materials[0]
	nt = mat.node_tree
	nt.nodes.clear()
	tex = nt.nodes.new("ShaderNodeTexImage")
	tex.image = img
	tex.interpolation = "Closest"
	geo = nt.nodes.new("ShaderNodeNewGeometry")
	sep = nt.nodes.new("ShaderNodeSeparateXYZ")
	nt.links.new(geo.outputs["Normal"], sep.inputs[0])

	def term(axis, weight):
		sq = nt.nodes.new("ShaderNodeMath")
		sq.operation = "MULTIPLY"
		nt.links.new(sep.outputs[axis], sq.inputs[0])
		nt.links.new(sep.outputs[axis], sq.inputs[1])
		mul = nt.nodes.new("ShaderNodeMath")
		mul.operation = "MULTIPLY"
		nt.links.new(sq.outputs[0], mul.inputs[0])
		mul.inputs[1].default_value = weight
		return mul

	add = nt.nodes.new("ShaderNodeMath")
	add.operation = "ADD"
	nt.links.new(term("X", 0.6).outputs[0], add.inputs[0])
	nt.links.new(term("Y", 0.8).outputs[0], add.inputs[1])
	up = nt.nodes.new("ShaderNodeMath")
	up.operation = "MULTIPLY_ADD"  # z^2 * (0.75 + 0.25 * sign(z))
	sign = nt.nodes.new("ShaderNodeMath")
	sign.operation = "SIGN"
	nt.links.new(sep.outputs["Z"], sign.inputs[0])
	w = nt.nodes.new("ShaderNodeMath")
	w.operation = "MULTIPLY_ADD"
	nt.links.new(sign.outputs[0], w.inputs[0])
	w.inputs[1].default_value = 0.25
	w.inputs[2].default_value = 0.75
	zz = term("Z", 1.0)
	nt.links.new(zz.outputs[0], up.inputs[0])
	nt.links.new(w.outputs[0], up.inputs[1])
	nt.links.new(add.outputs[0], up.inputs[2])
	shade = nt.nodes.new("ShaderNodeMixRGB")
	shade.blend_type = "MULTIPLY"
	shade.inputs[0].default_value = 1
	nt.links.new(tex.outputs[0], shade.inputs[1])
	nt.links.new(up.outputs[0], shade.inputs[2])
	emit = nt.nodes.new("ShaderNodeEmission")
	nt.links.new(shade.outputs[0], emit.inputs[0])
	out = nt.nodes.new("ShaderNodeOutputMaterial")
	nt.links.new(emit.outputs[0], out.inputs[0])

	cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
	scene.collection.objects.link(cam)
	cam.data.type = "ORTHO"
	cam.data.ortho_scale = 1.9
	import mathutils
	centre = mathutils.Vector((0.5, -0.5, 0.5))
	cam.location = centre + mathutils.Vector((-1.6, 2.2, 1.7))  # front (north = Blender +Y), west face, top
	cam.rotation_euler = (centre - cam.location).to_track_quat("-Z", "Y").to_euler()
	scene.camera = cam
	scene.render.engine = "CYCLES"
	scene.cycles.device = "CPU"
	scene.world = bpy.data.worlds.new("w")
	scene.cycles.samples = 4
	scene.cycles.use_denoising = False
	scene.view_settings.view_transform = "Standard"
	scene.world.color = (0.62, 0.66, 0.72)
	scene.render.resolution_x = scene.render.resolution_y = 512
	scene.render.filepath = str(out_dir / f"{name}.png")
	bpy.ops.render.render(write_still=True)


def main():
	argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
	out_dir = pathlib.Path(argv[argv.index("--preview") + 1]) if "--preview" in argv else None
	TEX.mkdir(parents=True, exist_ok=True)
	for seed, (name, design) in enumerate(DESIGNS.items()):
		boxes = design()
		rects = pack(boxes)
		ao, ob = bake_ao(name, boxes, rects)
		png = TEX / f"{name}.png"
		save_png(png, paint_atlas(boxes, rects, ao, seed))
		(MODELS / f"{name}.json").write_text(json.dumps(model_json(name, boxes, rects), indent=2) + "\n")
		if out_dir:
			out_dir.mkdir(parents=True, exist_ok=True)
			preview(name, ob, png, out_dir)
		print(f"[controllers] {name}: {len(boxes)} boxes")


main()
