#!/usr/bin/env python3
"""Checks the impacts baked by gen_mill_charge.py against the paths the game draws.

usage: MILL_DEBUG=<dir> python3 tools/gen_mill_charge.py && python3 tools/check_mill_track.py <dir>
Forth: the bodies of every strong impact must be drawn touching at its time (within half a frame) and lose at
least half the closing speed of the impact at a frame next to it. Back: every sharp turn in a drawn path must have an impact of that body. Times are in ms at the
speed of the recording.
"""
import sys
from pathlib import Path

import numpy as np

from gen_mill_charge import BLEND, CHARGES, FPS, RADIUS, TOUCH

STRONG = 15  # closing speed, units/s
SHARP = 25  # change of velocity from frame to frame, units/s
MS = 1000 / FPS


def gap(track, i, j, times, radii, length):
    """Drawn room between i and j at times in frames, straight between frames as the game does."""
    k = np.clip(times.astype(int), 0, len(track) - 2)
    x = (times - k)[:, None]
    a = track[k, i, :3] * (1 - x) + track[k + 1, i, :3] * x
    if j == -1: return RADIUS - radii[i] - np.hypot(a[:, 0], a[:, 1])
    if j == -2: return length / 2 - radii[i] - np.abs(a[:, 2])
    b = track[k, j, :3] * (1 - x) + track[k + 1, j, :3] * x
    return np.sqrt(((a - b) ** 2).sum(1)) - radii[i] - radii[j]


def forth(track, frames, hits, radii, length, shift=0):
    """shift: look that many frames beside the impacts, to see how often that finds a contact by chance"""
    rows = []
    for time, i, j, speed in hits[hits[:, 3] > STRONG]:
        i, j = int(i), int(j)
        time += shift
        if shift and time > frames - 1: continue
        if time < 1.5: continue  # looked at from the end of the loop, see below
        frame = np.arange(int(time) - 1, int(time) + 4)
        room = gap(track, i, j, frame.astype(float), radii, length)
        closing = -np.diff(room) * FPS  # constant from frame to frame
        # the path drawn bends at a frame: the one of the two before and the two after with the hardest stop
        drop = closing[:-1] - closing[1:]
        best = drop.argmax()
        touch = gap(track, i, j, np.linspace(time - .5, time + .5, 21), radii, length).min() < TOUCH
        rows.append((time, touch, drop[best] > .5 * speed, (frame[best + 1] - time) * MS))
    rows = np.array(rows)
    if shift:
        print(f"  {'by chance':12} {len(rows):5} moments {shift} frames after them: touching {rows[:, 1].mean():.1%}, both {(rows[:, 1] * rows[:, 2]).mean():.1%}")
        return
    where = {"simulated": rows[:, 0] < frames - BLEND, "blended": (rows[:, 0] >= frames - BLEND) & (rows[:, 0] < frames - 1),
             "across join": rows[:, 0] >= frames - 1}
    for name, w in where.items():
        r = rows[w]
        if not len(r): continue
        good = (r[:, 1] > 0) & (r[:, 2] > 0)
        off = np.abs(r[good, 3])
        print(f"  {name:12} {len(r):5} strong impacts: touching {r[:, 1].mean():.1%}, closing speed lost there {r[:, 2].mean():.1%}, both {good.mean():.1%};"
              f" off by {np.median(off):.0f} ms median, {np.percentile(off, 95):.0f} ms 95 %, {off.max():.0f} ms worst")


def back(track, frames, hits, radii):
    speed = np.diff(track[:, :, :3], axis=0) * FPS
    turn = np.sqrt(((np.diff(speed, axis=0) + np.array([0, 157 / FPS, 0])) ** 2).sum(2))  # between frames k - 1, k and k + 1
    for name, first, last in (("simulated", 1, frames - BLEND), ("blended", frames - BLEND, frames - 1), ("across join", frames - 1, frames + 1)):
        sharp = missed = 0
        worst = 0
        for k in range(first, last):
            for i in np.nonzero(turn[k - 1] > SHARP)[0]:
                sharp += 1
                if not ((np.abs(hits[:, 0] - k) <= 1.05) & ((hits[:, 1] == i) | (hits[:, 2] == i))).any():
                    missed += 1
                    worst = max(worst, turn[k - 1, i])
        print(f"  {name:12} {sharp:5} sharp turns, {missed} without an impact" + (f", the sharpest {worst:.0f} units/s" if missed else ""))


def main():
    for file in sorted(Path(sys.argv[1]).glob("*mill_*.npz")):
        d = np.load(file)
        cut, swap, hits, radii = d["cut"], d["swap"], d["hits"], d["radii"]
        frames = len(cut) - 1
        track = np.concatenate([cut, cut[1:9][:, swap]])
        # the start of the loop once more behind its end, under the numbers bodies have there
        new = np.append(np.argsort(swap), [-2, -1])
        head = hits[hits[:, 0] < 2.5].copy()
        head[:, 0] += frames
        for c in (1, 2): head[:, c] = new[head[:, c].astype(int)]
        hits = np.concatenate([hits, head])
        length = CHARGES[file.stem.rsplit("_", 1)[0]][1]
        print(file.stem)
        forth(track, frames, hits, radii, length)
        forth(track, frames, hits, radii, length, 5)
        back(track, frames, hits, radii)


if __name__ == "__main__":
    main()
