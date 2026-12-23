"""Synthesizes the music and sounds of the Cloud Monastery: python music.py. Needs what ../sounds.py needs.

A bamboo flute over plucked strings, slow enough to glide to. Everything is made from the five notes of one scale, so
the wind bells of the puzzles (which use the same scale) never sound wrong on top of it.
"""
import sys
from functools import lru_cache
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import sounds  # noqa: E402
from sounds import OUT, SR, bell, decay, endless, mix, noise, rng, save, t, tone  # noqa: E402

BEAT = 0.75
BAR = 4 * BEAT
CHORDS = {"D": "D A F#", "Bm": "B F# D", "G": "G D B", "A": "A E C#", "F#m": "F# C# A"}
FIRST = ("D Bm G A Bm G A D",
         """A5 . . B5 D6 . B5 .   A5 . . . F#5 . . .   E5 . . F#5 A5 . F#5 .   E5 . . . . . D5 E5
            F#5 . . A5 B5 . A5 .   D6 . . B5 A5 . F#5 .   E5 . F#5 . A5 . F#5 E5   D5 . . . . . . .""")
SECOND = ("Bm F#m G D G Bm A D",
          """D6 . . E6 F#6 . E6 .   D6 . B5 . A5 . . .   B5 . . D6 E6 . D6 .   B5 . A5 . F#5 . . .
             B5 . . A5 B5 . D6 .   A5 . . F#5 E5 . F#5 .   A5 . B5 . D6 . E6 .   D6 . . . . . . .""")
#        phrase, who plays the tune, drums
PARTS = ((FIRST, "", 0), (FIRST, "flute", 0), (SECOND, "flute", 1), (FIRST, "bells", 0), (FIRST, "flute", 1), (SECOND, "both", 2))


def hz(name):
    """Written in D, played in G like the bells: a bamboo flute is deep."""
    return sounds.hz(name) * 2 ** (-7 / 12)


@lru_cache(None)
def pluck(note, sec=2.6):
    """A silk string over a wooden body."""
    f = hz(note)
    n = int(sec * SR)
    period = SR / f - 0.5
    whole = int(period)
    part = period - whole
    x = np.zeros(n)
    x[:whole] = signal.lfilter([0.55], [1, -0.45], rng.uniform(-1, 1, whole))
    loss = 0.5 * 0.001 ** (1 / (f * min(sec, 2.4 * (220 / f) ** 0.4 + 0.5)))
    a = np.zeros(whole + 3)
    a[0] = 1
    a[whole] -= loss * (1 - part)
    a[whole + 1] -= loss
    a[whole + 2] -= loss * part
    y = signal.lfilter([1], a, x)
    y = y / np.abs(y).max() + 0.12 * decay(tone(180, sec), 40, 0.001)[:n]
    y[-2000:] *= np.linspace(1, 0, 2000)
    return y


def flute(note, before, sec):
    """A bamboo flute: it slides into the note, breathes, and only then begins to shake."""
    f = hz(note)
    n = int(sec * SR)
    y = np.arange(n) / SR
    start = hz(before) if before else f * 0.97
    k = 1 + (min(max(start / f, 0.89), 1.12) - 1) * np.exp(-y * 28)
    k *= 1 + 0.006 * np.sin(2 * np.pi * 4.9 * y) * np.clip((y - 0.35) / 0.5, 0, 1)
    ph = 2 * np.pi * np.cumsum(f * k) / SR
    x = np.sin(ph) + 0.24 * np.sin(2 * ph) + 0.10 * np.sin(3 * ph) + 0.03 * np.sin(4 * ph)
    x = x * (0.88 + 0.12 * np.sin(2 * np.pi * 4.9 * y + 1) * np.clip((y - 0.35) / 0.5, 0, 1))
    x += (0.10 + 0.5 * np.exp(-y * 22)) * noise(sec + 0.01, f * 0.9, f * 3)[:n]
    return x * np.clip(y / 0.055, 0, 1) ** 0.8 * np.clip((sec - y) / 0.16, 0, 1) ** 1.3


def pad(notes, sec):
    """Voices far away, that swell and leave."""
    y = t(sec)
    x = sum(np.sin(2 * np.pi * hz(n) * d * y + p) * a for n in notes for d, a, p in ((1, 1, 0), (1.0035, 0.8, 2), (2.002, 0.22, 1)))
    return x * np.sin(np.pi * y / sec) ** 1.2


def drum(f, rate):
    return decay(tone(f * (1 + 0.6 * np.exp(-np.linspace(0, 12, 80))), 1.0), rate, 0.003)


def block():
    return decay(tone(920, 0.12, ((1, 1), (1.52, 0.5))), 48, 0.001)


def gong():
    return sum(decay(tone(98 * k, 6, ((1, 1),)), r, 0.05) * a for k, r, a in ((1, 0.7, 1), (1.98, 1.0, 0.5), (2.74, 1.3, 0.35), (4.1, 2.0, 0.2), (5.4, 3.0, 0.12)))


def hall(x):
    """The valley answers: a long soft echo that goes around the loop."""
    n = x.shape[1]
    m = int(2.8 * SR)
    fall = np.exp(-np.arange(m) / SR * 2.3) * np.clip(np.arange(m) / (0.03 * SR), 0, 1)
    b = signal.butter(2, [250, 3800], "band", fs=SR, output="sos")
    out = np.empty_like(x)
    for side in range(2):
        tail = np.zeros(n)
        tail[:m] = signal.sosfilt(b, rng.standard_normal(m)) * fall
        tail /= np.sqrt((tail ** 2).sum())
        out[side] = x[side] + 0.34 * np.fft.irfft(np.fft.rfft(x[side]) * np.fft.rfft(tail), n)
    return out


