#!/usr/bin/env python3
"""Synthesize the built-in Beatbox drum kit (original sounds, CC0).

Every sound is generated from oscillators, noise and filters in this file.
No third-party samples are used. Output: 16-bit PCM mono WAV at 48 kHz.

Usage: python tools/make_kit.py [output_dir]
"""

from __future__ import annotations

import json
import struct
import sys
import wave
from pathlib import Path

import numpy as np

SR = 48000
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("app/src/main/assets/kit")


def fft_filter(x: np.ndarray, kind: str, cutoff: float, order: int = 2) -> np.ndarray:
    """Zero-phase Butterworth-magnitude filter applied in the frequency domain."""
    n = len(x)
    spec = np.fft.rfft(x)
    freqs = np.fft.rfftfreq(n, 1.0 / SR)
    f = np.maximum(freqs, 1e-6) / cutoff
    if kind == "hp":
        mag = f**order / np.sqrt(1.0 + f ** (2 * order))
    elif kind == "lp":
        mag = 1.0 / np.sqrt(1.0 + f ** (2 * order))
    elif kind == "bp":
        raise ValueError("use hp+lp")
    else:
        raise ValueError(kind)
    return np.fft.irfft(spec * mag, n)


def bandpass(x: np.ndarray, lo: float, hi: float, order: int = 2) -> np.ndarray:
    return fft_filter(fft_filter(x, "hp", lo, order), "lp", hi, order)


def fade_edges(x: np.ndarray, attack_ms: float = 0.2, release_ms: float = 30.0) -> np.ndarray:
    a = max(1, int(SR * attack_ms / 1000.0))
    r = max(1, int(SR * release_ms / 1000.0))
    y = x.copy()
    y[:a] *= np.linspace(0.0, 1.0, a, endpoint=False)
    y[-r:] *= np.linspace(1.0, 0.0, r)
    return y


def finalize(x: np.ndarray, peak: float = 0.92, fade_ms: float = 25.0, attack_ms: float = 0.2) -> np.ndarray:
    x = x - np.mean(x)
    x = fade_edges(x, attack_ms, fade_ms)
    m = float(np.max(np.abs(x)))
    if m > 0:
        x = x * (peak / m)
    return x


def write_wav(path: Path, x: np.ndarray) -> None:
    pcm = np.clip(x, -1.0, 1.0)
    ints = np.round(pcm * 32767.0).astype("<i2")
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(ints.tobytes())


def kick() -> np.ndarray:
    dur = 0.46
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(101)

    # Sine body with a fast pitch sweep from 205 Hz down to 47 Hz.
    f_end, f_start, tau_p = 47.0, 160.0, 0.030
    phase = 2 * np.pi * (f_end * t + (f_start - f_end) * tau_p * (1 - np.exp(-t / tau_p)))
    body = np.sin(phase) * np.exp(-t / 0.165)

    # Beater click so the kick reads on small speakers.
    click = rng.standard_normal(n) * np.exp(-t / 0.0022)
    click = fft_filter(click, "hp", 1800, 2)
    click *= 0.55

    # Gentle saturation adds harmonics without flattening the sweep.
    x = np.tanh(1.75 * (body + 0.32 * click))
    x *= 1.0 + 0.25 * np.exp(-t / 0.012)
    return finalize(x[: int(SR * 0.42)], peak=0.94, fade_ms=30.0)


def snare() -> np.ndarray:
    dur = 0.28
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(202)

    body = (
        0.62 * np.sin(2 * np.pi * 186.0 * t) * np.exp(-t / 0.065)
        + 0.34 * np.sin(2 * np.pi * 332.0 * t + 0.4) * np.exp(-t / 0.045)
        + 0.18 * np.sin(2 * np.pi * 498.0 * t + 1.1) * np.exp(-t / 0.028)
    )
    noise = bandpass(rng.standard_normal(n), 1100.0, 9500.0, 2) * (
        0.75 * np.exp(-t / 0.085) + 0.45 * np.exp(-t / 0.016)
    )
    noise /= max(1e-9, float(np.max(np.abs(noise))))
    x = 0.72 * body + 0.62 * noise
    x = np.tanh(1.25 * x)
    return finalize(x, peak=0.92, fade_ms=18.0)


