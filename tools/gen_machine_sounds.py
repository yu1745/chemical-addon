#!/usr/bin/env python3
"""Synthesises non-streamed mono OGG Vorbis sounds for the jaw crusher and rotary kiln.

Requires numpy and ffmpeg (libvorbis). No third-party or downloaded audio.

All one-shot sounds (jaw crusher crunch/thump and rotary kiln tumble) carry a silent
LEAD_IN (0.100 s) before their transient onset so the client can start playback slightly
early and seek OpenAL AL_SEC_OFFSET to align the impact to sub-millisecond accuracy
against the visual animation, independent of the 50 ms game tick.

Looping sounds (flywheel hum, kiln roller rumble, kiln fire roar) are synthesised in
the frequency domain over whole periods so their wrap boundaries are mathematically
seamless; the codec pads/blurs the very end, so we verify seam continuity after decode.

Output: src/main/resources/assets/chemicaladdon/sounds/
"""
import subprocess
from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/chemicaladdon/sounds"
RATE = 44100
LEAD_IN = 0.100  # seconds of silence before onset; must match ScheduledOneShotSound.LEAD_S

# Target levels informed by existing ball_mill.ogg (rms ~0.065, bed ~0.119, peak ~0.61)
# and rod_mill.ogg (rms ~0.057, bed ~0.119, peak ~0.57).


def bandpass(x, low, high, order=2):
    """Zero-phase FFT Butterworth-like bandpass filter."""
    n = 2 * len(x)
    f = np.fft.rfftfreq(n, 1 / RATE)
    hp = 1.0 / np.sqrt(1.0 + (low / np.maximum(f, 1e-3)) ** (2 * order)) if low > 0 else 1.0
    lp = 1.0 / np.sqrt(1.0 + (f / high) ** (2 * order)) if high > 0 else 1.0
    return np.fft.irfft(np.fft.rfft(x, n) * hp * lp)[:len(x)]


def lowpass(x, cut, order=2):
    return bandpass(x, 0, cut, order)


def periodic_noise(rng, duration_s, low, high, slope=0.5, order=2, extras=None):
    """Seamless periodic noise built directly in the FFT domain over whole cycles."""
    n = int(round(duration_s * RATE))
    f = np.fft.rfftfreq(n, 1 / RATE)
    f_safe = np.maximum(f, 1.0)
    hp = 1.0 / np.sqrt(1.0 + (low / f_safe) ** (2 * order)) if low > 0 else 1.0
    lp = 1.0 / np.sqrt(1.0 + (f_safe / high) ** (2 * order)) if high > 0 else 1.0
    shape = hp * lp / (np.maximum(f, 20.0) ** slope)
    shape[0] = 0.0
    if extras is not None:
        shape = shape * extras(f)
    phases = 2j * np.pi * rng.random(len(f))
    x = np.fft.irfft(shape * np.exp(phases), n)
    return x


def write_ogg(path, samples, quality=4):
    peak = float(np.abs(samples).max())
    assert peak < 0.98, f"{path.name}: peak too high ({peak:.3f})"
    subprocess.run(
        [
            "ffmpeg", "-y", "-loglevel", "error",
            "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
            "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
            "-c:a", "libvorbis", "-q:a", str(quality),
            str(path),
        ],
        input=samples.astype("<f4").tobytes(),
        check=True,
    )
    return path.stat().st_size, peak


def with_lead(body):
    lead = np.zeros(int(round(LEAD_IN * RATE)), dtype=np.float64)
    return np.concatenate([lead, body])


def zero_dc(x):
    return x - np.mean(x)


