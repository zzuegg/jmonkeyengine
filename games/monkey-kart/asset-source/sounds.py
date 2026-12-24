"""Synthesizes the game's sounds and music. Everything is computed here, nothing is sampled.

Usage: python sounds.py <resources directory> [effects|abilities|creatures|music]
Needs: pip install numpy scipy, and ffmpeg with libvorbis
"""
import math
import os
import subprocess
import sys

import numpy as np
from scipy import signal

RATE = 44100
rng = np.random.default_rng(3)


def times(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def noise(seconds, low=20, high=18000, seed=None):
    source = np.random.default_rng(seed) if seed is not None else rng
    n = int(seconds * RATE)
    spectrum = np.fft.rfft(source.normal(size=n))
    f = np.fft.rfftfreq(n, 1 / RATE)
    spectrum *= 1 / (1 + (low / np.maximum(f, 1)) ** 4) / (1 + (f / high) ** 4)
    out = np.fft.irfft(spectrum, n)
    return out / out.std() * .3


def sweep(start, end, seconds, curve=1.0):
    t = times(seconds) / seconds
    return np.cumsum(start * (end / start) ** (t ** curve)) / RATE


def fade(x, attack=.004, release=.02):
    a, r = int(attack * RATE), int(release * RATE)
    x = x.copy()
    x[:a] *= np.linspace(0, 1, a)
    x[-r:] *= np.linspace(1, 0, r)
    return x


def soft(x, drive=1.0):
    return np.tanh(x * drive) / np.tanh(drive)


def save(out, name, x, level=.8, quality=5):
    """Writes Ogg Vorbis. One row is mono, two rows are stereo."""
    x = np.atleast_2d(x)
    x = x / np.abs(x).max() * level
    data = (x.T * 32767).astype("<i2").tobytes()
    path = os.path.join(out, "Sounds", name + ".ogg")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(RATE), "-ac", str(len(x)),
                    "-i", "-", "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", str(quality), path],
                   input=data, check=True)
    print(path, os.path.getsize(path) // 1024, "KB", round(x.shape[1] / RATE, 2), "s")


def looped(x, overlap=.15):
    """Makes the end run into the start."""
    n = int(overlap * RATE)
    ramp = np.sqrt(np.linspace(0, 1, n))
    x = x.copy()
    x[:n] = x[:n] * ramp + x[-n:] * ramp[::-1]
    return x[:-n]


def bell(f, seconds, parts=((1, 1, 1), (2.76, .5, 1.7), (5.4, .25, 2.6)), decay=5):
    t = times(seconds)
    return sum(a * np.sin(2 * np.pi * f * k * t) * np.exp(-decay * d * t) for k, a, d in parts)


def effects(out):
    # The engine at a middling speed. Its length is a whole number of turns, so it loops cleanly.
    turns, base = 84, 84
    t = times(turns / base)
    engine = np.zeros_like(t)
    source = np.random.default_rng(1)
    for k in range(1, 26):
        # Half orders give the uneven sound of a small engine.
        for order, share in ((k, 1.0), (k - .5, .45)):
            wobble = source.uniform(0, 2 * np.pi)
            engine += share / k ** .85 * np.sin(2 * np.pi * base * order * t + wobble)
    pulse = (.5 + .5 * np.sin(2 * np.pi * base * t)) ** 3
    hiss = np.fft.irfft(np.fft.rfft(source.normal(size=len(t)))
                        * (np.fft.rfftfreq(len(t), 1 / RATE) < 5000), len(t))
    engine = soft(engine * .42 + hiss * pulse * .8, 1.8)
    b, a = signal.butter(2, 3400 / (RATE / 2))
    engine = signal.lfilter(b, a, np.tile(engine, 3))[len(t):2 * len(t)]
    save(out, "Engine", engine, .7)

    t = times(1.6)
    squeal = sum(np.sin(2 * np.pi * np.cumsum(f + 26 * np.sin(2 * np.pi * r * t)) / RATE) * a
                 for f, r, a in ((930, 5, .5), (1270, 7.5, .3), (1710, 6.2, .18)))
    save(out, "Drift", looped(squeal * .25 + noise(1.6, 500, 3200, 5) * .9), .5)
    save(out, "Gravel", looped(noise(1.6, 90, 1500, 6) * (.7 + .5 * np.abs(noise(1.6, 3, 30, 7)))), .6)

    t = times(.9)
    whoosh = noise(.9, 250, 5200, 8) * np.exp(-3.2 * t) * np.minimum(1, t * 25)
    roar = soft(np.sin(2 * np.pi * sweep(90, 260, .9, .6)) * 2 + whoosh * 2) * np.exp(-3.5 * t)
    save(out, "Boost", fade(whoosh + roar * .6), .85)
    save(out, "Hop", fade(np.sin(2 * np.pi * sweep(230, 520, .14)) * np.exp(-9 * times(.14))), .5)
    t = times(.3)
    save(out, "Land", fade(np.sin(2 * np.pi * sweep(130, 48, .3)) * np.exp(-14 * t)
                           + noise(.3, 80, 900, 9) * np.exp(-24 * t)), .7)
    t = times(.4)
    save(out, "Bump", fade(soft(np.sin(2 * np.pi * sweep(210, 60, .4)) * np.exp(-13 * t) * 1.5
                                + noise(.4, 200, 3500, 10) * np.exp(-30 * t) * 2)
                           + bell(410, .4, decay=16) * .15), .8)
    t = times(.35)
    for level in range(3):
        tone = 520 * 2 ** (level * 4 / 12)
        save(out, f"DriftLevel{level + 1}",
             fade((np.sin(2 * np.pi * tone * t) + .5 * np.sin(2 * np.pi * tone * 2 * t)) * np.exp(-11 * t)
                  + noise(.35, 2500, 9000, 11) * np.exp(-14 * t) * .4), .45)

    # A wooden crash with glitter for the item box.
    crash = noise(.7, 700, 6000, 12) * np.exp(-16 * times(.7)) * 1.2
    for i, f in enumerate((1318, 1760, 2217, 2637)):
        start = int(i * .045 * RATE)
        note = bell(f, .7 - i * .045 - .001, decay=8)
        crash[start:start + len(note)] += note * .35
    save(out, "BoxBreak", fade(crash), .7)
    save(out, "ItemTick", fade(bell(1150, .09, ((1, 1, 1), (3.9, .4, 2)), 40)), .35)
    ready = np.zeros(int(.55 * RATE))
    for i, f in enumerate((784, 1175)):
        note = bell(f, .4, ((1, 1, 1), (3.93, .35, 2.5)), 8)
        start = int(i * .09 * RATE)
        ready[start:start + len(note)] += note
    save(out, "ItemReady", fade(ready), .55)

    t = times(1.1)
    wheel = np.sin(2 * np.pi * np.cumsum(700 - 330 * t + 210 * np.sin(2 * np.pi * 6.5 * t)) / RATE)
    save(out, "SpinOut", fade((wheel * .5 + noise(1.1, 600, 2600, 13) * .5) * np.exp(-1.6 * t)), .7)
    save(out, "Throw", fade(noise(.28, 500, 4500, 14) * np.sin(np.pi * times(.28) / .28) ** 2
                            + np.sin(2 * np.pi * sweep(300, 700, .28)) * .25), .55)
    knock = bell(620, .22, ((1, 1, 1), (2.4, .6, 1.4)), 30)
    save(out, "Bounce", fade(knock + noise(.22, 300, 2500, 15) * np.exp(-60 * times(.22))), .7)
    t = times(.5)
    squawk = sum(np.sin(2 * np.pi * k * np.cumsum(780 + 240 * np.sin(2 * np.pi * 3.1 * t)
                                                 + 150 * signal.sawtooth(2 * np.pi * 47 * t)) / RATE) / k
                 for k in (1, 2, 3, 4))
    gate = (np.sin(2 * np.pi * 4 * t) > -.2) * 1.0
    gate = np.convolve(gate, np.ones(600) / 600, "same")
    save(out, "Parrot", fade(soft(squawk, 1.4) * gate), .5)
    t = times(2.4)
    thunder = noise(2.4, 25, 420, 16) * np.exp(-1.7 * t) * (1 + .7 * noise(2.4, 1, 9, 17))
    crack = noise(2.4, 600, 9000, 18) * np.exp(-19 * t) * 1.6
    save(out, "Thunder", fade(soft(thunder * 2.2 + crack
                                   + 1.5 * np.sin(2 * np.pi * sweep(95, 38, 2.4, .3)) * np.exp(-4 * t))), .95)
    t = times(.6)
    save(out, "Shield", fade(sum(np.sin(2 * np.pi * f * t) for f in (523, 659, 988)) / 3
                             * np.sin(np.pi * t / .6) + noise(.6, 2500, 9000, 19) * .25
                             * np.sin(np.pi * t / .6)), .5)
    save(out, "ShieldBreak", fade(noise(.5, 900, 8000, 20) * np.exp(-12 * times(.5))
                                  + np.sin(2 * np.pi * sweep(880, 220, .5)) * np.exp(-8 * times(.5)) * .5), .6)
    t = times(1.0)
    horn = sum(np.sin(2 * np.pi * k * np.cumsum(118 + 40 * np.exp(-6 * t) + 5 * np.sin(2 * np.pi * 23 * t))
                      / RATE) / k ** .7 for k in range(1, 9))
    save(out, "Rhino", fade(soft(horn * .5, 2) * np.minimum(1, t * 14) * np.exp(-1.8 * t), .01, .1), .8)
    t = times(.9)
    save(out, "Fall", fade(np.sin(2 * np.pi * sweep(980, 210, .9)) * (1 - t / .9) ** .5), .5)
    splash = noise(1.0, 250, 5000, 21) * np.exp(-4.5 * times(1.0)) * np.minimum(1, times(1.0) * 40)
    save(out, "Rescue", fade(splash * .6 + np.concatenate(
        [np.zeros(int(.25 * RATE)), bell(660, .75, decay=6)[:RATE - int(.25 * RATE)]])), .6)

    def drumbeat(f, seconds):
        s = times(seconds)
        return soft(np.sin(2 * np.pi * sweep(f * 2, f, seconds, .25)) * np.exp(-7 * s) * 1.6
                    + noise(seconds, 300, 2500, 22) * np.exp(-60 * s))
    count = drumbeat(98, .5) + bell(587, .5, ((1, 1, 1), (3.93, .3, 2)), 9) * .7
    save(out, "Countdown", fade(count), .8)
    go = drumbeat(131, 1.0)
    for f in (587, 740, 880, 1175):
        go = go + bell(f, 1.0, ((1, 1, 1), (3.93, .3, 2)), 4) * .4
    save(out, "Go", fade(go), .9)

    def jingle(notes, seconds):
        x = np.zeros(int(seconds * RATE))
        for start, f, length in notes:
            note = marimba(f, length + .06) + flute(f, length) * .5
            i = int(start * RATE)
            x[i:i + len(note)] += note[:len(x) - i]
        return x
    save(out, "Lap", fade(jingle([(0, 659, .5), (.1, 784, .5), (.2, 1047, .8)], 1.1)), .6)
    save(out, "FinalLap", fade(jingle([(i * .11, f, .5) for i, f in
                                       enumerate((659, 784, 1047, 784, 1047, 1319, 1568))], 1.5)), .7)
    save(out, "Finish", fade(jingle([(0, 523, .4), (.14, 659, .4), (.28, 784, .4), (.42, 1047, .9),
                                     (.42, 784, .9), (.9, 880, .3), (1.05, 1047, .3), (1.2, 1319, 1.6),
                                     (1.2, 1047, 1.6), (1.2, 784, 1.6)], 3.0)), .8)
    save(out, "MenuMove", fade(marimba(784, .16)), .4)
    save(out, "MenuSelect", fade(jingle([(0, 784, .3), (.07, 1175, .4)], .6)), .55)
    abilities(out)
    creatures(out)


def creatures(out):
    """Crabs, snapvines and toucans."""
    def at(parts, seconds):
        x = np.zeros(int(seconds * RATE))
        for start, part in parts:
            i = int(start * RATE)
            part = part[:len(x) - i]
            x[i:i + len(part)] += part
        return x

    clack = bell(1900, .12, ((1, 1, 1), (1.47, .7, 1.3), (2.09, .5, 1.6)), 38) + noise(.12, 900, 6000, 41) * np.exp(-70 * times(.12))
    save(out, "Clack", fade(at([(0, clack), (.07, clack * .7), (.17, clack * .5)], .4)), .7)
    t = times(.5)
    creak = np.sign(np.sin(2 * np.pi * np.cumsum(38 + 60 * t) / RATE)) * noise(.5, 300, 2400, 42)
    save(out, "VineAims", fade(creak * np.minimum(1, t * 6) * np.exp(-2 * t), .02, .1), .5)
    snap = noise(.2, 200, 7000, 43) * np.exp(-55 * times(.2)) * 1.6 + np.sin(2 * np.pi * sweep(420, 90, .2)) * np.exp(-20 * times(.2))
    t = times(.5)
    gulp = np.sin(2 * np.pi * np.cumsum(140 + 170 * np.sin(np.pi * t / .5) ** 2) / RATE) * np.sin(np.pi * t / .5)
    save(out, "VineBites", fade(soft(at([(0, snap), (.22, gulp * .7)], .75), 1.3)), .8)
    call = []
    for i in range(3):
        t = times(.16)
        f = np.cumsum(620 - 1300 * t + 40 * np.sin(2 * np.pi * 70 * t)) / RATE
        voice = signal.sawtooth(2 * np.pi * f) * .5 + np.sin(4 * np.pi * f) * .5
        call.append((i * .19, voice * np.sin(np.pi * t / .16) ** .7))
    save(out, "Toucan", fade(soft(at(call, .6), 1.5)), .5)
    t = times(.6)
    splash = noise(.6, 150, 3500, 44) * np.exp(-11 * t) * 1.3 + np.sin(2 * np.pi * sweep(180, 55, .6)) * np.exp(-12 * t) * 1.2
    seeds = at([(.12 + .05 * i, bell(700 + 90 * (i * 5 % 7), .06, ((1, 1, 1),), 60) * .3) for i in range(7)], .6)
    save(out, "GourdBursts", fade(soft(splash + seeds, 1.4)), .85)


def abilities(out):
    """One sound for each driver's ability, and those of the lantern."""
    def tone(f, seconds, decay=4):
        t = times(seconds)
        return (np.sin(2 * np.pi * f * t) + .35 * np.sin(4 * np.pi * f * t) * np.exp(-6 * t)) * np.exp(-decay * t)

    def at(parts, seconds):
        x = np.zeros(int(seconds * RATE))
        for start, part in parts:
            i = int(start * RATE)
            part = part[:len(x) - i]
            x[i:i + len(part)] += part
        return x

    save(out, "Mango", fade(at([(0, tone(880, .25, 14)), (.05, tone(1320, .25, 12))], .32)), .45)
    save(out, "LanternFull", fade(at([(0, noise(.5, 1500, 9000, 31) * np.exp(-9 * times(.5)) * .5)]
                                     + [(.06 * i, tone(f, 1, 4) * .5)
                                        for i, f in enumerate((587, 740, 880, 1175))], 1.3)), .6)
    t = times(.22)
    save(out, "Refused", fade(at([(0, np.sin(2 * np.pi * 190 * t) * np.exp(-14 * t)),
                                  (.11, np.sin(2 * np.pi * 150 * t) * np.exp(-14 * t))], .35)), .5)
    t = times(.9)
    flaps = np.maximum(0, np.sin(2 * np.pi * 6 * t)) ** 2
    save(out, "Wings", fade(noise(.9, 200, 2600, 32) * flaps * np.exp(-1.2 * t) * 1.6
                            + at([(.05 * i, tone(f, .8, 4) * .22) for i, f in enumerate((659, 880, 988, 1319))], .9)), .7)
    t = times(.5)
    beat = soft(np.sin(2 * np.pi * sweep(120, 46, .5)) * np.exp(-8 * t) * 2 + noise(.5, 60, 900, 33) * np.exp(-26 * t), 1.4)
    save(out, "ChestDrum", fade(at([(0, beat * .7), (.16, beat * .8), (.34, beat * 1.3)], 1)), .95)
    t = times(1.2)
    save(out, "Copter", fade(noise(1.2, 150, 1800, 34) * (.5 + .5 * np.sin(2 * np.pi * np.cumsum(8 + 14 * np.minimum(1, t * 2)) / RATE))
                             * np.exp(-.6 * t) + np.sin(2 * np.pi * sweep(180, 420, 1.2)) * .15 * np.exp(-2 * t)), .7)
    t = times(.7)
    boing = np.sin(2 * np.pi * np.cumsum(260 + 120 * np.sin(2 * np.pi * 17 * t) * np.exp(-4 * t) + 180 * t) / RATE)
    save(out, "Spring", fade(soft(boing * np.exp(-5 * t) * 1.3, 1.2)), .6)
    t = times(.6)
    whirl = noise(.6, 700, 4200, 35) * np.maximum(0, np.sin(2 * np.pi * 9 * t)) * np.exp(-2 * t)
    save(out, "Hook", fade(at([(0, whirl), (.38, bell(1650, .2, ((1, 1, 1), (2.3, .5, 1.5)), 18) * .6)], .7)), .6)
    t = times(.9)
    squeak = np.sin(2 * np.pi * np.cumsum(240 + 520 * (t / .9) ** 1.6 + 30 * np.sin(2 * np.pi * 23 * t)) / RATE)
    save(out, "Balloon", fade(squeak * np.minimum(1, t * 9) * (1 - t / .9) ** .4 * .7
                              + noise(.9, 900, 5000, 36) * .3 * (1 - t / .9)), .55)
    t = times(1)
    save(out, "Rush", fade(noise(1, 300, 6000, 37) * np.minimum(1, t * 7) * np.exp(-2.4 * t) * 1.2
                           + soft(np.sin(2 * np.pi * sweep(150, 620, 1)) * 1.5, 2) * .25 * np.exp(-2 * t)), .8)
    t = times(.6)
    save(out, "HatTrick", fade(noise(.6, 400, 7000, 38) * np.exp(-11 * t)
                               + at([(.03 * i, tone(f, .5, 7) * .4) for i, f in enumerate((1568, 1319, 1047, 1397, 1760))],
                                    .6)), .65)


# --- Instruments for the music ------------------------------------------------------------------


def marimba(f, seconds):
    t = times(max(seconds, .35))
    x = np.sin(2 * np.pi * f * t) * np.exp(-6.5 * t) + .38 * np.sin(2 * np.pi * 3.93 * f * t) * np.exp(-19 * t)
    x += .10 * np.sin(2 * np.pi * 9.2 * f * t) * np.exp(-45 * t)
    return fade(x, .002, .03)


def flute(f, seconds):
    t = times(seconds + .06)
    vibrato = 1 + .0045 * np.sin(2 * np.pi * 5.3 * t) * np.minimum(1, t * 3)
    p = 2 * np.pi * np.cumsum(f * vibrato) / RATE
    x = np.sin(p) + .22 * np.sin(2 * p) + .07 * np.sin(3 * p)
    x += noise(len(t) / RATE + .001, f * .8, f * 2.5)[:len(t)] * .10
    return fade(x * .6, .035, .07)


def pluck(f, seconds):
    """A nylon string: a burst of noise circling in a delay line."""
    n = int(seconds * RATE)
    period = int(RATE / f)
    source = np.random.default_rng(int(f))
    line = signal.lfilter([.5, .5], 1, source.uniform(-1, 1, period))
    x = np.zeros(n)
    x[:period] = line[:n]
    # y[i] = .497 (y[i - p] + y[i - p - 1])
    a = np.zeros(period + 2)
    a[0], a[period], a[period + 1] = 1, -.497, -.497
    return fade(signal.lfilter([1], a, x), .001, .04)


def bass(f, seconds):
    t = times(seconds)
    x = np.sin(2 * np.pi * f * t) + .45 * np.sin(4 * np.pi * f * t) * np.exp(-5 * t)
    x += .2 * np.sin(6 * np.pi * f * t) * np.exp(-9 * t)
    return fade(soft(x * np.exp(-1.6 * t), 1.3), .004, .04)


def conga(f, seconds=.32, slap=0.0):
    t = times(seconds)
    x = np.sin(2 * np.pi * sweep(f * 1.35, f, seconds, .3)) * np.exp(-13 * t)
    return fade(x + noise(seconds, 900, 5000) * np.exp(-55 * t) * (.35 + slap), .001, .03)


def shaker(seconds=.09, strength=1.0):
    t = times(seconds)
    return fade(noise(seconds, 5000, 14000) * np.sin(np.pi * t / seconds) ** .7 * strength, .004, .02)


def kick():
    t = times(.3)
    return fade(np.sin(2 * np.pi * sweep(125, 46, .3, .35)) * np.exp(-11 * t), .001, .04)


NOTES = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}