def music():
    n = round(len(PARTS) * 8 * BAR * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * SR) + np.arange(len(x))) % n                    # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(0.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(0.5 + pan / 2))

    for number, ((chords, tune), who, drums) in enumerate(PARTS):
        start = number * 8 * BAR
        put(start, gong(), 0.20)
        tune = tune.split()
        before = None
        for i, note in enumerate(tune):
            if note == ".":
                continue
            held = 1
            while i + held < len(tune) and tune[i + held] == ".":
                held += 1
            at = start + i * BEAT / 2 + rng.uniform(0, 0.012)
            if who in ("flute", "both"):
                put(at, flute(note, before, min(held * BEAT / 2 * 1.04 + 0.05, 2.7)), 0.135, -0.12)
            if who in ("bells", "both"):
                put(at, bell(hz(note) * 2, 2.2, 2.4), 0.10 if who == "bells" else 0.035, 0.35)
            before = note
        for bar, chord in enumerate(chords.split()):
            at = start + bar * BAR
            root, fifth, third = CHORDS[chord].split()
            low = "2" if root in ("G", "A", "B") else "3"
            put(at, pluck(root + low), 0.30, -0.1)
            put(at + 2 * BEAT, pluck(fifth + "3"), 0.17, -0.1)
            # the strings climb in odd bars and come down in even ones
            steps = [root + "4", fifth + "4", third + "5", root + "5", fifth + "5", root + "5", third + "5", fifth + "4"]
            if root in ("G", "A", "B"):
                steps = [root + "3", fifth + "4", third + "4", root + "4", fifth + "5", root + "4", third + "4", fifth + "4"]
            if bar % 2:
                steps = steps[4:] + steps[:4]
            for k, note in enumerate(steps):
                if who == "bells" and k % 2 or who == "" and bar < 2 and k % 2:
                    continue
                put(at + k * BEAT / 2 + rng.uniform(0, 0.015), pluck(note), (0.145 if k % 4 == 0 else 0.105) * rng.uniform(0.85, 1.1), 0.32)
            put(at, pad([root + "3", fifth + "4", third + "4"], BAR * 1.25), 0.026 if drums < 2 else 0.036, 0.0)
            if drums:
                for beat, f, g in ((0, 62, 0.42), (2.5, 78, 0.20), (3, 62, 0.28)) if bar % 2 == 0 else ((0, 62, 0.42), (1.5, 78, 0.18), (3, 78, 0.24), (3.5, 78, 0.20)):
                    put(at + beat * BEAT, drum(f, 6), g * (0.8 if drums == 1 else 1), -0.05)
                for beat in (1, 3) if drums == 1 else (1, 2.5, 3):
                    put(at + beat * BEAT, block(), 0.035, 0.5)
    b = signal.butter(2, [45, 11000], "band", fs=SR, output="sos")
    out = hall(out)
    out = signal.sosfilt(b, np.concatenate([out[:, -SR:], out], 1))[:, SR:]
    x = np.tanh(out.T / np.abs(out).max() * 1.7) * 0.47
    with soundfile.SoundFile(Path(OUT) / "CloudMonastery.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                     # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print("music", round(n / SR, 2), "s, loudness", round(float(20 * np.log10(np.sqrt((x ** 2).mean()))), 1), "dB")


def effects():
    # a ribbon takes him along: a gust that comes, lifts and stays a while
    sec = 1.3
    y = np.linspace(0, 1, int(sec * SR))
    low = noise(sec, 250, 900) * np.sin(np.pi * y ** 0.45) ** 1.6
    high = noise(sec, 900, 4200) * np.exp(-((y - 0.32) / 0.2) ** 2)
    whistle = tone([500, 900, 1250, 1180, 1100], sec) * np.exp(-((y - 0.4) / 0.2) ** 2)
    save("gust", mix((0, low), (0, high * 0.55), (0, whistle * 0.10)), 0.8)
    # a goat has an opinion
    sec = 0.62
    y = np.linspace(0, 1, int(sec * SR))
    f = np.interp(y, (0, 0.12, 0.5, 1), (330, 430, 400, 300)) * (1 + 0.045 * np.sin(2 * np.pi * 13 * y * sec))
    voice = tone(f, sec, tuple((k, 1 / k ** 0.7) for k in range(1, 13)))
    formant = sum(signal.sosfilt(signal.butter(1, (c * 0.82, c * 1.2), "band", fs=SR, output="sos"), voice) * a for c, a in ((750, 1), (1700, 0.8), (2900, 0.3)))
    save("bleat", formant * (0.62 + 0.38 * np.sin(2 * np.pi * 13 * y * sec + 1)) * np.clip(y / 0.06, 0, 1) * np.clip((1 - y) / 0.25, 0, 1), 0.7)
    # the wind around the islands, a loop of sixteen seconds
    y = t(16) / 16
    loop = endless(16, 120, 420) * (0.75 + 0.25 * np.sin(2 * np.pi * y)) + 0.5 * endless(16, 420, 1300) * np.sin(np.pi * ((y * 2 + 0.2) % 1)) ** 2
    loop += 0.12 * endless(16, 1500, 5000) * np.sin(np.pi * ((y * 3 + 0.7) % 1)) ** 4
    loop = np.tanh(loop / np.abs(loop).max() * 1.4) * 0.6
    soundfile.write(Path(OUT) / "breeze.ogg", loop, SR, format="OGG", subtype="VORBIS")


if __name__ == "__main__":
    effects()
    music()
