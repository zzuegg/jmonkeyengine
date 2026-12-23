"""Synthesizes the music of the airship circus: python music.py. Needs what ../sounds.py needs.

Two pieces from one tune. On the decks it is a sly march for low reeds, plucked strings and a glockenspiel. In the ring the
band plays it as a galop, with brass, a tuba on the beat and a snare that never rests.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile
from scipy import signal

HERE = Path(__file__).resolve()
sys.path[:0] = [str(HERE.parents[1])]
from sounds import OUT, SR, bell, decay, hz, noise, tone  # noqa: E402

CHORDS = {"Am": "A C E", "E7": "E G# B D", "Dm": "D F A", "B7": "B D# F# A", "F": "F A C", "C": "C E G", "G7": "G B D F", "Bb": "A# D F", "A7": "A C# E G"}
# eight bars of two beats; every place is half a beat
PHRASES = {
    "A": ("Am Am E7 E7 Am Dm E7 Am", "A4 . C5 E5   A5 G#5 A5 .   G#5 . B5 D5   E5 D#5 E5 .   C5 . E5 A5   F5 E5 F5 D5   B4 . G#4 E5   A4 . . ."),
    "B": ("Am Am E7 E7 F Dm B7 E7", "A4 . C5 E5   A5 G#5 A5 .   G#5 . B5 D5   E5 D#5 E5 .   A5 . C6 A5   F5 . A5 F5   D#5 . F#5 B5   E5 . . ."),
    "C": ("C G7 C A7 Dm Am B7 E7", "G5 E5 G5 C6   B5 . G5 .   E5 G5 C6 E6   C#6 . A5 .   D6 A5 F5 A5   C6 A5 E5 A5   B5 A5 F#5 D#5   E5 F5 F#5 G#5"),
    "D": ("Dm Am Bb Am Dm Am E7 E7", "D5 . . F5   E5 . . .   D5 . . F5   E5 . . .   F5 . . A5   G#5 A5 E5 .   D5 . C5 .   B4 . . ."),
}


def shaped(x, attack, release):
    y = np.arange(len(x)) / SR
    return x * np.clip(y / attack, 0, 1) * np.clip((len(x) / SR - y) / release, 0, 1)


def reed(f, sec):
    return shaped(tone(f * (1 + 0.004 * np.sin(np.linspace(0, sec * 34, 300))), sec, ((1, 1), (2, 0.12), (3, 0.55), (4, 0.08), (5, 0.30), (7, 0.14))), 0.03, 0.05)


def brass(f, sec):
    """Bright when it starts, and rounder while it lasts."""
    low = tone(f, sec, ((1, 1), (2, 0.7), (3, 0.45), (4, 0.2)))
    high = tone(f, sec, ((3, 0.5), (4, 0.5), (5, 0.45), (6, 0.35), (7, 0.25), (8, 0.18)))
    n = min(len(low), len(high))
    y = np.arange(n) / SR
    return shaped(low[:n] + high[:n] * (0.25 + 0.9 * np.exp(-y * 9)), 0.018, 0.05)


def plucked(f, sec=0.5):
    return decay(tone(f, sec, ((1, 1), (2, 0.5), (3, 0.33), (4, 0.16), (5, 0.10))), 9, 0.002)


def tuba(f, sec):
    return shaped(tone(f, sec, ((1, 1), (2, 0.6), (3, 0.32), (4, 0.14), (5, 0.06))), 0.02, 0.06)


def snare(loud):
    return decay(noise(0.14, 900, 9000), 30, 0.001) * loud + decay(tone(190, 0.14), 40, 0.001) * 0.4 * loud


def cymbal(sec=0.25, rate=16):
    return decay(noise(sec, 5000, 15000), rate, 0.002)


def thump():
    return decay(tone(58 * (1 + 0.9 * np.exp(-np.linspace(0, 9, 60))), 0.35), 11, 0.002)


def render(name, order, beat, ring):
    phrases = order.split()
    bar = 2 * beat
    n = round(len(phrases) * 8 * bar * SR)
    out = np.zeros((2, n))

    def put(at, x, gain, pan=0.0):
        i = (round(at * SR) + np.arange(len(x))) % n                    # wraps around, so the loop has no seam
        np.add.at(out[0], i, x * gain * np.sqrt(0.5 - pan / 2))
        np.add.at(out[1], i, x * gain * np.sqrt(0.5 + pan / 2))

    for number, letter in enumerate(phrases):
        chords, tune = PHRASES[letter]
        start = number * 8 * bar
        soft = letter == "D"
        tune = tune.split()
        for i, note in enumerate(tune):
            if note == ".":
                continue
            held = 1
            while i + held < len(tune) and tune[i + held] == ".":
                held += 1
            at, sec, f = start + i * beat / 2, min(held, 3) * beat / 2 * 0.9, hz(note)
            if ring:
                put(at, brass(f, sec), 0.20, -0.2)
                if number % 2:
                    put(at, brass(f * 2, sec * 0.7), 0.06, 0.3)
                put(at, bell(f * 4, 0.4, 12), 0.05, 0.45)
            else:
                put(at, reed(f / 2, sec), 0.24, -0.25)
                if not soft:
                    put(at, bell(f * 2, 0.9, 6), 0.10, 0.35)
                    put(at, plucked(f), 0.12, 0.1)
        for b, chord in enumerate(chords.split()):
            at = start + b * bar
            notes = CHORDS[chord].split()
            for k in range(2):
                low = hz((notes[0] if k == 0 else notes[2]) + "2")
                put(at + k * beat, tuba(low, beat * 0.55) if ring else plucked(low, 0.7), 0.34, 0.05)
                put(at + k * beat, thump(), 0.40 if ring else 0.24)
                for j, note in enumerate(notes[-3:]):                   # the answer after every beat
                    put(at + (k + 0.5) * beat, brass(hz(note + "4"), 0.09) if ring else plucked(hz(note + "4"), 0.3), 0.055 if ring else 0.08, -0.45 + 0.2 * j)
                put(at + (k + 0.5) * beat, cymbal(), 0.06 if ring else 0.035, 0.4)
            if ring:
                for k, loud in enumerate((1, 0.35, 0.5, 0.35, 0.8, 0.35, 0.6, 0.6)):
                    put(at + k * beat / 4, snare(loud), 0.10, 0.2)
            elif b % 4 == 3:
                for k in range(3):
                    put(at + beat + k * beat / 6, snare(0.5), 0.06, 0.2)
        if ring:
            put(start, cymbal(1.4, 3), 0.16, -0.3)
    b = signal.butter(2, [55, 10500], "band", fs=SR, output="sos")
    out = signal.sosfilt(b, np.concatenate([out[:, -SR:], out], 1))[:, SR:]
    x = np.tanh(out.T / np.abs(out).max() * 1.8) * 0.47
    with soundfile.SoundFile(Path(OUT) / f"{name}.ogg", "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                                     # the encoder crashes on one large block
            f.write(x[i:i + 4096])
    print(name, round(n / SR, 2), "s, loudness", round(float(20 * np.log10(np.sqrt((x ** 2).mean()))), 1), "dB")


if __name__ == "__main__":
    render("AirshipCircus", "A B C D A B C D", 0.52, False)
    render("BaronsGalop", "A B C B D A C B", 0.36, True)
