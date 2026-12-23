# Assets in games/shared

| Files | Source | License |
| --- | --- | --- |
| `Models/Monkey/*` (model, textures, animations) | Made for these games by `assets-src/monkey/build.py`. jMonkeyEngine's mascot Jaime was a visual reference; no geometry, texture or animation was copied. | BSD-3-Clause, as the engine |
| `Models/Nature/*`, `Textures/Nature/*` (palms, trees, bushes, flowers, rocks, ground, bark, stone, wood, clouds) | Made for these games by `assets-src/nature`. Everything is computed; no photo, scan or downloaded model was used. | BSD-3-Clause, as the engine |
| `Materials/Nature/*`, `MatDefs/Nature/*`, `ShaderLib/*` | Written for these games. | BSD-3-Clause, as the engine |

To rebuild the monkey: `pip install -r assets-src/monkey/requirements.txt && python assets-src/monkey/build.py` (about 20 seconds).

To rebuild the nature models and textures, with Python 3.13 (about a minute):

    cd assets-src/nature && pip install -r requirements.txt
    python textures.py ../../src/main/resources/Textures/Nature
    python nature_models.py ../../src/main/resources
