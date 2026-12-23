"""Synthesizes the music and sounds of the Sunken Temple: python music.py. Needs what ../sounds.py needs.

Bronze bars, a bamboo flute and drops of water, on five notes that are not quite a scale. It is slow, because water
that lies on a wall is something to look at.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, decay, hz, marimba, mix, noise, rng, save, tone  # noqa: E402

BPM = 88
#       A: the bars alone          B: the flute              C: deeper water           B with everything
ROOTS = "D D A# A  D D A# A  D D G A  D A# G A  G G D D  A# A# A A  D D G A  D A# A D".split()
CHORDS = {"D": "D A D#", "A#": "A# D A", "A": "A D# G", "G": "G D A#"}
FLUTE = {8: "D5 - - D#5 - G5 - A5", 9: "- - - - G5 A5 G5 D#5", 10: "G5 - - A#5 - A5 - G5", 11: "A5 - - - - - . .",
         12: "D6 - - A5 - A#5 - A5", 13: "G5 - - D#5 - G5 A5 -", 14: "A#5 - A5 - G5 - D#5 -", 15: "D5 - - - - - . .",
         18: "A4 - - D5 - D#5 - G5", 19: "A5 - - - - - G5 -", 22: "D#5 - - G5 - A5 - A#5", 23: "A5 - - - - - . .",
         24: "D5 - - D#5 - G5 - A5", 25: "D6 - - - A#5 - A5 -", 26: "G5 - - A#5 - A5 - G5", 27: "A5 - - - G5 - D#5 -",
         28: "D6 - - A5 - A#5 - A5", 29: "G5 - - A5 - D#5 - -", 30: "G5 - D#5 - A4 - D#5 -", 31: "D5 - - - - - . ."}


def bronze(f, sec=2.2, hard=1.0):
    """A struck bar, a little out of tune with itself, so that it beats."""
    x = tone(f, sec, ((1, 1),)) + .7 * tone(f * 1.0045, sec, ((1, 1),))
    y = decay(x, 2.6, .002) + hard * .30 * decay(tone(f * 2.71, sec, ((1, 1),)), 7, .001) + hard * .14 * decay(tone(f * 5.15, sec, ((1, 1),)), 16, .001)
    return y * .6


def gong(f=62, sec=6.0):
    """A big one: the low notes come at once, the shimmer grows and goes."""
    x = np.zeros(int(sec * SR))
    y = np.arange(len(x)) / SR
    for k, a, r in ((1, 1, .7), (1.007, .8, .7), (1.52, .45, .9), (2.03, .5, 1.0), (2.74, .35, 1.3), (3.42, .3, 1.5), (4.31, .22, 1.8), (5.93, .16, 2.4), (7.7, .1, 3.2)):
        swell = np.clip(y / (.004 + .05 * k), 0, 1)
        x += a * np.sin(2 * np.pi * f * k * y + rng.random() * 6) * np.exp(-y * r) * swell
    shimmer = noise(sec, 900, 4200) * np.clip(y / .35, 0, 1) * np.exp(-y * 1.7) * .10
    return x + shimmer + mix((0, x * 0), (0, decay(noise(.08, 100, 900), 40, .001) * .8))


def flute(notes, eighth):
    """One breath: the pitch glides, trembles late, and there is air in it."""
    n = int(8 * eighth * SR)
    pitch, loud = np.zeros(n), np.zeros(n)
    f = 0.0
    age = np.zeros(n)
    for i, note in enumerate(notes.split()):
        a, b = int(i * eighth * SR), int((i + 1) * eighth * SR)
        if note == ".":
            loud[a:b] = 0
            pitch[a:b] = f
            continue
        if note != "-":
            f = hz(note)
            age[a:] = np.arange(n - a) / SR
        pitch[a:b], loud[a:b] = f, 1
    pitch = signal.sosfiltfilt(signal.butter(1, 9, "low", fs=SR, output="sos"), pitch, padtype="constant")
    loud = np.clip(signal.sosfiltfilt(signal.butter(1, 7, "low", fs=SR, output="sos"), loud, padtype="constant"), 0, 1)
    loud *= .72 + .28 * np.exp(-age * 3)
    loud *= np.minimum(np.arange(n) / SR / .06, 1) * np.minimum((n - np.arange(n)) / SR / .09, 1)
    y = np.arange(n) / SR
    pitch = pitch * (1 + .006 * np.sin(2 * np.pi * 5.1 * y) * np.clip((age - .35) / .5, 0, 1))
    phase = 2 * np.pi * np.cumsum(pitch) / SR
    x = np.sin(phase) + .28 * np.sin(2 * phase) + .13 * np.sin(3 * phase) + .04 * np.sin(4 * phase)
    air = noise(8 * eighth + .01, 900, 5200)[:n] * .10
    return (x + air) * loud


def drop(f):
    """A drop that falls into still water: the bubble closes and its note rises."""
    return decay(tone(f * (1 + .9 * np.linspace(0, 1, 40) ** 2), .16), 26, .002)


def echo(x, beat):
    """The hall answers: a few late repeats and a long soft tail. The tail runs on into the start of the loop."""
    n = x.shape[1]
    sec = 3.6
    tail = np.stack([noise(sec, 250, 5200) * np.exp(-np.arange(int(sec * SR)) / SR * 1.9) for _ in range(2)])
    tail /= np.sqrt((tail ** 2).sum(1, keepdims=True))
    wet = np.stack([np.fft.irfft(np.fft.rfft(x[c]) * np.fft.rfft(tail[c], n), n) for c in range(2)])
    late = round(beat * .75 * SR)
    repeats = sum(np.roll(x[::-1] if k % 2 else x, k * late, 1) * .30 ** k for k in (1, 2, 3))
    return x + .42 * wet + .55 * repeats


def track():
    beat = 60 / BPM
    n = round(len(ROOTS) * 4 * beat * SR)
    dry, near = np.zeros((2, n)), np.zeros((2, n))

    def put(to, at, x, gain, pan=0.0):
        i = (round(at * beat * SR) + np.arange(len(x))) % n         # wraps around, so the loop has no seam
        np.add.at(to[0], i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(to[1], i, x * gain * np.sqrt(.5 + pan / 2))

    low = gong(hz("D1") * 1.0)
    skin = [decay(tone([f * 1.5, f], .5, ((1, 1), (1.5, .2))), 9, .002) for f in (74, 110, 165)]
    for bar, root in enumerate(ROOTS):
        at, part = bar * 4, bar // 8
        notes = CHORDS[root].split()
        deep = hz(root + ("2" if root in ("D", "G") else "1"))
        if bar % 4 == 0:
            put(dry, at, low, .50)
        put(near, at, decay(tone(deep, 3.4 * beat, ((1, 1), (2, .35), (3, .08))), .8, .05), .34)
        put(near, at + 2.5, decay(tone(deep * 1.5, 1.4 * beat, ((1, 1), (2, .3))), 1.8, .03), .16)
        # Two players share one pattern of bronze bars, left and right
        for e in range(8 if part in (0, 2) else 16):
            step = e / (2 if part in (0, 2) else 4)
            note = notes[(0, 1, 2, 1, 0, 2, 1, 2, 0, 1, 2, 0, 1, 2, 0, 1)[e]]
            octave = 4 + ((e * 5 + bar) % 3 == 0)
            loud = (.17 if step % 1 == 0 else .11) * (1 if part in (0, 2) else .72)
            put(dry, at + step, bronze(hz(f"{note}{octave}"), 1.6), loud * (1 + .15 * rng.random()), -.55 if e % 2 else .55)
        if part in (0, 2):                                          # a slow tune of the big bars
            for o, k in ((0, 0), (1.5, 1), (2.5, 2)) if bar % 2 == 0 else ((0, 1), (2, 0)):
                put(dry, at + o, bronze(hz(notes[k] + "3"), 3, .6), .30, .1)
        if part != 0 or bar >= 4:
            for o, k, a in ((0, 0, .50), (1.5, 1, .26), (2, 2, .20), (2.75, 1, .16), (3, 0, .32), (3.5, 2, .20)):
                put(near, at + o, skin[k], a * (.7 if part == 2 else 1), (k - 1) * .3)
        for _ in range(2 if part % 2 else 4):                       # drops, on the grid but in no pattern
            put(dry, at + rng.integers(0, 16) / 4, drop(hz(notes[rng.integers(0, 3)] + "5")), .09, rng.uniform(-.8, .8))
        if bar in FLUTE:
            put(dry, at, flute(FLUTE[bar], beat / 2), .20, -.08)
        if part == 3:
            for o in (0, 1, 2, 3):
                put(dry, at + o, marimba(hz(notes[o % 3] + "5"), .5), .06, .25)
    x = echo(dry, beat) + near
    x = np.tanh(x.T / np.abs(x).max() * 1.9) * .46
    with soundfile.SoundFile(Path(OUT) / "SunkenTemple.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                 # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print("SunkenTemple", round(n / SR, 2), "s, average loudness", round(20 * np.log10(np.sqrt((x ** 2).mean())), 1), "dB")


def effects():
    save("gong", gong(93, 3.6), .8)
    # A hall full of water that gets up and lies down somewhere else
    n = int(2.2 * SR)
    y = np.linspace(0, 1, n)
    body = noise(2.2, 90, 700)[:n] * np.sin(np.pi * y ** .7) ** 1.5
    crest = noise(2.2, 700, 5000)[:n] * np.exp(-((y - .62) / .16) ** 2)
    bubbles = [(float(o), drop(rng.uniform(240, 900)) * rng.uniform(.2, .6)) for o in rng.random(40) * 1.9]
    save("rush", mix((0, body * 1.6), (0, crest * .55), *bubbles), .8)
    save("spit", mix((0, decay(noise(.35, 700, 6000), 12, .02)), (0, decay(tone([300, 900, 500], .16), 18) * .8)), .7)
    save("jelly", decay(tone([190, 420, 260, 340, 300], .45, ((1, 1), (2, .3), (3, .1))), 7, .005), .7)
    # The river in its tunnel, a loop of four seconds: the end is faded into the start
    long = mix((0, noise(5.0, 120, 900)), (0, noise(5.0, 900, 4500) * (.35 + .15 * np.sin(np.arange(5 * SR) / SR * np.pi * 2.5))),
               *[(float(o), drop(rng.uniform(200, 700)) * 1.4) for o in rng.random(60) * 4.6])[:5 * SR]
    fade = np.linspace(0, 1, SR)
    loop = long[:4 * SR].copy()
    loop[:SR] = loop[:SR] * np.sqrt(fade) + long[4 * SR:] * np.sqrt(1 - fade)
    loop = np.tanh(loop / np.abs(loop).max() * 1.2) * .6
    soundfile.write(Path(OUT) / "river.ogg", loop, SR, format="OGG", subtype="VORBIS")


if __name__ == "__main__":
    effects()
    track()
