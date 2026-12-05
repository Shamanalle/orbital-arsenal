"""Synthesize 19 blockbuster cinema-grade MONO Ogg Vorbis sound effects for OrbitalArsenal."""

import math
import os
from pathlib import Path
import random
import re
import shutil
import struct
import subprocess
import tempfile
import wave

ROOT = Path(__file__).resolve().parents[1]
SOUNDS_DIR = ROOT / "assets/orbitalarsenal/sounds/rockets"
SR = 44100

POWER_SOUNDS = {
    "ignition",
    "boom",
    "deep_rumble",
    "incoming_whistle",
    "siren",
    "sonic_boom",
    "reentry_roar",
    "jet_whine",
    "stage",
}


def find_ffmpeg(explicit: Path | str | None = None) -> Path:
    if explicit:
        p = Path(explicit)
        if p.is_file():
            return p
        raise FileNotFoundError(f"Explicit --ffmpeg binary not found: {p}")
    env_path = os.environ.get("FFMPEG_PATH", "").strip()
    if env_path:
        p = Path(env_path)
        if p.is_file():
            return p
        raise FileNotFoundError(f"FFMPEG_PATH binary not found: {p}")
    found = shutil.which("ffmpeg")
    if found:
        return Path(found)
    raise FileNotFoundError(
        "ffmpeg not found. Pass --ffmpeg <path>, set FFMPEG_PATH, or install ffmpeg on PATH."
    )


def remove_dc(samples: list[float]) -> list[float]:
    if not samples:
        return samples
    mean = sum(samples) / len(samples)
    return [s - mean for s in samples]


def one_pole_lowpass(samples: list[float], cutoff_hz: float) -> list[float]:
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SR
    alpha = dt / (rc + dt)
    out = [0.0] * len(samples)
    y = 0.0
    for i, x in enumerate(samples):
        y += alpha * (x - y)
        out[i] = y
    return out


def one_pole_highpass(samples: list[float], cutoff_hz: float) -> list[float]:
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SR
    alpha = rc / (rc + dt)
    out = [0.0] * len(samples)
    y = 0.0
    prev_x = 0.0
    for i, x in enumerate(samples):
        y = alpha * (y + x - prev_x)
        prev_x = x
        out[i] = y
    return out


def add_tapped_reverb(samples: list[float], taps: list[tuple[float, float]]) -> list[float]:
    n = len(samples)
    out = list(samples)
    for delay_sec, gain in taps:
        d = int(delay_sec * SR)
        if d <= 0 or d >= n:
            continue
        for i in range(d, n):
            out[i] += samples[i - d] * gain
    return out


def schroeder_canyon_reverb(
    samples: list[float],
    wet: float = 0.40,
    decay: float = 0.64,
    damp_hz: float = 2400.0,
    slaps: list[tuple[float, float, float]] | None = None,
) -> list[float]:
    """Dense outdoor Schroeder comb+allpass canyon reverberator with natural air-absorption damping."""
    n = len(samples)
    # 4 prime-ratio parallel lowpass-damped comb filters (31..58 ms)
    comb_delays = (1381, 1707, 2033, 2553)
    rc = 1.0 / (2.0 * math.pi * damp_hz)
    dt = 1.0 / SR
    d_alpha = dt / (rc + dt)

    wet_buf = [0.0] * n
    for d in comb_delays:
        buf = [0.0] * d
        lp = 0.0
        idx = 0
        g = decay * (0.97 if d > 2000 else 1.0)
        for i in range(n):
            y = buf[idx]
            lp += d_alpha * (y - lp)
            buf[idx] = samples[i] + lp * g
            wet_buf[i] += y * 0.25
            idx += 1
            if idx == d:
                idx = 0

    # 2 cascaded Schroeder allpass diffusers for smooth, non-metallic outdoor air density
    for d, g in ((233, 0.62), (569, 0.58)):
        buf = [0.0] * d
        idx = 0
        for i in range(n):
            x = wet_buf[i]
            b = buf[idx]
            y = -g * x + b
            buf[idx] = x + g * y
            wet_buf[i] = y
            idx += 1
            if idx == d:
                idx = 0

    # Optional distant canyon/mountain low-passed reflection waves: (delay_sec, gain, lpf_hz)
    if slaps:
        for delay_sec, gain, lp_hz in slaps:
            d = int(delay_sec * SR)
            if 0 < d < n:
                dark = one_pole_lowpass(samples, lp_hz)
                for i in range(d, n):
                    wet_buf[i] += dark[i - d] * gain

    dry = 1.0 - 0.35 * wet
    return [dry * samples[i] + wet * wet_buf[i] for i in range(n)]


def make_mach_crackle(
    n: int,
    seed: int,
    t_start: float,
    t_end: float,
    n_clusters: int = 240,
    rate_lo: float = 15.0,
    rate_hi: float = 45.0,
) -> list[float]:
    """Synthesize authentic Saturn V / Starship asymmetric N-wave supersonic Mach crackle shocklets."""
    rng = random.Random(seed)
    buf = [0.0] * n
    t_cur = t_start
    span = max(0.05, t_end - t_start)

    # Burst-clustered asymmetric N-wave pressure shocklets (sharp positive spike -> wider negative trough)
    for _ in range(n_clusters):
        t_cur = rng.uniform(t_start, t_end)
        burst_rate = rng.uniform(rate_lo, rate_hi)
        sub_count = rng.randint(2, 5)
        for k in range(sub_count):
            pos = int((t_cur + k / burst_rate + rng.uniform(-0.004, 0.004)) * SR)
            if pos < 0 or pos >= n:
                continue
            rise = rng.randint(4, 14)       # razor 0.1..0.3 ms shock rise
            fall = rng.randint(24, 95)      # 0.5..2.1 ms negative expansion trough
            amp = rng.uniform(0.45, 1.25)
            # Positive N-wave spike
            for j in range(rise):
                idx = pos + j
                if idx < n:
                    u = (j + 1) / rise
                    buf[idx] += amp * (u ** 0.65)
            # Asymmetric linear-exponential negative trough + turbulent micro-snap
            for j in range(fall):
                idx = pos + rise + j
                if idx < n:
                    u = j / fall
                    nwave = 1.0 - 1.55 * u
                    env = math.exp(-u * 2.1)
                    grit = rng.uniform(-0.22, 0.22) * math.exp(-u * 4.5)
                    buf[idx] += amp * (nwave * env * 0.72 + grit)

    # Band-shape crackle right into the 380..3600 Hz human ear sensitivity band + asymmetric drive
    buf = one_pole_highpass(one_pole_lowpass(buf, 3650.0), 380.0)
    peak = max((abs(x) for x in buf), default=1.0)
    if peak > 1e-9:
        inv = 1.0 / peak
        buf = [math.tanh(2.1 * (x * inv) + 0.28 * (x * inv) * abs(x * inv)) for x in buf]
    return buf


def calc_rms(samples: list[float]) -> float:
    if not samples:
        return 0.0
    return math.sqrt(sum(s * s for s in samples) / len(samples))


def normalize_and_fade(
    samples: list[float],
    peak_target: float = 0.89,
    fade_in_ms: float = 12.0,
    fade_out_ms: float = 40.0,
    soft_drive: float = 1.0,
) -> list[float]:
    samples = remove_dc(samples)
    if soft_drive != 1.0:
        norm = math.tanh(soft_drive)
        samples = [math.tanh(s * soft_drive) / norm for s in samples]
    peak = max((abs(s) for s in samples), default=0.0)
    if peak > 1e-9:
        scale = peak_target / peak
        samples = [s * scale for s in samples]
    n = len(samples)
    fi = min(n, int(SR * fade_in_ms / 1000.0))
    fo = min(n, int(SR * fade_out_ms / 1000.0))
    for i in range(fi):
        t = i / max(1, fi)
        samples[i] *= 0.5 - 0.5 * math.cos(math.pi * t)
    for i in range(fo):
        t = i / max(1, fo)
        idx = n - 1 - i
        samples[idx] *= 0.5 - 0.5 * math.cos(math.pi * t)
    return [max(-0.98, min(0.98, s)) for s in samples]


