"""Synthesizes the music and sounds of Frostcap Springs: python music.py. Needs what ../sounds.py needs.

A sleigh tune in G major, 100 beats per minute, with rolling triplets below it: the bass climbs like a snowball that is
pushed uphill, and in the last bar of each line it rolls back down. The second half adds bells and a horn.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, bell, decay, hz, marimba, mix, noise, save, tone  # noqa: E402

BPM = 100
BARS = "G Em C D  G Bm C D  Em C G D  C Cm G D".split()
CHORDS = {"G": "G B D", "Em": "E G B", "C": "C E G", "D": "D F# A", "Bm": "B D F#", "Cm": "C D# G"}
# in triplets, twelve to the bar
TUNE = """D5 . . G5 . A5 B5 . . D6 . .     B5 . A5 G5 . . E5 . . . . .     E5 . . G5 . A5 C6 . . B5 . A5   A5 . . F#5 . . D5 . . . . .
          D5 . . G5 . A5 B5 . . D6 . .     D6 . C#6 D6 . . F#6 . . B5 . .  C6 . B5 A5 . G5 E5 . . G5 . .   F#5 . G5 A5 . . . . . . . .
          B5 . . B5 . C6 B5 . G5 E5 . .    E5 . . G5 . . C6 . . . . .      B5 . . B5 . C6 D6 . B5 G5 . .   A5 . B5 A5 . F#5 D5 . . . . .
          C6 . . E6 . D6 C6 . . G5 . .     G5 . . C6 . D6 D#6 . . C6 . .   B5 . . D6 . B5 G5 . . D5 . .    F#5 . A5 G5 . F#5 G5 . . . . .""".split()


def pluck(f, sec):
    """A string that is plucked."""
    return decay(tone(f, sec, ((1, 1), (2, .5), (3, .28), (4, .12))), 7, .003)


def sleigh(gain):
    """A few small bells that are shaken."""
    out = np.zeros(int(.22 * SR))
    for f in (5230, 6110, 7040, 8370, 9890):
        x = decay(tone(f, .22, ((1, 1),)), 24, .002)
        out[:len(x)] += x[:len(out)]
    x = decay(noise(.22, 6000, 14000), 30, .002)
    out[:len(x)] += .6 * x[:len(out)]
    return out * gain


def pad(f, sec):
    t = np.arange(int(sec * SR)) / SR
    x = sum(np.sin(2 * np.pi * f * d * t + d) for d in (.997, 1, 1.004)) + .4 * np.sin(4 * np.pi * f * t)
    envelope = np.clip(t / .5, 0, 1) * np.clip((sec - t) / .6, 0, 1)
    return x * envelope / 3


def horn(f, sec):
    t = np.arange(int(sec * SR)) / SR
    phase = 2 * np.pi * f * t + .06 * np.sin(2 * np.pi * 5 * t) * np.clip(t * 2 - .5, 0, 1)
    x = sum(a * np.sin(k * phase) for k, a in ((1, 1), (2, .6), (3, .34), (4, .16), (5, .08)))
    return x * np.clip(t / .06, 0, 1) * np.clip((sec - t) / .15, 0, 1)


def track():
    beat = 60 / BPM
    n = round(len(BARS) * 2 * 4 * beat * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * beat * SR) + np.arange(len(x))) % n        # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(.5 + pan / 2))

    thump = mix((0, decay(tone([115, 52], .3), 10, .002)), (0, decay(noise(.05, 300, 1800), 60, .001) * .3))
    crunch = decay(noise(.16, 900, 5200), 24, .008)
    shake, soft = sleigh(1), sleigh(.5)
    for turn in range(2):
        for bar, chord in enumerate(BARS):
            at = (turn * len(BARS) + bar) * 4
            notes = CHORDS[chord].split()
            low = [hz(k + ("2" if k[0] in "GAB" else "3")) / (1 if k[0] in "GAB" else 1) for k in notes]
            root = low[0] / 2 if low[0] > 120 else low[0]
            for b in range(4):
                put(at + b, shake if b % 2 else soft, .16, .35)
                put(at + b + 2 / 3, soft, .11, .35)
            for b in (0, 2):
                put(at + b, thump, .55)
            for b in (1, 3):
                put(at + b, crunch, .22, -.15)
            # the rolling ball: up through the chord, and down again at the end of a line
            steps = [0, 1, 2, 3, 2, 1, 0, 1, 2, 3, 4, 3] if bar % 4 != 3 else [5, 4, 3, 4, 3, 2, 3, 2, 1, 2, 1, 0]
            for i, s in enumerate(steps):
                f = low[s % 3] * 2 ** (s // 3)
                put(at + i / 3, pluck(f, .4), .20 if i % 3 == 0 else .13, -.3 + .05 * i)
            put(at, pluck(root, .9), .42)
            put(at + 2, pluck(root * 1.5, .7), .30)
            for j, note in enumerate(notes):
                put(at, pad(hz(note + "4"), 4.3 * beat), .055, (j - 1) * .6)
        for i, note in enumerate(TUNE):
            if note == ".":
                continue
            at = turn * len(BARS) * 4 + i / 3
            put(at, marimba(hz(note), .8), .34, .1)
            put(at, bell(hz(note) * 2, 1.4, 4), .10 if turn == 0 else .15, -.25)
            if turn == 1 and i % 12 in (0, 6):                     # the horn answers from the other valley
                put(at + 1 / 3, horn(hz(note) / 2, 1.5 * beat), .085, .55)
                put(at + 1.0, horn(hz(note) / 2, 1.2 * beat), .03, -.7)
    x = np.tanh(out.T / np.abs(out).max() * 1.9) * .78
    with soundfile.SoundFile(Path(OUT) / "FrostcapSprings.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                 # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print("FrostcapSprings", round(n / SR, 2), "s, peak", round(float(np.abs(x).max()), 2))


def effects():
    """Snow that is pressed together below a rolling ball. The game plays it lower for a bigger ball."""
    rng = np.random.default_rng(5)
    grains = [(float(o), decay(noise(.035, 700, 5200), 90, .002) * float(a)) for o, a in zip(np.sort(rng.random(26)) * .20, rng.uniform(.3, 1, 26))]
    squeak = decay(tone([620, 480], .16, ((1, 1), (2.7, .3))), 16, .03) * .10
    save("snow", mix((0, decay(noise(.30, 180, 900), 11, .03) * .9), (.03, squeak), *grains), .7)


if __name__ == "__main__":
    effects()
    track()
