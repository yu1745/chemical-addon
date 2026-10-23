#!/usr/bin/env python3
"""Chamfered corner-column model for assembled vessel shells (plans/near-term.md, 倒角成类圆柱).

Writes Forge OBJ models (loader "forge:obj", block units 0..1, flip_v false so v=0 is
the top of the texture) for the outer corner at south-east (+X +Z); the blockstate turns
it to the other three corners.

The column is cut along the full diagonal from (1, 0) to (0, 1), leaving a triangular
prism. Exact vertices mean no gaps where the corner meets its two neighbours. UVs follow
vanilla face conventions, and the diagonal runs u = 1 -> 0 from its north-east end to
its south-west end, so the texture continues seamlessly from the east face of the
neighbour to the north onto the diagonal and on into the south face of the neighbour to
the west.

    python3 tools/gen_chamfer_obj.py
"""
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/assets/chemicaladdon/models/block"

A0, B0, C0 = (0, 0, 0), (1, 0, 0), (0, 0, 1)
A1, B1, C1 = (0, 1, 0), (1, 1, 0), (0, 1, 1)
R = 0.7071067811865476

# (normal, [(vertex, (u, v)), ...]) counter-clockwise seen from outside
FACES = [
	((0, 0, -1), [(B0, (0, 1)), (A0, (1, 1)), (A1, (1, 0)), (B1, (0, 0))]),   # north: u = 1 - x
	((-1, 0, 0), [(A0, (0, 1)), (C0, (1, 1)), (C1, (1, 0)), (A1, (0, 0))]),   # west: u = z
	((R, 0, R), [(C0, (0, 1)), (B0, (1, 1)), (B1, (1, 0)), (C1, (0, 0))]),    # diagonal
	((0, 1, 0), [(A1, (0, 0)), (C1, (0, 1)), (B1, (1, 0))]),                  # up: u = x, v = z
	((0, -1, 0), [(A0, (0, 1)), (B0, (1, 1)), (C0, (0, 0))]),                 # down: u = x, v = 1 - z
]


def write_obj(name, materials):
	verts, uvs, normals, lines = [], [], [], [f"mtllib {name}.mtl"]

	def index(table, item):
		if item not in table:
			table.append(item)
		return table.index(item) + 1

	body = []
	for mat in materials:
		body += [f"o {mat}", f"usemtl {mat}"]
		for normal, corners in FACES:
			n = index(normals, normal)
			body.append("f " + " ".join(f"{index(verts, v)}/{index(uvs, uv)}/{n}" for v, uv in corners))
	lines += [f"v {x} {y} {z}" for x, y, z in verts]
	lines += [f"vt {u} {v}" for u, v in uvs]
	lines += [f"vn {x} {y} {z}" for x, y, z in normals]
	(OUT / f"{name}.obj").write_text("\n".join(lines + body) + "\n")
	mtl = []
	for mat in materials:
		mtl += [f"newmtl {mat}", f"map_Kd #{mat}"]
		if mat == "base":
			mtl.append("forge_TintIndex 0")
	(OUT / f"{name}.mtl").write_text("\n".join(mtl) + "\n")


if __name__ == "__main__":
	write_obj("vessel_chamfer", ["base"])
	write_obj("vessel_chamfer_stained", ["base", "stain"])