def clap() -> np.ndarray:
    dur = 0.34
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(303)

    env = np.zeros(n)
    for offset, gain in ((0.0, 0.85), (0.0105, 0.75), (0.0215, 0.9), (0.0335, 1.0)):
        d = t - offset
        env += gain * np.where(d >= 0, np.exp(-np.maximum(d, 0) / 0.0055), 0.0)
    d = t - 0.034
    env += np.where(d >= 0, 0.85 * np.exp(-np.maximum(d, 0) / 0.085), 0.0)

    noise = bandpass(rng.standard_normal(n), 750.0, 4200.0, 2)
    noise /= max(1e-9, float(np.max(np.abs(noise))))
    x = noise * env
    x = np.tanh(1.5 * x)
    return finalize(x, peak=0.9, fade_ms=20.0)


def metallic_source(seed: int, n: int) -> np.ndarray:
    t = np.arange(n) / SR
    rng = np.random.default_rng(seed)
    freqs = (205.3, 304.4, 369.6, 522.7, 540.0, 800.0)
    metal = np.zeros(n)
    for f in freqs:
        metal += np.sign(np.sin(2 * np.pi * f * t + rng.uniform(0, np.pi)))
    metal = fft_filter(metal, "hp", 6800.0, 3)
    noise = fft_filter(rng.standard_normal(n), "hp", 7600.0, 3)
    metal /= max(1e-9, float(np.max(np.abs(metal))))
    noise /= max(1e-9, float(np.max(np.abs(noise))))
    return 0.72 * metal + 0.45 * noise


def hat_closed() -> np.ndarray:
    dur = 0.11
    n = int(SR * dur)
    t = np.arange(n) / SR
    src = metallic_source(404, n)
    src = fft_filter(src, "lp", 15500.0, 2)
    env = np.exp(-t / 0.026)
    x = src * env
    return finalize(x, peak=0.86, fade_ms=8.0, attack_ms=0.1)


def hat_open() -> np.ndarray:
    dur = 0.42
    n = int(SR * dur)
    t = np.arange(n) / SR
    src = metallic_source(505, n)
    src = fft_filter(src, "lp", 14500.0, 2)
    env = np.exp(-t / 0.165)
    x = src * env
    return finalize(x, peak=0.86, fade_ms=40.0, attack_ms=0.1)


def bass_808() -> np.ndarray:
    dur = 1.35
    n = int(SR * dur)
    t = np.arange(n) / SR
    f0 = 65.406  # C2
    f_start, tau_p = f0 * 0.65, 0.011
    phase = 2 * np.pi * (f0 * t + f_start * tau_p * (1 - np.exp(-t / tau_p)))
    env = np.exp(-t / 0.62) * (1.0 - 0.18 * np.exp(-t / 0.004))
    x = np.tanh(2.3 * np.sin(phase) * env)
    return finalize(x, peak=0.93, fade_ms=60.0, attack_ms=1.0)


def rim() -> np.ndarray:
    dur = 0.085
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(606)

    # Dry wooden shell: three short inharmonic body tones.
    shell = (
        0.9 * np.sin(2 * np.pi * 415.0 * t) * np.exp(-t / 0.010)
        + 0.6 * np.sin(2 * np.pi * 1130.0 * t + 0.6) * np.exp(-t / 0.0055)
        + 0.35 * np.sin(2 * np.pi * 2740.0 * t + 1.3) * np.exp(-t / 0.003)
    )

    # Stick snap: a very short band-limited noise click.
    snap = bandpass(rng.standard_normal(n), 1400.0, 8500.0, 2) * np.exp(-t / 0.0016)
    snap /= max(1e-9, float(np.max(np.abs(snap))))

    x = np.tanh(1.5 * (0.85 * shell + 0.7 * snap))
    return finalize(x, peak=0.9, fade_ms=8.0, attack_ms=0.1)


def perc() -> np.ndarray:
    dur = 0.16
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(707)

    # Clave-like bright ping: fast-decaying inharmonic partials.
    ping = (
        1.0 * np.sin(2 * np.pi * 2480.0 * t) * np.exp(-t / 0.016)
        + 0.42 * np.sin(2 * np.pi * 3690.0 * t + 0.9) * np.exp(-t / 0.008)
        + 0.22 * np.sin(2 * np.pi * 5210.0 * t + 1.7) * np.exp(-t / 0.005)
    )

    # Hollow conga-ish body with a quick downward pitch bend.
    f_end, f_start, tau_p = 196.0, 150.0, 0.018
    phase = 2 * np.pi * (f_end * t + f_start * tau_p * (1 - np.exp(-t / tau_p)))
    body = np.sin(phase) * np.exp(-t / 0.040)

    # Mallet tick.
    tick = fft_filter(rng.standard_normal(n), "hp", 3200.0, 2) * np.exp(-t / 0.0013)
    tick /= max(1e-9, float(np.max(np.abs(tick))))

    x = np.tanh(1.35 * (0.8 * ping + 0.55 * body + 0.35 * tick))
    return finalize(x, peak=0.91, fade_ms=14.0, attack_ms=0.1)


