#!/usr/bin/env python3
"""Writes models/block/mill_ball.obj: a cube blown up to a sphere, three by three quads a side, smooth normals.

The balls are drawn without their spin, so the reflection painted on them stays upright."""
from pathlib import Path

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/chemicaladdon/models/block"
RADIUS, N = 2.7 / 16, 3
SIDES = [((1, 0, 0), (0, 1, 0)), ((-1, 0, 0), (0, 0, 1)), ((0, 1, 0), (0, 0, 1)),
         ((0, -1, 0), (1, 0, 0)), ((0, 0, 1), (1, 0, 0)), ((0, 0, -1), (0, 1, 0))]


def cross(a, b):
    return a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]


def main():
    points, uvs, faces = [], [], []
    for out, u in SIDES:
        v, first = cross(out, u), len(points) + 1
        for i in range(N + 1):
            for j in range(N + 1):
                a, b = 2 * i / N - 1, 2 * j / N - 1
                # evens out the quads: https://mathproofs.blogspot.com/2005/07/mapping-cube-to-sphere.html
                x, y, z = (out[k] + a * u[k] + b * v[k] for k in range(3))
                points.append((x * (1 - y * y / 2 - z * z / 2 + y * y * z * z / 3) ** .5,
                               y * (1 - z * z / 2 - x * x / 2 + z * z * x * x / 3) ** .5,
                               z * (1 - x * x / 2 - y * y / 2 + x * x * y * y / 3) ** .5))
                x, y, z = points[-1]
                uvs.append((.5 + .35 * (x + z), .5 + .49 * y))  # the texture runs from top to bottom
        for i in range(N):
            for j in range(N):
                c = first + i * (N + 1) + j
                faces.append((c, c + N + 1, c + N + 2, c + 1))
    text = ["mtllib mill_ball.mtl", "o ball"]
    text += ["v " + " ".join(f"{.5 + RADIUS * c:.5f}" for c in p) for p in points]
    text += [f"vt {u:.4f} {v:.4f}" for u, v in uvs]
    text += ["vn " + " ".join(f"{c:.4f}" for c in p) for p in points]
    text += ["usemtl ball"] + ["f " + " ".join(f"{c}/{c}/{c}" for c in f) for f in faces]
    (OUT / "mill_ball.obj").write_text("\n".join(text) + "\n")
    (OUT / "mill_ball.mtl").write_text("newmtl ball\nmap_Kd #ball\n")


if __name__ == "__main__":
    main()