def hz(name):
    """C4 is middle C. A # or b may follow the letter."""
    n = NOTES[name[0]] + (name[1] == "#") - (name[1] == "b")
    return 440 * 2 ** ((n + 12 * (int(name[-1]) + 1) - 69) / 12)


class Song:
    def __init__(self, beats, tempo):
        self.beat = 60 / tempo
        self.length = int(round(beats * self.beat * RATE))
        self.sides = np.zeros((2, self.length))
        self.cache = {}

    def add(self, x, at, level, pan=0.0):
        """Adds a sound at a beat. What rings past the end returns at the start, so the song loops."""
        i = int(at * self.beat * RATE)
        index = np.arange(i, i + len(x)) % self.length
        left, right = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
        np.add.at(self.sides[0], index, x * level * left)
        np.add.at(self.sides[1], index, x * level * right)

    def room(self, amount=.16, seconds=1.1):
        """A short echo of a room, computed around the loop."""
        t = times(seconds)
        for side in range(2):
            tail = np.random.default_rng(side).normal(size=len(t)) * np.exp(-6.5 * t)
            tail[: int(.012 * RATE)] = 0
            padded = np.zeros(self.length)
            padded[:len(tail)] = tail / np.sqrt((tail ** 2).sum())
            spectrum = np.fft.rfft(padded)
            f = np.fft.rfftfreq(self.length, 1 / RATE)
            spectrum *= (f > 180) / (1 + (f / 5200) ** 2)
            self.sides[side] += amount * np.fft.irfft(np.fft.rfft(self.sides[side]) * spectrum, self.length)