def tom() -> np.ndarray:
    dur = 0.42
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(808)

    # Low-mid tom: sine with a pitch drop from ~146 Hz to ~104 Hz.
    f_end, f_start, tau_p = 104.0, 82.0, 0.045
    phase = 2 * np.pi * (f_end * t + f_start * tau_p * (1 - np.exp(-t / tau_p)))
    body = np.sin(phase) * np.exp(-t / 0.135)
    # Inharmonic upper partial gives the head some tone.
    body += 0.28 * np.sin(1.58 * phase + 0.4) * np.exp(-t / 0.060)

    stick = bandpass(rng.standard_normal(n), 700.0, 5200.0, 2) * np.exp(-t / 0.0035)
    stick /= max(1e-9, float(np.max(np.abs(stick))))

    x = np.tanh(1.4 * (body + 0.35 * stick))
    return finalize(x, peak=0.9, fade_ms=35.0, attack_ms=0.15)


def ride() -> np.ndarray:
    dur = 0.86
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(909)

    # Inharmonic bell partials on a 520 Hz base produce the "ping".
    bell = np.zeros(n)
    base = 520.0
    for ratio, gain, decay in (
        (1.0, 1.0, 0.30),
        (1.58, 0.7, 0.26),
        (2.24, 0.55, 0.20),
        (2.93, 0.45, 0.17),
        (3.61, 0.35, 0.14),
        (4.48, 0.28, 0.12),
        (5.72, 0.22, 0.09),
        (6.93, 0.16, 0.07),
        (8.41, 0.12, 0.06),
    ):
        bell += gain * np.sin(2 * np.pi * base * ratio * t + rng.uniform(0, np.pi)) * np.exp(-t / decay)
    bell /= max(1e-9, float(np.max(np.abs(bell))))

    # Wash: band-limited noise that shimmers with a slow beating tremolo.
    wash = bandpass(rng.standard_normal(n), 4800.0, 13500.0, 2)
    wash /= max(1e-9, float(np.max(np.abs(wash))))
    lfo = 0.78 + 0.22 * np.sin(2 * np.pi * 5.3 * t + 0.5)
    wash *= (0.55 * np.exp(-t / 0.22) + 0.18 * np.exp(-t / 0.55)) * lfo

    stick = fft_filter(rng.standard_normal(n), "hp", 5200.0, 2) * np.exp(-t / 0.0025)
    stick /= max(1e-9, float(np.max(np.abs(stick))))

    x = np.tanh(1.2 * (0.62 * bell + 0.5 * wash + 0.25 * stick))
    return finalize(x, peak=0.9, fade_ms=90.0, attack_ms=0.1)


SOUNDS = [
    ("kick", "Kick", "kick.wav", kick, 1, 0),
    ("snare", "Snare", "snare.wav", snare, 0, 0),
    ("clap", "Clap", "clap.wav", clap, 0, 0),
    ("hat", "Closed Hat", "hat.wav", hat_closed, 1, 1),
    ("ohat", "Open Hat", "ohat.wav", hat_open, 0, 1),
    ("bass", "808", "bass.wav", bass_808, 0, 2),
    ("rim", "Rim", "rim.wav", rim, 0, 0),
    ("perc", "Perc", "perc.wav", perc, 0, 0),
    ("tom", "Tom", "tom.wav", tom, 0, 0),
    ("ride", "Ride", "ride.wav", ride, 0, 0),
]


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    report = []
    for sid, name, filename, fn, default_row, choke in SOUNDS:
        x = fn()
        assert np.all(np.isfinite(x)), sid
        assert float(np.max(np.abs(x))) <= 0.999, sid
        assert abs(float(x[0])) < 0.05, f"{sid} starts with a step: {x[0]}"
        write_wav(OUT / filename, x)
        rms = float(np.sqrt(np.mean(x**2)))
        report.append(
            {
                "id": sid,
                "name": name,
                "file": filename,
                "seconds": round(len(x) / SR, 3),
                "peak": round(float(np.max(np.abs(x))), 3),
                "rms_db": round(20 * np.log10(max(rms, 1e-9)), 1),
                "tail_db": round(20 * np.log10(max(abs(float(x[-1])), 1e-9)), 1),
            }
        )
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
