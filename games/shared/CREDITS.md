# Assets in games/shared

| Files | Source | License |
| --- | --- | --- |
| `Models/Monkey/**` (nine characters, textures, animations) | Made for these games by `assets-src/monkey/build.py`. jMonkeyEngine's mascot Jaime was a visual reference for Jaime; no geometry, texture or animation was copied. The other eight are original designs. | BSD-3-Clause, as the engine |
| `MatDefs/Monkey/*`, `Materials/Monkey/*` (fur) | Written for these games | BSD-3-Clause, as the engine |

To rebuild the cast: `pip install -r assets-src/monkey/requirements.txt && python assets-src/monkey/build.py` (about a minute;
add names, such as `Kiki Dash`, to build only those). `../gradlew :shared:review -PreviewArgs="out.png Kiki:Run:.3:30:3"` shows
the result, see `CastReview` for the options.
