"""Synthesizes every sound and the music: python sounds.py. Needs numpy, scipy and soundfile."""
import os
import numpy as np
import soundfile
from scipy import signal

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/Sounds")
os.makedirs(OUT, exist_ok=True)
SR = 44100
rng = np.random.default_rng(11)


def t(sec):
    return np.arange(int(sec * SR)) / SR


def tone(freq, sec, harmonics=((1, 1),), fm=0):
    x = t(sec)
    f = np.interp(x, np.linspace(0, sec, len(np.atleast_1d(freq))), np.atleast_1d(freq).astype(float))
    ph = 2 * np.pi * np.cumsum(f) / SR
    return sum(a * np.sin(k * ph + fm * np.sin(ph * 2)) for k, a in harmonics)


def decay(x, rate, attack=.004):
    y = np.arange(len(x)) / SR
    return x * np.exp(-y * rate) * np.clip(y / attack, 0, 1)


def noise(sec, lo, hi):
    b = signal.butter(2, [lo, min(hi, SR * .49)], "band", fs=SR, output="sos")
    return signal.sosfilt(b, rng.standard_normal(int(sec * SR)))


def mix(*parts):
    """Adds (offset seconds, samples) pairs."""
    n = max(int(o * SR) + len(x) for o, x in parts)
    out = np.zeros(n)
    for o, x in parts:
        out[int(o * SR):int(o * SR) + len(x)] += x
    return out


def save(name, x, level=.8):
    x = np.asarray(x)
    if len(x) and x.ndim == 1:
        x[-200:] *= np.linspace(1, 0, 200)
    x = np.tanh(x / np.abs(x).max() * 1.1) / np.tanh(1.1) * level
    soundfile.write(os.path.join(OUT, name + ".ogg"), x, SR, format="OGG", subtype="VORBIS")


def bell(f, sec, rate=5):
    return decay(tone(f, sec, ((1, 1), (2.76, .35), (5.4, .12))), rate, .002)


def marimba(f, sec=.7):
    return decay(tone(f, sec), 7, .002) + decay(tone(f * 3.98, sec, ((1, .35),)), 28, .001) + decay(tone(f * 9.2, sec, ((1, .10),)), 60, .001)


def chirp(lo, hi, sec, wobble=0):
    """A small monkey voice."""
    x = np.linspace(0, 1, 40)
    f = lo + (hi - lo) * np.sin(x * np.pi * .62) + wobble * np.sin(x * 40)
    v = tone(f, sec, ((1, 1), (2, .55), (3, .32), (4, .12)))
    return v * np.sin(np.pi * np.linspace(0, 1, len(v)) ** .6)


NOTE = {n: i for i, n in enumerate("C C# D D# E F F# G G# A A# B".split())}


def hz(name):
    return 440 * 2 ** ((NOTE[name[:-1]] + 12 * (int(name[-1]) + 1) - 69) / 12)