def master_power_bus(
    samples: list[float],
    target_rms: float = 0.41,
    drive: float = 2.3,
    peak_ceiling: float = 0.94,
    fade_in_ms: float = 4.0,
    fade_out_ms: float = 180.0,
    comp_thresh: float = 0.28,
    comp_ratio: float = 3.8,
) -> list[float]:
    """Hollywood cinema mastering chain: subsonic HPF -> dynamic RMS bus compressor -> warm tanh saturation -> brickwall ceiling."""
    x = one_pole_highpass(remove_dc(samples), 21.0)
    peak0 = max((abs(s) for s in x), default=0.0)
    if peak0 < 1e-9:
        return x
    # Pre-normalize to unity before dynamics processing
    inv0 = 1.0 / peak0
    x = [s * inv0 for s in x]

    # 1. Fast-attack, musical-release envelope compressor to thicken roar & thunder tails
    att = math.exp(-1.0 / (SR * 0.004))
    rel = math.exp(-1.0 / (SR * 0.140))
    env = 0.0
    comp = [0.0] * len(x)
    slope = 1.0 - (1.0 / comp_ratio)
    for i, s in enumerate(x):
        a = abs(s)
        env = att * env + (1.0 - att) * a if a > env else rel * env + (1.0 - rel) * a
        if env > comp_thresh:
            gain = (comp_thresh / env) ** slope
        else:
            gain = 1.0
        comp[i] = s * gain

    # 2. Calibrate warm analog tanh saturation drive so full-file RMS lands squarely at target_rms!
    rms_comp = max(1e-6, calc_rms(comp))
    pre_gain = (target_rms / rms_comp) * drive
    out = comp
    for _ in range(7):
        cand = [math.tanh(s * pre_gain) for s in comp]
        p = max((abs(s) for s in cand), default=1.0)
        sc = peak_ceiling / max(p, 1e-9)
        cand = [s * sc for s in cand]
        cur_rms = calc_rms(cand)
        out = cand
        if abs(cur_rms - target_rms) <= 0.012:
            break
        ratio = target_rms / max(cur_rms, 1e-6)
        pre_gain *= max(0.55, min(2.1, ratio ** 1.35))
        pre_gain = max(0.6, min(14.0, pre_gain))

    # 3. Clean cosine fades (preserving crisp transients on explosions while eliminating boundary clicks)
    n = len(out)
    fi = min(n, int(SR * fade_in_ms / 1000.0))
    fo = min(n, int(SR * fade_out_ms / 1000.0))
    for i in range(fi):
        t = i / max(1, fi)
        out[i] *= 0.5 - 0.5 * math.cos(math.pi * t)
    for i in range(fo):
        t = i / max(1, fo)
        idx = n - 1 - i
        out[idx] *= 0.5 - 0.5 * math.cos(math.pi * t)

    # Final DC trim & exact ceiling clamp
    out = remove_dc(out)
    pk = max((abs(s) for s in out), default=0.0)
    if pk > peak_ceiling:
        sc = peak_ceiling / pk
        out = [s * sc for s in out]
    return out


# ============================================================================
# 9 OVERHAULED BLOCKBUSTER CINEMA POWER SOUNDS (v6.0)
# ============================================================================

def synth_siren() -> list[float]:
    """3.8s haunting twin-tone civil-defense air-raid klaxon (440 + 554 Hz brassy harmonics + distant canyon echo)."""
    dur = 3.8
    n = int(SR * dur)
    out = [0.0] * n
    p1 = 0.0
    p2 = 0.0
    rng = random.Random(6101)
    air_raw = one_pole_highpass(one_pole_lowpass([rng.uniform(-1.0, 1.0) for _ in range(n)], 2600.0), 420.0)

    for i in range(n):
        t = i / SR
        # Mechanical twin-rotor inertia curve:
        # Rise 0..1.55s -> ominous apex 1.55..2.35s (440 Hz + 554.37 Hz!) -> menacing wind-down 2.35..3.80s
        if t < 1.55:
            u = t / 1.55
            s = u * u * (3.0 - 2.0 * u)
            f1 = 238.0 + 202.0 * (s ** 0.90)
            amp = 0.45 + 0.55 * min(1.0, t / 0.35)
        elif t < 2.35:
            u = (t - 1.55) / 0.80
            vib = 1.0 + 0.011 * math.sin(2.0 * math.pi * 4.8 * t)
            f1 = 440.0 * vib
            amp = 1.0 - 0.05 * u
        else:
            u = (t - 2.35) / (dur - 2.35)
            s = u * u * (3.0 - 2.0 * u)
            f1 = 440.0 - 228.0 * (s ** 1.06)
            amp = max(0.0, 0.95 * (1.0 - 0.78 * (u ** 1.5)))

        # Haunting dissonant civil-defense dual-port interval (440 Hz A4 + 554.37 Hz C#5 = 1.2599x)
        f2 = f1 * 1.25992
        p1 += 2.0 * math.pi * f1 / SR
        p2 += 2.0 * math.pi * f2 / SR

        # Rich brassy cast-iron siren horn harmonics (fat saw-brass spectrum, never thin or beepy!)
        horn1 = (
            1.00 * math.sin(p1)
            + 0.62 * math.sin(2.0 * p1 + 0.15)
            + 0.44 * math.sin(3.0 * p1)
            + 0.28 * math.sin(4.0 * p1 + 0.3)
            + 0.18 * math.sin(5.0 * p1)
            + 0.10 * math.sin(6.0 * p1)
        )
        horn2 = (
            0.82 * math.sin(p2)
            + 0.48 * math.sin(2.0 * p2 - 0.2)
            + 0.32 * math.sin(3.0 * p2)
            + 0.18 * math.sin(4.0 * p2)
            + 0.10 * math.sin(5.0 * p2)
        )
        # Warm sub-octave mechanical body resonance + spinning turbine air rush
        sub_body = 0.28 * math.sin(0.5 * p1)
        whirr = 0.22 * air_raw[i] * (f1 / 440.0)
        out[i] = (math.tanh(1.45 * (horn1 + horn2)) + sub_body + whirr) * amp

    out = one_pole_lowpass(out, 3600.0)
    out = one_pole_highpass(out, 95.0)
    out = schroeder_canyon_reverb(
        out,
        wet=0.46,
        decay=0.72,
        damp_hz=2100.0,
        slaps=[(0.19, 0.34, 1800.0), (0.41, 0.22, 1300.0), (0.68, 0.14, 950.0)],
    )
    return master_power_bus(out, target_rms=0.43, drive=2.1, peak_ceiling=0.935, fade_in_ms=25.0, fade_out_ms=240.0)


def synth_ignition() -> list[float]:
    """5.0s Saturn V / Starship liftoff: gantry clamp CLANG + cryo hiss + 30-68Hz sub-bass swell + authentic Mach Crackle."""
    dur = 5.0
    n = int(SR * dur)
    rng = random.Random(6202)

    raw_noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    # Triple-stage seismic brown rumble (26..115 Hz) for chest-rattling engine mass
    brown_sub = one_pole_highpass(
        one_pole_lowpass(one_pole_lowpass(one_pole_lowpass(raw_noise, 135.0), 105.0), 85.0),
        24.0,
    )
    # Thick roaring pink-ish jet exhaust mid-body (110..1150 Hz)
    mid_jet = one_pole_highpass(one_pole_lowpass(raw_noise, 1180.0), 105.0)
    # Pressurized cryogenic steam / supersonic shear hiss (1800..6600 Hz)
    cryo_hi = one_pole_highpass(one_pole_lowpass(raw_noise, 6600.0), 1750.0)

    # Layer 3: Authentic Saturn V / Starship asymmetric N-wave Mach Crackle (15..45 Hz bursts)
    mach_crackle = make_mach_crackle(n, seed=6299, t_start=0.22, t_end=4.72, n_clusters=360, rate_lo=15.0, rate_hi=45.0)

    out = [0.0] * n
    sub_p1 = 0.0
    sub_p2 = 0.0
    chug_p = 0.0
    crk_mod_p = 0.0

    for i in range(n):
        t = i / SR

        # Layer 1: Heavy metallic gantry hold-down clamp release CLANG (t=0.05s) + cryogenic vent hiss!
        clang = 0.0
        if t >= 0.045:
            tc = t - 0.045
            if tc < 0.65:
                c_att = min(1.0, tc / 0.002)
                ring = (
                    0.85 * math.sin(2.0 * math.pi * 285.0 * tc) * math.exp(-tc / 0.24)
                    + 0.72 * math.sin(2.0 * math.pi * 512.0 * tc) * math.exp(-tc / 0.18)
                    + 0.58 * math.sin(2.0 * math.pi * 890.0 * tc) * math.exp(-tc / 0.12)
                    + 0.45 * math.sin(2.0 * math.pi * 1420.0 * tc) * math.exp(-tc / 0.075)
                    + 0.34 * math.sin(2.0 * math.pi * 2180.0 * tc) * math.exp(-tc / 0.040)
                )
                thud = 1.15 * math.sin(2.0 * math.pi * (58.0 + 95.0 * math.exp(-tc / 0.03)) * tc) * math.exp(-tc / 0.11)
                clang = (ring + thud) * c_att

        # Cryogenic valve pressure hiss builds early (0..0.9s) and blends into supersonic exhaust shear
        if t < 0.42:
            hiss_env = 0.35 + 0.65 * (t / 0.42)
        elif t < 4.15:
            hiss_env = 0.95
        else:
            u = (t - 4.15) / (dur - 4.15)
            hiss_env = max(0.0, 0.95 * (1.0 - u) ** 1.6)

        # Massive main-engine thrust curve: quick ignition surge 0.18..0.95s -> towering rising roar 0.95..4.15s -> tail
        if t < 0.18:
            thrust = 0.10 + 0.14 * (t / 0.18)
        elif t < 1.05:
            u = (t - 0.18) / 0.87
            s = u * u * (3.0 - 2.0 * u)
            thrust = 0.24 + 0.64 * s
        elif t < 4.15:
            # Continuing rising liftoff roar as rocket clears the concrete flame trench!
            u = (t - 1.05) / 3.10
            thrust = 0.88 + 0.18 * math.sin(math.pi * min(1.0, u * 0.95))
        else:
            u = (t - 4.15) / (dur - 4.15)
            thrust = max(0.0, 0.92 * ((1.0 - u) ** 1.35))

        # Layer 2: Chest-thumping 30..68 Hz warm saturated sub-bass engine swell
        f_sub1 = 31.0 + 14.0 * min(1.0, t / 1.8) + 3.5 * math.sin(2.0 * math.pi * 0.85 * t)
        f_sub2 = 52.0 + 15.0 * min(1.0, t / 2.2) + 4.0 * math.cos(2.0 * math.pi * 1.15 * t)
        sub_p1 += 2.0 * math.pi * f_sub1 / SR
        sub_p2 += 2.0 * math.pi * f_sub2 / SR
        sub_osc = (
            0.78 * math.sin(sub_p1)
            + 0.44 * math.sin(2.0 * sub_p1 + 0.3)
            + 0.56 * math.sin(sub_p2)
            + 0.26 * math.sin(2.0 * sub_p2)
        ) * thrust

        # Chaotic combustion pressure chug (14..26 Hz) + Mach crackle envelope modulation (18..42 Hz)
        chug_p += 2.0 * math.pi * (14.5 + 7.5 * math.sin(2.0 * math.pi * 0.7 * t)) / SR
        crk_mod_p += 2.0 * math.pi * (24.0 + 14.0 * math.sin(2.0 * math.pi * 1.3 * t)) / SR
        chug = 0.76 + 0.24 * math.sin(chug_p) + 0.12 * math.sin(2.1 * chug_p)
        crk_gate = 0.62 + 0.38 * max(0.0, math.sin(crk_mod_p))

        # Mix all 4 colossal layers
        sub_roar = 6.2 * brown_sub[i] * thrust * chug
        jet_body = 2.05 * mid_jet[i] * thrust * chug
        crackle = 1.45 * mach_crackle[i] * (0.25 + 0.85 * thrust) * crk_gate
        cryo = 0.68 * cryo_hi[i] * hiss_env

        out[i] = 1.15 * clang + 0.85 * sub_osc + sub_roar + jet_body + crackle + cryo

    # Huge launchpad concrete trench & valley reverberation
    out = schroeder_canyon_reverb(
        out,
        wet=0.38,
        decay=0.66,
        damp_hz=2300.0,
        slaps=[(0.13, 0.28, 1900.0), (0.31, 0.18, 1250.0)],
    )
    return master_power_bus(out, target_rms=0.50, drive=2.8, peak_ceiling=0.92, fade_in_ms=4.0, fade_out_ms=260.0)


