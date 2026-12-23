"""Synthesizes the music of Shifting Dunes: python dune_music.py. Needs what ../sounds.py needs.

The same 24 bars exist twice: by day an oud with frame drums and hand claps, at dusk a breathy flute over long low
strings and soft drums. The game changes between them in the middle of the tune when the sun gets low.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, bell, decay, hz, mix, noise, rng, tone  # noqa: E402

BPM = 96
# D, E flat, F sharp, G, A, B flat, C: the bright third above the narrow second is the color of the desert.
BARS = "D D D# D  D Gm D# D  Gm Gm Cm D  D# Cm D D  Gm F D# D  Cm D# D D".split()
CHORDS = {"D": "D F# A", "D#": "D# G A#", "Gm": "G A# D", "Cm": "C D# G", "F": "F A C"}
TUNE = """D5 . . D#5 F#5 . D#5 D5   A4 . D5 . . . . .   D#5 . G5 . F#5 D#5 . G5   F#5 . D#5 . D5 . . .
          D5 . . D#5 F#5 . G5 A5   A#5 . A5 G5 . . D5 .   G5 . F#5 D#5 . C5 D#5 .   D5 . . . . . . .
          D5 . G5 . A5 . A#5 .   A5 G5 . A5 . . G5 .   G5 . D#5 . C5 . D#5 G5   F#5 . . . A5 . . .
          A#5 . A5 G5 . A#5 A5 G5   G5 . F#5 D#5 . G5 F#5 D#5   D5 . D#5 F#5 . D#5 F#5 G5   A5 . . . . . . .
          D6 . . C6 A#5 . A5 G5   A5 . C6 . A5 . F5 .   G5 . A#5 . A5 G5 F#5 G5   A5 . F#5 . D5 . . .
          D#5 . G5 . C6 . A#5 G5   A#5 . A5 G5 . F#5 D#5 .   D5 . F#5 . D#5 . C5 .   D5 . . . . . . .""".split()


def oud(f, sec=1.1):
    """Two strings, almost in tune, plucked with a feather."""
    out = np.zeros(int(sec * SR))
    for detune, gain in ((1, .6), (1.004, .5)):
        period = SR / (f * detune)
        p = int(np.ceil(period - .5))                          # the string is half a sample longer than its delay
        x = np.zeros(len(out))
        x[:p] = np.convolve(rng.uniform(-1, 1, p), np.ones(6) / 6, "same")
        x = signal.lfilter([1], np.r_[1, np.zeros(p - 1), -.4965, -.4965], x)
        out += np.interp(np.arange(len(out)) * (p + .5) / period, np.arange(len(out)), x, right=0) * gain   # exactly in tune
    body = signal.sosfilt(signal.butter(1, [90, 3400], "band", fs=SR, output="sos"), out)
    return body * np.exp(-np.arange(len(out)) / SR * 2.4)


def flute(f, sec):
    """A reed flute: more breath at the start, and a slow tremble."""
    n = int(sec * SR)
    slide = np.r_[np.linspace(.965, 1, 12), 1 + .006 * np.sin(np.linspace(0, sec * 32, 180)) * np.linspace(0, 1, 180)]
    x = tone(f * slide, sec, ((1, 1), (2, .28), (3, .16), (4, .04)))[:n]
    breath = noise(sec, f * 1.6, min(f * 5, 9000))[:n] * (.10 + .30 * np.exp(-np.arange(n) / SR * 14))
    envelope = np.clip(np.arange(n) / SR / .06, 0, 1) * np.clip((n - np.arange(n)) / SR / .14, 0, 1)
    return (x + breath) * envelope


def strings(f, sec):
    n = int(sec * SR)
    x = sum(tone(f * d * (1 + .002 * np.sin(np.linspace(k, k + sec * 5, 90))), sec, ((1, 1), (2, .5), (3, .33), (4, .2), (5, .12)))[:n]
            for k, d in enumerate((.997, 1, 1.004)))
    envelope = np.clip(np.arange(n) / SR / .5, 0, 1) * np.clip((n - np.arange(n)) / SR / .5, 0, 1)
    return signal.sosfilt(signal.butter(2, 900, "low", fs=SR, output="sos"), x) * envelope / 3


