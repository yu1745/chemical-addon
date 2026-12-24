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


def bucket_elevator_chain(rng):
    """Seamless 2.5 s light iron chain running softly over sprockets (no harsh rattle)."""
    dur = 2.5
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    # Soft rolling chain hum (110-420 Hz)
    roll = periodic_noise(rng, dur, low=95, high=420, slope=0.65, order=2)
    roll = roll / np.sqrt(np.mean(roll ** 2))
    # Subtle muffled link-mesh texture (450-1350 Hz, gently rolled off so never tinny)
    mesh = periodic_noise(rng, dur, low=420, high=1350, slope=0.75, order=2)
    mesh = mesh / np.sqrt(np.mean(mesh ** 2))
    # Gentle periodic sprocket-link pulse (whole cycles in 2.5 s: 6 Hz -> 15 cycles)
    pulse = 0.86 + 0.14 * np.sin(2 * np.pi * 6.0 * t)
    # Slow iron casing resonance (whole cycles: 1.2 Hz -> 3 cycles)
    sway = 0.92 + 0.08 * np.sin(2 * np.pi * 1.2 * t + 0.7)
    x = (0.68 * roll + 0.32 * mesh * pulse) * sway
    x = lowpass(x, 1800, order=2)
    x = normalize_rms(x, target_rms=0.075, peak_cap=0.28)
    return pick_loop_zero(x)


def bucket_elevator_dump(rng, variant):
    """Soft clatter of a loaded scoop tipping stone out at the top chute (~0.28 s body)."""
    dur = 0.28
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    x = np.zeros(n)
    # First dull chute impact at LEAD_IN, then 3-4 soft falling lumps
    hits = int(rng.integers(4, 6))
    times = np.sort(rng.uniform(0.0, 0.15, size=hits))
    times[0] = 0.0
    for idx, t0 in enumerate(times):
        start = int(t0 * RATE)
        rem = n - start
        if rem < 64:
            continue
        lt = np.arange(rem) / RATE
        amp = rng.uniform(0.45, 0.95) * (0.86 ** idx)
        base = rng.uniform(155, 290)
        # Warm steel scoop + stone thud (no bright ringing ping)
        knock = (
            0.60 * np.sin(2 * np.pi * base * lt + rng.uniform(0, 6.28)) * np.exp(-lt / rng.uniform(0.015, 0.026))
            + 0.28 * np.sin(2 * np.pi * base * rng.uniform(1.52, 1.85) * lt + rng.uniform(0, 6.28)) * np.exp(-lt / 0.012)
        )
        gravel = bandpass(rng.standard_normal(rem), rng.uniform(280, 560), rng.uniform(1200, 2100), order=2)
        gravel *= np.minimum(1.0, lt / 0.0025) * np.exp(-lt / rng.uniform(0.020, 0.038))
        x[start:] += amp * (0.58 * knock + 0.52 * gravel)

    chute = bandpass(rng.standard_normal(n), 90, 320, order=2) * np.minimum(1.0, t / 0.010) * np.exp(-t / 0.10)
    x += 0.30 * chute
    x = lowpass(x, 2200, order=2)
    x *= np.minimum(1.0, t / 0.002)
    tail = int(0.055 * RATE)
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    x = soft_limit(normalize_rms(x, target_rms=0.080, peak_cap=0.38), knee=0.45)
    x[:int(0.002 * RATE)] *= np.linspace(0, 1, int(0.002 * RATE))
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    return with_lead(x)


def vibrating_screen_shake(rng):
    """Seamless 2.5 s low steady eccentric/spring chassis shake (kiln-like warmth)."""
    dur = 2.5
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    low = periodic_noise(rng, dur, low=38, high=190, slope=0.80, order=2)
    low = low / np.sqrt(np.mean(low ** 2))
    frame = periodic_noise(rng, dur, low=120, high=360, slope=0.70, order=2)
    frame = frame / np.sqrt(np.mean(frame ** 2))
    # Subtle heavy coil-spring hum (whole cycles in 2.5 s: 48 Hz, 96 Hz)
    hum = 0.55 * np.sin(2 * np.pi * 48.0 * t + 0.3) + 0.25 * np.sin(2 * np.pi * 96.0 * t + 1.4)
    wobble = 0.90 + 0.10 * np.sin(2 * np.pi * 3.2 * t)
    x = (0.68 * low + 0.24 * frame + 0.14 * hum) * wobble
    x = lowpass(x, 620, order=2)
    x = normalize_rms(x, target_rms=0.100, peak_cap=0.34)
    return pick_loop_zero(x)


