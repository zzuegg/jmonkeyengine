"""Writes the materials of the airship circus: python materials.py. A ribbon and a glow for every pair of hats."""
from pathlib import Path

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/Materials/Circus"
COLORS = [(.80, .035, .10), (.05, .30, .85), (1.0, .50, .04), (.06, .55, .20), (.55, .10, .75)]


def solid(name, color, rough, metal=0.0, more=""):
    r, g, b = color
    (OUT / f"{name}.j3m").write_text(f"""Material {name} : MatDefs/Nature/Solid.j3md {{
    MaterialParameters {{
        BaseColor : {r} {g} {b} 1.0
        Roughness : {rough}
        Metallic : {metal}
{more}    }}
}}
""")


def main():
    solid("Felt", (.022, .016, .034), .82)
    solid("Lining", (.42, .02, .06), .45)
    solid("Gold", (.98, .60, .15), .34, .45)
    solid("Carpet", (.36, .022, .05), .95)
    solid("Cream", (.92, .74, .40), .8)
    solid("Deck", (1.25, .80, .50), .9, 0.0, "        ColorMap : Repeat Textures/Carnival/Boards.png\n        SurfaceMap : Repeat Textures/Nature/Planks_Surface.ktx2\n        TintVariation : 0.14\n")
    solid("Canvas", (.80, .60, .26), .8, 0.0, "        SecondColor : 0.30 0.025 0.16 1.0\n")
    solid("Bunting", (.10, .32, .50), .85, 0.0, "        SecondColor : 0.85 0.62 0.20 1.0\n")
    solid("Satin", (1, 1, 1), .5, 0.0, "        ColorMap : Repeat Textures/Circus/Satin.png\n        UseVertexColor : false\n")
    for k, c in enumerate(COLORS):
        solid(f"Ribbon{k}", c, .4)
        r, g, b = (min(2.2, .12 + 1.9 * v) for v in c)
        (OUT / f"Swirl{k}.j3m").write_text(f"""Material Swirl{k} : Common/MatDefs/Misc/Unshaded.j3md {{
    MaterialParameters {{
        ColorMap : Textures/Circus/Swirl.png
        Color : {r:.2f} {g:.2f} {b:.2f} 1.0
    }}
}}
""")
    (OUT / "CloudSea.j3m").write_text("""Material CloudSea : MatDefs/Monastery/CloudSea.j3md {
    MaterialParameters {
        CloudNoise : Repeat Textures/Nature/CloudNoise.png
        Light : 0.36 0.40 0.66 1.0
        Shade : 0.055 0.06 0.17 1.0
        Horizon : 0.22 0.15 0.33 1.0
        SunDirection : 0.72 -0.42 0.50
    }
}
""")


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    main()
