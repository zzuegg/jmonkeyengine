# Assets

Everything under `src/main/resources` was made for this game by the scripts in `assets-src` and has the engine's license,
BSD-3-Clause.

| Files | Script |
| --- | --- |
| `Models/*` | `props.py` |
| `Effects/*` | `effects.py` |
| `Levels/MangoCove/*`, `Models/Cove/*` | `mango-cove/mango_cove.py` and `mango-cove/cove_props.py` |
| `Materials/Cove/*` | written by hand |
| `Interface/*.png` | `interface.py` |
| `Interface/jaime.jss` | written by hand |
| `Sounds/*`, music included | `sounds.py` |

The fonts and Jaime come from `games/shared`.

To rebuild the island (15 seconds): `cd assets-src/mango-cove && pip install -r ../../../shared/assets-src/nature/requirements.txt &&
python mango_cove.py ../../src/main/resources`. The plants, rocks and ground textures come from `games/shared`, too.