def drum(low, sec=.5, snap=.3):
    skin = decay(tone(low * (1 + .8 * np.exp(-np.linspace(0, 9, 60))), sec, ((1, 1), (1.59, .35), (2.14, .15))), 9, .002)
    return mix((0, skin), (0, decay(noise(.07, 500, 4000), 50, .001) * snap))


def clap():
    return mix(*[(o, decay(noise(.10, 900, 5200), 45, .001)) for o in (0, .011, .023)])


def track(name, dusk):
    beat = 60 / BPM
    n = round(len(BARS) * 4 * beat * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0, echo=0.0):
        for k in range(4 if echo else 1):
            i = (round((at + k * .75) * beat * SR) + np.arange(len(x))) % n     # wraps around, so the loop has no seam
            side = pan * (-1) ** k
            np.add.at(out[0], i, x * gain * echo ** k * np.sqrt(.5 - side / 2))
            np.add.at(out[1], i, x * gain * echo ** k * np.sqrt(.5 + side / 2))

    doum, tek, ka, hands = drum(74, .6, .15), drum(235, .22, .8), drum(300, .16, .6), clap()
    for bar, chord in enumerate(BARS):
        at = bar * 4
        notes = CHORDS[chord].split()
        root = hz(notes[0] + "3") / (1 if notes[0] in ("C", "D", "D#") else 2)
        soft = .55 if dusk else 1
        for o, d, g in ((0, doum, .9), (.5, tek, .35), (1.5, tek, .4), (2, doum, .75), (3, tek, .42), (3.5, ka, .22)):
            put(at + o, d, g * soft, 0 if d is doum else .25)
        if not dusk:
            for o in (.75, 1, 1.25, 2.5, 2.75, 3.25, 3.75):
                put(at + o, ka, .10 + .06 * rng.random(), -.4)
            for o in (1, 3):
                put(at + o, hands, .22 if bar >= 8 else .10, -.2)
            for e in range(8):
                put(at + e / 2, decay(noise(.05, 6500, 14000), 65), .10 if e % 2 else .05, .5)
            for o, k in ((0, 1), (1.5, 1), (2, 1.5 if chord != "F" else 1), (3.5, 1)):
                put(at + o, oud(root / 2 * k, .9), .60)
            for i, o in enumerate((.5, 1, 1.5, 2.5, 3, 3.5)):
                put(at + o, oud(hz(notes[i % 3] + "4"), .6), .20, -.35)
        else:
            put(at, oud(root / 2, 1.6), .50)
            put(at + 2.5, oud(root * .75, 1.2), .30)
            for j, note in enumerate(notes):
                put(at, strings(hz(note + "3"), 4.4 * beat), .15, (j - 1) * .6)
            for i, note in enumerate((*notes, notes[1])):
                put(at + i + .5, bell(hz(note + "5"), 1.4, 4), .045, (-1) ** i * .6, .5)
    for i, note in enumerate(TUNE):
        if note == ".":
            continue
        length = next((k for k in range(1, 9) if i + k >= len(TUNE) or TUNE[i + k] != "."), 8)
        if dusk:
            put(i / 2, flute(hz(note), length * beat / 2 + .10), .30, .1, .28)
        else:
            put(i / 2 - .06, oud(hz(note) * 2 ** (1 / 12), .10), .10, .15)       # a grace note
            put(i / 2, oud(hz(note), 1.2), .80, .15, .18)
            if length >= 3:                                                     # long notes tremble
                for k in range(2, length * 2):
                    put(i / 2 + k / 4, oud(hz(note), .5), .30 * .9 ** k, .15)
            if i >= 8 * 8:
                put(i / 2, flute(hz(note), min(length, 3) * beat / 2 + .05), .10, -.3, .2)
    x = np.tanh(out.T / np.sqrt((out ** 2).mean()) * .22) * .75
    with soundfile.SoundFile(Path(OUT) / f"{name}.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                             # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print(name, round(n / SR, 2), "s, loudness", round(float(np.sqrt((x ** 2).mean())), 3))


if __name__ == "__main__":
    track("DunesDay", False)
    track("DunesDusk", True)
