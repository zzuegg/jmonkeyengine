"""Synthesizes the music of the fight against Big Pinch: python music.py. Needs what ../sounds.py needs.

A tango in D minor for somebody who walks sideways, 24 bars at 126 beats per minute that loop. The castanets are his
claws. BigPinchBare has the same tune and length, but it has lost its shell too: only a whistle, a ukulele and a few
small clicks are left. The game changes between the two at the same place of the tune, so both keep the same tempo.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, decay, hz, marimba, mix, noise, rng, tone  # noqa: E402

BEAT = 60 / 126
BARS = "Dm Dm Gm Dm  A A Dm Dm  F C Gm A  A# Gm A A  Dm Dm Gm Dm  A# A Dm Dm".split()
CHORDS = {"Dm": "D F A", "Gm": "G A# D", "A": "A C# E", "F": "F A C", "C": "C E G", "A#": "A# D F"}
# eighths; the tune steps aside before it goes on, like a crab
TUNE = """D5 . C#5 D5 . F5 E5 D5    A4 . G#4 A4 . D5 . .     A#4 . A4 A#4 . D5 C5 A#4  A4 . . F4 A4 . D5 .
          E5 . D#5 E5 . G5 F5 E5    C#5 . C5 C#5 . E5 . .    F5 E5 D5 . C#5 D5 E5 .    D5 . . A4 D5 . . .
          C5 . . F5 A5 . G5 F5      G5 . . E5 C5 . . .       A#4 . . D5 G5 . F5 D5     E5 . . C#5 A4 . . .
          D5 . . F5 A#5 . A5 F5     G5 . . D5 A#4 . D5 .     C#5 . E5 . G5 . E5 .      A5 G#5 G5 F#5 F5 E5 D#5 C#5
          D5 . C#5 D5 . F5 E5 D5    A5 . G#5 A5 . D5 . .     G5 . F#5 G5 . A#5 A5 G5   F5 . . D5 A4 . D5 .
          F5 . E5 F5 . A#5 A5 F5    E5 . D#5 E5 . G5 F5 E5   D5 F5 A5 . D6 . C#6 .     D6 . . . D5 . . .""".split()


def shape(n, rise, fall):
    return np.clip(np.arange(n) / SR / rise, 0, 1) * np.clip((n - np.arange(n)) / SR / fall, 0, 1)


def low_pass(x, limit):
    return signal.sosfilt(signal.butter(2, limit, "low", fs=SR, output="sos"), x)


def accordion(f, sec):
    """Two reeds that are not quite in tune."""
    n = int(sec * SR)
    x = sum(tone(f * d, sec, ((1, 1), (2, .7), (3, .55), (4, .3), (5, .25), (7, .1)))[:n] for d in (.9965, 1.0035))
    return low_pass(x, 4200) * shape(n, .018, .05) * .5


def tuba(f, sec):
    x = tone([f * .97, f, f, f, f, f], sec, ((1, 1), (2, .6), (3, .3), (4, .12)))
    return x * shape(len(x), .015, .06) * np.linspace(1, .55, len(x))


def whistle(f, sec):
    n = int(sec * SR)
    wobble = 1 + .006 * np.sin(np.arange(n) / SR * 2 * np.pi * 5.5) * np.clip(np.arange(n) / SR / .2, 0, 1)
    air = noise(sec, f * .9, f * 1.2)[:n] * .10
    return (np.sin(2 * np.pi * np.cumsum(f * wobble) / SR) + air) * shape(n, .025, .05)


def ukulele(f, sec=.5):
    return decay(tone(f, sec, ((1, 1), (2, .45), (3, .25), (4, .10))), 9, .002)


def claw(high=1.0):
    """One clack of a castanet."""
    return decay(noise(.05, 1300 * high, 5200 * high), 130, .0004) + decay(tone(1750 * high, .05), 110, .0004) * .8


def track(name, bare):
    n = round(len(BARS) * 4 * BEAT * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * BEAT * SR) + np.arange(len(x))) % n         # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(.5 + pan / 2))

    thump = mix((0, decay(tone([120, 55, 50], .3), 13, .002)), (0, decay(noise(.03, 200, 2500), 90, .001) * .3))
    for bar, chord in enumerate(BARS):
        at = bar * 4
        notes = CHORDS[chord].split()
        root = hz(notes[0] + "2") * (1 if notes[0] in "CDEFG" else .5)
        fifth = root * 1.5 if root < 80 else root * .75
        if bare:
            put(at, ukulele(root * 4, .5), .34, -.1)
            put(at + 2, ukulele(fifth * 4, .5), .28, -.1)
            for o in (1, 1.5, 3, 3.5):
                for j, note in enumerate(notes):
                    put(at + o + j * .02, ukulele(hz(note + "5"), .3), .09 if o % 1 else .13, .3)
            for o in (.5, 2.5, 2.75):
                put(at + o, claw(1.7), .10, .5)
            continue
        for o, f, sec in ((0, root, 1.3), (1.5, root, .4), (2, fifth, .8), (3, root, .7)):      # the step of a tango
            put(at + o, tuba(f, sec * BEAT), .50)
            put(at + o, thump, .55 if o in (0, 2) else .30)
        for o in (.5, 1, 2.5, 3.5):
            for j, note in enumerate(notes):
                put(at + o, accordion(hz(note + "4"), .20), .07, (j - 1) * .5)
        for o, g in ((0, .30), (.75, .16), (1, .24), (1.5, .26), (2, .30), (2.5, .20), (3, .26), (3.25, .14), (3.5, .22)):
            put(at + o, claw(1 if g > .25 else 1.12), g, -.45 if g > .25 else .45)
        put(at + 3, decay(noise(.16, 1200, 7000), 24, .001), .20, .15)
        if bar % 8 == 7:                                            # both claws rattle into the next part
            for i in range(12):
                put(at + 2 + i / 6, claw(1 + .1 * (i % 2)), .10 + .018 * i, -.5 if i % 2 else .5)
    for i, note in enumerate(TUNE):
        if note == ".":
            continue
        long = next((k for k in range(1, 5) if i + k >= len(TUNE) or TUNE[i + k] != "."), 4)
        sec = long * BEAT / 2 * (.9 if long > 1 else .72)
        if bare:
            put(i / 2, whistle(hz(note) * 2, sec), .20, -.15)
            continue
        put(i / 2, accordion(hz(note), sec), .27, .1)
        put(i / 2, marimba(hz(note), .5), .16, -.25)
        if i >= 16 * 8:                                             # the last part is louder and an octave wider
            put(i / 2, accordion(hz(note) / 2, sec), .20, -.1)
    x = np.tanh(out.T / np.abs(out).max() * (1.1 if bare else 1.8)) * (.42 if bare else .48)
    with soundfile.SoundFile(Path(OUT) / f"{name}.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                 # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print(name, round(n / SR, 2), "s, loudness", round(float(np.sqrt((x ** 2).mean())), 3), "largest", round(float(np.abs(x).max()), 2))


if __name__ == "__main__":
    track("BigPinch", False)
    track("BigPinchBare", True)