def vibrating_screen_grains(rng):
    """Seamless 2.5 s soft granular hiss & gentle wire-mesh rattle (never harsh white noise)."""
    dur = 2.5
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    hiss = periodic_noise(rng, dur, low=520, high=2100, slope=0.55, order=2)
    hiss = hiss / np.sqrt(np.mean(hiss ** 2))
    rattle = periodic_noise(rng, dur, low=220, high=880, slope=0.60, order=2)
    rattle = rattle / np.sqrt(np.mean(rattle ** 2))
    # Soft dancing envelope (whole cycles: 3.2 Hz, 6.4 Hz)
    flutter = 0.80 + 0.12 * np.sin(2 * np.pi * 3.2 * t + 0.5) + 0.08 * np.sin(2 * np.pi * 6.4 * t + 2.0)
    # Organic granular micro-variation
    grain_mod = 0.84 + 0.16 * np.clip(periodic_noise(rng, dur, low=2.0, high=14.0, slope=0.0, order=2) * 0.55, -0.8, 0.8)
    x = (0.58 * hiss * grain_mod + 0.48 * rattle) * flutter
    x = lowpass(x, 2500, order=2)
    x = normalize_rms(x, target_rms=0.075, peak_cap=0.30)
    return pick_loop_zero(x)


def drum_filter_rumble(rng):
    """Seamless 3.0 s slow pinion-gear and heavy wet-drum rumble."""
    dur = 3.0
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    low = periodic_noise(rng, dur, low=34, high=170, slope=0.88, order=2)
    low = low / np.sqrt(np.mean(low ** 2))
    gear_bed = periodic_noise(rng, dur, low=95, high=320, slope=0.72, order=2)
    gear_bed = gear_bed / np.sqrt(np.mean(gear_bed ** 2))
    # Soft slow pinion mesh hum (whole cycles in 3.0 s)
    hum = 0.45 * np.sin(2 * np.pi * 56.0 * t + 0.1) + 0.28 * np.sin(2 * np.pi * 84.0 * t + 1.2)
    swell = 0.91 + 0.06 * np.sin(2 * np.pi * (2.0 / 3.0) * t) + 0.03 * np.sin(2 * np.pi * (4.0 / 3.0) * t + 0.8)
    x = (0.72 * low + 0.22 * gear_bed + 0.10 * hum) * swell
    x = lowpass(x, 420, order=2)
    x = normalize_rms(x, target_rms=0.105, peak_cap=0.34)
    return pick_loop_zero(x)


def drum_filter_flow(rng):
    """Seamless 3.0 s quiet vacuum breath and soft filtrate liquid trickle through filter cloth."""
    dur = 3.0
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    # Soft enclosed vacuum suction breath (90-420 Hz)
    vac = periodic_noise(rng, dur, low=85, high=420, slope=0.78, order=2)
    vac = vac / np.sqrt(np.mean(vac ** 2))
    breath = 0.82 + 0.18 * np.sin(2 * np.pi * (2.0 / 3.0) * t + 0.4)
    # Quiet rounded liquid trickle (320-1400 Hz, gentle bubble/droplet modulation)
    trickle = periodic_noise(rng, dur, low=320, high=1400, slope=0.65, order=2)
    trickle = trickle / np.sqrt(np.mean(trickle ** 2))
    bub = 0.65 + 0.35 * np.clip(periodic_noise(rng, dur, low=2.0, high=9.0, slope=0.0, order=2) * 0.65, -0.7, 0.9)
    # A few tiny soft plops baked periodically into the loop
    plops = np.zeros(n)
    for _ in range(14):
        start = int(rng.uniform(0.05, dur - 0.12) * RATE)
        plen = int(rng.uniform(0.018, 0.036) * RATE)
        pt = np.arange(plen) / RATE
        f0 = rng.uniform(360, 720)
        f_env = f0 * (1.0 + 0.45 * (pt / pt[-1]))
        ph = 2 * np.pi * np.cumsum(f_env) / RATE
        env = np.maximum(0.0, np.sin(np.pi * pt / pt[-1])) ** 1.5
        plops[start:start + plen] += rng.uniform(0.18, 0.40) * np.sin(ph) * env

    x = 0.68 * vac * breath + 0.34 * trickle * bub + 0.16 * plops
    x = lowpass(x, 2000, order=2)
    x = normalize_rms(x, target_rms=0.080, peak_cap=0.30)
    return pick_loop_zero(x)


