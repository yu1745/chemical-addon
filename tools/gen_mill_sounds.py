#!/usr/bin/env python3
"""Synthesises what one impact in the mills sounds like; needs numpy and ffmpeg (libvorbis).

Each body rings in its own modes: small steel balls clack, long rods clang lower and longer, the lining
under a blow gives a dull thud. The shell in between takes the edge off everything. The game mixes
these grains in the rhythm of the impacts baked by gen_mill_charge.py (MillVoice.java).

assets/chemicaladdon/sounds/<mill>.ogg: grains of equal length one after the other, by kind of impact
(KINDS in gen_mill_charge.py), soft then hard, four variants of each; then BED seconds of rolling that
loop. The lengths are repeated in MillVoice.java.
"""
import subprocess
from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/chemicaladdon/sounds"
RATE = 44100
VARIANTS = 4
BED = 2
GRAIN = {"ball_mill": .2, "rod_mill": .5}
KINDS = {"ball_mill": 7, "rod_mill": 5}

# partials of a free steel bar in bending and of a chunky ball or shell plate, relative to the lowest
BAR = np.array([1, 2.76, 5.40, 8.93, 13.34])
BALL = np.array([1, 1.51, 1.93, 2.45, 3.1])
PLATE = np.array([1, 1.58, 2.24, 2.92, 3.6, 4.5])


def modes(rng, time, base, ratios, ring, tilt):
    """Decaying partials; ring: seconds in which the lowest falls to 1/e, higher ones sooner."""
    out = np.zeros(len(time))
    for ratio in ratios:
        # nothing is quite round: each partial is a close pair that beats
        for detune in (1, 1 + rng.uniform(.004, .012)):
            pitch = base * ratio * detune * rng.uniform(.985, 1.015)
            out += (rng.uniform(.5, 1) * ratio ** -tilt * np.sin(2 * np.pi * pitch * time + rng.uniform(0, 2 * np.pi))
                    * np.exp(-time / (ring / ratio ** .8)))
    return out


def lowpass(x, cut, order=2):
    """What the shell lets through, without shifting anything in time."""
    f = np.fft.rfftfreq(2 * len(x), 1 / RATE)
    return np.fft.irfft(np.fft.rfft(x, 2 * len(x)) / (1 + (f / cut) ** (2 * order)) ** .5)[:len(x)]


def grain(rng, mill, kind, hard):
    time = np.arange(int(GRAIN[mill] * RATE)) / RATE
    rods = mill == "rod_mill"
    pitch = rng.uniform(.93, 1.07)
    if kind < 3:  # body on body
        if rods:
            base, ratios, ring, tilt = (310, 350, 395)[kind], BAR, .13, .2
        else:
            base, ratios, ring, tilt = (1150, 1330, 1520)[kind], BALL, .022, .7
        x = modes(rng, time, base * pitch, ratios, ring, tilt if hard else tilt + .5)
        x += .35 * modes(rng, time, (170 if rods else 330) * pitch, PLATE[:3], .03, 1)  # the heap takes it up
        cut = (3600 if hard else 2200) if rods else (4200 if hard else 2700)
    else:
        small, end = (kind - 3) % 2, kind >= 5
        base = (92 if rods else 150) * (1.15 if small else 1) * (1.45 if end else 1)
        x = modes(rng, time, base * pitch, PLATE, .075 if rods else .045, 1.1)
        body, ratios, ring = (330 * (1 + .15 * small), BAR, .08) if rods else (1200 * (1 + .15 * small), BALL, .012)
        x += (.35 if hard else .18) * modes(rng, time, body * pitch, ratios, ring, 1)
        cut = 2000 if hard else 1200
    rise = .0012 if hard else .0025  # a duller blow lasts longer
    x *= np.minimum(1, time / rise) * np.minimum(1, (time[-1] - time) / .03)
    x = lowpass(x, cut)
    x[-200:] *= np.linspace(1, 0, 200)
    return x / np.sqrt((x ** 2).sum() / RATE) * (.032 if rods else .022)  # equal energy; blows differ by gain


def bed(rng, mill):
    """Rolling and sliding: a soft rumble, seamless as it is made of whole periods."""
    f = np.fft.rfftfreq(BED * RATE, 1 / RATE)
    middle, wide = (170, .75) if mill == "rod_mill" else (300, .7)
    level = np.exp(-(np.log(np.maximum(f, 1) / middle) / wide) ** 2 / 2) / np.sqrt(np.maximum(f, 20))
    x = np.fft.irfft(level * np.exp(2j * np.pi * rng.random(len(f))), BED * RATE)
    return x / np.sqrt((x ** 2).mean()) * .12


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for mill in GRAIN:
        rng = np.random.default_rng(5)
        grains = [grain(rng, mill, kind, hard) for kind in range(KINDS[mill]) for hard in (0, 1) for _ in range(VARIANTS)]
        rumble = bed(rng, mill)
        x = np.concatenate([*grains, rumble, rumble[:RATE // 10]])  # the codec blurs the very end
        peak = np.abs(x).max()
        assert peak < 1, peak
        file = OUT / f"{mill}.ogg"
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                        "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", "-c:a", "libvorbis", "-q:a", "5", file],
                       input=x.astype("<f4").tobytes(), check=True)
        print(f"{file.name}: {file.stat().st_size} bytes, {len(x) / RATE:.1f} s, peak {peak:.2f}")


if __name__ == "__main__":
    main()
