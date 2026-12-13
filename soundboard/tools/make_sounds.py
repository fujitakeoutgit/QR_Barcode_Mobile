#!/usr/bin/env python3
"""Synthesizes the soundboard's built-in sounds.

Every sound is generated from scratch here (oscillators, noise and filters), so
the app ships no third-party audio. Output: 16-bit mono WAV files at 22050 Hz in
src/main/assets/sounds/. Run from anywhere:

    python3 soundboard/tools/make_sounds.py

Needs only numpy.
"""
import math
import os
import wave

import numpy as np

SR = 22050
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "assets", "sounds")
rng = np.random.default_rng(1234)


# ---------------------------------------------------------------- primitives

def t_axis(dur):
    return np.arange(int(dur * SR)) / SR


def silence(dur):
    return np.zeros(int(dur * SR))


def phase_from_freq(freq):
    """freq: scalar or per-sample array (Hz). Returns the phase in cycles."""
    if np.isscalar(freq):
        return None
    return np.cumsum(freq) / SR


def osc(kind, freq, dur, phase0=0.0):
    n = int(dur * SR)
    if np.isscalar(freq):
        ph = phase0 + freq * np.arange(n) / SR
    else:
        ph = phase0 + np.cumsum(freq[:n]) / SR
    frac = ph % 1.0
    if kind == "sine":
        return np.sin(2 * np.pi * ph)
    if kind == "square":
        return np.where(frac < 0.5, 1.0, -1.0)
    if kind == "pulse25":
        return np.where(frac < 0.25, 1.0, -1.0)
    if kind == "saw":
        return 2.0 * frac - 1.0
    if kind == "tri":
        return 4.0 * np.abs(frac - 0.5) - 1.0
    raise ValueError(kind)


def additive(freq, dur, partials):
    """Sum of harmonics; partials is a list of (harmonic number, amplitude)."""
    out = np.zeros(int(dur * SR))
    for h, a in partials:
        f = freq * h if np.isscalar(freq) else freq * h
        out += a * osc("sine", f, dur)
    return out


def noise(dur):
    return rng.uniform(-1, 1, int(dur * SR))


def env_adsr(n, a=0.005, d=0.05, s=0.7, r=0.05):
    a_n, d_n, r_n = int(a * SR), int(d * SR), int(r * SR)
    s_n = max(0, n - a_n - d_n - r_n)
    e = np.concatenate([
        np.linspace(0, 1, a_n, endpoint=False),
        np.linspace(1, s, d_n, endpoint=False),
        np.full(s_n, s),
        np.linspace(s, 0, r_n),
    ])
    return np.pad(e, (0, max(0, n - len(e))))[:n]


def env_exp(n, decay, attack=0.002):
    t = np.arange(n) / SR
    e = np.exp(-t / decay)
    a_n = max(1, int(attack * SR))
    e[:a_n] *= np.linspace(0, 1, a_n)
    return e


def lowpass(x, cutoff):
    """One-pole low-pass; cutoff scalar or per-sample array."""
    y = np.empty_like(x)
    c = np.broadcast_to(np.asarray(cutoff, dtype=float), x.shape)
    alpha = 1.0 - np.exp(-2.0 * np.pi * c / SR)
    acc = 0.0
    for i in range(len(x)):
        acc += alpha[i] * (x[i] - acc)
        y[i] = acc
    return y


def highpass(x, cutoff):
    return x - lowpass(x, cutoff)


def bandpass(x, center, q=5.0):
    """RBJ biquad band-pass, constant center frequency."""
    w0 = 2 * np.pi * center / SR
    alpha = np.sin(w0) / (2 * q)
    b0, b1, b2 = alpha, 0.0, -alpha
    a0, a1, a2 = 1 + alpha, -2 * np.cos(w0), 1 - alpha
    b0, b1, b2, a1, a2 = b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0
    y = np.zeros_like(x)
    x1 = x2 = y1 = y2 = 0.0
    for i in range(len(x)):
        xi = x[i]
        yi = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2, x1, y2, y1 = x1, xi, y1, yi
        y[i] = yi
    return y


