"""Synthesizes the music of Canopy City: python music.py. Needs what ../sounds.py needs.

One waltz of 32 bars exists twice, with the same tune, chords and tempo. Big Jaime hears wooden bars, a bass and a reed
pipe; small Jaime hears a music box in a huge room, far above a slow and deep heartbeat. The game changes between them
inside the tune.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, bell, decay, hz, marimba, mix, noise, tone  # noqa: E402

BPM = 126
BEAT = 60 / BPM
BARS = ("F F C/E C  Dm Dm Bb Bb  F F/A Bb G7  C C C7 C7  F F C/E C  Dm Am Bb Bbm  F/C Dm Gm C7  F F Bb C").split()
CHORDS = {"F": "F A C", "C/E": "C E G", "C": "C E G", "Dm": "D F A", "Bb": "A# D F", "F/A": "F A C", "G7": "G B F", "C7": "C E A#",
          "Am": "A C E", "Bbm": "A# C# F", "F/C": "F A C", "Gm": "G A# D"}
BASS = {"C/E": "E", "F/A": "A", "F/C": "C", "Bb": "A#", "Bbm": "A#"}
# one entry per half beat, six per bar; - holds the note
TUNE = """C5 - F5 - A5 -   G5 - F5 - - -   E5 - G5 - C6 -   A#5 - G5 - - -
          A5 - D5 - F5 -   A5 - G5 F5 E5 -   D5 - F5 - A#5 -   A5 - G5 F5 - -
          C5 - F5 - A5 -   C6 - - A5 F5 -   D6 - - C6 A#5 -   B5 - - A5 G5 -
          C6 - - - G5 -   E5 - - - G5 -   A#5 - A5 - G5 -   E5 - . - C5 -
          C5 - F5 - A5 -   G5 - F5 - - -   E5 - G5 - C6 -   D6 - C6 - - -
          D6 - A5 - F5 -   E5 - A5 - C6 -   D6 - C6 A#5 F5 -   C#6 - A#5 - F5 -
          C6 - A5 - F5 -   D5 - F5 - A5 -   G5 - A#5 - D6 -   C6 - G5 - E5 -
          F5 - - - C5 -   F5 - - - . -   . - D5 F5 A#5 -   C6 - G5 - E5 -""".split()


def reed(f, sec):
    """A soft pipe with a little breath."""
    n = int(sec * SR)
    x = np.arange(n) / SR
    vibrato = 1 + .005 * np.sin(2 * np.pi * 5.2 * x) * np.clip((x - .18) / .3, 0, 1)
    phase = 2 * np.pi * np.cumsum(f * vibrato) / SR
    s = np.sin(phase) + .10 * np.sin(2 * phase) + .30 * np.sin(3 * phase) + .10 * np.sin(5 * phase)
    s += noise(sec, 1500, 5000)[:n] * .06
    return s * np.clip(x / .05, 0, 1) * np.clip((sec - x) / .09, 0, 1)


def pluck(f, sec=1.0, bright=.5):
    """A string: a burst of noise that runs in a circle and gets duller."""
    period = int(SR / f)
    rng = np.random.default_rng(period)
    ring = rng.uniform(-1, 1, period)
    out = np.empty(int(sec * SR))
    a = .5 + .5 * bright
    for i in range(0, len(out), period):
        k = min(period, len(out) - i)
        out[i:i + k] = ring[:k]
        ring = .996 * (a * ring + (1 - a) * np.roll(ring, 1))
    return decay(out, 1.5, .002)


def box(f, sec=2.2):
    """The tooth of a music box."""
    return mix((0, decay(tone(f, sec, ((1, 1), (3.01, .16))), 2.6, .001)), (0, decay(tone(f * 6.27, .4, ((1, .16),)), 18, .001)))


