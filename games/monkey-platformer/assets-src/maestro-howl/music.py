"""Synthesizes the music and sounds of the duel with Maestro Howl: python music.py. Needs what ../sounds.py needs.

A sly march in A minor at 120 beats per minute, 16 bars that loop. The game counts beats, so tempo and length have to
stay as they are. The tune leaves the high middle free, because there the notes of the duel sound.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, bell, decay, hz, marimba, mix, noise, rng, save, tone  # noqa: E402

BEAT = 60 / 120
BARS = "Am Am Dm Am  F E Am E  Am Am Dm Dm  F E Am Am".split()
CHORDS = {"Am": "A C E", "Dm": "D F A", "F": "F A C", "E": "E G# B"}
# eighths, for bassoon and low strings
TUNE = """A3 . C4 B3 A3 . E3 .    A3 . C4 D4 D#4 . E4 .   F4 . E4 D4 A3 . D4 .    C4 B3 A3 . E3 . . .
          F3 . A3 C4 F4 . E4 D4   B3 . G#3 . E3 . G#3 B3  C4 . A3 . E3 . A3 .     B3 . . . E4 . . .
          A3 . C4 B3 A3 . E4 .    A3 . C4 D4 D#4 . E4 .   F4 . A4 . F4 . D4 .     E4 D4 C4 B3 A3 . F3 .
          F3 . A3 C4 F4 . A4 .    G#4 . E4 . B3 . D4 .    C4 . B3 . A3 . G#3 .    A3 . . . A3 . . .""".split()


def reed(f, sec):
    """Something between a bassoon and a grumpy monkey."""
    x = tone(f, sec, ((1, .5), (2, 1), (3, .8), (4, .35), (5, .3), (6, .12)))
    n = len(x)
    shape = np.clip(np.arange(n) / SR / .02, 0, 1) * np.clip((n - np.arange(n)) / SR / .05, 0, 1)
    return signal.sosfilt(signal.butter(2, min(f * 7, 5000), "low", fs=SR, output="sos"), x) * shape


def strings(f, sec):
    n = int(sec * SR)
    x = sum(signal.sawtooth(2 * np.pi * f * d * np.arange(n) / SR + p) for d, p in ((1, 0), (1.004, 1), (.997, 2)))
    shape = np.clip(np.arange(n) / SR / .08, 0, 1) * np.clip((n - np.arange(n)) / SR / .15, 0, 1)
    return signal.sosfilt(signal.butter(2, 1500, "low", fs=SR, output="sos"), x) * shape * .3


def pizzicato(f, sec=.45):
    return decay(tone(f, sec, ((1, 1), (2, .5), (3, .28), (4, .12))), 11, .002) + decay(noise(.02, 800, 4000), 200, .001).mean()


def timpani(f):
    return mix((0, decay(tone([f * 1.25, f, f], .8, ((1, 1), (1.5, .4), (1.98, .25))), 5, .002)), (0, decay(noise(.08, 120, 900), 45, .001) * .5))


def music():
    n = round(len(BARS) * 4 * BEAT * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * BEAT * SR) + np.arange(len(x))) % n         # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(.5 + pan / 2))

    for bar, chord in enumerate(BARS):
        at = bar * 4
        notes = CHORDS[chord].split()
        low = hz(notes[0] + "2") * (1 if notes[0] in "DEF" else .5)
        put(at, timpani(low if low > 60 else low * 1.5), .75)
        put(at + 2, timpani(low * .75 if low > 80 else low), .5)
        if bar % 4 == 3:
            for i in range(8):                                      # a roll into the next line
                put(at + 2 + i / 4, timpani(low), .12 + .05 * i)
        for beat in range(4):
            put(at + beat, pizzicato(low * (2 if beat % 2 else 1), .5), .42, -.1)
            for j, note in enumerate(notes):                        # off the beat, as a march wants it
                put(at + beat + .5, pizzicato(hz(note + "4")), .13, (j - 1) * .45)
            put(at + beat, decay(noise(.05, 5000, 13000), 75), .11, .4)
            put(at + beat + .5, decay(noise(.12 if beat % 2 else .04, 6000, 14000), 30 if beat % 2 else 85), .08, .4)
        put(at + 1, decay(noise(.12, 900, 6500), 30, .001), .16, -.3)
        put(at + 3, decay(noise(.12, 900, 6500), 30, .001), .20, -.3)
        if bar >= 8:
            for j, note in enumerate(notes):
                put(at, strings(hz(note + "4"), 4 * BEAT), .055, (j - 1) * .6)
    for i, note in enumerate(TUNE):
        if note != ".":
            long = 1 if i + 1 < len(TUNE) and TUNE[i + 1] != "." else 2
            put(i / 2, reed(hz(note), long * BEAT / 2 * .92), .20, .15)
            if i >= 64:
                put(i / 2, strings(hz(note) / 2, long * BEAT / 2), .13, -.2)
            if i % 16 == 0:
                put(i / 2, bell(hz(note) * 2, 1.2, 4), .07, -.4)
    x = np.tanh(out.T / np.abs(out).max() * 1.7) * .60
    with soundfile.SoundFile(Path(OUT) / "MaestroHowl.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                 # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print("music", round(n / SR, 2), "s")


def voice(curve, sec, rough=0.0):
    """A big throat: many overtones through two resonances that open with the mouth."""
    n = int(sec * SR)
    f = np.interp(np.arange(n), np.linspace(0, n, len(curve)), curve)
    f = f * (1 + rough * .03 * np.sin(np.arange(n) / SR * 2 * np.pi * 23))
    phase = 2 * np.pi * np.cumsum(f) / SR
    x = sum(np.sin(k * phase) / k ** .7 for k in range(1, 14))
    x = sum(signal.sosfilt(signal.butter(2, band, "band", fs=SR, output="sos"), x) * a for band, a in (((280, 720), 1), ((900, 1500), .55), ((200, 3200), .15)))
    return x


def effects():
    n = int(.42 * SR)
    hoot = voice([330, 440, 436, 420], .42) * np.sin(np.pi * np.linspace(0, 1, n) ** .45) ** 1.2
    save("hoot", mix((0, hoot), (0, marimba(440, .6) * .5)), .75)
    n = int(1.5 * SR)
    t = np.linspace(0, 1, n)
    howl = voice([150, 260, 330, 345, 335, 300, 210], 1.5, 1) * np.minimum(t * 14, 1) * (1 - t) ** .5
    save("howl", mix((0, howl), (0, noise(1.5, 200, 2500)[:n] * np.minimum(t * 10, 1) * (1 - t) * 1.2)), .9)
    n = int(1.9 * SR)                                               # many hands, and a few glad voices
    claps = np.zeros(n + SR)
    for at in np.sort(rng.random(260) ** 1.3) * 1.75:
        c = decay(noise(.03, rng.uniform(700, 1500), rng.uniform(2500, 6000)), 140, .0005) * rng.uniform(.3, 1)
        i = int(at * SR)
        claps[i:i + len(c)] += c
    glad = [(float(o), voice([f, f * 1.5, f * 1.3], .35) * np.hanning(int(.35 * SR)) * .5) for o, f in zip(rng.random(7) * .8, rng.uniform(380, 700, 7))]
    save("cheer", mix((0, claps[:n] * np.linspace(1, .1, n) * 2.2), *glad), .7)


if __name__ == "__main__":
    effects()
    music()