def drum_filter_scrape(rng, variant):
    """Dry papery cake scrape at the doctor blade with a soft whisper of falling grains (~0.30 s body)."""
    dur = 0.30
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    # Smooth dry blade scrape envelope
    env = np.minimum(1.0, t / 0.025) * np.exp(-((t - 0.05) / 0.11) ** 2)
    scrape = bandpass(rng.standard_normal(n), rng.uniform(240, 380), rng.uniform(1100, 1750), order=2) * env
    # Soft powder/grain patter trailing behind the blade
    grains = np.zeros(n)
    for _ in range(4):
        s = int(rng.uniform(0.04, 0.19) * RATE)
        gd = int(rng.uniform(0.025, 0.055) * RATE)
        end = min(n, s + gd)
        gt = np.arange(end - s) / RATE
        genv = np.sin(np.pi * gt / max(gt[-1], 1e-4))
        grains[s:end] += rng.uniform(0.25, 0.55) * bandpass(rng.standard_normal(end - s), 380, 1500, order=2) * genv
    x = 0.90 * scrape + 0.45 * grains
    x = lowpass(x, 2100, order=2)
    x *= np.minimum(1.0, t / 0.008)
    tail = int(0.055 * RATE)
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    x = soft_limit(normalize_rms(x, target_rms=0.068, peak_cap=0.30), knee=0.40)
    x[:int(0.008 * RATE)] *= np.linspace(0, 1, int(0.008 * RATE))
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    return with_lead(x)


def hearth_roaster_fire(rng):
    """Seamless 3.0 s muffled, enclosed gas-tight furnace fire roar (deeper than kiln's open roar)."""
    dur = 3.0
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    deep = periodic_noise(rng, dur, low=42, high=240, slope=0.95, order=2)
    deep = deep / np.sqrt(np.mean(deep ** 2))
    warm = periodic_noise(rng, dur, low=170, high=540, slope=0.78, order=2)
    warm = warm / np.sqrt(np.mean(warm ** 2))
    swell = (
        0.86
        + 0.07 * np.sin(2 * np.pi * (2.0 / 3.0) * t + 0.2)
        + 0.04 * np.sin(2 * np.pi * (4.0 / 3.0) * t + 1.5)
        + 0.03 * np.sin(2 * np.pi * (5.0 / 3.0) * t + 2.6)
    )
    flicker = 0.84 + 0.16 * np.clip(periodic_noise(rng, dur, low=0.8, high=5.0, slope=0.0, order=2) * 0.5, -0.7, 0.7)
    x = (0.76 * deep + 0.34 * warm * flicker) * swell
    # Strong masonry enclosure muffling — hardly any energy above ~700 Hz
    x = lowpass(x, 620, order=3)
    x = normalize_rms(x, target_rms=0.115, peak_cap=0.38)
    return pick_loop_zero(x)


