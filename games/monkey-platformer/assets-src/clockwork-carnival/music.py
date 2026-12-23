"""Synthesizes the music and sounds of the Clockwork Carnival: python music.py. Needs what ../sounds.py needs.

A waltz for a barrel organ. A phrase of eight bars lasts 12 seconds, exactly as long as the memory of a double, and a
clock ticks once a second below it. So a player hears when a double begins again.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from sounds import OUT, SR, bell, decay, hz, mix, noise, rng, save, tone  # noqa: E402

BEAT = 0.5
CHORDS = {"Dm": "D F A", "A7": "A C# E G", "Gm": "G A# D", "E7": "E G# B D", "F": "F A C", "C7": "C E G A#", "Bb": "A# D F", "G7": "G B D F"}
PHRASES = {
    "A": ("Dm Dm A7 Dm Gm Dm E7 A7",
          """D5 . F5 . A5 .   D6 . A5 . F5 .   E5 . G5 . C#6 .   D6 . . . A5 .
             A#5 . A5 G5 F5 G5   A5 . F5 . D5 .   E5 . G#5 . B5 .   A5 . . . . ."""),
    "B": ("Dm Dm A7 Dm Gm Dm A7 Dm",
          """D5 . F5 . A5 .   D6 . A5 . F5 .   E5 . G5 . C#6 .   D6 . . . A5 .
             A#5 . D6 . A#5 .   A5 . D6 . F6 .   E6 D6 C#6 . A5 .   D6 . . . . ."""),
    "C": ("F C7 F F Bb F G7 C7",
          """C6 . A5 . F5 .   E5 . G5 . A#5 .   A5 . C6 . F6 .   E6 F6 C6 . . .
             D6 . A#5 . F5 .   C6 . A5 . F5 .   B5 C6 D6 . G5 .   C6 . . . . ."""),
    "D": ("Bb F Gm Dm Bb F E7 A7",
          """D5 . . F5 . .   C5 . . F5 . .   A#4 . . D5 . .   A4 . . D5 . .
             D5 . F5 . A#5 .   C6 . A5 . F5 .   E5 . G#5 . D6 .   C#6 . . . . ."""),
}
ORDER = "A B C B D B"


def pipe(f, sec, reed=0.0):
    """An organ pipe, with a puff of air when it opens."""
    shake = 1 + 0.0035 * np.sin(np.linspace(0, sec * 2 * np.pi * 5.6, 400))
    x = tone(f * shake, sec, ((1, 1), (2, 0.42), (3, 0.16 + reed * 0.4), (4, 0.10), (5, reed * 0.35), (6, 0.04)))
    n = len(x)
    y = np.arange(n) / SR
    x = x + 0.25 * noise(sec, f * 1.5, min(f * 6, 9000))[:n] * np.exp(-y * 45)
    return x * np.clip(y / 0.012, 0, 1) * np.clip((n / SR - y) / 0.05, 0, 1)


def tick(high):
    return decay(tone(2500 if high else 1900, 0.05, ((1, 1), (2.3, 0.5))), 90, 0.0006) + decay(noise(0.05, 3000, 9000), 160, 0.0005) * 0.5


def drum():
    return decay(tone(62 * (1 + 0.9 * np.exp(-np.linspace(0, 9, 60))), 0.4), 10, 0.002)


def cymbal():
    return decay(noise(0.28, 5500, 15000), 17, 0.002)


def music():
    phrases = ORDER.split()
    n = round(len(phrases) * 12 * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * SR) + np.arange(len(x))) % n                    # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(0.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(0.5 + pan / 2))

    for number, name in enumerate(phrases):
        chords, tune = PHRASES[name]
        quiet = name == "D"
        start = number * 12
        tune = tune.split()
        for i, note in enumerate(tune):
            if note == ".":
                continue
            held = 1
            while i + held < len(tune) and tune[i + held] == ".":
                held += 1
            at = start + i * BEAT / 2
            long = min(held, 4) * BEAT / 2
            if quiet:
                put(at, bell(hz(note) * 2, 1.6, 3.2), 0.24, -0.2)
                put(at, bell(hz(note), 1.6, 3), 0.20, 0.2)
            else:
                put(at, pipe(hz(note), long * 0.92), 0.25, 0.1)
                put(at, pipe(hz(note) * 2, long * 0.8), 0.07, 0.35)
                if number % 2:
                    put(at, bell(hz(note) * 2, 0.8, 6), 0.09, -0.45)
        for bar, chord in enumerate(chords.split()):
            at = start + bar * 3 * BEAT
            notes = CHORDS[chord].split()
            low = notes[0] if bar % 2 == 0 else notes[2]
            put(at, pipe(hz(low + "2"), 0.42, 0.5), 0.30 if not quiet else 0.18, -0.05)
            if not quiet:
                put(at, drum(), 0.42)
            for beat in (1, 2):
                for k, note in enumerate(notes[-3:]):
                    put(at + beat * BEAT, pipe(hz(note + "4"), 0.17), 0.075 if not quiet else 0.05, -0.4 + 0.15 * k)
                if not quiet:
                    put(at + beat * BEAT, cymbal(), 0.05, 0.4)
            if name == "C":                                             # little answers from the second rank of pipes
                for k, note in enumerate(notes[:3]):
                    put(at + (3 + k) * BEAT / 2, pipe(hz(note + "5"), 0.13), 0.06, 0.5)
        for second in range(12):
            put(start + second, tick(second % 2 == 0), 0.085 if not quiet else 0.13, 0.25 if second % 2 else -0.25)
    # the music comes from a wooden box in the open air
    b = signal.butter(2, [70, 9000], "band", fs=SR, output="sos")
    out = signal.sosfilt(b, np.concatenate([out[:, -SR:], out], 1))[:, SR:]
    x = np.tanh(out.T / np.abs(out).max() * 1.7) * 0.47
    with soundfile.SoundFile(Path(OUT) / "ClockworkCarnival.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                     # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print("music", round(n / SR, 2), "s, loudness", round(float(20 * np.log10(np.sqrt((x ** 2).mean()))), 1), "dB")


def sounds():
    clicks = [(k * 0.045 + 0.0006 * k * k, tick(k % 2 == 0) * (0.6 + 0.05 * k)) for k in range(9)]
    save("wind", mix(*clicks, (0.40, bell(1318, 0.5, 9) * 0.5), (0.40, bell(1976, 0.5, 11) * 0.3)))


if __name__ == "__main__":
    sounds()
    music()