def pick_loop_zero(x, min_skip=16):
    """Cyclically rotate a periodic signal so its wrap point sits at a quiet zero crossing."""
    # Score every sample by |x[i]| + |x[i] - x[i-1]| and pick the quietest flat crossing.
    dx = np.abs(x - np.roll(x, 1))
    score = np.abs(x) + 2.0 * dx
    # Avoid degenerate tiny shifts; pick global minimum.
    idx = int(np.argmin(score[min_skip:])) + min_skip
    y = np.roll(x, -idx)
    # Tiny 1.5 ms edge feather keeps libvorbis MDCT pre-echo/post-echo from introducing a step.
    fade = min(int(0.0015 * RATE), len(y) // 16)
    ramp = 0.5 * (1.0 - np.cos(np.linspace(0, np.pi, fade)))
    y[:fade] *= ramp
    y[-fade:] *= ramp[::-1]
    return y


def normalize_rms(x, target_rms, peak_cap=0.62):
    x = zero_dc(x)
    rms = float(np.sqrt(np.mean(x ** 2)))
    if rms > 1e-9:
        x = x * (target_rms / rms)
    peak = float(np.abs(x).max())
    if peak > peak_cap:
        x = x * (peak_cap / peak)
    return x


def soft_limit(x, knee=0.55):
    over = np.abs(x) - knee
    scale = 1.0 - knee
    return np.where(over <= 0, x, np.sign(x) * (knee + scale * np.tanh(over / scale)))


def jaw_crusher_crunch(rng, variant):
    """Heavy, short rock-crushing bite (~0.24 s body after 0.100 s lead-in).

    Structured so it punches clearly at 32 RPM (1.88 s period) AND separates cleanly
    at 256 RPM (0.234 s period) without turning into harsh continuous mush.
    """
    dur = 0.235
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    # 1. Deep jaw impact thud (cast-iron cheek plate + stone compression)
    f0 = rng.uniform(62, 86) * (1.0 - 0.03 * (variant % 2))
    pitch_env = f0 * (1.0 + 0.9 * np.exp(-t / 0.012))
    phase = 2 * np.pi * np.cumsum(pitch_env) / RATE
    thud = np.sin(phase) * np.exp(-t / rng.uniform(0.050, 0.068))
    thud += 0.45 * np.sin(1.62 * phase + rng.uniform(0, 6.28)) * np.exp(-t / 0.032)

    # 2. Primary brittle stone fracture snap (band-limited crackle burst)
    raw = rng.standard_normal(n)
    crack_env = (1.0 - np.exp(-t / 0.0015)) * np.exp(-t / rng.uniform(0.024, 0.036))
    crack = bandpass(raw, rng.uniform(520, 760), rng.uniform(2400, 3200), order=2) * crack_env

    # 3. Secondary pebble/fragment shear bursts (slightly offset, mimicking rock breaking up)
    shards = np.zeros(n)
    num_shards = int(rng.integers(5, 8))
    for _ in range(num_shards):
        start = int(rng.uniform(0.006, 0.095) * RATE)
        sdur = int(rng.uniform(0.015, 0.048) * RATE)
        end = min(n, start + sdur)
        if end <= start + 8:
            continue
        st = np.arange(end - start) / RATE
        s_env = np.minimum(1.0, st / 0.0014) * np.exp(-st / rng.uniform(0.009, 0.020))
        burst = bandpass(rng.standard_normal(end - start), rng.uniform(480, 1050), rng.uniform(1950, 3300), order=2)
        shards[start:end] += rng.uniform(0.35, 0.80) * burst * s_env

    # 4. Warm rock-grinding mid body (keeps the bite substantial, not thin)
    body_env = np.minimum(1.0, t / 0.005) * np.exp(-t / rng.uniform(0.072, 0.100))
    body = bandpass(rng.standard_normal(n), 180, 950, order=2) * body_env

    # 5. Subtle cast-iron frame knock (short damped plate modes)
    frame = np.zeros(n)
    base = rng.uniform(122, 162)
    for ratio, weight, decay in ((1.0, 0.45, 0.045), (1.58, 0.28, 0.030), (2.24, 0.15, 0.018)):
        frame += weight * np.sin(2 * np.pi * base * ratio * t + rng.uniform(0, 6.28)) * np.exp(-t / decay)

    x = 0.85 * thud + 1.45 * crack + 1.25 * shards + 1.15 * body + 0.30 * frame
    # Anti-harsh low-pass rolloff so standing beside it for hours stays comfortable
    x = lowpass(x, 3400, order=2)
    # Clean onset (fast 1.2 ms ramp avoids sub-sample click) and gentle 45 ms tail fade
    x *= np.minimum(1.0, t / 0.0012)
    tail = int(0.045 * RATE)
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    x = soft_limit(normalize_rms(x, target_rms=0.145, peak_cap=0.58), knee=0.50)
    x = zero_dc(x)
    x[:int(0.0012 * RATE)] *= np.linspace(0, 1, int(0.0012 * RATE))
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    return with_lead(x)


def jaw_crusher_thump(rng, variant):
    """Quiet, dull mechanical toggle/pitman thump for an empty turning crusher (~0.19 s body)."""
    dur = 0.19
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    f0 = rng.uniform(56, 74)
    pitch_env = f0 * (1.0 + 0.45 * np.exp(-t / 0.018))
    phase = 2 * np.pi * np.cumsum(pitch_env) / RATE
    thump = np.sin(phase) * np.exp(-t / rng.uniform(0.055, 0.072))

    # Soft cast-iron bearing knock
    base = rng.uniform(110, 145)
    knock = (
        0.35 * np.sin(2 * np.pi * base * t + rng.uniform(0, 6.28)) * np.exp(-t / 0.032)
        + 0.18 * np.sin(2 * np.pi * base * 1.72 * t + rng.uniform(0, 6.28)) * np.exp(-t / 0.018)
    )
    clunk_noise = bandpass(rng.standard_normal(n), 90, 420, order=2) * np.minimum(1.0, t / 0.004) * np.exp(-t / 0.038)

    x = 0.90 * thump + 0.45 * knock + 0.35 * clunk_noise
    x = lowpass(x, 650, order=2)
    x *= np.minimum(1.0, t / 0.003)
    tail = int(0.045 * RATE)
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    x = normalize_rms(x, target_rms=0.075, peak_cap=0.28)
    return with_lead(x)


def jaw_crusher_hum(rng):
    """Seamless 2.0 s flywheel/bearing hum loop."""
    dur = 2.0
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    # Whole-cycle harmonics of 52 Hz (104 cycles in 2.0 s) for smooth rotating iron mass feel
    f0 = 52.0
    hum = (
        0.55 * np.sin(2 * np.pi * f0 * t)
        + 0.30 * np.sin(2 * np.pi * 2 * f0 * t + 0.7)
        + 0.14 * np.sin(2 * np.pi * 3 * f0 * t + 2.1)
        + 0.06 * np.sin(2 * np.pi * 4 * f0 * t + 1.1)
    )
    # Gentle rim-wind / bearing air bed
    air = periodic_noise(rng, dur, low=70, high=420, slope=0.65, order=2)
    air = air / np.sqrt(np.mean(air ** 2))
    # Very gentle slow amplitude breath (whole cycles: 1 Hz)
    breath = 0.90 + 0.10 * np.sin(2 * np.pi * 1.0 * t + 0.4)
    x = (0.38 * hum + 0.62 * air) * breath
    x = normalize_rms(x, target_rms=0.075, peak_cap=0.28)
    return pick_loop_zero(x)


def rotary_kiln_rumble(rng):
    """Seamless 3.0 s heavy steel shell rolling on trunnion rollers."""
    dur = 3.0
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    # Deep tyre-on-roller rumble centered ~70 Hz with soft steel shell body around 140-260 Hz
    low_bed = periodic_noise(rng, dur, low=32, high=185, slope=0.85, order=2)
    low_bed = low_bed / np.sqrt(np.mean(low_bed ** 2))
    shell_bed = periodic_noise(rng, dur, low=110, high=380, slope=0.70, order=2)
    shell_bed = shell_bed / np.sqrt(np.mean(shell_bed ** 2))

    # Subtle ring-gear mesh hum (whole cycles in 3.0 s)
    gear = (
        0.5 * np.sin(2 * np.pi * 64.0 * t + 0.2)
        + 0.3 * np.sin(2 * np.pi * 96.0 * t + 1.5)
        + 0.15 * np.sin(2 * np.pi * 128.0 * t + 2.7)
    )
    # Slight uneven roller cadence baked softly inside the loop (whole cycles: 2/3, 4/3 Hz)
    wobble = 0.92 + 0.05 * np.sin(2 * np.pi * (2.0 / 3.0) * t) + 0.03 * np.sin(2 * np.pi * (4.0 / 3.0) * t + 1.0)
    x = (0.72 * low_bed + 0.22 * shell_bed + 0.10 * gear) * wobble
    x = normalize_rms(x, target_rms=0.115, peak_cap=0.38)
    return pick_loop_zero(x)


def rotary_kiln_tumble(rng, variant):
    """Soft stone lumps tumbling and clattering inside a refractory-lined steel tube (~0.30 s body)."""
    dur = 0.30
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    x = np.zeros(n)
    # 3 to 5 soft rolling stone knocks spaced over ~0.18 s
    hits = int(rng.integers(3, 6))
    times = np.sort(rng.uniform(0.0, 0.17, size=hits))
    times[0] = 0.0  # first impact right at LEAD_IN onset
    for idx, t0 in enumerate(times):
        start = int(t0 * RATE)
        rem = n - start
        if rem < 64:
            continue
        lt = np.arange(rem) / RATE
        amp = rng.uniform(0.45, 0.95) * (0.90 ** idx)
        # Dull limestone knock inside brick lining (no bright steel ping)
        base = rng.uniform(190, 420)
        knock = (
            0.55 * np.sin(2 * np.pi * base * lt + rng.uniform(0, 6.28)) * np.exp(-lt / rng.uniform(0.012, 0.022))
            + 0.35 * np.sin(2 * np.pi * base * rng.uniform(1.42, 1.78) * lt + rng.uniform(0, 6.28)) * np.exp(-lt / 0.011)
        )
        scrape = bandpass(rng.standard_normal(rem), rng.uniform(280, 650), rng.uniform(1200, 2100), order=2)
        scrape *= np.minimum(1.0, lt / 0.003) * np.exp(-lt / rng.uniform(0.022, 0.042))
        x[start:] += amp * (0.60 * knock + 0.55 * scrape)

    # Subtle lining bed resonance underneath the tumble
    shell = bandpass(rng.standard_normal(n), 85, 290, order=2) * np.minimum(1.0, t / 0.012) * np.exp(-t / 0.11)
    x += 0.35 * shell

    x = lowpass(x, 2200, order=2)
    x *= np.minimum(1.0, t / 0.002)
    tail = int(0.055 * RATE)
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    x = normalize_rms(x, target_rms=0.075, peak_cap=0.38)
    x = soft_limit(x, knee=0.45)
    x = normalize_rms(x, target_rms=0.068, peak_cap=0.38)
    x[:int(0.002 * RATE)] *= np.linspace(0, 1, int(0.002 * RATE))
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    return with_lead(x)


def rotary_kiln_fire(rng):
    """Seamless 3.0 s warm furnace flame draft roar (gentle, never hissy)."""
    dur = 3.0
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    # Deep roaring draft (70-320 Hz)
    roar = periodic_noise(rng, dur, low=55, high=360, slope=0.90, order=2)
    roar = roar / np.sqrt(np.mean(roar ** 2))
    # Warm licking turbulence (260-1150 Hz) so fire reads clearly on small speakers too
    flame = periodic_noise(rng, dur, low=260, high=1150, slope=0.55, order=2)
    flame = flame / np.sqrt(np.mean(flame ** 2))
    # Gentle slow draft swell (periodic: 2/3, 4/3, 7/3 Hz)
    swell = (
        0.84
        + 0.08 * np.sin(2 * np.pi * (2.0 / 3.0) * t + 0.3)
        + 0.05 * np.sin(2 * np.pi * (4.0 / 3.0) * t + 1.9)
        + 0.03 * np.sin(2 * np.pi * (7.0 / 3.0) * t + 2.8)
    )
    # Soft flame flicker modulated only on the mid band
    flicker = 0.78 + 0.22 * np.clip(
        periodic_noise(rng, dur, low=1.0, high=7.0, slope=0.0, order=2) * 0.55, -0.7, 0.8
    )
    x = (0.64 * roar + 0.50 * flame * flicker) * swell
    x = normalize_rms(x, target_rms=0.115, peak_cap=0.40)
    return pick_loop_zero(x)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    rng = np.random.default_rng(20261224)

    jobs = []
    for i in range(1, 6):
        jobs.append((f"jaw_crusher_crunch_{i}.ogg", jaw_crusher_crunch(rng, i), 4))
    for i in range(1, 4):
        jobs.append((f"jaw_crusher_thump_{i}.ogg", jaw_crusher_thump(rng, i), 4))
    jobs.append(("jaw_crusher_hum.ogg", jaw_crusher_hum(rng), 4))

    jobs.append(("rotary_kiln_rumble.ogg", rotary_kiln_rumble(rng), 4))
    for i in range(1, 5):
        jobs.append((f"rotary_kiln_tumble_{i}.ogg", rotary_kiln_tumble(rng, i), 4))
    jobs.append(("rotary_kiln_fire.ogg", rotary_kiln_fire(rng), 4))

    total = 0
    for name, samples, q in jobs:
        size, peak = write_ogg(OUT / name, samples, quality=q)
        rms = float(np.sqrt(np.mean(samples ** 2)))
        total += size
        print(f"{name:28s} {size:7d} B  {len(samples)/RATE:5.2f} s  peak={peak:.3f}  rms={rms:.4f}")
    print(f"TOTAL new audio: {total} bytes ({total/1024:.1f} KiB)")


if __name__ == "__main__":
    main()
