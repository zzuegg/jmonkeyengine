# Assets in games/shared

| Files | Source | License |
| --- | --- | --- |
| `Models/Monkey/**` (nine characters, props, masks, textures, animations) | Made for these games by `assets-src/monkey/build.py` and `props.py`. jMonkeyEngine's mascot Jaime was a visual reference for Jaime; no geometry, texture or animation was copied. The other eight are original designs. | BSD-3-Clause, as the engine |
| `MatDefs/Monkey/*`, `Materials/Monkey/*` (fur) | Written for these games | BSD-3-Clause, as the engine |
| `Models/Nature/*`, `Textures/Nature/*` (palms, trees, bushes, flowers, rocks, ground, bark, stone, wood, clouds) | Made for these games by `assets-src/nature`. Everything is computed; no photo, scan or downloaded model was used. | BSD-3-Clause, as the engine |
| `Materials/Nature/*`, `MatDefs/Nature/*`, `ShaderLib/*` | Written for these games. | BSD-3-Clause, as the engine |
| `Interface/Fonts/Fredoka/*` | Fredoka by the Fredoka project authors, from the npm package @fontsource/fredoka 5.3.1, turned into TrueType files | SIL Open Font License 1.1, see `OFL.txt` |
| `Interface/Fonts/JaimeTitle/*` | Lilita One by Juan Montoreano, from the npm package @fontsource/lilita-one 5.3.1, turned into a TrueType file and renamed, because its name is reserved for the original | SIL Open Font License 1.1, see `OFL.txt` |

To rebuild the cast: `pip install -r assets-src/monkey/requirements.txt && python assets-src/monkey/build.py` (about a minute;
add names, such as `Kiki Dash`, to build only those, and `--clips` to replace only their animations). `props.py` builds the props.
 `../gradlew :shared:review -PreviewArgs="out.png Kiki:Run:.3:30:3"` shows
the result, see `CastReview` for the options.

To rebuild the nature models and textures, with Python 3.13 (about a minute):

    cd assets-src/nature && pip install -r requirements.txt
    python textures.py ../../src/main/resources/Textures/Nature
    python nature_models.py ../../src/main/resources
