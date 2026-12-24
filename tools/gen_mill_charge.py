#!/usr/bin/env python3
"""Bakes how balls and rods move in the mills, so that the game only plays it back.

Runs the simulation in mill_charge.c (needs gcc, numpy, scipy) for two speeds of the driving cogwheel
and for a stopped drum, cuts out a stretch that ends as it began and writes it to
assets/chemicaladdon/mill/<name>.bin. Bodies of one size look alike, so the end needs only match the
start up to swapping them; what difference is left is worked off over the last frames.

Format, big endian: int frames, int bodies, float frames per second, float cogwheel rpm, a byte per
body (size class), then (frames + 1) x bodies shorts x, y, z (1/1500 of a model unit, from the middle
of the charge) and spin (65536 to the turn). The last frame is the first one with bodies swapped.

<name>.hits holds what is heard of the same loop. The simulation reports every impact; over the blended
frames, where bodies are moved off their simulated paths, the impacts are fitted to the paths shown.
Format, big endian: int impacts, (frames + 1) bytes of rolling (how much the bodies move against what
they lie on, squared scale), then per impact in order of time: int time (1/1000 frame), byte kind
(KINDS below), byte strength (closing speed times reduced mass, 255 = the hardest blow, squared scale).
"""
import os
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
DEBUG = os.environ.get("MILL_DEBUG")  # directory to leave paths and impacts in, for tools/check_mill_sound.py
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
# kinds of impact: two large bodies, a large and a small, two small, lining by a large, by a small, end wall likewise
KINDS = 7
LINING, END = -1, -2
QUIET = 4  # units/s, as in mill_charge.c; slower contacts belong to the rolling
SHARP = 20  # units/s; a change of velocity within a frame that catches the eye
TOUCH = .4  # units; bodies in contact in the simulation are drawn no further apart than this between frames
HARDEST = {"ball_mill": 1100, "rod_mill": 170}
ROLLING = {"ball_mill": 80000, "rod_mill": 3500}


def simulate(exe, rods, length, sizes, rpm, record):
    n = sum(k for _, k in sizes)
    args = [exe, rods, RADIUS, length, rpm / 3, 9, record, FPS, 7] + [x for s in sizes for x in s]
    done = subprocess.run([str(a) for a in args], capture_output=True, text=True, check=True)
    return (np.array(done.stdout.split(), dtype=float).reshape(-1, n, 4),
            np.array(done.stderr.split(), dtype=float).reshape(-1, 5)[:, :4])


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
    return cut, start, swap


def gaps(place, radii, length):
    """Room between each body and every other, the lining and the end walls; bodies x (bodies + 2)."""
    apart = np.sqrt(((place[:, None, :3] - place[None, :, :3]) ** 2).sum(2)) - radii[:, None] - radii[None, :]
    apart[np.tril_indices(len(radii))] = 99
    lining = RADIUS - radii - np.hypot(place[:, 0], place[:, 1])
    end = np.full(len(radii), 99.) if length is None else length / 2 - radii - np.abs(place[:, 2])
    return np.column_stack([apart, end, lining])  # so that END and LINING index them


def impacts(hits, run, cut, start, swap, radii, length):
    """Rows of time in frames, body, what it hits, closing speed, for the loop as it is shown."""
    frames = len(cut) - 1
    hits = hits.copy()
    hits[:, 0] = hits[:, 0] * FPS - start
    hits = hits[(hits[:, 0] >= 0) & (hits[:, 0] < frames)]
    free = frames - BLEND
    kept = [hits[hits[:, 0] < free]]
    shown = np.concatenate([cut, cut[1:3][:, swap]])  # on into the next round
    room = np.array([gaps(f, radii, length) for f in shown[free - 1:]])
    was = np.array([gaps(f, radii, length) for f in run[start + free - 1:start + frames + 2]])
    turn = np.sqrt(((np.diff(shown[free - 2:, :, :3], 2, axis=0) * FPS + [0, 157 / FPS, 0]) ** 2).sum(2))

    def beside(k, body):
        other = int(np.minimum(room[k, body], np.append(room[k, :, body], [99, 99])).argmin())
        return other if other < len(radii) else other - len(radii) - 2

    moved = []
    for time, i, j, speed in hits[hits[:, 0] >= free]:
        i, j, k = int(i), int(j), int(time) - free + 1
        x = time - int(time)
        blow = speed
        # the pair still meets there, faster or slower by what the blend adds
        speed += ((room[k, i, j] - room[k + 1, i, j]) - (was[k, i, j] - was[k + 1, i, j])) * FPS
        if min(room[k, i, j] * (1 - x) + room[k + 1, i, j] * x, room[k, i, j], room[k + 1, i, j]) < TOUCH and speed > QUIET:
            moved.append((time, i, j, speed))
            continue
        # moved apart, but a body may still be seen to turn: then it struck what it is drawn next to
        near = k + round(x)
        for body in (i, j) if j >= 0 else (i,):
            if turn[near - 1:near + 1, body].max() < SHARP: continue
            moved.append((time, body, beside(near, body), blow))
            break
    new = 0
    for k in range(1, len(room) - 1):
        before, after = (room[k - 1] - room[k]) * FPS, (room[k] - room[k + 1]) * FPS
        for i, j in np.argwhere((room[k] < TOUCH) & (before > 2 * QUIET) & (before - after > .6 * before)):
            time = free - 1 + k + np.clip(room[k, i, j] / before[i, j] * FPS, -.5, .5)
            j = j if j < len(radii) else j - len(radii) - 2
            if time >= frames or any(abs(t - time) < 1.5 and {a, b} == {i, j} for t, a, b, _ in moved): continue
            moved.append((time, i, j, before[i, j]))
            new += 1
    for k, body in np.argwhere(turn > 1.25 * SHARP):
        time = free - 1 + k
        if not free <= time < frames or any(abs(t - time) <= 1 and body in (a, b) for t, a, b, _ in moved): continue
        moved.append((time, body, beside(k, body), turn[k, body] / 1.3))  # bounces give back about .3
        new += 1
    print(f"  {len(hits)} impacts, of {int((hits[:, 0] >= free).sum())} in the blend {len(moved) - new} stay and {new} are new, {len(moved)} in all")
    out = np.concatenate(kept + [np.array(moved)])
    return out[np.argsort(out[:, 0], kind="stable")]