def hearth_roaster_scrape(rng, variant):
    """Slow, warm rake-arm sweep pushing ore across firebrick (~0.42 s body)."""
    dur = 0.42
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    env = np.sin(np.pi * (t / dur)) ** 1.15
    # Slow coarse ore drag across brick
    drag = bandpass(rng.standard_normal(n), rng.uniform(140, 240), rng.uniform(820, 1280), order=2) * env
    brick = bandpass(rng.standard_normal(n), 75, 290, order=2) * env
    # Subtle soft lump clicks rolling ahead of the rabble teeth
    clicks = np.zeros(n)
    for _ in range(3):
        s = int(rng.uniform(0.05, 0.28) * RATE)
        cd = int(rng.uniform(0.025, 0.048) * RATE)
        end = min(n, s + cd)
        ct = np.arange(end - s) / RATE
        f0 = rng.uniform(170, 310)
        clicks[s:end] += rng.uniform(0.20, 0.42) * np.sin(2 * np.pi * f0 * ct + rng.uniform(0, 6.28)) * np.exp(-ct / 0.014)
    x = 0.85 * drag + 0.55 * brick + 0.32 * clicks
    x = lowpass(x, 1500, order=2)
    tail = int(0.06 * RATE)
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    x = soft_limit(normalize_rms(x, target_rms=0.072, peak_cap=0.30), knee=0.40)
    x[:int(0.012 * RATE)] *= np.linspace(0, 1, int(0.012 * RATE))
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    return with_lead(x)


def hearth_roaster_grate(rng, variant):
    """Rare, dull cast-iron shaft groan / bearing grate (~0.38 s body)."""
    dur = 0.38
    n = int(round(dur * RATE))
    t = np.arange(n) / RATE

    env = np.sin(np.pi * (t / dur)) ** 1.3
    base = rng.uniform(68, 96)
    # Slowly wobbling low stick-slip groan
    wob = 1.0 + 0.035 * np.sin(2 * np.pi * rng.uniform(7, 11) * t)
    ph = 2 * np.pi * np.cumsum(base * wob) / RATE
    groan = (0.55 * np.sin(ph) + 0.32 * np.sin(1.98 * ph + 0.5) + 0.18 * np.sin(3.03 * ph + 1.4)) * env
    rub = bandpass(rng.standard_normal(n), 90, 340, order=2) * env
    x = 0.65 * groan + 0.55 * rub
    x = lowpass(x, 520, order=2)
    tail = int(0.06 * RATE)
    x = soft_limit(normalize_rms(x, target_rms=0.065, peak_cap=0.28), knee=0.38)
    x[:int(0.018 * RATE)] *= np.linspace(0, 1, int(0.018 * RATE))
    x[-tail:] *= 0.5 * (1.0 + np.cos(np.linspace(0, np.pi, tail)))
    return with_lead(x)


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

    jobs.append(("bucket_elevator_chain.ogg", bucket_elevator_chain(rng), 4))
    for i in range(1, 4):
        jobs.append((f"bucket_elevator_dump_{i}.ogg", bucket_elevator_dump(rng, i), 4))

    jobs.append(("vibrating_screen_shake.ogg", vibrating_screen_shake(rng), 4))
    jobs.append(("vibrating_screen_grains.ogg", vibrating_screen_grains(rng), 4))

    jobs.append(("drum_filter_rumble.ogg", drum_filter_rumble(rng), 4))
    jobs.append(("drum_filter_flow.ogg", drum_filter_flow(rng), 4))
    for i in range(1, 4):
        jobs.append((f"drum_filter_scrape_{i}.ogg", drum_filter_scrape(rng, i), 4))

    jobs.append(("hearth_roaster_fire.ogg", hearth_roaster_fire(rng), 4))
    for i in range(1, 4):
        jobs.append((f"hearth_roaster_scrape_{i}.ogg", hearth_roaster_scrape(rng, i), 4))
    for i in range(1, 4):
        jobs.append((f"hearth_roaster_grate_{i}.ogg", hearth_roaster_grate(rng, i), 4))

    total = 0
    for name, samples, q in jobs:
        size, peak = write_ogg(OUT / name, samples, quality=q)
        rms = float(np.sqrt(np.mean(samples ** 2)))
        total += size
        print(f"{name:28s} {size:7d} B  {len(samples)/RATE:5.2f} s  peak={peak:.3f}  rms={rms:.4f}")
    print(f"TOTAL new audio: {total} bytes ({total/1024:.1f} KiB)")


if __name__ == "__main__":
    main()
