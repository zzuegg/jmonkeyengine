# Assets

Everything under `src/main/resources` was made for this game by the scripts in `assets-src` and has the engine's license,
BSD-3-Clause.

| Files | Script |
| --- | --- |
| `Models/*` | `props.py` |
| `Effects/*` | `effects.py` |
| `Levels/MangoCove/*`, `Models/Cove/*` | `mango-cove/mango_cove.py` and `mango-cove/cove_props.py` |
| `Materials/Cove/*` | written by hand |
| `Levels/ClockworkCarnival/*`, `Models/Carnival/*` | `clockwork-carnival/carnival.py` and `clockwork-carnival/carnival_props.py` |
| `Textures/Carnival/*` | `clockwork-carnival/textures.py` |
| `Materials/Carnival/*` | written by hand |
| `Sounds/ClockworkCarnival.ogg`, `Sounds/wind.ogg` | `clockwork-carnival/music.py` |
| `Levels/EmberCaldera/*`, `Models/Caldera/*`, `Textures/Caldera/*` | `ember-caldera/ember_caldera.py`, `caldera_models.py` and `caldera_textures.py` |
| `Materials/Caldera/*` | written by hand |
| `Levels/FrostcapSprings/*`, `Models/Frost/*`, `Textures/Frost/*` | `frostcap-springs/frostcap_springs.py`, `frost_models.py` and `frost_textures.py` |
| `Materials/Frost/*`, `MatDefs/Frost/*` | written by hand |
| `Sounds/FrostcapSprings.ogg`, `Sounds/snow.ogg` | `frostcap-springs/music.py` |
| `Sounds/Ember*`, `Sounds/geyser.ogg`, `Sounds/sizzle.ogg` | `ember-caldera/music.py` |
| `Levels/LanternHarbor/*`, `Models/Harbor/*` | `lantern-harbor/lantern_harbor.py` and `lantern-harbor/harbor_props.py` |
| `Materials/Harbor/*` | written by hand |
| `Sounds/LanternHarbor.ogg` | `lantern-harbor/harbor_music.py` |
| `Levels/MoonStage/*`, `Textures/Maestro/*`, `Models/Maestro/*` | `maestro-howl/moon_stage.py` |
| `Sounds/MaestroHowl.ogg` | `maestro-howl/music.py` and `maestro-howl/notes.py` |
| `Levels/BigPinch/*` | `big-pinch/big_pinch.py` |
| `Sounds/BigPinch*.ogg` | `big-pinch/music.py` |
| `Levels/AirshipCircus/*`, `Models/Circus/*` | `airship-circus/airship.py` and `airship-circus/circus_props.py` |
| `Textures/Circus/*`, `Materials/Circus/*` | `airship-circus/textures.py`, `airship-circus/materials.py` |
| `Sounds/AirshipCircus.ogg`, `Sounds/BaronsGalop.ogg` | `airship-circus/music.py` |
| `Levels/CanopyCity/*`, `Models/Canopy/*`, `Textures/Canopy/*` | `canopy-city/canopy_city.py`, `canopy_models.py` and `canopy_textures.py` |
| `Levels/CanopyTest/*` | `canopy-city/grey_test.py` |
| `Materials/Canopy/*`, `MatDefs/Canopy/*` | written by hand |
| `Sounds/CanopyBig.ogg`, `Sounds/CanopySmall.ogg` | `canopy-city/music.py` |
| `Levels/SunkenTemple/*`, `Models/Temple/*`, `Textures/Temple/*` | `sunken-temple/sunken_temple.py`, `temple_models.py` and `temple_textures.py` |
| `Materials/Temple/*`, `MatDefs/Temple/*` | written by hand |
| `Sounds/SunkenTemple.ogg`, `Sounds/{gong,rush,spit,jelly,river}.ogg` | `sunken-temple/music.py` |
| `Interface/*.png` | `interface.py` |
| `Interface/Masks/*.png` | drawn from the masks in `games/shared` by the gradle task `maskIcons` |
| `Interface/jaime.jss` | written by hand |
| all other `Sounds/*`, music included | `sounds.py` |

The fonts and Jaime come from `games/shared`.

To rebuild the island (15 seconds): `cd assets-src/mango-cove && pip install -r ../../../shared/assets-src/nature/requirements.txt &&
python mango_cove.py ../../src/main/resources`. The plants, rocks and ground textures come from `games/shared`, too.

The carnival is rebuilt the same way: `cd assets-src/clockwork-carnival && python carnival.py ../../src/main/resources`.
So is the harbor: `cd assets-src/lantern-harbor && python lantern_harbor.py ../../src/main/resources`.
So is the airship: `cd assets-src/airship-circus && python airship.py ../../src/main/resources`.
So is Canopy City: `cd assets-src/canopy-city && python canopy_city.py ../../src/main/resources`.

The temple, from this directory: `python assets-src/sunken-temple/sunken_temple.py src/main/resources` (5 seconds). Its models,
textures and music have scripts of their own next to it, which take the same argument; `music.py` takes none.
