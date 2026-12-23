"""Synthesizes the music and sounds of Ember Caldera: python music.py. Needs what ../sounds.py needs.

The same 16 bars exist twice: calm at 75 beats per minute and racing at 150. The game changes between them on a
beat, so both have the same tune and chords, and the fourth beat of every bar sounds like cooling stone.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, bell, decay, hz, marimba, mix, noise, rng, save, tone  # noqa: E402

BARS = "Dm Dm Bb C  Dm Dm Gm A  Bb C Dm F  Gm Dm A Dm".split()
CHORDS = {"Dm": "D F A", "Bb": "A# D F", "C": "C E G", "Gm": "G A# D", "A": "A C# E", "F": "F A C"}
TUNE = """D5 . . F5 . E5 D5 .   A4 . . D5 . . . .   F5 . . A#5 . A5 F5 .   G5 . E5 . C5 . . .
          D5 . . F5 . E5 D5 .   A5 . . F5 . . . .   G5 . A#5 . A5 G5 D5 .  E5 . C#5 . A4 . . .
          A#5 . . A5 . F5 D5 .  C6 . . A#5 . G5 E5 .  A5 . F5 . D5 . F5 .  A5 . . C6 . . . .
          A#5 . A5 G5 . D5 G5 . F5 . . A5 . . F5 .  E5 . G5 . C#5 . E5 .  D5 . . . . . . .""".split()


def drum(low, sec=.55, snap=.35):
    n = int(sec * SR)
    skin = decay(tone(low * (1 + 1.3 * np.exp(-np.linspace(0, 9, 60))), sec, ((1, 1), (1.6, .25))), 8, .002)[:n]
    return mix((0, skin), (0, decay(noise(.09, 300, 2400), 45, .001) * snap))


def anvil():
    return sum(decay(tone(f, .7, ((1, 1),)), r, .001) * a for f, a, r in ((1240, .5, 8), (2093, .35, 11), (3310, .3, 16), (4720, .15, 24)))


def hiss(sec):
    """Lava turning to stone."""
    x = noise(sec, 1800, 9000) * np.linspace(1, 0, int(sec * SR)) ** 1.6
    return x * np.clip(np.arange(len(x)) / SR / .03, 0, 1)


def brass(f, sec):
    x = tone(f * (1 + .004 * np.sin(np.linspace(0, sec * 30, 200))), sec, ((1, 1), (2, .7), (3, .5), (4, .32), (5, .2), (6, .1)))
    n = len(x)
    envelope = np.clip(np.arange(n) / SR / .07, 0, 1) * np.clip((n - np.arange(n)) / SR / .12, 0, 1)
    return signal.sosfilt(signal.butter(2, min(f * 5, 6000), "low", fs=SR, output="sos"), x) * envelope


def track(name, bpm, racing):
    beat = 60 / bpm
    n = round(len(BARS) * 4 * beat * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * beat * SR) + np.arange(len(x))) % n         # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(.5 + pan / 2))

    big, mid, high = drum(52, .8), drum(82, .5), drum(138, .3, .6)
    stone, cool = anvil(), hiss(beat * .9)
    for bar, chord in enumerate(BARS):
        at = bar * 4
        notes = CHORDS[chord].split()
        root = hz(notes[0] + ("2" if notes[0] in ("C", "D", "E", "F") else "1"))
        put(at, big, .95)                                           # the heart: a double beat on one, softer on three
        put(at + (.5 if racing else .3), big, .6)
        put(at + 1, mid, .55, -.2)
        put(at + 2, big, .7)
        put(at + 3, stone, .30, .15)                                # and on four, the stone
        put(at + 3, cool, .20)
        fills = (.5, 1.5, 2.5, 2.75) if racing else (.75, 1.25, 1.5, 1.75, 2.25, 2.5, 2.75)
        for i, o in enumerate(fills):
            put(at + o, high if i % 2 else mid, .20 if i % 2 else .16, .4 if i % 2 else -.4)
        if bar % 4 == 3:
            for i in range(4):
                put(at + 3 + i / 4, high, .18 + .07 * i, -.3 + .2 * i)
        for o, length in ((0, 1.4), (1.5, .45), (2, .9)):
            put(at + o, brass(root, length * beat), .26)
        if bar >= 8 or racing:
            for j, note in enumerate(notes):
                put(at, brass(hz(note + "3"), 2.8 * beat), .07, (j - 1) * .5)
        for e in range(16 if not racing else 8):                    # glowing gravel
            step = e / (4 if not racing else 2)
            put(at + step, decay(noise(.05, 6000, 14000), 70), .10 if step % 1 == 0 else .05, .5 if e % 2 else -.5)
            if step < 3:
                put(at + step, marimba(hz(notes[(e * 2) % 3] + "4"), .4), .10, -.35)
    for i, note in enumerate(TUNE):
        if note != ".":
            put(i / 2, marimba(hz(note), .9), .42, .12)
            put(i / 2, bell(hz(note), 1.0, 5), .10, -.3)
    x = np.tanh(out.T / np.abs(out).max() * 1.7) * .62
    with soundfile.SoundFile(Path(OUT) / f"{name}.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                 # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print(name, round(n / SR, 2), "s")


def effects():
    """A burst of steam, and something wet or furry that meets lava."""
    n = int(.9 * SR)
    t = np.linspace(0, 1, n)
    steam = noise(.9, 700, 7000)[:n] * np.minimum(t * 25, 1) * (1 - t) ** 1.6
    save("geyser", mix((0, steam), (0, decay(tone([90, 160, 70], .4), 7) * .8), (0, decay(noise(.5, 120, 700), 6) * .7)), .75)
    crackle = [(float(o), decay(noise(.03, 2500, 9000), 110) * .8) for o in np.sort(rng.random(16)) * .55]
    save("sizzle", mix((0, decay(noise(.8, 2200, 9000), 5, .01) * .6), (0, decay(tone([240, 60], .3), 11) * .6), *crackle), .7)


if __name__ == "__main__":
    effects()
    track("EmberCalm", 75, False)
    track("EmberRacing", 150, True)
