"""Builds the creatures: python build.py [--out directory] [name ...]. Needs the packages in ../monkey/requirements.txt.

Output: Models/Creatures/<Kind>/<Name>.gltf, the textures they share, and creatures.json for Cast.loadCreatures.
"""
import argparse
import json
import multiprocessing
import os
from creature import OUT
import hushling
import imps
import monkeys
import pinch
import surfaces
import villagers

CREATURES = {"EmberImp": lambda out: imps.build("EmberImp", out), "FrostImp": lambda out: imps.build("FrostImp", out),
             "WindUpAcrobat": monkeys.acrobat, "BigPinch": pinch.build, "Hushling": hushling.build, "Howler": monkeys.howler, "MaestroHowl": monkeys.maestro,
             **{n: lambda out, n=n: villagers.build(n, out) for n in villagers.LOOKS}}


def build(job):
    name, out = job
    return CREATURES[name](out)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("names", nargs="*")
    parser.add_argument("--out", default=OUT)
    a = parser.parse_args()
    surfaces.write(os.path.join(a.out, "Textures"))
    villagers.write_pictures(os.path.join(a.out, "Textures"))
    names = a.names or list(CREATURES)
    with multiprocessing.Pool(min(len(names), os.cpu_count())) as pool:
        infos = pool.map(build, [(n, a.out) for n in names], 1)
    file = os.path.join(a.out, "creatures.json")
    known = {}
    if os.path.exists(file):
        with open(file) as f:
            known = {i["name"]: i for i in json.load(f)["cast"]}
    known.update({i["name"]: i for i in infos})
    with open(file, "w") as f:
        json.dump({"cast": [known[n] for n in CREATURES if n in known]}, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