CHORDS = {
    "C": ("C2", ["E4", "G4", "C5"]), "F": ("F2", ["F4", "A4", "C5"]), "G": ("G2", ["D4", "G4", "B4"]),
    "Am": ("A2", ["E4", "A4", "C5"]), "Dm": ("D2", ["F4", "A4", "D5"]), "Em": ("E2", ["E4", "G4", "B4"]),
    "E7": ("E2", ["E4", "G#4", "D5"]), "Bb": ("Bb2", ["F4", "Bb4", "D5"]), "Fm": ("F2", ["F4", "Ab4", "C5"]),
    "A7": ("A2", ["E4", "G4", "C#5"]),
}


def percussion(song, bars, start=0, busy=1.0):
    for bar in range(start, start + bars):
        at = bar * 4
        for beat in (0, 1.5, 2, 3.5) if bar % 2 else (0, 2, 2.5):
            song.add(kick(), at + beat, .55)
        for i in range(8):
            song.add(shaker(strength=1.0 if i % 2 else .55), at + i / 2, .16 * busy, .35)
        for beat, f, slap in ((.5, 262, 0), (1, 330, .5), (1.75, 262, 0), (2.5, 196, 0), (3, 330, .6),
                              (3.25, 262, 0), (3.75, 196, 0)):
            song.add(conga(f, slap=slap), at + beat, .30 * busy, -.3 if f > 250 else -.1)
        if bar % 8 == 7:
            for i in range(6):
                song.add(conga(392 - 36 * i, slap=.4), at + 2.5 + i / 4, .34, -.4 + .16 * i)


