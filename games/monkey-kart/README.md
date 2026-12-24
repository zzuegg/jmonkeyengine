# Canopy Kart

A kart racing game with jMonkeyEngine's monkeys: eight karts, drifting, power-ups and
computer opponents. It is a separate build and needs nothing but the engine.

## Run

From the `games` directory:

    ../gradlew :monkey-kart:run
    ../gradlew :monkey-kart:packages         # downloads with their own Java, see ../shared/packaging
    ../gradlew -PjmeVersion=<version> :monkey-kart:run   # with published engine jars

Published jars have to include `jme3-ui`, which 3.10.0 does not have yet.

## Controls

| | Keyboard | Controller |
|---|---|---|
| Steer | arrows or A, D | left stick or pad |
| Accelerate | up or W | A or right trigger |
| Brake, reverse | down or S | B or left trigger |
| Hop, drift (hold while steering) | space or shift | right shoulder |
| Use item (with look back: the other way) | E or Enter | left shoulder |
| Use the driver's ability, when the lantern is full | F or right shift | X |
| Look back | Q or C | Y |
| Pause | P or Escape | Start |

All of these except Escape and Start can be changed on the page "Controls", which is made with `ControlsTable` of
`games/shared`. The hints in a race show the changed ones. `KartAction` has the first ones.

Menus work with the mouse, with the arrow keys, Enter and Escape, and with a controller, whatever a player
has changed.

## Modes

- Mango Cup and Mandrill Cup: four races each with points against the same seven rivals, with standings and a podium.
- Race: eight karts, three laps, three levels of difficulty.
- Special races, Mango Heist: two teams of four and one golden mango. Whoever brings it over the line gets a point,
  three win. Rivals steal it by touching the carrier, and the item button throws it to a partner.
- Special races, Meddler: in every lap the last driver gets three cards, and halfway around the last player. The light moves from card to card, and the
  item button plays the one that is lit, for everybody: rain, moon jumps, peels, bumpers, a hot road, lanterns, or places upside down.
- Time trial: alone, without item boxes, against the ghost of the best drive on this computer.
- Play online: joins whoever is waiting, or waits up to a minute and then races the computer. Races start and follow
  each other by themselves. Everybody says what they would like to race, Mango Heist and Meddler included, and the wishes
  take turns, so all players meet in the same place.
- Play with friends, split screen: two to four players at one computer in all of the races above except the time trial.
  Each has a gamepad, or a half of the keyboard: W A S D with left shift, E, F and Q, or the arrow keys with right
  shift, Enter, Backspace and right control. The race waits if a gamepad is pulled out.
- Play with friends, online: one player hosts, others join from a list or with a code. Mango Heist, with friends
  in one team or in two, and Meddler work here as well.

On the easy level carousels and gears turn slowly, gears have fences, and whoever falls is carried across the pit.
On the other levels that happens after the second fall at the same place.

The options include full screen, high contrast, larger texts and less motion. The controls are also shown in the menus.

Records and options are kept in the folder `CanopyKart` of the user's application data.

A long drift earns a boost: green, then gold, then pink sparks.
Drifts, mangoes, close calls and jumps fill the lantern on the kart. A full lantern gives one use of the
ability that only this driver has; see `DESIGN.md`.

## How it is built

- `track`: a track is a `.track` file, loaded through the asset manager. It is a curve with
  widths and slopes that gives every place a height and a surface.
- `race`: the rules. They run in fixed steps without graphics, and the same seed gives the same race.
- `view`: shows a race and only reads it.
- `app`: menus, input, sound, race display, records and the game itself. The menus use the engine's
  `jme3-ui` module with the style sheet `Interface/Styles/Kart.jss`.

`asset-source` holds the scripts that make every model, texture and sound; see `CREDITS.md`.
Afterwards the files are made smaller, which changes only those that are not done yet:

    ../gradlew :shared:compressModels -Pmodels="shared/src/main/resources monkey-kart/src/main/resources"
    ../gradlew :shared:compressTextures -Ptextures=monkey-kart/src/main/resources    # *Detail.png become .ktx2

A script that reads such a model needs the plain file first, with `--expand` in front of the folder.

To review pictures and motion without playing, `monkeykart.app.Capture` films a race that
the computer drives, for example:

    ../gradlew :monkey-kart:capture -PcaptureArgs="start=12 frames=60 fps=30 view=chase"
    ../gradlew :monkey-kart:capture -PcaptureArgs="page=driver"

It opens a window, because an offscreen surface does not apply gamma correction. On a computer without a
screen, run it with `xvfb-run`.
