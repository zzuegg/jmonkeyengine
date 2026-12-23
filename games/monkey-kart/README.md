# Canopy Kart

A kart racing game with jMonkeyEngine's monkeys: eight karts, drifting, power-ups and
computer opponents. It is a separate build and needs nothing but the engine.

## Run

From the `games` directory:

    ../gradlew :monkey-kart:run
    ../gradlew :monkey-kart:distZip          # a package that can be released
    ../gradlew -PjmeVersion=3.10.0-stable :monkey-kart:run   # with published engine jars

## Controls

| | Keyboard | Controller |
|---|---|---|
| Steer | arrows or A, D | left stick or pad |
| Accelerate | up or W | A or right trigger |
| Brake, reverse | down or S | B or left trigger |
| Hop, drift (hold while steering) | space or shift | right shoulder |
| Use item (with look back: the other way) | E, Ctrl or Enter | left shoulder |
| Use the driver's ability, when the lantern is full | F or right shift | X |
| Look back | Q or C | Y |
| Pause | P | Start |

A long drift earns a boost: green, then gold, then pink sparks.
Drifts, mangoes, close calls and jumps fill the lantern on the kart. A full lantern gives one use of the
ability that only this driver has; see `DESIGN.md`.

## How it is built

- `track`: a track is a `.track` file, loaded through the asset manager. It is a curve with
  widths and slopes that gives every place a height and a surface.
- `race`: the rules. They run in fixed steps without graphics, and the same seed gives the same race.
- `view`: shows a race and only reads it.
- `app`: input, sound, race display and the game itself.

`asset-source` holds the scripts that make every model, texture and sound; see `CREDITS.md`.

To review pictures and motion without playing, `monkeykart.app.Capture` films a race that
the computer drives, for example:

    ../gradlew :monkey-kart:capture -PcaptureArgs="start=12 frames=60 fps=30 view=chase"