def synth_boom() -> list[float]:
    """4.2s Cinema Megaton Impact: 5ms razor pressure SNAP -> crushing 32-65Hz drop -> shatter crunch -> 3.2s rolling canyon thunder."""
    dur = 4.2
    n = int(SR * dur)
    rng = random.Random(6505)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    sub_rumble = one_pole_highpass(
        one_pole_lowpass(one_pole_lowpass(one_pole_lowpass(noise, 125.0), 95.0), 75.0),
        22.0,
    )
    mid_blast = one_pole_highpass(one_pole_lowpass(noise, 1150.0), 90.0)
    snap_hi = one_pole_highpass(one_pole_lowpass(noise, 7800.0), 1300.0)

    # Dense mid-band stone/concrete/shrapnel shatter crunch (0.01..1.25s) + crackling shock debris
    shatter = make_mach_crackle(n, seed=6511, t_start=0.008, t_end=1.45, n_clusters=200, rate_lo=22.0, rate_hi=55.0)

    out = [0.0] * n
    shock_p = 0.0
    sub_p2 = 0.0

    for i in range(n):
        t = i / SR

        # 1. Razor 5ms shockwave pressure SNAP (instant 0 dB punch!)
        snap_env = min(1.0, t / 0.0012) * math.exp(-t / 0.032)
        whip = (
            1.65 * snap_hi[i]
            + 0.85 * math.sin(2.0 * math.pi * (2400.0 * math.exp(-t / 0.012) + 320.0) * t)
        ) * snap_env

        # 2. Crushing 32..65 Hz sub-bass pitch drop (195 Hz -> 32 Hz) with saturated upper-bass punch
        f_sub = 32.0 + 163.0 * math.exp(-t / 0.068)
        shock_p += 2.0 * math.pi * f_sub / SR
        sub_p2 += 2.0 * math.pi * (28.0 + 36.0 * math.exp(-t / 0.16)) / SR
        sub_env = min(1.0, t / 0.004) * math.exp(-t / 0.92)
        sub_drop = (
            1.25 * math.sin(shock_p)
            + 0.58 * math.sin(2.0 * shock_p + 0.25)
            + 0.30 * math.sin(3.0 * shock_p)
            + 0.65 * math.sin(sub_p2)
        ) * sub_env

        # 3. Mid-band stone/shrapnel shatter crunch (0.01..1.3s)
        crunch_env = min(1.0, t / 0.008) * math.exp(-t / 0.42)
        crunch = (1.55 * shatter[i] + 1.45 * mid_blast[i]) * crunch_env

        # 4. Massive 3.2-second rolling thunderous canyon shockwave tail!
        # Slow chaotic atmospheric thunder surges across 0.15..3.9s
        swell = (
            0.72
            + 0.28 * math.sin(2.0 * math.pi * 1.45 * t + 0.4)
            + 0.22 * math.sin(2.0 * math.pi * 2.75 * t + 1.7)
            + 0.15 * math.cos(2.0 * math.pi * 0.62 * t)
        )
        # Secondary thunder pressure waves rolling back from distant terrain
        wave2 = 0.65 * math.exp(-((t - 0.58) / 0.38) ** 2)
        wave3 = 0.52 * math.exp(-((t - 1.28) / 0.52) ** 2)
        wave4 = 0.40 * math.exp(-((t - 2.15) / 0.65) ** 2)
        tail_env = (min(1.0, t / 0.025) * math.exp(-t / 1.65) + 0.45 * (wave2 + wave3 + wave4)) * swell
        thunder = (6.8 * sub_rumble[i] + 1.75 * mid_blast[i]) * tail_env

        out[i] = whip + 1.15 * sub_drop + crunch + thunder

    # Colossal 3.2s canyon echo & Schroeder reverb tail
    out = schroeder_canyon_reverb(
        out,
        wet=0.48,
        decay=0.76,
        damp_hz=1750.0,
        slaps=[(0.24, 0.42, 1400.0), (0.58, 0.34, 980.0), (1.05, 0.26, 680.0), (1.62, 0.18, 460.0)],
    )
    return master_power_bus(out, target_rms=0.47, drive=2.9, peak_ceiling=0.92, fade_in_ms=2.0, fade_out_ms=340.0, comp_thresh=0.18, comp_ratio=5.0)


def synth_deep_rumble() -> list[float]:
    """5.0s Nuclear / Tsar / Bunker-Buster Earthquake: tectonic 24-55Hz sub-bass quake + crackling shockfront + 4s rolling nuclear thunder."""
    dur = 5.0
    n = int(SR * dur)
    rng = random.Random(6888)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    # Ultra-deep tectonic sub-seismic brown noise (22..95 Hz)
    quake_sub = one_pole_highpass(
        one_pole_lowpass(one_pole_lowpass(one_pole_lowpass(noise, 115.0), 88.0), 70.0),
        21.0,
    )
    # Rolling nuclear cloud rumble (80..540 Hz)
    cloud_mid = one_pole_highpass(one_pole_lowpass(noise, 560.0), 72.0)
    # High-pressure shockfront crackle (0.0..2.2s)
    shock_crk = make_mach_crackle(n, seed=6891, t_start=0.01, t_end=2.55, n_clusters=240, rate_lo=14.0, rate_hi=36.0)

    out = [0.0] * n
    p_eq1 = 0.0
    p_eq2 = 0.0
    p_eq3 = 0.0

    for i in range(n):
        t = i / SR

        # Colossal sustained envelope: rapid earth-shattering onset -> huge billowing 4-second nuclear quake -> clean tail
        if t < 0.08:
            env = (t / 0.08) ** 0.7
        elif t < 3.65:
            u = (t - 0.08) / 3.57
            # Rolling secondary nuclear shockwaves surging across the valley
            surge = (
                0.86
                + 0.20 * math.sin(2.0 * math.pi * 0.78 * t)
                + 0.14 * math.sin(2.0 * math.pi * 1.65 * t + 1.1)
                + 0.28 * math.exp(-((t - 0.85) / 0.45) ** 2)
                + 0.24 * math.exp(-((t - 1.95) / 0.58) ** 2)
                + 0.18 * math.exp(-((t - 3.05) / 0.62) ** 2)
            )
            env = (1.0 - 0.34 * u) * surge
        else:
            u = (t - 3.65) / (dur - 3.65)
            env = max(0.0, 0.76 * ((1.0 - u) ** 1.45))

        # Tectonic 24..55 Hz beating seismic oscillators (plus rich 2nd/3rd harmonics for headphone punch!)
        f1 = 26.5 + 4.5 * math.sin(2.0 * math.pi * 0.42 * t) + 18.0 * math.exp(-t / 0.22)
        f2 = 34.0 + 5.5 * math.cos(2.0 * math.pi * 0.61 * t)
        f3 = 49.0 + 6.0 * math.sin(2.0 * math.pi * 0.93 * t)
        p_eq1 += 2.0 * math.pi * f1 / SR
        p_eq2 += 2.0 * math.pi * f2 / SR
        p_eq3 += 2.0 * math.pi * f3 / SR

        tectonic = (
            0.92 * math.sin(p_eq1)
            + 0.52 * math.sin(2.0 * p_eq1 + 0.3)
            + 0.68 * math.sin(p_eq2)
            + 0.34 * math.sin(2.0 * p_eq2)
            + 0.46 * math.sin(p_eq3)
            + 0.24 * math.sin(3.0 * p_eq1)
        ) * env

        # Crackling tectonic shockfront strongest during first 2.2s
        crk_env = min(1.0, t / 0.02) * math.exp(-t / 1.35)
        crk = 1.05 * shock_crk[i] * crk_env

        # Gigantic rolling seismic & nuclear thunder noise bed
        quake_bed = (7.2 * quake_sub[i] + 2.0 * cloud_mid[i]) * env
        out[i] = 1.05 * tectonic + quake_bed + crk

    out = schroeder_canyon_reverb(
        out,
        wet=0.50,
        decay=0.78,
        damp_hz=1250.0,
        slaps=[(0.29, 0.44, 950.0), (0.68, 0.34, 650.0), (1.18, 0.26, 440.0), (1.82, 0.18, 320.0)],
    )
    return master_power_bus(out, target_rms=0.44, drive=2.7, peak_ceiling=0.935, fade_in_ms=10.0, fade_out_ms=360.0)


