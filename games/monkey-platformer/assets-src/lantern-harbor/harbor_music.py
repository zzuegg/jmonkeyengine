"""Composes the music of Lantern Harbor: a slow waltz for a music box over a harp, a bowed bass and the swell of the sea.

Usage: python harbor_music.py <sound directory of the platformer>
The tune begins with the seven notes that the villagers' band plays (Conductor.TUNE).
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

SR = 44100
BPM = 92
NAMES = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
BARS = "C Am F G  C Em F G  Am F C G  F G C C  F C G Am  F C D G  C Am F G  F G C C".split()
CHORDS = {"C": "C E G", "Am": "A C E", "F": "F A C", "G": "G B D", "Em": "E G B", "D": "D F A"}
# One bar has six eighths; a dot holds the note before it
TUNE = """C5 . E5 . G5 . | E5 . A5 . G5 . | C5 . . . . . | D5 . . . B4 . |
          C5 . E5 . G5 . | B5 . . . G5 . | A5 . G5 . F5 . | D5 . . . . . |
          C6 . . . B5 A5 | A5 . . . G5 F5 | G5 . E5 . C5 . | D5 . . . G4 . |
          A4 . C5 . F5 . | E5 . D5 . B4 . | C5 . . . . . | . . . . . . |
          A5 . . . C6 . | G5 . . . E5 . | D5 . G5 . B5 . | C6 . . . . . |
          A5 . C6 . A5 . | G5 . . . E5 . | F5 . E5 . F5 . | G5 . . . . . |
          C5 . E5 . G5 . | E5 . A5 . G5 . | C6 . . . A5 . | B5 . . . D6 . |
          C6 . A5 . F5 . | E5 . D5 . B4 . | C5 . . . . . | . . . . . . |"""


def hz(name):
    return 440 * 2 ** ((NAMES[name[0]] - 9 + 12 * (int(name[1]) - 4)) / 12)


def time(seconds):
    return np.arange(int(seconds * SR)) / SR


def box(f, seconds=2.6):
    """A tooth of a music box: a tine with its bright, quickly fading overtones."""
    x = time(seconds)
    parts = ((1, 1, 1.7), (2.0, .16, 3.2), (3.01, .22, 5.5), (5.4, .10, 12), (8.9, .05, 24))
    return sum(a * np.sin(2 * np.pi * f * k * x) * np.exp(-d * x) for k, a, d in parts) * np.minimum(1, x / .002)


def harp(f, rng, seconds=2.2):
    p = int(SR / f)
    x = np.zeros(int(seconds * SR))
    x[:p] = np.convolve(rng.uniform(-1, 1, p), np.ones(9) / 9, "same")
    return signal.lfilter([1], np.r_[1, np.zeros(p - 1), -.4985, -.4985], x) * np.exp(-1.4 * time(seconds)[:len(x)]) * 2


def bowed(f, seconds):
    x = time(seconds)
    swell = np.sin(np.pi * np.clip(x / seconds, 0, 1)) ** .7
    wave = sum(np.sin(2 * np.pi * f * k * x + .15 * np.sin(2 * np.pi * 4.6 * x)) / k ** 1.7 for k in range(1, 7))
    return wave * swell


def compose():
    rng = np.random.default_rng(7)
    beat = 60 / BPM
    total = len(BARS) * 3 * beat
    n = int(total * SR)
    out = np.zeros((2, n))

    def put(at, x, pan, gain):
        i = (int(at * SR) + np.arange(len(x))) % n            # wraps around, so that the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(.5 + pan / 2))

    for i, name in enumerate(TUNE.replace("|", " ").split()):
        if name != ".":
            at = i * beat / 2 + rng.uniform(0, .012)
            put(at, box(hz(name)), .12, .34)
            if i >= 96:                                         # the second half is answered an octave higher
                put(at + beat * 1.5, box(hz(name) * 2, 1.6), -.55, .055)
    for bar, chord in enumerate(BARS):
        at = bar * 3 * beat
        notes = CHORDS[chord].split()
        put(at, bowed(hz(notes[0] + "2"), 3.1 * beat), 0, .15)
        if bar % 2 == 0:
            put(at, bowed(hz(notes[1] + "4"), 6 * beat), .45, .022)
            put(at, bowed(hz(notes[2] + "3"), 6 * beat), -.45, .030)
        for o, note in enumerate((notes[0] + "3", notes[2] + "3", notes[0] + "4", notes[1] + "4", notes[2] + "4", notes[1] + "4")):
            put(at + o * beat / 2, harp(hz(note), rng), -.3 + .1 * o, .30 if o == 0 else .20)
    # A small room of echoes
    wet = np.zeros_like(out)
    for delay, gain in ((.031, .3), (.047, .26), (.083, .22), (.131, .18), (.197, .14), (.283, .10), (.401, .07)):
        wet += np.roll(out[::-1], int(delay * SR), 1) * gain
    f = np.fft.rfftfreq(n, 1 / SR)
    sea = np.fft.irfft(np.exp(2j * np.pi * rng.random(len(f))) / (1 + (120 / np.maximum(f, 1)) ** 4) / (1 + (f / 420) ** 2), n)
    x = np.arange(n) / n
    sea *= (.55 + .45 * np.sin(2 * np.pi * 9 * x)) / np.abs(sea).max() * .05
    mix = out + .7 * wet + sea
    return np.tanh(mix / np.abs(mix).max() * 1.2) * .58


if __name__ == "__main__":
    music = compose().T.astype(np.float32)
    with soundfile.SoundFile(Path(sys.argv[1]) / "LanternHarbor.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, len(music), 4096):                    # the encoder crashes on one large block
            f.write(music[i:i + 4096])
    print(f"{len(music) / SR:.1f} s")
