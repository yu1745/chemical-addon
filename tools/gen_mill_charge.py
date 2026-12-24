#!/usr/bin/env python3
"""Bakes how balls and rods move in the mills, so that the game only plays it back.

Runs the simulation in mill_charge.c (needs gcc, numpy, scipy) for two speeds of the driving cogwheel
and for a stopped drum, cuts out a stretch that ends as it began and writes it to
assets/chemicaladdon/mill/<name>.bin. Bodies of one size look alike, so the end needs only match the
start up to swapping them; what difference is left is worked off over the last frames.

Format, big endian: int frames, int bodies, float frames per second, float cogwheel rpm, a byte per
body (size class), then (frames + 1) x bodies shorts x, y, z (1/1500 of a model unit, from the middle
of the charge) and spin (65536 to the turn). The last frame is the first one with bodies swapped.
"""
import struct
import subprocess
import tempfile
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np
from scipy.optimize import linear_sum_assignment
from scipy.spatial.distance import cdist

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/assets/chemicaladdon/mill"
FPS = 24
BLEND = 26
RADIUS = 17.5
# name: rods?, length of the space, [(radius, number)], symmetry of the drawn body about its axis
CHARGES = {
    "ball_mill": (0, 24, [(2.7, 26), (2.1, 54)], np.pi / 2),
    "rod_mill": (1, 40, [(1.7, 24), (1.35, 16)], np.pi / 4),
}
SPEEDS = {"slow": 32, "fast": 64}  # cogwheel rpm; the drum turns at a third
LOOP = {"slow": 7.0, "fast": 6.0}


def simulate(exe, rods, length, sizes, rpm, record):
    n = sum(k for _, k in sizes)
    args = [exe, rods, RADIUS, length, rpm / 3, 9, record, FPS, 7] + [x for s in sizes for x in s]
    text = subprocess.run([str(a) for a in args], capture_output=True, text=True, check=True).stdout
    return np.array(text.split(), dtype=float).reshape(-1, n, 4)


def loop(run, classes, radii, length, frames, symmetry):
    """Cut about `frames` frames so that the frame after the last is the first, bodies swapped."""
    best = None
    speed = np.diff(run[:, :, :3], axis=0)
    apart = 1e6 * (classes[:, None] != classes[None, :])
    for size in range(frames - 24, frames + 25, 6):
        for start in range(0, len(run) - size - 2, 3):
            # position and velocity should both fit
            cost = apart + (cdist(run[start + size, :, :3], run[start, :, :3], "sqeuclidean")
                            + 4 * cdist(speed[start + size], speed[start], "sqeuclidean"))
            i, j = linear_sum_assignment(cost)
            total = cost[i, j].sum()
            if best is None or total < best[0]:
                best = total, start, j, size
    total, start, swap, frames = best
    cut = run[start:start + frames + 1].copy()
    gap = cut[0][swap] - cut[-1]
    gap[:, 3] = (gap[:, 3] + symmetry / 2) % symmetry - symmetry / 2
    for k in range(BLEND + 1):
        x = k / BLEND
        cut[frames - BLEND + k] += gap * x * x * (3 - 2 * x)
        if k < BLEND:
            part(cut[frames - BLEND + k], radii, length)
    shift = np.sqrt((gap[:, :3] ** 2).sum(1))
    print(f"  start {start}, {frames} frames, mean shift {shift.mean():.2f} units, worst {shift.max():.2f}, "
          f"worst step {np.sqrt((np.diff(cut[-BLEND - 1:, :, :3], axis=0) ** 2).sum(2)).max():.2f} (free run {np.sqrt((speed ** 2).sum(2)).max():.2f})")
    return cut


def part(frame, radii, length):
    """Push overlapping bodies apart, back inside the drum."""
    flat = np.array([1, 1, 0 if length is None else 1])
    for _ in range(60):
        away = frame[:, None, :3] - frame[None, :, :3]
        far = np.sqrt((away ** 2).sum(2)) + np.eye(len(radii)) * 1e6
        lap = np.clip(radii[:, None] + radii[None, :] - far, 0, None)
        frame[:, :3] += ((away / far[:, :, None]) * (lap * .45)[:, :, None]).sum(1).clip(-.6, .6) * flat
        out = np.hypot(frame[:, 0], frame[:, 1])
        frame[:, :2] *= np.minimum(1, (RADIUS - radii) / np.maximum(out, 1e-6))[:, None]
        if length is not None:
            frame[:, 2] = np.clip(frame[:, 2], radii - length / 2, length / 2 - radii)


def write(name, cut, classes, rpm):
    frames = len(cut) - 1
    data = struct.pack(">iiff", frames, len(classes), FPS, rpm) + bytes(classes.astype(np.uint8))
    place = np.clip(np.round(cut[:, :, :3] * 1500), -32768, 32767).astype(np.int64)
    spin = np.round(cut[:, :, 3:] / (2 * np.pi) * 65536).astype(np.int64)
    both = np.concatenate([place, spin], 2) & 0xFFFF
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f"{name}.bin").write_bytes(data + both.astype(">u2").tobytes())
    print(f"  {name}.bin {len(data) + both.size * 2} bytes, {frames} frames, {len(classes)} bodies")


def main():
    with tempfile.TemporaryDirectory() as tmp, ProcessPoolExecutor(4) as pool:
        jobs = []
        exe = Path(tmp) / "mill_charge"
        subprocess.run(["gcc", "-O3", "-march=native", "-ffast-math", "-o", exe, ROOT / "tools/mill_charge.c", "-lm"], check=True)
        for name, (rods, length, sizes, symmetry) in CHARGES.items():
            classes = np.concatenate([np.full(n, k) for k, (_, n) in enumerate(sizes)])
            print(name)
            still = simulate(exe, rods, length, sizes, 0, .1)[-1:]
            write(name + "_rest", np.concatenate([still, still]), classes, 0)
            radii = np.concatenate([np.full(n, r) for r, n in sizes])
            for speed, rpm in SPEEDS.items():
                jobs.append(pool.submit(bake, exe, name, speed, rpm, rods, length, sizes, symmetry, classes, radii))
        for job in jobs:
            job.result()


def bake(exe, name, speed, rpm, rods, length, sizes, symmetry, classes, radii):
    run = simulate(exe, rods, length, sizes, rpm, 75)
    write(f"{name}_{speed}", loop(run, classes, radii, None if rods else length, int(LOOP[speed] * FPS), symmetry), classes, rpm)


if __name__ == "__main__":
    main()