def synth_incoming_whistle() -> list[float]:
    """3.4s Terrifying Jericho / Hypersonic Dive: 2300Hz -> 190Hz Doppler shriek + harmonic scream + tearing air rush + flutter."""
    dur = 3.4
    n = int(SR * dur)
    rng = random.Random(6515)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    tear_hi = one_pole_highpass(one_pole_lowpass(noise, 5800.0), 1050.0)
    roar_mid = one_pole_highpass(one_pole_lowpass(noise, 980.0), 110.0)
    bow_sub = one_pole_highpass(one_pole_lowpass(one_pole_lowpass(noise, 140.0), 105.0), 26.0)

    out = [0.0] * n
    p1 = 0.0
    p2 = 0.0
    p3 = 0.0
    flutter_p = 0.0

    for i in range(n):
        t = i / SR
        u = t / dur

        # Steepening hypersonic/Jericho Doppler dive: 2300 Hz -> 190 Hz (accelerating drop into terminal impact!)
        f_main = 2300.0 * ((190.0 / 2300.0) ** (u ** 1.28))
        # Intensifying aerodynamic tail-fin flutter (16 Hz -> 38 Hz warble)
        flutter_p += 2.0 * math.pi * (16.0 + 22.0 * (u ** 1.3)) / SR
        f_mod = f_main * (1.0 + 0.026 * math.sin(flutter_p))
        p1 += 2.0 * math.pi * f_mod / SR
        p2 += 2.0 * math.pi * (f_mod * 1.496) / SR
        p3 += 2.0 * math.pi * (f_mod * 2.012) / SR

        # Swelling terror proximity loudness ramping dramatically right into the final millisecond!
        prox = 0.34 + 0.76 * (u ** 1.15)
        flut_amp = 0.84 + 0.16 * math.sin(flutter_p)

        # Brassy Jericho siren-whistle harmonic scream (cuts through any combat mix!)
        scream = math.tanh(
            1.65 * (
                1.00 * math.sin(p1)
                + 0.52 * math.sin(2.0 * p1 + 0.3)
                + 0.38 * math.sin(p2)
                + 0.28 * math.sin(p3)
                + 0.18 * math.sin(3.0 * p1)
            )
        ) * prox * flut_amp

        # Fierce tearing supersonic wind rush + surging terminal bow-shock pressure wave!
        rush_env = 0.24 + 0.88 * (u ** 1.55)
        rush = (1.15 * tear_hi[i] + 1.85 * roar_mid[i] + 4.8 * bow_sub[i] * (u ** 1.8)) * rush_env

        out[i] = 1.10 * scream + rush

    out = schroeder_canyon_reverb(
        out,
        wet=0.38,
        decay=0.62,
        damp_hz=2600.0,
        slaps=[(0.14, 0.26, 2000.0), (0.31, 0.16, 1400.0)],
    )
    return master_power_bus(out, target_rms=0.48, drive=2.5, peak_ceiling=0.92, fade_in_ms=25.0, fade_out_ms=90.0)


def synth_sonic_boom() -> list[float]:
    """2.0s Authentic Double N-Wave Shock Crack (65ms apart: BA-BAKH!) + deep low-end pressure wave tail."""
    dur = 2.0
    n = int(SR * dur)
    rng = random.Random(6414)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    crack_hi = one_pole_highpass(one_pole_lowpass(noise, 8500.0), 1400.0)
    roll_mid = one_pole_highpass(one_pole_lowpass(noise, 1150.0), 120.0)
    sub_roll = one_pole_highpass(one_pole_lowpass(one_pole_lowpass(noise, 130.0), 92.0), 22.0)

    out = [0.0] * n
    p1 = 0.0
    p2 = 0.0

    for i in range(n):
        t = i / SR
        s = 0.0

        # Bow Shock #1 at t = 0.018s: razor supersonic N-wave whip-crack + crushing sub-punch
        if t >= 0.018:
            t1 = t - 0.018
            f1 = 31.0 + 185.0 * math.exp(-t1 / 0.028)
            p1 += 2.0 * math.pi * f1 / SR
            c1 = min(1.0, t1 / 0.0010) * math.exp(-t1 / 0.024)
            b1 = min(1.0, t1 / 0.0025) * math.exp(-t1 / 0.20)
            s += 1.75 * crack_hi[i] * c1 + 1.35 * (math.sin(p1) + 0.48 * math.sin(2.0 * p1) + 0.22 * math.sin(3.0 * p1)) * b1

        # Tail Shock #2 at t = 0.083s (+65ms iconic BA-BAKH double sonic boom!)
        if t >= 0.083:
            t2 = t - 0.083
            f2 = 28.0 + 168.0 * math.exp(-t2 / 0.032)
            p2 += 2.0 * math.pi * f2 / SR
            c2 = min(1.0, t2 / 0.0012) * math.exp(-t2 / 0.028)
            b2 = min(1.0, t2 / 0.0030) * math.exp(-t2 / 0.34)
            s += 1.55 * crack_hi[i] * c2 + 1.25 * (math.sin(p2) + 0.42 * math.sin(2.0 * p2)) * b2

        # Deep rolling sky-thunder pressure wave wake through 2.0s
        if t >= 0.025:
            tw = t - 0.025
            swell = 0.80 + 0.20 * math.sin(2.0 * math.pi * 2.6 * tw + 0.5)
            w_env = min(1.0, tw / 0.022) * math.exp(-tw / 0.68) * swell
            s += (1.65 * roll_mid[i] + 5.8 * sub_roll[i]) * w_env

        out[i] = s

    out = schroeder_canyon_reverb(
        out,
        wet=0.45,
        decay=0.72,
        damp_hz=1900.0,
        slaps=[(0.16, 0.36, 1500.0), (0.38, 0.24, 1050.0), (0.68, 0.16, 700.0)],
    )
    out = one_pole_lowpass(out, 5200.0)
    return master_power_bus(out, target_rms=0.52, drive=3.3, peak_ceiling=0.92, fade_in_ms=2.0, fade_out_ms=190.0, comp_thresh=0.16, comp_ratio=5.5)


def synth_reentry_roar() -> list[float]:
    """3.8s Plasma Reentry & Retro-Rockets: hurricane plasma hiss + low-end hull vibration/groan + sharp retro-thruster bark."""
    dur = 3.8
    n = int(SR * dur)
    rng = random.Random(6616)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    buffet_sub = one_pole_highpass(
        one_pole_lowpass(one_pole_lowpass(one_pole_lowpass(noise, 145.0), 110.0), 88.0),
        24.0,
    )
    hurricane_mid = one_pole_highpass(one_pole_lowpass(noise, 1650.0), 130.0)
    plasma_hi = one_pole_highpass(one_pole_lowpass(noise, 6800.0), 1550.0)
    plasma_crk = make_mach_crackle(n, seed=6622, t_start=0.08, t_end=3.55, n_clusters=280, rate_lo=16.0, rate_hi=42.0)

    out = [0.0] * n
    shudder_p = 0.0
    groan_p = 0.0
    retro_p = 0.0

    for i in range(n):
        t = i / SR

        # Main hypersonic plasma friction envelope (0..3.8s)
        if t < 0.28:
            env = 0.20 + 0.80 * (t / 0.28) ** 1.15
        elif t < 3.15:
            env = 0.94 + 0.08 * math.sin(2.0 * math.pi * 1.2 * t)
        else:
            u = (t - 3.15) / (dur - 3.15)
            env = max(0.0, 0.96 * ((1.0 - u) ** 1.45))

        # Violent cabin aerodynamic buffet shudder (9..15 Hz) + structural hull groan (~52 Hz)
        shudder_p += 2.0 * math.pi * (10.5 + 4.2 * math.sin(2.0 * math.pi * 0.85 * t)) / SR
        shudder = 0.72 + 0.28 * math.sin(shudder_p)
        groan_p += 2.0 * math.pi * (48.0 + 12.0 * math.sin(2.0 * math.pi * 0.45 * t)) / SR
        groan = (0.68 * math.sin(groan_p) + 0.36 * math.sin(2.0 * groan_p)) * env * shudder

        # Sharp retro-thruster ignition BARK at t = 2.05s (valve snap + fierce pressurized retro burn!)
        retro = 0.0
        if t >= 2.02:
            tr = t - 2.02
            bark_snap = min(1.0, tr / 0.002) * math.exp(-tr / 0.045)
            retro_burn = min(1.0, tr / 0.025) * math.exp(-tr / 0.65)
            f_r = 44.0 + 150.0 * math.exp(-tr / 0.04)
            retro_p += 2.0 * math.pi * f_r / SR
            retro = (
                1.35 * math.sin(retro_p) * bark_snap
                + (1.25 * plasma_hi[i] + 1.65 * hurricane_mid[i] + 4.2 * buffet_sub[i]) * retro_burn * 0.78
            )

        out[i] = (
            env * shudder * (5.6 * buffet_sub[i] + 1.95 * hurricane_mid[i])
            + env * (1.05 * plasma_hi[i] + 1.20 * plasma_crk[i])
            + groan
            + retro
        )

    out = schroeder_canyon_reverb(
        out,
        wet=0.36,
        decay=0.62,
        damp_hz=2300.0,
        slaps=[(0.14, 0.24, 1800.0), (0.33, 0.16, 1200.0)],
    )
    out = one_pole_lowpass(out, 5000.0)
    return master_power_bus(out, target_rms=0.52, drive=3.2, peak_ceiling=0.91, fade_in_ms=18.0, fade_out_ms=230.0, comp_thresh=0.18, comp_ratio=5.0)