def place(buf, sound, at, gain=1.0):
    i = int(at * SR)
    end = min(len(buf), i + len(sound))
    buf[i:end] += gain * sound[: end - i]
    return buf


def mix(dur, *events):
    buf = silence(dur)
    for snd, at, *g in events:
        place(buf, snd, at, g[0] if g else 1.0)
    return buf


def soft_clip(x, drive=1.0):
    return np.tanh(x * drive) / np.tanh(drive)


def fade(x, fin=0.003, fout=0.02):
    x = x.copy()
    a, b = int(fin * SR), int(fout * SR)
    if a:
        x[:a] *= np.linspace(0, 1, a)
    if b:
        x[-b:] *= np.linspace(1, 0, b)
    return x


def note(name):
    names = {"C": 0, "C#": 1, "D": 2, "D#": 3, "E": 4, "F": 5, "F#": 6, "G": 7, "G#": 8, "A": 9, "A#": 10, "B": 11}
    pitch, octave = name[:-1], int(name[-1])
    midi = 12 * (octave + 1) + names[pitch]
    return 440.0 * 2 ** ((midi - 69) / 12)


def write(name, x, peak=0.89):
    x = np.asarray(x, dtype=float)
    x = fade(x)
    m = np.max(np.abs(x))
    if m > 0:
        x = x / m * peak
    data = (np.clip(x, -1, 1) * 32767).astype("<i2")
    os.makedirs(OUT, exist_ok=True)
    with wave.open(os.path.join(OUT, name + ".wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(data.tobytes())
    print(f"{name:16s} {len(x) / SR:5.2f}s")


# ---------------------------------------------------------------- instruments

def brass(freq, dur, bright=2500, vib=0.0, vib_rate=5.5):
    t = t_axis(dur)
    f = freq * (1 + vib * np.sin(2 * np.pi * vib_rate * t)) if vib else np.full(len(t), freq)
    x = osc("saw", f, dur) + 0.5 * osc("saw", f * 1.003, dur)
    e = env_adsr(len(t), a=0.03, d=0.08, s=0.8, r=0.06)
    return lowpass(x, 300 + bright * e) * e


def bell(freq, dur, decay=0.6):
    n = int(dur * SR)
    parts = [(1, 1.0, decay), (2.0, 0.5, decay * 0.6), (2.76, 0.35, decay * 0.4), (5.4, 0.2, decay * 0.25), (8.93, 0.1, decay * 0.15)]
    out = np.zeros(n)
    for h, a, d in parts:
        out += a * osc("sine", freq * h, dur) * env_exp(n, d)
    return out


def kick(dur=0.5, f0=150, f1=45):
    n = int(dur * SR)
    t = t_axis(dur)
    f = f1 + (f0 - f1) * np.exp(-t / 0.045)
    body = osc("sine", f, dur) * env_exp(n, 0.18)
    click = lowpass(noise(dur), 3000) * env_exp(n, 0.004)
    return body + 0.3 * click


def snare(dur=0.35, tone=190):
    n = int(dur * SR)
    body = osc("tri", tone, dur) * env_exp(n, 0.06)
    nz = highpass(noise(dur), 1500) * env_exp(n, 0.11)
    return 0.6 * body + nz


def hihat(dur=0.12, decay=0.03):
    n = int(dur * SR)
    metal = sum(osc("square", f, dur) for f in (205.3, 304.4, 369.6, 522.7, 540.0, 800.0))
    x = highpass(bandpass(metal / 6 + 0.5 * noise(dur), 9000, 1.2), 6000)
    return x * env_exp(n, decay)


def crash(dur=2.0):
    n = int(dur * SR)
    metal = sum(osc("square", f, dur) for f in (205.3, 304.4, 369.6, 522.7, 540.0, 800.0, 1043.0))
    x = highpass(0.4 * metal / 7 + noise(dur), 3500)
    return x * env_exp(n, 0.55, attack=0.001)


def tom(freq, dur=0.5):
    n = int(dur * SR)
    t = t_axis(dur)
    f = freq * (1 + 0.5 * np.exp(-t / 0.03))
    return osc("sine", f, dur) * env_exp(n, 0.2) + 0.15 * lowpass(noise(dur), 2000) * env_exp(n, 0.01)


def clap_one(dur=0.3):
    n = int(dur * SR)
    nz = bandpass(noise(dur), 1200, 1.5)
    e = np.zeros(n)
    for k, off in enumerate((0.0, 0.011, 0.022)):
        i = int(off * SR)
        e[i:] += env_exp(n - i, 0.006) * (0.8 if k < 2 else 1.0)
    i = int(0.03 * SR)
    e[i:] += 0.8 * env_exp(n - i, 0.07)
    return nz * e


def chip(kind, freq, dur, vol_decay=None):
    n = int(dur * SR)
    x = osc(kind, freq, dur)
    e = env_exp(n, vol_decay) if vol_decay else env_adsr(n, a=0.002, d=0.01, s=0.9, r=0.01)
    return 0.6 * x * e


# ---------------------------------------------------------------- sounds

def s_airhorn():
    def blast(dur):
        t = t_axis(dur)
        bend = 1 - 0.05 * np.exp(-t / 0.04)
        x = np.zeros(len(t))
        for f in (466.0, 478.0, 554.0, 593.0):
            x += osc("saw", f * bend, dur)
        x = lowpass(x, 3800)
        x += 0.08 * noise(dur)
        x = soft_clip(x * 0.6, 3.0)
        return x * env_adsr(len(t), a=0.015, d=0.05, s=0.9, r=0.05)
    return mix(1.75, (blast(0.18), 0.0), (blast(0.18), 0.24), (blast(1.1), 0.5))


def s_rimshot():
    return mix(1.6, (tom(220, 0.4), 0.0), (tom(160, 0.5), 0.22), (kick(0.4), 0.22, 0.5), (crash(1.2) * 0.7, 0.45))


def s_sad_trombone():
    seq = [("D4", 0.0, 0.45), ("C#4", 0.5, 0.45), ("C4", 1.0, 0.45), ("B3", 1.5, 1.3)]
    out = silence(2.9)
    for nm, at, d in seq:
        vib = 0.018 if nm == "B3" else 0.0
        bright = 1600
        x = brass(note(nm) / 2 * 2, d, bright=bright, vib=vib, vib_rate=6)
        # "wah" from a mute: sweep the filter on each note
        t = t_axis(d)
        wah = 400 + 2200 * np.clip(np.sin(np.pi * t / d), 0, 1) ** 0.6
        place(out, lowpass(x, wah), at)
    return out


def s_applause(dur=3.2):
    out = silence(dur)
    count = 260
    for _ in range(count):
        at = rng.uniform(0, dur - 0.3)
        # densest in the middle
        g = 0.4 + 0.6 * math.sin(math.pi * at / dur)
        c = bandpass(noise(0.08), rng.uniform(800, 2400), 2.0) * env_exp(int(0.08 * SR), 0.012)
        place(out, c, at, g * rng.uniform(0.4, 1.0))
    e = np.minimum(1, t_axis(dur) / 0.3) * np.minimum(1, (dur - t_axis(dur)) / 1.0)
    return out * e


def s_crickets():
    out = silence(3.0)
    for k in range(6):
        at = 0.15 + k * 0.48 + rng.uniform(-0.03, 0.03)
        for j in range(3):
            n = int(0.035 * SR)
            ch = osc("sine", 4600, 0.035) * np.sin(np.pi * np.arange(n) / n)
            place(out, ch, at + j * 0.045, 0.9 if k % 2 == 0 else 0.6)
    return out


def s_tada():
    out = silence(2.0)
    for nm in ("C4", "E4", "G4"):
        place(out, brass(note(nm), 0.14, bright=3000), 0.0, 0.7)
    for nm in ("C4", "E4", "G4", "C5"):
        place(out, brass(note(nm), 1.5, bright=3200, vib=0.006), 0.2, 0.7)
    place(out, crash(1.6) * 0.35, 0.2)
    return out


def s_buzzer():
    d = 0.9
    x = osc("square", 98, d) + osc("square", 103, d) + 0.5 * osc("saw", 49, d)
    return lowpass(x, 2500) * env_adsr(int(d * SR), a=0.01, s=1.0, r=0.04)


def s_ding():
    return mix(1.6, (bell(note("E6"), 1.2, 0.5), 0.0), (bell(note("A6"), 1.4, 0.6), 0.16))


def s_drumroll():
    dur = 3.2
    out = silence(dur)
    t = 0.0
    while t < 2.2:
        g = 0.25 + 0.75 * (t / 2.2) ** 1.5
        place(out, snare(0.12, 200) * rng.uniform(0.8, 1.0), t, g)
        t += 0.045 + rng.uniform(-0.004, 0.004)
    place(out, crash(1.0), 2.25)
    place(out, kick(0.5), 2.25, 0.8)
    return out


def s_boing():
    d = 1.0
    t = t_axis(d)
    f = 180 + 120 * t / d + 60 * np.sin(2 * np.pi * 14 * t) * np.exp(-t / 0.35)
    x = osc("tri", f, d) + 0.3 * osc("sine", f * 2, d)
    return x * env_exp(int(d * SR), 0.35)


def s_slide_whistle():
    d = 1.6
    t = t_axis(d)
    f = np.where(t < 0.8, 600 + 1400 * np.clip(t / 0.8, 0, 1) ** 1.3, 2000 - 1500 * np.clip((t - 0.8) / 0.8, 0, 1) ** 0.8)
    f = f * (1 + 0.01 * np.sin(2 * np.pi * 6 * t))
    x = osc("sine", f, d) + 0.04 * bandpass(noise(d), 2000, 1)
    return x * env_adsr(len(t), a=0.04, s=1.0, r=0.1)


def s_censor():
    d = 0.75
    return osc("sine", 1000, d) * env_adsr(int(d * SR), a=0.003, s=1.0, r=0.005)


def s_record_scratch():
    d = 0.9
    t = t_axis(d)
    # back-and-forth motion modulates the pitch of filtered noise + a voice-like buzz
    motion = np.sin(2 * np.pi * 3.3 * t) * np.exp(-t / 0.6)
    f = 300 + 900 * np.abs(motion)
    x = osc("saw", f, d) * 0.4 + bandpass(noise(d), 1500, 0.8)
    x = lowpass(x, 800 + 3000 * np.abs(motion))
    return x * (0.2 + np.abs(motion)) * env_adsr(len(t), a=0.005, s=1.0, r=0.1)


def s_dun_dun():
    def hit(nm, d):
        x = brass(note(nm), d, bright=1800) + 0.8 * brass(note(nm) / 2, d, bright=900)
        n = int(d * SR)
        return x + 0.5 * osc("sine", note(nm) / 4, d) * env_exp(n, d / 2)
    out = silence(3.2)
    place(out, hit("D3", 0.3), 0.0)
    place(out, hit("D3", 0.3), 0.45)
    place(out, hit("C3", 2.0) * np.linspace(1, 0.7, int(2.0 * SR)), 0.9)
    place(out, tom(70, 1.2), 0.9, 0.8)
    return out


def s_whoosh():
    d = 0.9
    t = t_axis(d)
    c = 300 + 3500 * np.sin(np.pi * t / d) ** 2
    x = lowpass(noise(d), c) - lowpass(noise(d), c * 0.3) * 0.5
    return x * np.sin(np.pi * t / d) ** 2


def s_explosion():
    d = 2.6
    n = int(d * SR)
    t = t_axis(d)
    rumble = lowpass(noise(d), 150 + 2500 * np.exp(-t / 0.08)) * env_exp(n, 0.7)
    boom = osc("sine", 40 + 60 * np.exp(-t / 0.1), d) * env_exp(n, 0.4)
    crackle = highpass(noise(d), 2000) * (rng.random(n) > 0.997) * env_exp(n, 0.5) * 3
    return soft_clip(2.5 * rumble + boom + crackle, 2.0)


def s_doorbell():
    return mix(2.0, (bell(note("E5"), 1.2, 0.7), 0.0), (bell(note("C5"), 1.6, 0.9), 0.55))


def s_siren():
    d = 3.0
    t = t_axis(d)
    f = 750 + 350 * np.sin(2 * np.pi * 0.7 * t - np.pi / 2)
    x = osc("saw", f, d) * 0.6 + osc("square", f, d) * 0.3
    return lowpass(x, 3000) * env_adsr(len(t), a=0.1, s=1.0, r=0.3)


def s_alarm():
    out = silence(2.4)
    for k in range(4):
        for j in range(4):
            place(out, osc("square", 2350, 0.06) * 0.5, k * 0.6 + j * 0.09)
    return lowpass(out, 6000)


def s_heartbeat():
    def thump(g):
        return lowpass(kick(0.3, f0=90, f1=40), 400) * g
    out = silence(2.6)
    for k in range(3):
        at = 0.05 + k * 0.85
        place(out, thump(1.0), at)
        place(out, thump(0.7), at + 0.22)
    return out


def s_thunder():
    d = 4.0
    n = int(d * SR)
    t = t_axis(d)
    crack = highpass(noise(d), 800) * env_exp(n, 0.06)
    roll = lowpass(noise(d), 180) * (0.4 + 0.6 * np.abs(np.sin(2 * np.pi * 1.3 * t))) * env_exp(n, 1.3)
    e = np.minimum(1, t / 0.02)
    return soft_clip((0.6 * crack + 4.0 * roll) * e, 1.5)


def s_cha_ching():
    out = silence(1.8)
    # drawer slide + latch
    place(out, bandpass(noise(0.18), 2500, 1) * env_exp(int(0.18 * SR), 0.05), 0.0, 0.6)
    place(out, hihat(0.08, 0.02), 0.18, 0.8)
    # bells
    place(out, bell(note("C7"), 1.2, 0.5), 0.25, 0.6)
    place(out, bell(note("G6"), 1.4, 0.6), 0.32, 0.6)
    place(out, highpass(noise(1.0), 6000) * env_exp(int(SR), 0.25), 0.25, 0.25)
    return out


def s_trumpet_charge():
    seq = [("G4", 0.0, 0.14), ("C5", 0.16, 0.14), ("E5", 0.32, 0.14), ("G5", 0.48, 0.28), ("E5", 0.8, 0.14), ("G5", 0.96, 0.9)]
    out = silence(2.0)
    for nm, at, d in seq:
        place(out, brass(note(nm), d, bright=3500), at)
    return out


# ---- game sounds

def s_coin():
    return np.concatenate([chip("square", note("A5"), 0.07), chip("square", note("D6"), 0.45, vol_decay=0.15)])


def s_power_up():
    out = []
    base = [note(x) for x in ("C5", "E5", "G5", "C6")]
    for k in range(3):
        for f in base:
            out.append(chip("pulse25", f * 2 ** (k * 2 / 12), 0.045))
    out.append(chip("pulse25", note("E6"), 0.3, vol_decay=0.12))
    return np.concatenate(out)


def s_jump():
    d = 0.3
    t = t_axis(d)
    f = 250 + 900 * (t / d) ** 0.7
    return 0.6 * osc("square", f, d) * env_exp(len(t), 0.18)


def s_laser():
    d = 0.35
    t = t_axis(d)
    f = 1800 * np.exp(-t / 0.08) + 200
    return 0.6 * osc("saw", f, d) * env_exp(len(t), 0.12)


def s_game_over():
    seq = [("B4", 0.18), ("F5", 0.18), ("F5", 0.18), ("F5", 0.2), ("E5", 0.22), ("D5", 0.24), ("C5", 0.6)]
    parts = []
    for nm, d in seq:
        parts.append(chip("pulse25", note(nm), d))
        parts.append(silence(0.03))
    bass = [("G3", 0.42), ("G3", 0.42), ("C3", 1.0)]
    lead = np.concatenate(parts)
    low = np.concatenate([chip("tri", note(nm), d) for nm, d in bass])
    out = silence(max(len(lead), len(low)) / SR)
    place(out, lead, 0)
    place(out, low, 0, 0.8)
    return out


def s_level_up():
    seq = ["C5", "G4", "C5", "E5", "G5", "C6"]
    parts = [chip("square", note(nm), 0.08) for nm in seq]
    parts.append(chip("square", note("C6"), 0.1))
    parts.append(chip("square", note("E6"), 0.1))
    parts.append(chip("square", note("G6"), 0.5, vol_decay=0.2))
    return np.concatenate(parts)


def s_hurt():
    d = 0.35
    t = t_axis(d)
    f = 400 * np.exp(-t / 0.1) + 80
    x = osc("square", f, d) * 0.5 + 0.5 * lowpass(noise(d), 3000)
    return x * env_exp(len(t), 0.1)


def s_blip():
    return np.concatenate([chip("square", note("C6"), 0.05), chip("square", note("G6"), 0.08, vol_decay=0.05)])


def s_one_up():
    seq = ["E5", "G5", "E6", "C6", "D6", "G6"]
    return np.concatenate([chip("square", note(nm) * 1.06, 0.1) for nm in seq])


def s_teleport():
    d = 0.9
    t = t_axis(d)
    f = 300 + 2500 * (t / d) + 400 * np.sin(2 * np.pi * 30 * t)
    return 0.6 * osc("tri", f, d) * env_adsr(len(t), a=0.01, s=1.0, r=0.3)


# ---- drum kit

def s_kick():
    return kick(0.55)


def s_snare():
    return snare(0.35)


def s_hihat():
    return hihat(0.12, 0.03)


def s_open_hat():
    return hihat(0.6, 0.18)


def s_clap():
    return clap_one(0.35)


def s_crash():
    return crash(2.2)


def s_tom_hi():
    return tom(200, 0.5)


def s_tom_lo():
    return tom(110, 0.6)


def s_cowbell():
    d = 0.5
    n = int(d * SR)
    x = osc("square", 545, d) + osc("square", 815, d)
    return bandpass(x, 800, 2.0) * env_exp(n, 0.12)


def s_bass_808():
    d = 1.4
    t = t_axis(d)
    f = 49 + 30 * np.exp(-t / 0.02)
    x = osc("sine", f, d)
    return soft_clip(x * env_exp(len(t), 0.6), 1.6)


def s_shaker():
    d = 0.2
    t = t_axis(d)
    e = np.sin(np.pi * t / d) ** 3
    return highpass(noise(d), 5000) * e


def s_rim():
    d = 0.15
    n = int(d * SR)
    x = bandpass(noise(d), 1700, 6) * 3 + osc("tri", 1700, d)
    return x * env_exp(n, 0.015)


SOUNDS = {
    "airhorn": s_airhorn, "rimshot": s_rimshot, "sad_trombone": s_sad_trombone, "applause": s_applause,
    "crickets": s_crickets, "tada": s_tada, "buzzer": s_buzzer, "ding": s_ding, "drumroll": s_drumroll,
    "boing": s_boing, "slide_whistle": s_slide_whistle, "censor": s_censor, "record_scratch": s_record_scratch,
    "dun_dun": s_dun_dun, "whoosh": s_whoosh, "explosion": s_explosion, "doorbell": s_doorbell,
    "siren": s_siren, "alarm": s_alarm, "heartbeat": s_heartbeat, "thunder": s_thunder,
    "cha_ching": s_cha_ching, "charge": s_trumpet_charge,
    "coin": s_coin, "power_up": s_power_up, "jump": s_jump, "laser": s_laser, "game_over": s_game_over,
    "level_up": s_level_up, "hurt": s_hurt, "blip": s_blip, "extra_life": s_one_up, "teleport": s_teleport,
    "kick": s_kick, "snare": s_snare, "hihat": s_hihat, "open_hat": s_open_hat, "clap": s_clap,
    "crash": s_crash, "tom_hi": s_tom_hi, "tom_lo": s_tom_lo, "cowbell": s_cowbell, "bass_808": s_bass_808,
    "shaker": s_shaker, "rim": s_rim,
}

if __name__ == "__main__":
    for name, fn in SOUNDS.items():
        write(name, fn())