def glass(f, sec):
    x = np.linspace(0, 1, int(sec * SR))
    return tone(f * (1 + .002 * np.sin(np.linspace(0, sec * 9, 200))), sec, ((1, 1), (2, .22), (3, .06))) * np.sin(np.pi * x) ** .8


def room(x, seconds, amount):
    """Echoes of a big room. The end of the loop runs into its start."""
    n = int(seconds * SR)
    rng = np.random.default_rng(5)
    out = []
    for channel in x:
        tail = rng.standard_normal(n) * np.exp(-np.linspace(0, 7, n))
        tail = signal.sosfilt(signal.butter(1, [250, 5200], "band", fs=SR, output="sos"), tail)
        tail /= np.sqrt((tail ** 2).sum())
        long = np.fft.irfft(np.fft.rfft(channel) * np.fft.rfft(tail, len(channel)), len(channel))
        out.append(channel + long * amount)
    return np.array(out)


def track(name, small):
    n = round(len(BARS) * 3 * BEAT * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * BEAT * SR) + np.arange(len(x))) % n          # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(.5 + pan / 2))

    shake = decay(noise(.07, 5000, 12000), 60, .004)
    knock = decay(tone([210, 150], .12), 40, .001)
    thump = decay(tone([62, 40], .9), 5, .01)
    for bar, chord in enumerate(BARS):
        at = bar * 3
        notes = CHORDS[chord].split()
        root = BASS.get(chord, notes[0])
        if small:
            put(at, thump, .42)                                       # steps of somebody very big
            put(at + .28, thump, .16)
            for j, note in enumerate(notes):
                put(at, glass(hz(note + "5"), 3.6 * BEAT), .030, (j - 1) * .7)
            for k, j in enumerate((0, 1, 2, 1, 2, 1)):
                put(at + k / 2, pluck(hz(notes[j] + "5"), .5, .2), .060, .5 if k % 2 else -.5)
        else:
            put(at, pluck(hz(root + "2"), 1.2, .1), .50)
            put(at, marimba(hz(root + "3"), .8), .20, -.1)
            for k in (1, 2):
                for j, note in enumerate(notes):
                    put(at + k, marimba(hz(note + "4"), .5), .105, -.45 + .2 * j)
                    put(at + k + .02 * j, pluck(hz(note + "4"), .45, .35), .06, .5)
            put(at + 1, shake, .10, .4)
            put(at + 2, shake, .10, .4)
            put(at + 2.5, shake, .05, .4)
            if bar % 2:
                put(at + 2, knock, .20, -.3)
                put(at + 2.5, knock, .12, -.3)
            if bar >= 16:                                             # a second voice in long notes
                put(at, reed(hz(notes[1] + "4"), 2.8 * BEAT), .050, -.3)
    i = 0
    while i < len(TUNE):
        note = TUNE[i]
        length = 1
        while i + length < len(TUNE) and TUNE[i + length] == "-":
            length += 1
        if note != ".":
            f = hz(note)
            if small:
                put(i / 2, box(f * 2), .22, .1)
                put(i / 2, box(f), .12, .1)
                put(i / 2 + .75, box(f * 4, .9), .025, -.6)            # a far echo
            else:
                put(i / 2, marimba(f, .8), .30, .15)
                put(i / 2, bell(f, .8, 6), .05, -.2)
                if i // 6 % 16 >= 8 or i // 6 >= 16:
                    put(i / 2, reed(f, length / 2 * BEAT * .96), .115, .2)
        i += length
    out = room(out, 3.2, .55) if small else room(out, 1.1, .20)
    x = np.tanh(out.T / np.abs(out).max() * 1.6) * .60
    with soundfile.SoundFile(Path(OUT) / f"{name}.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                   # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    level = 20 * np.log10(np.sqrt((x ** 2).mean()))
    print(name, round(n / SR, 3), f"s, {level:.1f} dB, seam {np.abs(x[0] - x[-1]).max():.3f}")


if __name__ == "__main__":
    track("CanopyBig", False)
    track("CanopySmall", True)