def synth_jet_whine() -> list[float]:
    """2.8s Cruise Missile Low-Altitude Flyby: piercing turbojet whine (1400Hz -> 520Hz Doppler) + roaring jet exhaust wash."""
    dur = 2.8
    n = int(SR * dur)
    rng = random.Random(6777)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    jet_sub = one_pole_highpass(
        one_pole_lowpass(one_pole_lowpass(one_pole_lowpass(noise, 145.0), 110.0), 85.0),
        26.0,
    )
    jet_mid = one_pole_highpass(one_pole_lowpass(noise, 1750.0), 140.0)
    jet_hi = one_pole_highpass(one_pole_lowpass(noise, 6400.0), 1600.0)
    jet_crk = make_mach_crackle(n, seed=6781, t_start=0.88, t_end=2.62, n_clusters=175, rate_lo=18.0, rate_hi=46.0)

    out = [0.0] * n
    p_turb = 0.0
    p_blade = 0.0
    p_comp = 0.0
    t_pass = 1.12  # closest overhead low-altitude flyby apex!

    for i in range(n):
        t = i / SR

        # Physically realistic low-altitude Doppler flyby curve (smooth arctan shift across t_pass):
        # Approaches screeching at ~1400 Hz -> swoops dramatically through overhead -> recedes roaring at ~520 Hz!
        x = (t - t_pass) / 0.34
        doppler_u = 0.5 + math.atan(x) / math.pi  # 0 (approach) -> 0.5 (overhead) -> 1 (recede)
        f_turb = 1400.0 - 880.0 * doppler_u

        p_turb += 2.0 * math.pi * f_turb / SR
        p_blade += 2.0 * math.pi * (f_turb * 2.008) / SR
        p_comp += 2.0 * math.pi * (f_turb * 2.74) / SR

        # Piercing turbine compressor whine peaks on approach & overhead pass
        whine_env = math.exp(-((t - 0.95) / 0.72) ** 2) * 0.95 + 0.32 * math.exp(-t / 1.5)
        whine = math.tanh(
            1.45 * (
                0.95 * math.sin(p_turb)
                + 0.46 * math.sin(p_blade)
                + 0.28 * math.sin(p_comp)
                + 0.30 * math.sin(0.5 * p_turb)
            )
        ) * whine_env

        # Roaring turbojet exhaust wash erupts explosively right as the missile passes overhead!
        if t < 0.75:
            wash_env = 0.16 + 0.24 * (t / 0.75) ** 2
        elif t < 1.38:
            u = (t - 0.75) / 0.63
            wash_env = 0.40 + 0.68 * (u * u * (3.0 - 2.0 * u))
        else:
            u = (t - 1.38) / (dur - 1.38)
            wash_env = max(0.0, 1.05 * ((1.0 - u) ** 1.28))

        wash = (
            (5.4 * jet_sub[i] + 2.2 * jet_mid[i] + 0.92 * jet_hi[i]) * wash_env
            + 1.15 * jet_crk[i] * max(0.0, wash_env - 0.25)
        )
        out[i] = 0.92 * whine + wash

    out = schroeder_canyon_reverb(
        out,
        wet=0.38,
        decay=0.64,
        damp_hz=2400.0,
        slaps=[(0.15, 0.28, 1850.0), (0.34, 0.18, 1300.0)],
    )
    return master_power_bus(out, target_rms=0.47, drive=2.6, peak_ceiling=0.92, fade_in_ms=20.0, fade_out_ms=210.0)


def synth_stage() -> list[float]:
    """2.0s Pyro Staging & Booster Ignition: sharp pyrotechnic bolt SNAP + pressurized vent hiss + echoing 2nd-stage ignition roar."""
    dur = 2.0
    n = int(SR * dur)
    rng = random.Random(6404)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    vent_hi = one_pole_highpass(one_pole_lowpass(noise, 6400.0), 1450.0)
    blast_mid = one_pole_highpass(one_pole_lowpass(noise, 1750.0), 160.0)
    stage_sub = one_pole_highpass(
        one_pole_lowpass(one_pole_lowpass(one_pole_lowpass(noise, 145.0), 110.0), 85.0),
        26.0,
    )
    st2_crk = make_mach_crackle(n, seed=6411, t_start=0.36, t_end=1.88, n_clusters=150, rate_lo=16.0, rate_hi=42.0)

    out = [0.0] * n
    bolt_p = 0.0
    st2_p = 0.0

    for i in range(n):
        t = i / SR

        # 1. Razor pyrotechnic separation bolt SNAP + forged latch clank (0.00..0.18s)
        pyro = 0.0
        if t < 0.26:
            att = min(1.0, t / 0.0012)
            f_drop = 42.0 + 210.0 * math.exp(-t / 0.026)
            bolt_p += 2.0 * math.pi * f_drop / SR
            clank = (
                0.78 * math.sin(2.0 * math.pi * 1480.0 * t) * math.exp(-t / 0.022)
                + 0.56 * math.sin(2.0 * math.pi * 2820.0 * t) * math.exp(-t / 0.015)
                + 0.42 * math.sin(2.0 * math.pi * 4350.0 * t) * math.exp(-t / 0.010)
            )
            thump = 1.25 * (math.sin(bolt_p) + 0.40 * math.sin(2.0 * bolt_p)) * math.exp(-t / 0.085)
            snap = 1.45 * blast_mid[i] * math.exp(-t / 0.048)
            pyro = (clank + thump + snap) * att

        # 2. High-pressure pneumatic interstage gas vent & staging separation hiss (0.05..0.85s)
        vent = 0.0
        if t >= 0.045:
            tv = t - 0.045
            v_env = min(1.0, tv / 0.028) * math.exp(-tv / 0.24)
            vent = (1.15 * vent_hi[i] + 0.65 * blast_mid[i]) * v_env

        # 3. Echoing 2nd-stage booster light-off ROAR! (0.35..2.00s)
        stage2 = 0.0
        if t >= 0.34:
            t2 = t - 0.34
            if t2 < 0.26:
                s2_env = (t2 / 0.26) ** 1.15
            elif t2 < 1.05:
                s2_env = 1.02 - 0.08 * ((t2 - 0.26) / 0.79)
            else:
                u = (t2 - 1.05) / (dur - 0.34 - 1.05)
                s2_env = max(0.0, 0.94 * ((1.0 - u) ** 1.35))

            f_s2 = 38.0 + 22.0 * math.exp(-t2 / 0.25) + 4.0 * math.sin(2.0 * math.pi * 1.4 * t2)
            st2_p += 2.0 * math.pi * f_s2 / SR
            s2_hum = (0.72 * math.sin(st2_p) + 0.36 * math.sin(2.0 * st2_p)) * s2_env
            stage2 = (
                s2_hum
                + (5.4 * stage_sub[i] + 1.95 * blast_mid[i] + 0.78 * vent_hi[i]) * s2_env
                + 1.25 * st2_crk[i] * s2_env
            )

        out[i] = 1.15 * pyro + vent + stage2

    out = schroeder_canyon_reverb(
        out,
        wet=0.42,
        decay=0.68,
        damp_hz=2300.0,
        slaps=[(0.14, 0.30, 1800.0), (0.32, 0.20, 1200.0)],
    )
    return master_power_bus(out, target_rms=0.46, drive=2.7, peak_ceiling=0.92, fade_in_ms=2.0, fade_out_ms=190.0, comp_thresh=0.22, comp_ratio=4.5)


# ============================================================================
# 10 CRISP TACTICAL & SCI-FI UTILITY SOUNDS
# ============================================================================

def synth_lock() -> list[float]:
    """0.85s triple tactical laser lock-on beep ascending pitch."""
    dur = 0.85
    n = int(SR * dur)
    out = [0.0] * n

    pulses = [
        (0.015, 0.115, 1180.0, False),
        (0.185, 0.115, 1540.0, False),
        (0.365, 0.440, 2040.0, True),
    ]

    for start, length, freq, confirm in pulses:
        i0 = int(start * SR)
        plen = int(length * SR)
        for j in range(plen):
            idx = i0 + j
            if idx >= n:
                break
            lt = j / SR
            att = min(1.0, lt / 0.004)
            if confirm:
                mod = 1.0 if lt < 0.055 else (0.72 + 0.28 * math.exp(-(lt - 0.055) / 0.035))
                dec = math.exp(-max(0.0, lt - 0.06) / 0.15)
                env = att * mod * dec
                s = (
                    0.72 * math.sin(2.0 * math.pi * freq * lt)
                    + 0.34 * math.sin(2.0 * math.pi * (freq * 1.498) * lt)
                    + 0.12 * math.sin(2.0 * math.pi * (freq * 2.0) * lt)
                )
            else:
                rel = min(1.0, max(0.0, (length - lt) / 0.022))
                env = att * rel * math.exp(-lt / 0.18)
                s = (
                    0.82 * math.sin(2.0 * math.pi * freq * lt)
                    + 0.18 * math.sin(2.0 * math.pi * (freq * 2.0) * lt)
                )
            click = 0.22 * math.sin(2.0 * math.pi * 4200.0 * lt) * math.exp(-lt / 0.0025)
            out[idx] += (s + click) * env

    out = add_tapped_reverb(out, [(0.042, 0.14), (0.095, 0.06)])
    return normalize_and_fade(out, peak_target=0.84, fade_in_ms=4.0, fade_out_ms=35.0, soft_drive=1.10)