def lagoon(out):
    """A calypso in C for the beach track, 32 bars."""
    song = Song(128, 148)
    a = ["C", "F", "G", "C", "Am", "Dm", "G", "C"]
    b = ["F", "G", "Em", "Am", "Dm", "G", "C", "C"]
    c = ["Am", "Em", "F", "C", "Dm", "A7", "Dm", "G"]
    for bar, name in enumerate(a + b + a + c):
        root, notes = CHORDS[name]
        at = bar * 4
        f = hz(root)
        for beat, k, length in ((0, 1, 1.3), (1.5, 1, .5), (2, 1.5, .9), (3, 2, .45), (3.5, 1.5, .45)):
            song.add(bass(f * k, length * song.beat), at + beat, .42)
        for beat in (.5, 1.5, 2.5, 3, 3.5):
            for k, note in enumerate(notes):
                song.add(pluck(hz(note), .32), at + beat + .012 * k, .15, .45)
    percussion(song, 32)
    melody_a = [(0, "G5", 1), (1, "E5", .5), (1.5, "G5", 1), (2.5, "A5", .5), (3, "G5", 1),
                (4, "A5", 1), (5, "C6", .5), (5.5, "A5", 1), (6.5, "F5", 1.5),
                (8, "G5", .5), (8.5, "B5", .5), (9, "D6", 1), (10, "B5", .5), (10.5, "G5", 1.5),
                (12, "E5", .5), (12.5, "G5", .5), (13, "C6", 2),
                (16, "C6", 1), (17, "B5", .5), (17.5, "A5", 1), (18.5, "E5", 1.5),
                (20, "F5", .5), (20.5, "A5", .5), (21, "D6", 1), (22, "C6", .5), (22.5, "A5", 1.5),
                (24, "B5", .5), (24.5, "A5", .5), (25, "G5", .5), (25.5, "F5", .5), (26, "D5", .5),
                (26.5, "F5", .5), (27, "B4", 1), (28, "C5", 1), (29, "E5", .5), (29.5, "C5", 2)]
    melody_b = [(0, "A5", 1.5), (1.5, "C6", 2.5), (4, "B5", 1.5), (5.5, "D6", 2.5), (8, "G5", .5),
                (8.5, "B5", .5), (9, "E6", 1), (10, "D6", .5), (10.5, "B5", 1.5), (12, "C6", 1.5),
                (13.5, "A5", 2.5), (16, "F5", .5), (16.5, "A5", .5), (17, "D6", 1), (18, "C6", 1),
                (19, "A5", 1), (20, "B5", .5), (20.5, "G5", .5), (21, "D6", 1), (22, "F6", 1),
                (23, "D6", 1), (24, "E6", 1.5), (25.5, "C6", 1), (26.5, "G5", 1.5), (28, "C6", 3)]
    melody_c = [(0, "A5", 3), (3, "C6", 1), (4, "B5", 3), (7, "G5", 1), (8, "A5", 2), (10, "F5", 1),
                (11, "A5", 1), (12, "G5", 3), (15, "E5", 1), (16, "F5", 1.5), (17.5, "A5", 1.5),
                (19, "D6", 1), (20, "C#6", 2), (22, "E6", 2), (24, "D6", 1.5), (25.5, "A5", 1.5),
                (27, "F5", 1), (28, "G5", 1), (29, "A5", 1), (30, "B5", 1), (31, "D6", 1)]
    for start, melody, voice in ((0, melody_a, "marimba"), (32, melody_b, "both"), (64, melody_a, "both"),
                                 (96, melody_c, "flute")):
        for at, note, length in melody:
            if voice != "flute":
                song.add(marimba(hz(note), length * song.beat), start + at, .36, -.15)
                song.add(marimba(hz(note) / 2, length * song.beat), start + at, .16, -.35)
            if voice != "marimba":
                song.add(flute(hz(note), length * song.beat * .92), start + at, .20, .15)
    # A running marimba under the flute.
    for bar, name in enumerate(c):
        notes = CHORDS[name][1]
        for i in range(8):
            song.add(marimba(hz(notes[(i * 2 + i // 3) % 3]) * (2 if i % 3 == 2 else 1), .3),
                     96 + bar * 4 + i / 2, .16, -.45)
    song.room()
    save(out, "Music/LagoonLoop", soft(song.sides / np.abs(song.sides).max() * 1.5, 1.2), .8, 5)


def big_drum(f, seconds=.9, hard=1.0):
    """A large drum with a deep skin and a wooden attack."""
    t = times(seconds)
    x = np.sin(2 * np.pi * sweep(f * 1.6, f, seconds, .25)) * np.exp(-5 * t)
    x += .4 * np.sin(2 * np.pi * sweep(f * 2.7, f * 2.3, seconds, .3)) * np.exp(-10 * t)
    x += noise(seconds, 200, 2600) * np.exp(-60 * t) * .5 * hard
    return fade(soft(x, 1.4), .001, .05)


def log_drum(f, seconds=.3):
    t = times(seconds)
    x = np.sin(2 * np.pi * f * t) * np.exp(-16 * t) + .5 * np.sin(2 * np.pi * 2.76 * f * t) * np.exp(-30 * t)
    return fade(x + noise(seconds, 1200, 6000) * np.exp(-120 * t) * .25, .001, .03)


def choir(f, seconds):
    """Low voices that sing 'oh'."""
    t = times(seconds)
    x = np.zeros(len(t))
    for detune, phase in ((.994, 0), (1.0, 1.3), (1.007, 2.1)):
        p = 2 * np.pi * np.cumsum(f * detune * (1 + .004 * np.sin(2 * np.pi * 5 * t + phase))) / RATE
        for k in range(1, 9):
            strength = np.exp(-((f * k - 480) / 260) ** 2) + .35 * np.exp(-((f * k - 850) / 200) ** 2) + .12 / k
            x += strength * np.sin(k * p + phase * k)
    return fade(x * .25, .09, .16)


TEMPLE_TEMPO = 120


def temple(out):
    """The music of the Drum Temple in D minor. Exactly 120 beats a minute, because the track moves with it."""
    song = Song(128, TEMPLE_TEMPO)
    roots = ["D2", "D2", "F2", "C2", "D2", "D2", "Bb1", "A1"]
    chords = [("D3", "A3"), ("D3", "A3"), ("F3", "C4"), ("C3", "G3"), ("D3", "A3"), ("D3", "F3"), ("Bb2", "F3"),
              ("A2", "E3")]
    for bar in range(32):
        at = bar * 4
        # The drums that throw karts: low on the first and third beat, high on the others.
        for beat in range(4):
            song.add(big_drum(58 if beat % 2 == 0 else 82), at + beat, .62 if beat % 2 == 0 else .46,
                     -.35 if beat % 2 == 0 else .35)
        for beat in (.75, 1.5, 2.75, 3.25, 3.5):
            if bar >= 4 or beat > 2:
                song.add(big_drum(118, .35, 1.4), at + beat, .20, .2)
        for i in range(16):
            strong = (i * 5 + bar % 2 * 3) % 8 in (0, 3, 6)
            song.add(shaker(.07, 1.0 if i % 4 == 2 else .5), at + i / 4, .11, .5)
            if strong:
                song.add(log_drum(hz(["D4", "F4", "A4", "C5"][(i + bar) % 4])), at + i / 4, .20, -.5 + .06 * i)
        root = hz(roots[bar % 8])
        for beat, k, length in ((0, 1, .9), (1.5, 1, .4), (2, 1, .4), (2.5, 2, .4), (3.5, 1.5, .4)):
            song.add(bass(root * k, length * song.beat + .1), at + beat, .40)
        if bar % 16 >= 8 or bar >= 24:
            for note in chords[bar % 8]:
                song.add(choir(hz(note), 3.6 * song.beat), at, .20, -.2)
                song.add(choir(hz(note) * 2, 3.6 * song.beat), at, .08, .3)
        if bar % 8 == 7:
            for i in range(8):
                song.add(big_drum(150 - 11 * i, .4, 1.3), at + 2 + i / 4, .22 + .02 * i, -.6 + .16 * i)
    call = [(0, "D5", 1), (1, "F5", .5), (1.5, "G5", .5), (2, "A5", 1.5), (3.5, "G5", .5), (4, "F5", 1), (5, "D5", 2),
            (8, "C5", .5), (8.5, "F5", .5), (9, "G5", 1), (10, "A5", .5), (10.5, "C6", 1.5), (12, "G5", 1.5),
            (13.5, "E5", .5), (14, "C5", 1.5),
            (16, "D5", 1), (17, "F5", .5), (17.5, "G5", .5), (18, "A5", 1.5), (19.5, "C6", .5), (20, "D6", 3),
            (24, "Bb5", 1), (25, "A5", .5), (25.5, "G5", .5), (26, "F5", 1.5), (28, "E5", 1), (29, "C#5", 1),
            (30, "A4", 1.5)]
    answer = [(0, "A5", .5), (.5, "A5", .5), (1, "C6", 1), (2, "A5", .5), (2.5, "G5", .5), (3, "F5", 1),
              (4, "A5", .5), (4.5, "A5", .5), (5, "D6", 1), (6, "C6", .5), (6.5, "A5", 1.5),
              (8, "C6", .5), (8.5, "C6", .5), (9, "F6", 1), (10, "E6", .5), (10.5, "C6", .5), (11, "A5", 1),
              (12, "G5", 1), (13, "E5", .5), (13.5, "G5", .5), (14, "C6", 2),
              (16, "D6", 1.5), (17.5, "C6", .5), (18, "A5", 2), (20, "F5", .5), (20.5, "G5", .5), (21, "A5", 1),
              (22, "D5", 2), (24, "F5", 1), (25, "Bb5", 1), (26, "D6", 2), (28, "C#6", 1), (29, "E6", 1), (30, "A5", 2)]
    for start, melody, voice in ((0, call, "flute"), (32, call, "both"), (64, answer, "marimba"), (96, answer, "both")):
        for at, note, length in melody:
            if voice != "marimba":
                song.add(flute(hz(note), length * song.beat * .95), start + at, .26, .1)
            if voice != "flute":
                song.add(marimba(hz(note), length * song.beat), start + at, .32, -.2)
                song.add(marimba(hz(note) / 2, length * song.beat), start + at, .2, .3)
    song.room(.22, 1.6)
    save(out, "Music/DrumTemple", soft(song.sides / np.abs(song.sides).max() * 1.6, 1.2), .8, 5)


def rhythm(out):
    """Sounds of the things that move with the beat."""
    low = big_drum(62, 1.1, .8)
    ring = marimba(hz("D5"), 1.0) * .35 + marimba(hz("A5"), 1.0) * .3
    good = low.copy()
    good[:len(ring)] += ring[:len(good)]
    save(out, "DrumHigh", good, .9)
    save(out, "DrumLow", big_drum(74, .5, 1.3), .7)
    t = times(.55)
    thud = big_drum(48, .55, 1.6) + noise(.55, 80, 700) * np.exp(-14 * t) * .5
    save(out, "Stomp", thud, .9)


def gong_sound(f=98.0, seconds=3.2):
    """A bronze disc: many partials without a simple ratio, the high ones rising after the hit."""
    t = times(seconds)
    source = np.random.default_rng(71)
    x = np.zeros(len(t))
    for k, a, decay, rise in ((1, 1, .9, 0), (1.48, .7, 1.1, .02), (2.06, .8, 1.3, .03), (2.74, .55, 1.7, .05),
                              (3.41, .5, 2.0, .08), (4.13, .38, 2.4, .10), (5.27, .32, 2.9, .14), (6.61, .24, 3.6, .16),
                              (8.2, .18, 4.4, .18), (10.4, .12, 5.6, .2)):
        shape = np.minimum(1, t / (rise + .002)) * np.exp(-decay * t)
        x += a * np.sin(2 * np.pi * f * k * t + source.uniform(0, 6.28)) * shape
        x += a * .5 * np.sin(2 * np.pi * f * k * 1.006 * t + source.uniform(0, 6.28)) * shape
    x += noise(seconds, 900, 7000, 72) * np.exp(-9 * t) * np.minimum(1, t / .03) * .5
    return fade(soft(x * .5, 1.3), .001, .4)


def harp(f, seconds):
    """A softer pluck that rings longer."""
    t = times(max(seconds, 1.1))
    x = sum(np.sin(2 * np.pi * f * k * t) * np.exp(-(1.6 + 1.1 * k) * t) / k ** 1.5 for k in range(1, 7))
    return fade(x * .7, .002, .08)


def switchyard(out):
    """The music of the Canopy Switchyard: a morning in the tree tops in G, 116 beats a minute."""
    song = Song(128, 116)
    first = [("G2", ["G3", "B3", "D4", "A4"]), ("E2", ["E3", "B3", "D4", "G4"]), ("C2", ["G3", "C4", "E4", "B4"]),
             ("D2", ["F#3", "A3", "D4", "E4"])]
    second = [("E2", ["G3", "B3", "E4", "F#4"]), ("C2", ["E3", "G3", "C4", "D4"]), ("G2", ["D3", "G3", "B3", "A4"]),
              ("A2", ["E3", "A3", "C#4", "G4"]), ("C2", ["G3", "C4", "E4", "A4"]), ("D2", ["A3", "D4", "F#4", "C5"]),
              ("B1", ["F#3", "B3", "D4", "A4"]), ("E2", ["G#3", "B3", "D4", "E4"])]
    order = first * 2 + second + first * 2 + second
    for bar, (root, notes) in enumerate(order):
        at = bar * 4
        quiet = bar < 4
        # The harp climbs and falls through the chord in threes against the four beats.
        for i in range(16):
            step = (i * 3 + bar) % 8
            note = notes[step if step < 4 else 7 - step]
            song.add(harp(hz(note) * (2 if i % 6 == 5 else 1), .9), at + i / 4, .15 + .05 * (i % 3 == 0), -.5 + .06 * i)
        for beat, k, length in ((0, 1, 1.4), (1.5, 1.5, .5), (2.5, 2, .9), (3.5, 1, .4)):
            song.add(bass(hz(root) * k, length * song.beat + .1), at + beat, .38)
        if not quiet:
            for beat in (0, 2.5) if bar % 2 else (0, 1.5, 2):
                song.add(kick(), at + beat, .5)
            for i in range(8):
                song.add(shaker(.07, 1.0 if i % 2 else .5), at + i / 2, .15, .4)
            for i, beat in enumerate((.75, 1, 1.75, 2.25, 3, 3.25, 3.75)):
                song.add(log_drum(hz(notes[i % 4]) * 2), at + beat, .13, .55 - .15 * i)
            for beat in (1, 3):
                song.add(conga(300, slap=.6), at + beat, .24, -.25)
        if bar % 8 == 0:
            song.add(gong_sound(98, 4.5), at, .20, .1)
        if 8 <= bar < 16 or bar >= 24:
            for note in notes[:3]:
                song.add(choir(hz(note), 3.7 * song.beat), at, .10, .25)
    tune = [(0, "D5", 1.5), (1.5, "E5", .5), (2, "G5", 2), (4, "B5", 1), (5, "A5", .5), (5.5, "G5", 1), (6.5, "E5", 1.5),
            (8, "G5", 1), (9, "E5", .5), (9.5, "D5", 1), (10.5, "E5", 1.5), (12, "A5", 1.5), (13.5, "F#5", .5), (14, "D5", 2),
            (16, "D5", .5), (16.5, "G5", .5), (17, "B5", 1), (18, "D6", 1.5), (19.5, "B5", .5), (20, "E6", 1.5),
            (21.5, "D6", .5), (22, "B5", 2), (24, "C6", 1), (25, "B5", .5), (25.5, "G5", 1), (26.5, "E5", 1),
            (27.5, "G5", .5), (28, "A5", 1), (29, "B5", .5), (29.5, "A5", 2)]
    middle = [(0, "E6", 2), (2, "D6", 1), (3, "B5", 1), (4, "C6", 1.5), (5.5, "B5", .5), (6, "G5", 2), (8, "D6", 2),
              (10, "B5", 1), (11, "D6", 1), (12, "C#6", 1.5), (13.5, "B5", .5), (14, "A5", 2), (16, "C6", 1), (17, "E6", 1),
              (18, "G6", 1.5), (19.5, "E6", .5), (20, "F#6", 1.5), (21.5, "D6", .5), (22, "A5", 2), (24, "B5", 1.5),
              (25.5, "D6", .5), (26, "F#6", 2), (28, "E6", 1.5), (29.5, "D6", .5), (30, "B5", 2)]
    for start, melody, voice in ((0, tune, "flute"), (32, middle, "flute"), (64, tune, "both"), (96, middle, "both")):
        for at, note, length in melody:
            song.add(flute(hz(note), length * song.beat * .95), start + at, .24, .12)
            if voice == "both":
                song.add(marimba(hz(note), length * song.beat), start + at, .22, -.3)
                song.add(marimba(hz(note) / 2, length * song.beat), start + at, .14, -.1)
    song.room(.26, 1.8)
    save(out, "Music/CanopySwitchyard", soft(song.sides / np.abs(song.sides).max() * 1.5, 1.15), .8, 5)


def bridges(out):
    """A gong, and a bridge that rises or sinks."""
    save(out, "Gong", gong_sound(), .9)
    t = times(1.1)
    creak = np.sign(np.sin(2 * np.pi * np.cumsum(30 + 25 * np.sin(np.pi * t / 1.1)) / RATE)) * noise(1.1, 200, 1500, 73)
    rumble = noise(1.1, 50, 320, 74) * 1.4
    save(out, "Bridge", fade((creak * .5 + rumble) * np.sin(np.pi * t / 1.1) ** .6, .02, .15), .7)


def calliope(f, seconds):
    """A steam organ: a breathy pipe with a slow shake."""
    t = times(seconds + .06)
    shake = 1 + .006 * np.sin(2 * np.pi * 6.1 * t)
    phase = 2 * np.pi * np.cumsum(f * shake) / RATE
    x = np.sin(phase) + .42 * np.sin(2 * phase) + .20 * np.sin(3 * phase) + .10 * np.sin(5 * phase)
    x += noise(len(t) / RATE, 2000, 9000, 81)[:len(t)] * (.05 + .35 * np.exp(-60 * t))
    return fade(x * (.9 + .1 * np.sin(2 * np.pi * 6.1 * t)) * .5, .018, .05)


def accordion(f, seconds):
    """Two reeds that are slightly out of tune with each other."""
    t = times(seconds)
    x = sum(np.sin(2 * np.pi * f * k * d * t) / k ** .8 for k in range(1, 9) for d in (1, 1.007))
    return fade(x * .16, .02, .06)


def carnival(out):
    """The music of the Clockwork Carnival: a waltz in D minor for a steam organ, 184 beats a minute."""
    song = Song(192, 184)
    chords = {"Dm": ("D2", "A2", ["F4", "A4", "D5"]), "Gm": ("G2", "D2", ["G4", "Bb4", "D5"]),
              "A7": ("A2", "E2", ["G4", "A4", "C#5"]), "Bb": ("Bb2", "F2", ["F4", "Bb4", "D5"]),
              "F": ("F2", "C3", ["F4", "A4", "C5"]), "C7": ("C3", "G2", ["E4", "G4", "Bb4"]),
              "Eb": ("Eb2", "Bb2", ["G4", "Bb4", "Eb5"])}
    first = ["Dm", "Dm", "Gm", "Dm", "Bb", "Gm", "A7", "A7", "Dm", "Dm", "Gm", "Dm", "Eb", "A7", "Dm", "Dm"]
    second = ["F", "F", "C7", "C7", "C7", "C7", "F", "F", "Bb", "Bb", "F", "Dm", "Gm", "A7", "Dm", "A7"]
    for bar, chord in enumerate(first + second + first + second):
        root, fifth, notes = chords[chord]
        at = bar * 3
        song.add(bass(hz(root if bar % 2 == 0 else fifth), .8 * song.beat), at, .55)
        song.add(big_drum(62, .4), at, .20)
        for beat in (1, 2):
            for i, note in enumerate(notes):
                song.add(accordion(hz(note), .42 * song.beat), at + beat, .13, -.35 + .1 * i)
            song.add(shaker(.06, .9), at + beat, .16, .3)
        # The clockwork ticks along, and rings at the end of each line.
        for i in range(6):
            song.add(log_drum(1180 if i % 2 else 1560, .06), at + i / 2, .09, .5 if i % 2 else -.5)
        if bar % 8 == 7:
            for i, note in enumerate(notes + [notes[0], notes[1], notes[2]]):
                song.add(bell(hz(note) * (4 if i > 2 else 2), .8), at + i / 2, .10, -.5 + .2 * i)
        if bar >= 32:
            for i in range(6):
                note = notes[(i * 2 + bar) % 3]
                song.add(bell(hz(note) * 2, .5), at + i / 2, .055, .45)
    tune = [(0, "D5", 1), (1, "F5", 1), (2, "A5", 1), (3, "D6", 2), (5, "C#6", 1), (6, "D6", 1), (7, "Bb5", 1), (8, "G5", 1),
            (9, "A5", 3), (12, "Bb5", 1), (13, "D6", 1), (14, "Bb5", 1), (15, "G5", 1), (16, "Bb5", 1), (17, "G5", 1),
            (18, "E5", 1), (19, "F5", 1), (20, "G5", 1), (21, "A5", 3), (24, "D5", 1), (25, "F5", 1), (26, "A5", 1),
            (27, "F6", 2), (29, "E6", 1), (30, "D6", 1), (31, "C6", 1), (32, "Bb5", 1), (33, "A5", 2), (35, "F5", 1),
            (36, "G5", 1), (37, "Bb5", 1), (38, "Eb6", 1), (39, "C#6", 1), (40, "A5", 1), (41, "E5", 1), (42, "D5", 2),
            (44, "A4", 1), (45, "D5", 2)]
    middle = [(0, "C6", 1.5), (1.5, "A5", .5), (2, "C6", 1), (3, "F6", 2), (5, "C6", 1), (6, "Bb5", 1.5), (7.5, "G5", .5),
              (8, "Bb5", 1), (9, "E6", 3), (12, "Bb5", 1.5), (13.5, "G5", .5), (14, "Bb5", 1), (15, "D6", 1), (16, "C6", 1),
              (17, "Bb5", 1), (18, "A5", 1), (19, "Bb5", 1), (20, "B5", 1), (21, "C6", 3), (24, "D6", 1.5), (25.5, "Bb5", .5),
              (26, "D6", 1), (27, "F6", 2), (29, "D6", 1), (30, "C6", 1), (31, "A5", 1), (32, "F5", 1), (33, "D6", 3),
              (36, "Bb5", 1), (37, "A5", 1), (38, "G5", 1), (39, "A5", 1), (40, "C#6", 1), (41, "E6", 1), (42, "D6", 3),
              (45, "C#6", 1), (46, "B5", 1), (47, "A5", 1)]
    for start, melody, doubled in ((0, tune, 0), (48, middle, 0), (96, tune, 1), (144, middle, 1)):
        for at, note, length in melody:
            seconds = length * song.beat * .86
            song.add(calliope(hz(note), seconds), start + at, .26, .08)
            song.add(calliope(hz(note) / 2, seconds), start + at, .09, -.15)
            if doubled:
                song.add(bell(hz(note) * 2, max(.5, seconds)), start + at, .10, .3)
    song.room(.24, 1.6)
    save(out, "Music/ClockworkCarnival", soft(song.sides / np.abs(song.sides).max() * 1.5, 1.15), .8, 5)


def clockwork(out):
    """A loop of turning gears, a crank that turns the ground around, and the bell of a pendulum."""
    seconds = 1.6
    x = noise(seconds + .2, 40, 260, 82) * .7
    ratchet = np.zeros(len(x))
    for i in range(int(seconds * 10)):
        hit = log_drum(310 if i % 2 else 390, .09) * .5
        start = int(i / 10 * RATE)
        ratchet[start:start + len(hit)] += hit[:len(ratchet) - start]
    save(out, "Gears", looped(x + ratchet, .2), .6)
    t = times(1.5)
    x = noise(1.5, 60, 400, 83) * np.sin(np.pi * t / 1.5) * .8
    for i in range(18):
        start = int((i / 18) ** 1.35 * 1.25 * RATE)
        hit = log_drum(260 + 26 * i, .10)
        x[start:start + len(hit)] += hit[:len(x) - start] * .8
    ring = bell(880, 1.0) * .5
    x = np.concatenate([x, np.zeros(int(.6 * RATE))])
    start = int(1.3 * RATE)
    x[start:start + len(ring)] += ring[:len(x) - start]
    save(out, "Crank", fade(x, .01, .2), .85)
    save(out, "Clang", fade(bell(196, 1.3, ((1, 1, 1), (2.4, .7, 1.3), (3.9, .5, 1.9), (6.1, .3, 3)), 4), .001, .2), .85)


def celesta(f, seconds):
    """Small steel plates with a soft hammer."""
    t = times(max(seconds, .9))
    x = np.sin(2 * np.pi * f * t) * np.exp(-3.4 * t) + .30 * np.sin(2 * np.pi * 4.02 * f * t) * np.exp(-11 * t)
    x += .12 * np.sin(2 * np.pi * 2 * f * t) * np.exp(-5 * t)
    return fade(x, .002, .12)


def sleigh(seconds=.16, strength=1.0):
    """A handful of small bells that are shaken once."""
    t = times(seconds)
    x = sum(np.sin(2 * np.pi * f * t + k) for k, f in enumerate((4310, 5230, 5890, 6710, 7430, 8650)))
    return fade((x * .10 + noise(seconds, 5000, 12000, 90) * .18) * np.exp(-19 * t) * strength, .003, .03)


def strings(f, seconds):
    """A few bows that play together, slightly out of tune."""
    t = times(seconds + .15)
    x = np.zeros(len(t))
    for i, detune in enumerate((.996, 1, 1.0045)):
        p = f * detune * t + .002 * np.sin(2 * np.pi * 5.1 * t + i)
        x += sum(np.sin(2 * np.pi * k * p) / k ** 1.5 for k in range(1, 7))
    return fade(x * .2, .06, .14)


def frost(out):
    """The music of the Frostcap Run: a sleigh ride in G for celesta, strings and bells, 32 bars in swung quavers."""
    song = Song(128, 164)
    chords = {"G": ("G2", ["D4", "G4", "B4"]), "C": ("C3", ["E4", "G4", "C5"]), "D7": ("D2", ["F#4", "A4", "C5"]),
              "Em": ("E2", ["E4", "G4", "B4"]), "Am": ("A2", ["E4", "A4", "C5"]), "B7": ("B2", ["D#4", "F#4", "A4"]),
              "Cm": ("C3", ["Eb4", "G4", "C5"]), "Eb": ("Eb2", ["Eb4", "G4", "Bb4"]), "F": ("F2", ["F4", "A4", "C5"])}
    a = ["G", "Em", "C", "D7", "G", "B7", "Em", "D7"]
    a2 = ["G", "Em", "C", "Cm", "G", "D7", "G", "G"]
    b = ["Eb", "Eb", "F", "F", "G", "Em", "Am", "D7"]
    c = ["C", "Cm", "G", "Em", "Am", "D7", "B7", "D7"]
    swing = lambda beat: math.floor(beat) + (2 / 3 if beat % 1 == .5 else beat % 1)
    for bar, name in enumerate(a + a2 + b + c):
        root, notes = chords[name]
        at = bar * 4
        f = hz(root)
        for beat, k in ((0, 1), (1, 1.5), (2, 2), (3, 1.5)):
            song.add(bass(f * k, .5 * song.beat), at + beat, .36)
        for beat in (.5, 1.5, 2.5, 3.5):
            for k, note in enumerate(notes):
                song.add(pluck(hz(note), .26), at + swing(beat) + .01 * k, .17, .4)
        for beat in range(4):
            song.add(sleigh(strength=1.0 if beat % 2 else .7), at + beat, .34, -.35)
            song.add(sleigh(.1, .5), at + swing(beat + .5), .26, .35)
        song.add(kick(), at, .42)
        song.add(kick(), at + 2, .36)
        for beat in (1, 3):
            song.add(log_drum(720, .09), at + beat, .16, .2)
        if bar >= 16:
            for k, note in enumerate(notes):
                song.add(strings(hz(note), 3.8 * song.beat), at, .055, -.5 + .5 * k)
        if bar % 8 == 7:
            for i, note in enumerate(notes + notes):
                song.add(bell(hz(note) * (4 if i > 2 else 2), 1.0), at + 1 + i / 2, .07, -.5 + .2 * i)
    tune = [(0, "D5", .5), (.5, "G5", .5), (1, "B5", 1), (2, "A5", .5), (2.5, "G5", .5), (3, "B5", 1), (4, "E5", .5),
            (4.5, "G5", .5), (5, "B5", 1), (6, "D6", 1.5), (7.5, "B5", .5), (8, "C6", 1), (9, "E6", .5), (9.5, "C6", .5),
            (10, "A5", 1), (11, "G5", 1), (12, "F#5", .5), (12.5, "A5", .5), (13, "D6", 2.5), (16, "D5", .5), (16.5, "G5", .5),
            (17, "B5", 1), (18, "D6", 1), (19, "G6", 1), (20, "F#6", 1), (21, "D#6", .5), (21.5, "B5", .5), (22, "F#5", 1),
            (23, "A5", 1), (24, "G5", .5), (24.5, "B5", .5), (25, "E6", 1), (26, "D6", .5), (26.5, "B5", .5), (27, "G5", 1),
            (28, "A5", 1), (29, "F#5", .5), (29.5, "A5", .5), (30, "D6", 1), (31, "C6", 1)]
    end = [n for n in tune if n[0] < 12] + [(12, "Eb6", 1), (13, "C6", .5), (13.5, "G5", .5), (14, "Eb5", 1), (15, "G5", 1),
            (16, "D6", 1), (17, "B5", .5), (17.5, "G5", .5), (18, "B5", 1), (19, "D6", 1), (20, "C6", .5), (20.5, "A5", .5),
            (21, "F#5", 1), (22, "A5", 1), (23, "F#5", 1), (24, "G5", 1.5), (25.5, "D5", .5), (26, "G5", 2), (29, "G6", 1)]
    middle = [(0, "Bb5", 2), (2, "G5", 1), (3, "Bb5", 1), (4, "Eb6", 3), (7, "D6", 1), (8, "C6", 2), (10, "A5", 1), (11, "C6", 1),
              (12, "F6", 3), (15, "Eb6", 1), (16, "D6", 2), (18, "B5", 1), (19, "G5", 1), (20, "B5", 2), (22, "E6", 2),
              (24, "C6", 1.5), (25.5, "A5", .5), (26, "E5", 1), (27, "A5", 1), (28, "F#5", 1), (29, "A5", 1), (30, "C6", 1),
              (31, "D6", 1)]
    last = [(0, "E6", 1.5), (1.5, "C6", .5), (2, "G5", 1), (3, "C6", 1), (4, "Eb6", 1.5), (5.5, "C6", .5), (6, "G5", 1), (7, "C6", 1),
            (8, "D6", 1.5), (9.5, "B5", .5), (10, "G5", 1), (11, "B5", 1), (12, "E6", 2), (14, "B5", 2), (16, "C6", 1), (17, "E6", 1),
            (18, "A6", 1), (19, "G6", 1), (20, "F#6", 1), (21, "D6", 1), (22, "A5", 1), (23, "C6", 1), (24, "B5", 1),
            (25, "D#6", 1), (26, "F#6", 1), (27, "A6", 1), (28, "F#6", 1.5), (29.5, "D6", .5), (30, "C6", 1), (31, "A5", 1)]
    for start, melody, voice in ((0, tune, 0), (32, end, 0), (64, middle, 1), (96, last, 2)):
        for at, note, length in melody:
            at = start + swing(at)
            seconds = length * song.beat * .92
            if voice != 1:
                song.add(celesta(hz(note), seconds), at, .30, -.1)
                song.add(celesta(hz(note) * 2, seconds), at, .09, .25)
            if voice:
                song.add(flute(hz(note), seconds), at, .19, .15)
                song.add(strings(hz(note) / 2, seconds), at, .10, -.2)
    # Snow that glitters: broken chords high above the slow middle part.
    for bar, name in enumerate(b):
        notes = chords[name][1]
        for i in range(8):
            song.add(celesta(hz(notes[(i * 2 + bar) % 3]) * 4, .5), 64 + bar * 4 + swing(i / 2), .055, .55 if i % 2 else -.55)
    song.room(.22, 1.5)
    save(out, "Music/FrostcapRun", soft(song.sides / np.abs(song.sides).max() * 1.5, 1.15), .8, 5)


def brass(f, seconds):
    """Low horns that swell."""
    t = times(seconds)
    swell = np.minimum(1, t / .09)
    x = sum(np.sin(2 * np.pi * k * f * t + .3 * k) / k ** 1.1 * np.clip(swell * 9 - k * .7, 0, 1) for k in range(1, 9))
    return fade(x * .3, .02, .12)


def caldera(out):
    """The music of the Ember Caldera in D minor with a sharp seventh. Exactly 138 beats a minute, because the geysers follow it."""
    song = Song(128, 138)
    a = [("D2", ["D4", "F4", "A4"]), ("D2", ["D4", "F4", "A4"]), ("Bb1", ["D4", "F4", "Bb4"]), ("A1", ["C#4", "E4", "A4"]),
         ("D2", ["D4", "F4", "A4"]), ("G2", ["D4", "G4", "Bb4"]), ("Eb2", ["Eb4", "G4", "Bb4"]), ("A1", ["C#4", "E4", "G4"])]
    b = [("F2", ["C4", "F4", "A4"]), ("C2", ["C4", "E4", "G4"]), ("G2", ["D4", "G4", "Bb4"]), ("D2", ["D4", "F4", "A4"]),
         ("Bb1", ["D4", "F4", "Bb4"]), ("F2", ["C4", "F4", "A4"]), ("Eb2", ["Eb4", "G4", "Bb4"]), ("A1", ["C#4", "E4", "G4"])]
    for bar in range(32):
        at = bar * 4
        root, notes = (b if bar // 8 == 2 else a)[bar % 8]
        f = hz(root)
        slow = bar // 8 == 2
        # Drums that gallop.
        for beat, level, tone in ((0, .62, 52), (.75, .24, 90), (1, .40, 74), (1.5, .22, 90), (2, .55, 56), (2.75, .26, 90), (3, .42, 74), (3.5, .28, 110)):
            if not slow or beat in (0, 2, 3):
                song.add(big_drum(tone, .7, 1.2), at + beat, level, -.25 if tone < 60 else .3)
        for i in range(16):
            song.add(shaker(.06, 1.0 if i % 4 == 2 else .45), at + i / 4, .10, .45)
        for beat in (1, 3):
            song.add(log_drum(410, .14), at + beat, .24, -.4)
        for i in range(8):
            k = (1, 1, 2, 1, 1.5, 1, 2, 1)[i]
            song.add(bass(f * k * (2 if f < 60 else 1), .42 * song.beat), at + i / 2, .34)
        for beat in (.5, 1.5, 2.5, 3.25):
            for k, note in enumerate(notes):
                song.add(pluck(hz(note), .22), at + beat + .01 * k, .15, .35)
        for k, note in enumerate(notes):
            song.add((strings if slow else brass)(hz(note) * (1 if slow else .5), 3.7 * song.beat), at, .10 if slow else .085, -.5 + .5 * k)
        if bar % 8 == 7:
            for i in range(8):
                song.add(big_drum(130 - 9 * i, .5, 1.4), at + 2 + i / 4, .24 + .02 * i, -.6 + .17 * i)
    tune = [(0, "D5", .5), (.5, "D5", .5), (1, "F5", .5), (1.5, "E5", .5), (2, "D5", .5), (2.5, "A5", 1.5), (4, "G#5", .5), (4.5, "A5", 1),
            (5.5, "F5", .5), (6, "E5", .5), (6.5, "D5", 1.5), (8, "D5", .5), (8.5, "F5", .5), (9, "Bb5", 1), (10, "A5", .5), (10.5, "G5", .5),
            (11, "F5", 1), (12, "E5", .5), (12.5, "C#5", .5), (13, "E5", .5), (13.5, "G5", .5), (14, "A5", 2),
            (16, "D5", .5), (16.5, "D5", .5), (17, "F5", .5), (17.5, "E5", .5), (18, "D5", .5), (18.5, "D6", 1.5), (20, "Bb5", .5),
            (20.5, "A5", .5), (21, "G5", 1), (22, "A5", .5), (22.5, "Bb5", 1.5), (24, "G5", .5), (24.5, "Bb5", .5), (25, "Eb6", 1),
            (26, "D6", .5), (26.5, "Bb5", 1.5), (28, "A5", 1), (29, "C#6", .5), (29.5, "A5", .5), (30, "D6", 1.5)]
    high = [(0, "C6", 3), (3, "A5", 1), (4, "G5", 2.5), (6.5, "E5", .5), (7, "G5", 1), (8, "Bb5", 3), (11, "G5", 1), (12, "A5", 3.5),
            (16, "D6", 2), (18, "Bb5", 1), (19, "D6", 1), (20, "C6", 2), (22, "A5", 1), (23, "F5", 1), (24, "G5", 1.5), (25.5, "Bb5", .5),
            (26, "Eb6", 2), (28, "D6", 1), (29, "C#6", 1), (30, "E6", 2)]
    for start, melody, voice in ((0, tune, 0), (32, tune, 1), (64, high, 2), (96, tune, 3)):
        for at, note, length in melody:
            seconds = length * song.beat * .95
            if voice in (0, 1, 3):
                song.add(marimba(hz(note), seconds), start + at, .34, -.15)
                song.add(marimba(hz(note) * .5, seconds), start + at, .18, .25)
            if voice in (1, 3):
                song.add(brass(hz(note) * .5, seconds), start + at, .17, .2)
            if voice in (2, 3):
                song.add(flute(hz(note), seconds), start + at, .24, .1)
            if voice == 2:
                song.add(strings(hz(note), seconds), start + at, .10, -.3)
    song.room(.24, 1.7)
    save(out, "Music/EmberCaldera", soft(song.sides / np.abs(song.sides).max() * 1.6, 1.2), .8, 5)


def temple_bell(f, seconds):
    """A large bronze bell, whose two halves beat against each other."""
    t = times(seconds)
    x = bell(f, seconds, ((.5, .8, .5), (1, 1, .8), (1.004, .7, .8), (1.19, .5, 1.2), (1.51, .35, 1.6), (2.0, .4, 1.8), (2.74, .2, 3), (4.1, .1, 5)), 1.6)
    return fade(x + noise(seconds, 800, 5000, 340) * np.exp(-90 * t) * .25, .002, .3)


def monastery(out):
    """
    The music of the Cloud Monastery in D and B minor without half steps. Exactly 100 beats a minute, because the wind
    turns every 16 of them: the parts with the east wind are open and bright, those with the west wind low and restless.
    """
    song = Song(128, 100)
    east = [("D2", ["D4", "A4", "E5"]), ("G2", ["D4", "G4", "B4"]), ("A2", ["E4", "A4", "B4"]), ("D2", ["D4", "A4", "D5"])]
    west = [("B1", ["B3", "F#4", "D5"]), ("G2", ["B3", "D4", "G4"]), ("E2", ["B3", "E4", "G4"]), ("F#2", ["C#4", "F#4", "A4"])]
    for bar in range(32):
        at = bar * 4
        part = bar // 4
        is_east = part % 2 == 0
        root, notes = (east if is_east else west)[bar % 4]
        f = hz(root)
        full = part in (2, 3, 6, 7)
        drums = ((0, .55, 58), (1.5, .24, 88), (2.5, .34, 66), (3, .22, 98)) if is_east else (
            (0, .60, 52), (.75, .24, 80), (1.5, .36, 62), (2, .28, 88), (2.75, .24, 80), (3.25, .34, 70))
        for beat, level, tone in drums:
            song.add(big_drum(tone, .8, 1.0), at + beat, level, -.2 if tone < 70 else .3)
        for i in range(8):
            song.add(shaker(.07, .9 if i % 2 else .4), at + i / 2, .12, .45)
            if full:
                song.add(log_drum((520, 410, 470, 410)[i % 4], .10), at + i / 2 + .25, .11, -.45)
        for beat, k in ((0, 1), (1.5, 1), (2.5, 1.5), (3.5, 2)):
            song.add(bass(f * k * (2 if f < 60 else 1), .9 * song.beat), at + beat, .36)
        # A zither that runs up with the east wind and down with the west wind.
        scale = [notes[0], notes[1], notes[2]]
        run = [hz(n) * k for k in (1, 2) for n in scale]
        run = run if is_east else run[::-1]
        for i in range(8):
            song.add(pluck(run[(i if i < 6 else 10 - i)], .8), at + i / 2, .17 if i % 2 else .22, .5 - .14 * i)
        for k, note in enumerate(notes):
            song.add(strings(hz(note) * (1 if full else .5), 3.9 * song.beat), at, .085, -.5 + .5 * k)
        if bar % 4 == 3:
            # The bells, before the wind turns.
            for beat in range(4):
                song.add(temple_bell((220, 293.66)[beat % 2], 2.6), at + beat, .20 + .04 * beat, -.35 if beat % 2 else .35)
    bright = [(0, "A5", 1.5), (1.5, "B5", .5), (2, "D6", 2), (4, "B5", 1), (5, "A5", .5), (5.5, "G5", 1.5), (7, "A5", 1),
              (8, "E5", 1.5), (9.5, "A5", .5), (10, "B5", 1), (11, "E6", 1), (12, "D6", 3)]
    bright2 = [(0, "D6", 1), (1, "E6", .5), (1.5, "D6", 1.5), (3, "A5", 1), (4, "B5", 1.5), (5.5, "D6", .5), (6, "G5", 2),
               (8, "A5", 1), (9, "B5", .5), (9.5, "A5", .5), (10, "E5", 2), (12, "F#5", 1), (13, "A5", .5), (13.5, "D5", 2)]
    dark = [(0, "F#5", .75), (.75, "F#5", .75), (1.5, "E5", .5), (2, "D5", 1), (3, "B4", 1), (4, "D5", .75), (4.75, "E5", .75), (5.5, "G5", 1),
            (6.5, "F#5", 1), (8, "E5", .75), (8.75, "G5", .75), (9.5, "B5", 1.5), (11, "A5", .5), (11.5, "G5", .5), (12, "F#5", 1.5), (13.5, "C#5", 2)]
    dark2 = [(0, "B5", 1.5), (1.5, "A5", .5), (2, "F#5", 1.5), (4, "G5", .75), (4.75, "B5", .75), (5.5, "D6", 2), (8, "B5", .75), (8.75, "G5", .75),
             (9.5, "E5", 1.5), (11, "G5", 1), (12, "A5", .75), (12.75, "F#5", .75), (13.5, "E5", .5), (14, "C#5", 2)]
    for part, melody in enumerate((bright, dark, bright2, dark2, bright, dark, bright2, dark2)):
        for at, note, length in melody:
            seconds = length * song.beat * .98
            start = part * 16 + at
            if part not in (1, 4):
                song.add(flute(hz(note), seconds), start, .27, .1)
            if part in (1, 3, 4, 7):
                song.add(pluck(hz(note), max(.5, seconds)), start, .30, -.2)
                song.add(pluck(hz(note) * .5, max(.5, seconds)), start + .02, .20, .2)
            if part in (4, 6, 7):
                song.add(celesta(hz(note) * (2 if part == 4 else 1), max(.6, seconds)), start, .13, .35)
            if part in (6, 7):
                song.add(strings(hz(note) * .5, seconds), start, .11, -.3)
    song.room(.32, 2.4)
    save(out, "Music/CloudMonastery", soft(song.sides / np.abs(song.sides).max() * 1.5, 1.15), .8, 5)


def wind(out):
    """The bells that ring before the wind turns, the wind on a ridge, and a paper lantern that is caught."""
    x = np.zeros(int(5.2 * RATE))
    for i, f in enumerate((220, 293.66, 220, 293.66)):
        # One in every beat of the music.
        start = int(i * .6 * RATE)
        part = temple_bell(f, 3.2)
        x[start:start + len(part)] += part[:len(x) - start] * (.8 + .07 * i)
    save(out, "WindBells", fade(soft(x, 1.2), .001, .5), .8)
    seconds = 5.0
    t = times(seconds + .4)
    gust = .62 + .38 * np.sin(2 * np.pi * 2 / seconds * t + 1) * np.sin(2 * np.pi * 3 / seconds * t)
    x = noise(seconds + .4, 180, 950, 351) * gust * 1.3 + noise(seconds + .4, 900, 3600, 352) * gust ** 3 * .5 + noise(seconds + .4, 60, 220, 353) * .6
    save(out, "WindLoop", looped(x, .4), .6)
    t = times(1.0)
    x = noise(1.0, 600, 5000, 354) * np.exp(-22 * t) * .5
    for i, f in enumerate((587.33, 880, 1174.66)):
        start = int(.07 * i * RATE)
        x[start:] += celesta(f, 1.0)[:len(x) - start] * .5
    save(out, "LanternTaken", fade(x, .002, .3), .7)


def lava(out):
    """Wheels on lava, a geyser, a rock from the volcano, and lava that rises."""
    t = times(.7)
    hiss = noise(.7, 2200, 12000, 301) * np.exp(-6.5 * t) * .9
    bloop = np.sin(2 * np.pi * np.cumsum(110 + 260 * np.minimum(1, t / .12)) / RATE) * np.exp(-15 * t)
    save(out, "LavaHop", fade(soft(hiss + bloop * 1.2, 1.3), .001, .1), .7)
    t = times(1.7)
    rush = noise(1.7, 250, 5200, 302) * np.minimum(1, t / .05) * np.exp(-2.1 * t) * 1.5
    rush += np.sin(2 * np.pi * sweep(60, 210, 1.7, .5)) * np.exp(-3.5 * t) * .8 + noise(1.7, 40, 200, 303) * np.exp(-3 * t) * 1.2
    save(out, "Geyser", fade(soft(rush, 1.4), .002, .4), .85)
    t = times(1.1)
    boom = np.sin(2 * np.pi * sweep(120, 34, 1.1, .5)) * np.exp(-4.5 * t) * 1.8 + noise(1.1, 60, 1800, 304) * np.exp(-8 * t) * 1.3
    for i in range(16):
        start = int(np.random.default_rng(310 + i).uniform(.05, .7) * RATE)
        piece = noise(.05, 700, 5000, 330 + i) * np.exp(-90 * times(.05)) * .6
        boom[start:start + len(piece)] += piece[:len(boom) - start]
    save(out, "BombLands", fade(soft(boom, 1.6), .001, .2), .9)
    t = times(4.2)
    shape = np.sin(np.pi * np.minimum(1, t / 4.2)) ** .7
    low = noise(4.2, 28, 160, 305) * 2.2 + noise(4.2, 300, 1500, 306) * .25 * (.6 + .4 * np.sin(2 * np.pi * 7 * t))
    low += np.sin(2 * np.pi * sweep(44, 66, 4.2)) * .8
    save(out, "LavaRises", fade(soft(low * shape, 1.5), .2, .8), .85)


def snow(out):
    """Tyres in fresh snow, a ball of snow that breaks, one that is pushed, and one that rolls."""
    seconds = 1.6
    x = noise(seconds + .2, 300, 3800, 91) * .35
    source = np.random.default_rng(92)
    for i in range(150):
        start = int(source.uniform(0, seconds) * RATE)
        crunch = noise(.03, 900, 5200, 200 + i) * np.exp(-110 * times(.03)) * source.uniform(.4, 1.1)
        x[start:start + len(crunch)] += crunch[:len(x) - start]
    save(out, "Snow", looped(x, .2), .5)
    t = times(.8)
    x = noise(.8, 80, 900, 93) * np.exp(-9 * t) * 1.3 + noise(.8, 900, 7000, 94) * np.exp(-6 * t) * .6
    for i in range(24):
        start = int(source.uniform(.03, .5) * RATE)
        piece = noise(.05, 300, 2600, 400 + i) * np.exp(-70 * times(.05)) * source.uniform(.3, .9)
        x[start:start + len(piece)] += piece[:len(x) - start]
    save(out, "SnowBurst", fade(soft(x, 1.4), .001, .2), .85)
    t = times(.35)
    x = noise(.35, 150, 1500, 95) * np.exp(-17 * t) + .6 * np.sin(2 * np.pi * sweep(170, 80, .35, .4)) * np.exp(-14 * t)
    save(out, "SnowPush", fade(x, .001, .08), .7)


def items(out):
    """The parcel, the gum and the echo."""
    def at(parts, seconds):
        x = np.zeros(int(seconds * RATE))
        for start, part in parts:
            i = int(start * RATE)
            part = part[:len(x) - i]
            x[i:i + len(part)] += part
        return x

    save(out, "ParcelTick", fade(bell(2300, .07, ((1, 1, 1), (1.62, .6, 1.4)), 70), .001, .01), .5)
    t = times(.9)
    ring = bell(1480, .35, ((1, 1, 1), (2.1, .5, 1.6)), 9) * (.5 + .5 * np.sin(2 * np.pi * 26 * times(.35)))
    pop = noise(.9, 60, 5000, 91) * np.exp(-7 * t) * 1.5 + np.sin(2 * np.pi * sweep(150, 38, .9)) * np.exp(-5 * t) * 1.8
    save(out, "ParcelBurst", fade(soft(at([(0, ring * .5), (.25, pop)], 1.2), 1.5)), .95)
    paper = noise(.18, 1500, 9000, 92) * np.sin(np.pi * times(.18) / .18)
    save(out, "ParcelGiven", fade(at([(0, paper * .8), (.08, bell(1175, .3, decay=12) * .6),
                                      (.17, bell(1568, .3, decay=12) * .6)], .5)), .65)
    t = times(.55)
    pull = np.sin(2 * np.pi * np.cumsum(130 + 420 * (t / .55) ** 2 + 24 * np.sin(2 * np.pi * 31 * t)) / RATE)
    save(out, "Gum", fade(soft(at([(0, noise(.1, 200, 1800, 93) * np.exp(-30 * times(.1)) * 1.5),
                                   (.06, pull * np.sin(np.pi * t / .55) * .7)], .65), 1.3)), .7)
    t = times(.3)
    save(out, "GumTears", fade(np.sin(2 * np.pi * np.cumsum(640 * np.exp(-9 * t) + 90) / RATE) * np.exp(-9 * t)
                               + noise(.3, 800, 5000, 94) * np.exp(-60 * t)), .6)
    # A voice that comes back again and again, played backwards.
    voice = choir(196, .55) * np.minimum(1, times(.55) * 14)[:int(.55 * RATE)]
    echo = at([(.17 * i, voice * .75 ** i) for i in range(5)], 1.3)
    save(out, "Echo", fade(soft(echo[::-1] * 1.3, 1.3), .05, .08), .7)



def heist(out):
    """The golden mango changes hands."""
    def bells(notes, seconds, decay=6):
        x = np.zeros(int(seconds * RATE))
        for start, f, length in notes:
            i = int(start * RATE)
            part = bell(f, length, decay=decay)[:len(x) - i]
            x[i:i + len(part)] += part
        return x

    save(out, "HeistTaken", fade(bells([(0, 1047, .5), (.07, 1319, .5), (.14, 1568, .7)], .9)), .6)
    save(out, "HeistStolen", fade(bells([(0, 784, .3), (.06, 1047, .3), (.12, 1319, .3), (.18, 2093, .8)], 1.0)), .65)
    save(out, "HeistLost", fade(bells([(0, 1047, .3), (.09, 831, .3), (.18, 622, .8)], 1.0)), .6)
    t = times(.5)
    thud = np.sin(2 * np.pi * sweep(170, 60, .5)) * np.exp(-14 * t) * 1.2
    drop = bells([(.05, 1319, .3), (.17, 988, .3), (.26, 740, .4)], .7, 11) * .5
    drop[:len(thud)] += thud
    save(out, "HeistDropped", fade(soft(drop, 1.2)), .7)
    point = [(0, 523, .5), (.12, 659, .5), (.24, 784, .5), (.36, 1047, 1.1), (.36, 1319, 1.1), (.36, 1568, 1.1)]
    save(out, "HeistPoint", fade(soft(bells(point, 1.6, 4), 1.2)), .75)
    against = [(0, 523, .5), (.14, 494, .5), (.28, 415, 1.0), (.28, 311, 1.0)]
    save(out, "HeistAgainst", fade(soft(bells(against, 1.4, 4), 1.2)), .65)


def cards(out):
    """The cards of Meddler are dealt, and one is played."""
    x = np.zeros(int(.75 * RATE))
    for i in range(3):
        part = noise(.09, 1500, 9000, 40 + i) * np.exp(-38 * times(.09))
        start = int(i * .13 * RATE)
        x[start:start + len(part)] += part
        tone = bell((659, 784, 988)[i], .3, decay=11) * .35
        x[start:start + len(tone)] += tone[:len(x) - start]
    save(out, "CardsDealt", fade(x), .6)
    x = np.zeros(int(1.5 * RATE))
    slap = noise(.12, 200, 7000, 50) * np.exp(-32 * times(.12))
    x[:len(slap)] += slap
    for start, f in ((.05, 392), (.05, 494), (.05, 587), (.2, 784), (.2, 988)):
        i = int(start * RATE)
        part = bell(f, 1.2, decay=4) * .5
        x[i:i + len(part)] += part[:len(x) - i]
    save(out, "CardPlayed", fade(soft(x, 1.2)), .75)


def bigtop(out):
    """The music of Baron's Big Top: a galop in G for a brass band and a steam organ, 152 beats a minute."""
    song = Song(128, 152)
    chords = {"G": ("G2", "D3", ["G4", "B4", "D5"]), "D7": ("D2", "A2", ["F#4", "A4", "C5"]), "C": ("C3", "G2", ["G4", "C5", "E5"]),
              "Em": ("E2", "B2", ["G4", "B4", "E5"]), "A7": ("A2", "E2", ["G4", "A4", "C#5"]), "Cm": ("C3", "G2", ["G4", "C5", "Eb5"]),
              "B7": ("B2", "F#2", ["F#4", "A4", "B4"]), "Eb": ("Eb2", "Bb2", ["G4", "Bb4", "Eb5"])}
    first = ["G", "G", "D7", "D7", "G", "Em", "A7", "D7", "G", "G", "C", "Cm", "G", "D7", "G", "G"]
    second = ["Em", "Em", "B7", "B7", "Em", "C", "B7", "B7", "G", "G", "Eb", "Eb", "G", "A7", "D7", "D7"]
    for bar, chord in enumerate(first + second + first + second):
        root, fifth, notes = chords[chord]
        at = bar * 2
        for beat, low in ((0, root), (1, fifth)):
            song.add(bass(hz(low), .7 * song.beat), at + beat, .50)
            song.add(brass(hz(low), .45 * song.beat), at + beat, .16, -.3)
            song.add(big_drum(66, .32), at + beat, .24)
            for i, note in enumerate(notes):
                song.add(accordion(hz(note), .36 * song.beat), at + beat + .5, .13, -.4 + .15 * i)
            song.add(shaker(.06, 1.0), at + beat + .5, .18, .35)
        # A snare that rolls into every fourth bar.
        for i in range(8 if bar % 4 == 3 else 2):
            step = i / 4 if bar % 4 == 3 else i + .75
            song.add(noise(.07, 900, 9000, 300 + i) * np.exp(-34 * times(.07)), at + step, .13 if bar % 4 == 3 else .08, .15)
        if bar % 8 == 0:
            song.add(noise(1.1, 3000, 15000, 320) * np.exp(-3.6 * times(1.1)), at, .16, -.2)

    tune = []
    def run(at, *notes, step=.5, last=None):
        for i, note in enumerate(notes):
            tune.append((at + i * step, note, last if last and i == len(notes) - 1 else step))
    # First part: leaps up, and slides down by half steps.
    run(0, "D5", "G5", "B5", "G5", "D6", last=1.0)
    run(3, "C#6", "C6")
    run(4, "A5", "D5", "F#5", "A5", "C6", last=1.0)
    run(7, "B5", "Bb5")
    run(8, "B5", "G5", "D5", "G5", "E5", "G5", "B5", "E6")
    run(12, "C#6", "A5", "G5", "E5", "F#5", "G5", "A5", "C6")
    run(16, "B5", "D6", "G6", "D6", "B5", last=1.0)
    run(19, "D6", "F6")
    run(20, "E6", "C6", "G5", "C6", "Eb6", "D6", "C6", "G5")
    run(24, "B5", "C6", "C#6", "D6", "F#5", "A5", "C6", "A5")
    run(28, "G5", "D5", "B4", "D5", "G5", last=1.5)
    # Second part: sneaking on tiptoe, then a fanfare from another key.
    run(32, "E5", "B4", "E5", "F#5", "G5", last=1.0)
    run(35, "F#5", "E5")
    run(36, "D#5", "B4", "D#5", "F#5", "A5", last=1.0)
    run(39, "G5", "F#5")
    run(40, "E5", "G5", "B5", "E6", "C6", "B5", "A5", "G5")
    run(44, "F#5", "A5", "D#6", "C6", "B5", last=1.5)
    run(48, "D6", "D6", "B5", "G5", "B5", "D6", step=.5)
    run(51, "G6", last=1.0)
    run(52, "Eb6", "Eb6", "Bb5", "G5", "Bb5", "Eb6")
    run(55, "G6", last=1.0)
    run(56, "F#6", "F6", "E6", "Eb6", "D6", "C#6", "C6", "B5", step=.25)
    run(58, "C#6", "E6", "G5", "A5")
    run(60, "D6", "C6", "A5", "F#5", "D5", "E5", "F#5", "A5")
    for start, doubled in ((0, 0), (64, 1)):
        for at, note, length in tune:
            seconds = length * song.beat * .80
            song.add(calliope(hz(note), seconds), start + at, .24, .10)
            if at >= 32:
                song.add(brass(hz(note) / 2, max(.16, seconds)), start + at, .15, -.2)
            elif doubled:
                song.add(brass(hz(note), max(.16, seconds)), start + at, .13, -.25)
            if doubled:
                song.add(bell(hz(note) * 2, max(.4, seconds)), start + at, .07, .4)
    song.room(.24, 1.5)
    save(out, "Music/BigTop", soft(song.sides / np.abs(song.sides).max() * 1.5, 1.15), .8, 5)


def circus(out):
    """A trampoline, a burning hoop, a crowd that claps, and a drum roll with a cymbal for a new rule."""
    t = times(.75)
    wobble = np.sin(2 * np.pi * np.cumsum(150 + 210 * np.exp(-5 * t) + 60 * np.sin(2 * np.pi * 11 * t) * np.exp(-4 * t)) / RATE)
    thud = np.sin(2 * np.pi * sweep(130, 60, .75)) * np.exp(-12 * t)
    save(out, "Trampoline", fade(soft(wobble * np.exp(-4.5 * t) + thud, 1.4), .002, .1), .8)
    t = times(.9)
    whoosh = noise(.9, 120, 1600, 331) * np.sin(np.pi * np.minimum(1, t / .9) ** .6) ** 1.5
    crackle = noise(.9, 1500, 9000, 332) * (noise(.9, 2, 40, 333) > .35) * np.exp(-3 * t) * .5
    save(out, "FireHoop", fade(soft(whoosh * 1.4 + crackle, 1.3), .02, .2), .8)
    seconds = 2.6
    x = np.zeros((int(seconds * RATE), 2))
    source = np.random.default_rng(334)
    for i in range(420):
        at = source.beta(1.3, 2.4) * (seconds - .1)
        clap = noise(.03, source.uniform(700, 1300), source.uniform(2600, 6000), 1000 + i) * np.exp(-130 * times(.03))
        pan, start = source.uniform(.15, .85), int(at * RATE)
        loud = source.uniform(.25, 1)
        x[start:start + len(clap), 0] += clap * loud * (1 - pan)
        x[start:start + len(clap), 1] += clap * loud * pan
    t = times(seconds)[:len(x)]
    voices = noise(seconds, 350, 1500, 335)[:len(x)] * np.minimum(1, t * 6) * np.exp(-1.9 * t) * .35
    x += voices[:, None]
    save(out, "Applause", x.T * np.minimum(1, (seconds - t) * 2), .7)
    seconds = 1.9
    x = np.zeros(int(seconds * RATE))
    for i in range(26):
        hit = noise(.06, 500, 8000, 340 + i) * np.exp(-40 * times(.06)) * (.25 + .75 * i / 26)
        start = int(i * .031 * RATE)
        x[start:start + len(hit)] += hit
    start = int(.82 * RATE)
    crash = noise(1.05, 2500, 15000, 380) * np.exp(-4 * times(1.05)) * .9
    boom = big_drum(60, 1.0) * .9
    x[start:start + len(crash)] += crash[:len(x) - start]
    x[start:start + len(boom)] += boom[:len(x) - start]
    save(out, "TrickRoll", fade(soft(x, 1.3), .004, .2), .8)


if __name__ == "__main__":
    only = sys.argv[2:]
    if not only or "effects" in only:
        effects(sys.argv[1])
    if "abilities" in only:
        abilities(sys.argv[1])
    if "creatures" in only:
        creatures(sys.argv[1])
    if not only or "music" in only:
        lagoon(sys.argv[1])
    if "temple" in only or not only or "music" in only:
        temple(sys.argv[1])
    if "rhythm" in only:
        rhythm(sys.argv[1])
    if "switchyard" in only or not only or "music" in only:
        switchyard(sys.argv[1])
    if "carnival" in only or not only or "music" in only:
        carnival(sys.argv[1])
    if "frost" in only or not only or "music" in only:
        frost(sys.argv[1])
    if "caldera" in only or not only or "music" in only:
        caldera(sys.argv[1])
    if "monastery" in only or not only or "music" in only:
        monastery(sys.argv[1])
    if "bigtop" in only or not only or "music" in only:
        bigtop(sys.argv[1])
    if "circus" in only:
        circus(sys.argv[1])
    if "wind" in only:
        wind(sys.argv[1])
    if "lava" in only:
        lava(sys.argv[1])
    if "snow" in only:
        snow(sys.argv[1])
    if "clockwork" in only:
        clockwork(sys.argv[1])
    if "items" in only:
        items(sys.argv[1])
    if "heist" in only:
        heist(sys.argv[1])
    if "cards" in only:
        cards(sys.argv[1])
    if "bridges" in only:
        bridges(sys.argv[1])