def rolling(cut, swap, radii, length, mass, drum):
    """Per frame, the speeds at which bodies pass what they touch, weighted by mass."""
    around = np.concatenate([cut[-2:-1][:, np.argsort(swap)], cut, cut[1:2][:, swap]])[:, :, :3]
    out = []
    for k in range(1, len(around) - 1):
        place, speed = around[k], (around[k + 1] - around[k - 1]) * FPS / 2
        i, j = np.nonzero(gaps(place, radii, length) < .15)
        body = j < len(radii)
        wall = np.stack([-drum * place[i, 1], drum * place[i, 0], 0 * i], 1)
        other = np.where(body[:, None], speed[np.minimum(j, len(radii) - 1)], wall)
        out.append((np.sqrt(((speed[i] - other) ** 2).sum(1)) * mass[i]).sum())
    return np.array(out)


def write_hits(name, mill, hits, level, classes, mass):
    i, j = hits[:, 1].astype(int), hits[:, 2].astype(int)
    body = j >= 0
    reduced = np.where(body, mass[i] * mass[j] / (mass[i] + mass[j]), mass[i])
    kind = np.where(body, classes[i] + classes[j], np.where(j == LINING, 3, 5) + classes[i])
    squared = lambda x, top: np.clip(np.round(np.sqrt(x / top) * 255), 0, 255).astype(np.uint8)
    rows = np.zeros(len(hits), dtype=[("time", ">i4"), ("kind", "u1"), ("strength", "u1")])
    rows["time"], rows["kind"], rows["strength"] = np.minimum(np.round(hits[:, 0] * 1000), (len(level) - 1) * 1000 - 1), kind, squared(reduced * hits[:, 3], HARDEST[mill])
    (OUT / f"{name}.hits").write_bytes(struct.pack(">i", len(hits)) + squared(level, ROLLING[mill]).tobytes() + rows.tobytes())
    print(f"  {name}.hits {len(hits)} impacts, hardest {(reduced * hits[:, 3]).max():.0f}, rolling {level.min():.0f} to {level.max():.0f}")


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
            still = simulate(exe, rods, length, sizes, 0, .1)[0][-1:]
            write(name + "_rest", np.concatenate([still, still]), classes, 0)
            radii = np.concatenate([np.full(n, r) for r, n in sizes])
            for speed, rpm in SPEEDS.items():
                jobs.append(pool.submit(bake, exe, name, speed, rpm, rods, length, sizes, symmetry, classes, radii))
        for job in jobs:
            job.result()


def bake(exe, name, speed, rpm, rods, length, sizes, symmetry, classes, radii):
    run, hits = simulate(exe, rods, length, sizes, rpm, 75)
    length = None if rods else length
    cut, start, swap = loop(run, classes, radii, length, int(LOOP[speed] * FPS), symmetry)
    write(f"{name}_{speed}", cut, classes, rpm)
    mass = radii ** (2 if rods else 3)
    hits = impacts(hits, run, cut, start, swap, radii, length)
    write_hits(f"{name}_{speed}", name, hits, rolling(cut, swap, radii, length, mass, rpm / 3 * np.pi / 30), classes, mass)
    if DEBUG: np.savez(Path(DEBUG) / f"{name}_{speed}.npz", cut=cut, swap=swap, hits=hits, radii=radii)


if __name__ == "__main__":
    main()