def synth_sonic() -> list[float]:
    """1.2s sharp transonic Prandtl-Glauert vapor-cone N-wave double crack + hypersonic interceptor snap."""
    dur = 1.2
    n = int(SR * dur)
    rng = random.Random(606)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    snap_hi = one_pole_highpass(one_pole_lowpass(noise, 7800.0), 1400.0)
    wake_mid = one_pole_highpass(one_pole_lowpass(noise, 2400.0), 180.0)
    wake_sub = one_pole_highpass(one_pole_lowpass(noise, 190.0), 32.0)

    out = [0.0] * n
    whistle_p = 0.0
    thump_p1 = 0.0
    thump_p2 = 0.0

    for i in range(n):
        t = i / SR
        s = 0.0

        if t < 0.16:
            u = t / 0.16
            f_w = 3400.0 - 2480.0 * (u ** 1.4)
            whistle_p += 2.0 * math.pi * f_w / SR
            w_env = min(1.0, t / 0.025) * math.sin(math.pi * min(1.0, u * 0.92))
            s += 0.34 * math.sin(whistle_p) * w_env

        if t >= 0.115:
            t1 = t - 0.115
            f1 = 44.0 + 210.0 * math.exp(-t1 / 0.024)
            thump_p1 += 2.0 * math.pi * f1 / SR
            c1 = min(1.0, t1 / 0.0015) * math.exp(-t1 / 0.026)
            b1 = min(1.0, t1 / 0.003) * math.exp(-t1 / 0.085)
            s += 1.35 * snap_hi[i] * c1 + 0.92 * (math.sin(thump_p1) + 0.35 * math.sin(2.0 * thump_p1)) * b1

        if t >= 0.158:
            t2 = t - 0.158
            f2 = 38.0 + 175.0 * math.exp(-t2 / 0.028)
            thump_p2 += 2.0 * math.pi * f2 / SR
            c2 = min(1.0, t2 / 0.0018) * math.exp(-t2 / 0.032)
            b2 = min(1.0, t2 / 0.004) * math.exp(-t2 / 0.11)
            s += 1.05 * snap_hi[i] * c2 + 0.78 * math.sin(thump_p2) * b2

        if t >= 0.125:
            tw = t - 0.125
            wake_env = min(1.0, tw / 0.02) * math.exp(-tw / 0.27)
            s += (1.15 * wake_mid[i] + 1.8 * wake_sub[i]) * wake_env

        out[i] = s

    out = add_tapped_reverb(out, [(0.072, 0.22), (0.165, 0.13), (0.285, 0.07)])
    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=4.0, fade_out_ms=95.0, soft_drive=1.45)


def synth_emp() -> list[float]:
    """2.2s high-voltage magnetic coil charge + sweeping electromagnetic power-down pulse."""
    dur = 2.2
    n = int(SR * dur)
    rng = random.Random(707)

    sparks = [0.0] * n
    for _ in range(65):
        pos = int(rng.uniform(0.56, 1.85) * SR)
        blen = rng.randint(18, 95)
        amp = rng.uniform(0.25, 0.95) * math.exp(-max(0.0, (pos / SR - 0.60)) / 0.55)
        for j in range(blen):
            idx = pos + j
            if 0 <= idx < n:
                sparks[idx] += rng.uniform(-1.0, 1.0) * math.exp(-j / (blen * 0.22)) * amp
    sparks = one_pole_highpass(one_pole_lowpass(sparks, 7200.0), 1350.0)

    out = [0.0] * n
    charge_p = 0.0
    hum_p = 0.0
    drop_p = 0.0
    wob_p = 0.0

    for i in range(n):
        t = i / SR
        s = 0.0

        if t < 0.62:
            u = min(1.0, t / 0.60)
            f_c = 210.0 + 1780.0 * (u ** 2.15)
            charge_p += 2.0 * math.pi * f_c / SR
            hum_p += 2.0 * math.pi * (120.0 + 180.0 * u) / SR
            c_env = min(1.0, t / 0.04) * (0.35 + 0.65 * u) * (1.0 if t < 0.59 else max(0.0, (0.62 - t) / 0.03))
            fm = math.sin(charge_p + 0.65 * math.sin(hum_p))
            s += (0.62 * fm + 0.24 * math.sin(2.0 * charge_p)) * c_env

        if t >= 0.58:
            td = t - 0.58
            ring_env = min(1.0, td / 0.002) * math.exp(-td / 0.095)
            ring = (
                0.55 * math.sin(2.0 * math.pi * 2380.0 * td)
                + 0.38 * math.sin(2.0 * math.pi * 3570.0 * td)
            ) * ring_env

            f_drop = 33.0 + 910.0 * math.exp(-td / 0.26)
            wob_freq = 14.0 - 7.0 * min(1.0, td / 1.4)
            wob_p += 2.0 * math.pi * wob_freq / SR
            drop_p += 2.0 * math.pi * f_drop * (1.0 + 0.045 * math.sin(wob_p)) / SR

            d_env = min(1.0, td / 0.005) * math.exp(-td / 0.68)
            wob_amp = 0.78 + 0.22 * math.sin(wob_p)
            groan = math.tanh(
                1.5 * (
                    0.95 * math.sin(drop_p)
                    + 0.42 * math.sin(2.0 * drop_p + 0.4)
                    + 0.22 * math.sin(0.5 * drop_p)
                )
            ) * d_env * wob_amp

            s += ring + groan + 0.72 * sparks[i]

        out[i] = s

    out = add_tapped_reverb(out, [(0.068, 0.20), (0.155, 0.12)])
    return normalize_and_fade(out, peak_target=0.84, fade_in_ms=10.0, fade_out_ms=150.0, soft_drive=1.35)


def synth_cryo() -> list[float]:
    """2.2s deep flash-freeze crystalline shatter + arctic howling shimmer."""
    dur = 2.2
    n = int(SR * dur)
    rng = random.Random(808)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    frost_hiss = one_pole_highpass(one_pole_lowpass(noise, 7500.0), 1900.0)
    blizzard_mid = one_pole_highpass(one_pole_lowpass(noise, 1450.0), 380.0)

    chimes = [0.0] * n
    crystal_freqs = [
        1960.0, 2349.3, 2637.0, 2960.0, 3322.4, 3951.1, 4434.9, 4978.0, 5587.7,
    ]
    for k in range(22):
        onset = 0.03 + (k / 22.0) * 1.15 + rng.uniform(-0.015, 0.025)
        i0 = max(0, int(onset * SR))
        f_a = rng.choice(crystal_freqs) * rng.uniform(0.985, 1.015)
        f_b = f_a * rng.choice((1.414, 1.5, 1.732))
        amp = rng.uniform(0.18, 0.48) * math.exp(-max(0.0, onset - 0.1) / 0.95)
        clen = min(n - i0, int(SR * rng.uniform(0.18, 0.42)))
        for j in range(clen):
            lt = j / SR
            env = min(1.0, lt / 0.0018) * math.exp(-lt / 0.095)
            snap = rng.uniform(-0.45, 0.45) * math.exp(-lt / 0.005)
            tone = 0.72 * math.sin(2.0 * math.pi * f_a * lt) + 0.35 * math.sin(2.0 * math.pi * f_b * lt)
            chimes[i0 + j] += (tone + snap) * env * amp

    out = [0.0] * n
    shock_p = 0.0
    wind_p1 = 0.0
    wind_p2 = 0.0

    for i in range(n):
        t = i / SR

        f_sub = 38.0 + 115.0 * math.exp(-t / 0.05)
        shock_p += 2.0 * math.pi * f_sub / SR
        sub_env = min(1.0, t / 0.004) * math.exp(-t / 0.24)
        sub = (0.85 * math.sin(shock_p) + 0.30 * math.sin(2.0 * shock_p)) * sub_env

        vapor_env = min(1.0, t / 0.03) * math.exp(-t / 0.58)
        howl_env = min(1.0, t / 0.18) * math.exp(-max(0.0, t - 0.22) / 0.72)
        howl_mod = 0.75 + 0.25 * math.sin(2.0 * math.pi * 2.6 * t)

        f_howl = 880.0 - 55.0 * math.sin(2.0 * math.pi * 0.7 * t)
        wind_p1 += 2.0 * math.pi * f_howl / SR
        wind_p2 += 2.0 * math.pi * (f_howl * 1.498) / SR
        choir = (0.24 * math.sin(wind_p1) + 0.16 * math.sin(wind_p2)) * howl_env * howl_mod

        wind = (0.72 * frost_hiss[i] * vapor_env) + (0.85 * blizzard_mid[i] * howl_env * howl_mod)
        out[i] = 0.85 * sub + wind + choir + 1.05 * chimes[i]

    out = add_tapped_reverb(out, [(0.078, 0.28), (0.172, 0.19), (0.310, 0.11)])
    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=5.0, fade_out_ms=180.0, soft_drive=1.30)