def effects():
    save("jump", mix((0, chirp(420, 760, .16) * .7), (0, decay(noise(.16, 500, 3000), 22) * .10)))
    save("bigjump", mix((0, chirp(430, 980, .26, 30) * .7), (0, decay(noise(.3, 500, 4000), 12) * .12)))
    save("land", mix((0, decay(tone([150, 70], .14), 26)), (0, decay(noise(.12, 200, 1800), 34) * .5)), .6)
    for i in range(3):
        save("step%d" % i, mix((0, decay(tone([170 + i * 16, 90], .08), 45) * .7), (0, decay(noise(.07, 600, 3200 + i * 500), 60) * .5)), .35)
    save("mango", mix((0, bell(hz("E6"), .3, 11)), (.055, bell(hz("B6"), .45, 9))), .55)
    save("spin", noise(.34, 500, 2600) * np.sin(np.pi * np.linspace(0, 1, int(.34 * SR))) ** 2, .6)
    save("pound", mix((0, tone(np.linspace(300, 900, 10), .3, ((1, .5), (2, .2))) * np.linspace(1, .2, int(.3 * SR)))), .5)
    save("poundhit", mix((0, decay(tone([120, 38], .5), 9)), (0, decay(noise(.35, 80, 1200), 14) * .8)), .95)
    save("bonk", mix((0, decay(tone([700, 420], .16, ((1, 1), (2.4, .5))), 24)), (0, decay(noise(.05, 1500, 6000), 80) * .5)), .7)
    save("hurt", mix((0, chirp(900, 520, .30, 60)), (.10, chirp(620, 420, .26, 50) * .7)), .7)
    save("sleep", mix((0, chirp(560, 420, .5)), (.45, chirp(430, 300, .8) * .8)), .6)
    save("crab", mix(*[(i * .05, decay(noise(.04, 1800, 6500), 90)) for i in range(6)], (0, decay(tone([300, 520], .22, ((1, .5), (3, .2))), 9) * .4)), .55)
    save("splash", mix((0, decay(noise(.7, 300, 5000), 7, .01)), *[(.1 + .07 * i, decay(tone([500 + 90 * i, 900 + 120 * i], .08), 30) * .25) for i in range(6)]), .7)
    save("skid", decay(noise(.35, 900, 4200), 8, .02), .4)
    save("vine", mix((0, decay(noise(.18, 700, 3500), 20)), (0, decay(tone([220, 160], .16), 22) * .5)), .5)
    save("checkpoint", mix((0, decay(noise(.6, 300, 2500), 6, .05) * .5), *[(.08 * i, bell(hz(n), .8, 5) * .6) for i, n in enumerate(("G5", "B5", "D6"))]), .7)
    save("chime", mix((0, bell(hz("G5"), 2.2, 1.9)), (.012, bell(hz("G5") * 1.004, 2.0, 2.2) * .5)), .6)
    save("menu", marimba(hz("A5"), .25), .4)
    chords = [(0, "C5 E5 G5"), (.16, "C5 E5 G5"), (.32, "D5 F5 A5"), (.64, "E5 G5 C6"), (.96, "G5 C6 E6")]
    fan = [(o, sum(decay(tone(hz(n), 1.6 if o > .9 else .4, ((1, 1), (2, .5), (3, .35), (4, .18), (5, .10))), 2.2 if o > .9 else 6, .012) for n in c.split())) for o, c in chords]
    glitter = [(.96 + .06 * i, bell(hz(n), .8, 6) * .5) for i, n in enumerate("C7 E7 G7 C8 G7 E7 C7 E7".split())]
    save("lantern", mix(*fan, *glitter), .85)