def synth_forge() -> list[float]:
    """1.5s sci-fi harmonic crystal-anvil synthesis chord for the Orbital Astro-Forge."""
    dur = 1.5
    n = int(SR * dur)
    rng = random.Random(909)

    shimmer_noise = one_pole_highpass(
        one_pole_lowpass([rng.uniform(-1.0, 1.0) for _ in range(n)], 6800.0),
        2400.0,
    )

    out = [0.0] * n
    chord_notes = [
        (0.00, 196.00, 0.45, 0.42),
        (0.00, 392.00, 0.55, 0.62),
        (0.03, 587.33, 0.42, 0.68),
        (0.06, 739.99, 0.34, 0.72),
        (0.09, 880.00, 0.30, 0.75),
        (0.13, 1174.66, 0.24, 0.65),
        (0.17, 1567.98, 0.18, 0.55),
    ]

    for i in range(n):
        t = i / SR
        s = 0.0

        if t < 0.10:
            a_env = min(1.0, t / 0.0015) * math.exp(-t / 0.018)
            anvil = (
                0.65 * math.sin(2.0 * math.pi * 1680.0 * t)
                + 0.45 * math.sin(2.0 * math.pi * 2840.0 * t)
                + 0.32 * math.sin(2.0 * math.pi * 4390.0 * t)
            ) * a_env
            s += anvil

        for onset, freq, amp, tau in chord_notes:
            if t >= onset:
                lt = t - onset
                att = min(1.0, lt / 0.012)
                env = att * math.exp(-lt / tau)
                voice = (
                    0.62 * math.sin(2.0 * math.pi * freq * lt)
                    + 0.38 * math.sin(2.0 * math.pi * (freq * 1.0035) * lt + 0.5)
                    + 0.16 * math.sin(2.0 * math.pi * (freq * 2.0) * lt)
                )
                s += amp * voice * env

        if t < 0.55:
            w_env = min(1.0, t / 0.04) * math.exp(-t / 0.14)
            s += 0.26 * shimmer_noise[i] * w_env

        out[i] = s

    out = add_tapped_reverb(out, [(0.082, 0.26), (0.185, 0.16), (0.310, 0.09)])
    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=3.0, fade_out_ms=140.0, soft_drive=1.18)


def synth_scan() -> list[float]:
    """1.1s crisp orbital sonar/radar sweep ping with crystalline harmonic lock chime."""
    dur = 1.1
    n = int(SR * dur)
    rng = random.Random(1010)

    air = one_pole_highpass(one_pole_lowpass([rng.uniform(-1.0, 1.0) for _ in range(n)], 5800.0), 1800.0)
    out = [0.0] * n
    sweep_p = 0.0

    for i in range(n):
        t = i / SR
        s = 0.0

        if t < 0.38:
            u = min(1.0, t / 0.36)
            f_sw = 620.0 + 1340.0 * (u ** 1.35)
            sweep_p += 2.0 * math.pi * f_sw / SR
            sw_env = min(1.0, t / 0.015) * (1.0 if t < 0.31 else max(0.0, (0.38 - t) / 0.07))
            s += (0.52 * math.sin(sweep_p) + 0.16 * math.sin(2.0 * sweep_p)) * sw_env
            s += 0.14 * air[i] * sw_env

        if t >= 0.31:
            tp = t - 0.31
            att = min(1.0, tp / 0.004)
            ping_env = att * math.exp(-tp / 0.26)
            ping = (
                0.70 * math.sin(2.0 * math.pi * 1318.51 * tp)
                + 0.34 * math.sin(2.0 * math.pi * 1975.53 * tp)
                + 0.22 * math.sin(2.0 * math.pi * 830.61 * tp)
                + 0.16 * math.sin(2.0 * math.pi * 2637.02 * tp)
            )
            click = 0.24 * math.sin(2.0 * math.pi * 4600.0 * tp) * math.exp(-tp / 0.003)
            s += (ping + click) * ping_env

        if t >= 0.48:
            tc = t - 0.48
            c_env = min(1.0, tc / 0.005) * math.exp(-tc / 0.20)
            s += 0.32 * math.sin(2.0 * math.pi * 1760.0 * tc) * c_env

        out[i] = s

    out = add_tapped_reverb(out, [(0.085, 0.24), (0.185, 0.14), (0.305, 0.07)])
    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=5.0, fade_out_ms=90.0, soft_drive=1.12)


def synth_drill() -> list[float]:
    """2.5s deep sci-fi plasma laser drill hum + crackling molten rock resonance."""
    dur = 2.5
    n = int(SR * dur)
    rng = random.Random(1111)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    rock_sub = one_pole_highpass(one_pole_lowpass(one_pole_lowpass(noise, 130.0), 100.0), 26.0)
    plasma_sizzle = one_pole_highpass(one_pole_lowpass(noise, 6400.0), 1900.0)

    cracks = [0.0] * n
    for _ in range(90):
        pos = int(rng.uniform(0.28, 2.22) * SR)
        blen = rng.randint(24, 110)
        amp = rng.uniform(0.22, 0.85)
        for j in range(blen):
            idx = pos + j
            if 0 <= idx < n:
                cracks[idx] += rng.uniform(-1.0, 1.0) * math.exp(-j / (blen * 0.24)) * amp
    cracks = one_pole_highpass(one_pole_lowpass(cracks, 5200.0), 720.0)

    out = [0.0] * n
    spool_p = 0.0
    hum_p = 0.0
    mod_p = 0.0

    for i in range(n):
        t = i / SR
        if t < 0.34:
            u = t / 0.34
            beam = u * u * (3.0 - 2.0 * u)
        elif t < 2.08:
            beam = 1.0
        else:
            u = (t - 2.08) / (dur - 2.08)
            beam = max(0.0, (1.0 - u) ** 1.4)

        spool = 0.0
        if t < 0.42:
            u = min(1.0, t / 0.36)
            f_sp = 165.0 + 360.0 * (u ** 1.5)
            spool_p += 2.0 * math.pi * f_sp / SR
            sp_env = min(1.0, t / 0.03) * (1.0 if t < 0.32 else max(0.0, (0.42 - t) / 0.10))
            spool = 0.38 * math.sin(spool_p) * sp_env

        f_hum = 70.0 + 6.0 * beam + 2.5 * math.sin(2.0 * math.pi * 1.4 * t)
        hum_p += 2.0 * math.pi * f_hum / SR
        mod_p += 2.0 * math.pi * (17.5 + 3.0 * math.sin(2.0 * math.pi * 0.8 * t)) / SR
        pulse = 0.78 + 0.22 * math.sin(mod_p)

        hum = (
            0.92 * math.sin(hum_p)
            + 0.56 * math.sin(2.0 * hum_p + 0.3)
            + 0.34 * math.sin(3.0 * hum_p)
            + 0.20 * math.sin(6.0 * hum_p)
        ) * pulse * beam

        rumble = 2.6 * rock_sub[i] * beam * (0.85 + 0.15 * math.sin(mod_p * 0.5))
        sizzle = 0.44 * plasma_sizzle[i] * beam * pulse
        crk = 0.62 * cracks[i] * beam

        out[i] = spool + 0.78 * hum + rumble + sizzle + crk

    out = add_tapped_reverb(out, [(0.064, 0.18), (0.142, 0.10)])
    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=15.0, fade_out_ms=160.0, soft_drive=1.45)


def synth_catapult() -> list[float]:
    """1.3s sweeping magnetic warp acceleration whoosh for Gravity Catapults & Gravity Grapple."""
    dur = 1.3
    n = int(SR * dur)
    rng = random.Random(1212)

    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    rush_hi = one_pole_highpass(one_pole_lowpass(noise, 6600.0), 1450.0)
    rush_mid = one_pole_highpass(one_pole_lowpass(noise, 1900.0), 260.0)

    out = [0.0] * n
    kick_p = 0.0
    warp_p1 = 0.0
    warp_p2 = 0.0

    for i in range(n):
        t = i / SR

        f_k = 48.0 + 147.0 * math.exp(-t / 0.036)
        kick_p += 2.0 * math.pi * f_k / SR
        k_env = min(1.0, t / 0.003) * math.exp(-t / 0.11)
        kick = (0.85 * math.sin(kick_p) + 0.30 * math.sin(2.0 * kick_p)) * k_env

        u = min(1.0, t / 0.72)
        f_w = 190.0 + 1450.0 * (u ** 1.45)
        warp_p1 += 2.0 * math.pi * f_w / SR
        warp_p2 += 2.0 * math.pi * (f_w * 1.498) / SR
        w_env = min(1.0, t / 0.045) * math.exp(-max(0.0, t - 0.18) / 0.34)
        warp = (0.64 * math.sin(warp_p1) + 0.30 * math.sin(warp_p2)) * w_env

        whoosh_env = min(1.0, t / 0.14) * math.exp(-max(0.0, t - 0.20) / 0.32)
        whoosh = (0.82 * rush_mid[i] + 0.56 * rush_hi[i]) * whoosh_env

        shimmer = 0.0
        if t >= 0.14:
            ts = t - 0.14
            s_env = min(1.0, ts / 0.03) * math.exp(-ts / 0.32)
            shimmer = (0.28 * math.sin(2.0 * math.pi * 1318.5 * ts) + 0.16 * math.sin(2.0 * math.pi * 1975.5 * ts)) * s_env

        out[i] = kick + warp + whoosh + shimmer

    out = add_tapped_reverb(out, [(0.068, 0.22), (0.155, 0.13)])
    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=4.0, fade_out_ms=110.0, soft_drive=1.28)


def synth_monolith() -> list[float]:
    """1.6s deep resonant harmonic sci-fi bell/chord for the Echo Monolith puzzle & cosmic discoveries."""
    dur = 1.6
    n = int(SR * dur)
    out = [0.0] * n

    voices = [
        (0.00, 110.00, 0.42, 0.72),
        (0.00, 220.00, 0.52, 0.78),
        (0.01, 329.63, 0.42, 0.74),
        (0.02, 440.00, 0.48, 0.70),
        (0.04, 493.88, 0.32, 0.68),
        (0.06, 554.37, 0.28, 0.65),
        (0.08, 659.25, 0.24, 0.60),
        (0.11, 880.00, 0.18, 0.52),
    ]

    for i in range(n):
        t = i / SR
        s = 0.0

        if t < 0.14:
            att = min(1.0, t / 0.002)
            st_env = att * math.exp(-t / 0.024)
            s += (
                0.48 * math.sin(2.0 * math.pi * 1180.0 * t)
                + 0.34 * math.sin(2.0 * math.pi * 2310.0 * t)
                + 0.22 * math.sin(2.0 * math.pi * 3480.0 * t)
            ) * st_env

        for onset, freq, amp, tau in voices:
            if t >= onset:
                lt = t - onset
                env = min(1.0, lt / 0.018) * math.exp(-lt / tau)
                chorus = (
                    0.60 * math.sin(2.0 * math.pi * freq * lt)
                    + 0.40 * math.sin(2.0 * math.pi * (freq * 1.004) * lt + 0.7)
                    + 0.14 * math.sin(2.0 * math.pi * (freq * 2.0) * lt)
                )
                s += amp * chorus * env

        out[i] = s

    out = add_tapped_reverb(out, [(0.095, 0.30), (0.215, 0.20), (0.365, 0.12)])
    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=4.0, fade_out_ms=170.0, soft_drive=1.15)


def synth_scanner_ping() -> list[float]:
    """0.18s crisp analog sonar/radio direction-finder bearing tick (clean for dynamic Minecraft pitch shifting)."""
    dur = 0.18
    n = int(SR * dur)
    out = [0.0] * n

    for i in range(n):
        t = i / SR
        att = min(1.0, t / 0.0025)
        dec = math.exp(-t / 0.048)
        env = att * dec
        tone = (
            0.84 * math.sin(2.0 * math.pi * 1320.0 * t)
            + 0.16 * math.sin(2.0 * math.pi * 2640.0 * t)
        )
        tick = 0.22 * math.sin(2.0 * math.pi * 4100.0 * t) * math.exp(-t / 0.0022)
        out[i] = (tone + tick) * env

    return normalize_and_fade(out, peak_target=0.82, fade_in_ms=2.0, fade_out_ms=22.0, soft_drive=1.06)


SYNTHS = {
    "siren": synth_siren,
    "ignition": synth_ignition,
    "lock": synth_lock,
    "stage": synth_stage,
    "boom": synth_boom,
    "sonic": synth_sonic,
    "emp": synth_emp,
    "cryo": synth_cryo,
    "forge": synth_forge,
    "scan": synth_scan,
    "drill": synth_drill,
    "catapult": synth_catapult,
    "monolith": synth_monolith,
    "sonic_boom": synth_sonic_boom,
    "incoming_whistle": synth_incoming_whistle,
    "reentry_roar": synth_reentry_roar,
    "scanner_ping": synth_scanner_ping,
    "jet_whine": synth_jet_whine,
    "deep_rumble": synth_deep_rumble,
}


def parse_ogg_vorbis_header(path: Path) -> tuple[int, int]:
    """Parse Ogg Vorbis identification header directly to verify channel count & sample rate."""
    data = path.read_bytes()
    idx = data.find(b"\x01vorbis")
    if idx < 0 or idx + 16 > len(data):
        raise ValueError(f"Not a valid Ogg Vorbis stream: {path}")
    version = struct.unpack_from("<I", data, idx + 7)[0]
    channels = data[idx + 11]
    sample_rate = struct.unpack_from("<I", data, idx + 12)[0]
    if version != 0:
        raise ValueError(f"Unexpected Vorbis version {version} in {path}")
    return channels, sample_rate


def measure_decoded_ogg(ffmpeg: Path, ogg_path: Path) -> tuple[float, float, int]:
    """Decode Ogg Vorbis back to s16le mono PCM to measure true post-codec peak, RMS, and clipped samples."""
    res = subprocess.run(
        [str(ffmpeg), "-hide_banner", "-loglevel", "error", "-i", str(ogg_path), "-f", "s16le", "-ac", "1", "-"],
        capture_output=True,
    )
    if res.returncode != 0 or not res.stdout:
        raise RuntimeError(f"Failed decoding {ogg_path.name}: {res.stderr.decode('utf-8', 'replace')}")
    n = len(res.stdout) // 2
    vals = struct.unpack(f"<{n}h", res.stdout)
    max_abs = 0
    clipped = 0
    sq_sum = 0.0
    for v in vals:
        av = -v if v < 0 else v
        if av > max_abs:
            max_abs = av
        if av >= 32766:
            clipped += 1
        fv = v / 32767.0
        sq_sum += fv * fv
    return max_abs / 32767.0, math.sqrt(sq_sum / max(1, n)), clipped


def encode_mono_ogg(ffmpeg: Path, samples: list[float], out_ogg: Path, quality: str = "4") -> str:
    out_ogg.parent.mkdir(parents=True, exist_ok=True)
    cur_samples = samples
    ogg_peak = 0.0
    ogg_rms = 0.0
    clipped = 0

    for attempt in range(10):
        pcm = struct.pack(
            f"<{len(cur_samples)}h",
            *(max(-32767, min(32767, int(round(s * 32767.0)))) for s in cur_samples),
        )
        with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
            wav_path = Path(tmp.name)
        try:
            with wave.open(str(wav_path), "wb") as wf:
                wf.setnchannels(1)
                wf.setsampwidth(2)
                wf.setframerate(SR)
                wf.writeframes(pcm)

            cmd = [
                str(ffmpeg),
                "-y",
                "-hide_banner",
                "-loglevel",
                "error",
                "-i",
                str(wav_path),
                "-c:a",
                "libvorbis",
                "-ac",
                "1",
                "-ar",
                str(SR),
                "-q:a",
                quality,
                str(out_ogg),
            ]
            res = subprocess.run(cmd, capture_output=True, text=True)
            if res.returncode != 0:
                raise RuntimeError(f"ffmpeg failed for {out_ogg.name}: {res.stderr}")
        finally:
            wav_path.unlink(missing_ok=True)

        ogg_peak, ogg_rms, clipped = measure_decoded_ogg(ffmpeg, out_ogg)
        if clipped == 0 and ogg_peak <= 0.992:
            break
        # Gently trim pre-encode gain so lossy Vorbis MDCT overshoot never clips while staying maximally loud!
        if clipped > 5:
            trim = 0.90
        elif clipped > 0:
            trim = 0.945
        else:
            trim = 0.965 / max(ogg_peak, 1.0)
        cur_samples = [s * trim for s in cur_samples]

    if clipped > 0 or ogg_peak > 0.995:
        raise RuntimeError(
            f"CRITICAL: {out_ogg.name} still clips after Vorbis decode (peak={ogg_peak:.4f}, clipped={clipped})!"
        )

    # Verification #1: Binary Ogg Vorbis header check
    size = out_ogg.stat().st_size
    if size <= 0:
        raise RuntimeError(f"Empty output file: {out_ogg}")
    channels, rate = parse_ogg_vorbis_header(out_ogg)
    if channels != 1 or rate != SR:
        raise RuntimeError(f"CRITICAL: {out_ogg.name} invalid format (ch={channels}, sr={rate})!")

    # Verification #2: ffmpeg stream inspection
    probe = subprocess.run(
        [str(ffmpeg), "-hide_banner", "-i", str(out_ogg)],
        capture_output=True,
        text=True,
    )
    info = probe.stderr
    m_dur = re.search(r"Duration:\s*([0-9:.]+)", info)
    m_aud = re.search(r"Stream #0:0: Audio:\s*([^\r\n]+)", info)
    if not m_aud or "mono" not in m_aud.group(1):
        raise RuntimeError(f"ffmpeg did not confirm MONO for {out_ogg.name}: {info}")
    dur_str = m_dur.group(1) if m_dur else "?"
    tag = "PWR" if out_ogg.stem in POWER_SOUNDS else "AUX"
    return (
        f"[{tag}] {out_ogg.name:22s} | {size:6d} B | dur={dur_str} | "
        f"ch={channels},sr={rate} | ogg_peak={ogg_peak:.3f} | ogg_rms={ogg_rms:.3f} | clip={clipped}"
    )


def main(sounds_dir: Path | None = None, ffmpeg_path: Path | str | None = None, skip_existing: bool = False) -> None:
    ffmpeg = find_ffmpeg(ffmpeg_path)
    out_dir = sounds_dir or SOUNDS_DIR
    out_dir.mkdir(parents=True, exist_ok=True)
    print(f"Using ffmpeg: {ffmpeg}")
    for name, fn in SYNTHS.items():
        target = out_dir / f"{name}.ogg"
        if skip_existing and target.is_file() and target.stat().st_size > 0:
            ch, rate = parse_ogg_vorbis_header(target)
            if ch == 1 and rate == SR:
                continue
        samples = fn()
        report = encode_mono_ogg(ffmpeg, samples, target, quality="4")
        print("  OK", report)
    print(f"Synthesized & verified {len(SYNTHS)} strictly MONO Ogg Vorbis audio assets.")


if __name__ == "__main__":
    main()