def music():
    """Mango Cove: a light marimba tune over plucked strings, 24 bars of 4/4 that loop."""
    bpm = 112
    beat = 60 / bpm
    bars = "C G Am F C G F G  C G Am F Dm G C C  F G Em Am F G C G".split()
    triads = {"C": "C E G", "G": "G B D", "Am": "A C E", "F": "F A C", "Dm": "D F A", "Em": "E G B"}
    a = "E5 . G5 . A5 G5 E5 . | D5 . G5 . B5 . A5 G5 | C6 . B5 A5 . G5 E5 . | F5 . A5 . G5 F5 E5 D5 |"
    b = "E5 . G5 . A5 G5 C6 . | B5 . A5 G5 . D5 G5 . | A5 . C6 . A5 . F5 . | G5 . . . . . D5 E5 |"
    c = "F5 . A5 . D6 . C6 A5 | B5 . G5 . D5 . F5 . | E5 . . G5 . . C6 . | C6 . . . . . . . |"
    d = "A5 . C6 A5 . F5 A5 . | B5 . D6 B5 . G5 B5 . | G5 . B5 G5 . E5 G5 . | A5 . . E5 A5 . C6 . | A5 . C6 A5 . F5 A5 . | B5 . D6 B5 . G5 B5 . | C6 . G5 . E5 . G5 . | G5 . . . D5 . G5 . |"
    melody = (a + b + a + c + d).replace("|", " ").split()
    total = len(bars) * 4 * beat
    n = int(total * SR)
    left, right = np.zeros(n), np.zeros(n)

    def put(at, x, pan=0., gain=1.):
        i = (int(at * SR) + np.arange(len(x))) % n               # wraps around, so the loop has no seam
        np.add.at(left, i, x * gain * np.sqrt(.5 - pan / 2))
        np.add.at(right, i, x * gain * np.sqrt(.5 + pan / 2))

    def pluck(f, sec=.9):
        p = int(SR / f)
        x = np.zeros(int(sec * SR))
        x[:p] = rng.uniform(-1, 1, p)
        x[:p] = np.convolve(x[:p], np.ones(4) / 4, "same")
        return signal.lfilter([1], np.r_[1, np.zeros(p - 1), -.497, -.497], x) * np.exp(-np.arange(len(x)) / SR * 2)

    for i, name in enumerate(melody):
        if name != ".":
            swing = .06 * beat if i % 2 else 0
            put(i * beat / 2 + swing, marimba(hz(name), .9), .15, .55 * (1 if i % 4 == 0 else .85))
            if i >= 128:
                put(i * beat / 2 + swing, bell(hz(name) * 2, .9, 6), -.35, .10)
    for bar, chord in enumerate(bars):
        at = bar * 4 * beat
        notes = triads[chord].split()
        root = hz(notes[0] + "2") * (1 if notes[0] in "CDEFG" else .5)
        for o, k in ((0, 1), (1.5, 1), (2, 1.5), (3.5, 1)):
            put(at + o * beat, decay(tone(root * k, .6, ((1, 1), (2, .35), (3, .1))), 5, .008), 0, .50)
        for o in (0, 1, 1.5, 2.5, 3, 3.5):
            for j, note in enumerate(notes + notes[:1]):
                put(at + o * beat + j * .012, pluck(hz(note + ("5" if j == 3 else "4"))), -.3, .16 * (1.2 if o in (1, 3) else .8))
        for e in range(8):
            put(at + (e / 2 + (.06 if e % 2 else 0)) * beat, decay(noise(.07, 5000, 14000), 55), .45, .10 if e % 2 else .16)
        for o, f in ((0, 210), (.75, 330), (2, 210), (2.5, 330), (3.25, 260)):
            put(at + o * beat, decay(tone([f * 1.25, f], .22), 16), -.15, .20)
    stereo = np.stack([left, right], 1)
    stereo = np.tanh(stereo / np.abs(stereo).max() * 1.5) * .62
    with soundfile.SoundFile(os.path.join(OUT, "MangoCove.ogg"), "w", SR, 2, "VORBIS", format="OGG") as f:
        for i in range(0, n, 4096):                              # the encoder crashes on one large block
            f.write(stereo[i:i + 4096])
    print("music", round(total, 1), "s")


def endless(sec, lo, hi):
    """Noise whose end fits its beginning, shaped in the frequency domain."""
    n = int(sec * SR)
    f = np.fft.rfftfreq(n, 1 / SR)
    band = 1 / (1 + (lo / np.maximum(f, 1)) ** 4) / (1 + (f / hi) ** 2)
    return np.fft.irfft(band * np.exp(2j * np.pi * rng.random(len(f))), n) * n ** .5


def ambience():
    """Sounds without end: the waterfall of Mango Cove, and waves on a beach."""
    def store(name, x, level):
        x = np.tanh(x / np.abs(x).max() * 1.6) / np.tanh(1.6) * level
        soundfile.write(os.path.join(OUT, name + ".ogg"), x, SR, format="OGG", subtype="VORBIS")

    x = t(8)
    gurgle = 1 + .25 * np.sin(2 * np.pi * x * 5 / 8) * np.sin(2 * np.pi * x * 11 / 8)
    store("waterfall", endless(8, 90, 700) + .5 * endless(8, 1200, 5000) * gurgle, .7)
    x = t(18)
    waves = endless(18, 120, 500) * .25
    for k, (at, long) in enumerate(((0, 7), (5.5, 6.2), (11.3, 7.4))):
        phase = ((x - at) % 18) / long
        swell = np.where(phase < 1, np.sin(np.pi * np.clip(phase, 0, 1) ** .6) ** 2, 0)
        waves = waves + endless(18, 250, 1500 + 700 * k) * swell + .35 * endless(18, 2500, 8000) * np.roll(swell, int(.5 * SR)) ** 2
    store("shore", waves, .6)


if __name__ == "__main__":
    effects()
    music()
    ambience()
