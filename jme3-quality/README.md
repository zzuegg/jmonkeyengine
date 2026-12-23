# jme3-quality

Tools for developing the engine. They answer five questions about a change, each in about a minute:

| Question | Command |
| --- | --- |
| Does it still look the same, or the same as OpenGL? | `compare` |
| Is there noise, flicker or ghosting when things move? | `motion` |
| Is it faster? | `time` |
| Do existing game files still load the same way? | `assets` |
| Do existing games still compile and link? | `checkApi` |

The baseline is the released engine, taken from Maven Central as a game would, so no second checkout
is needed. Scenes run off screen, but a display is needed for OpenGL (`xvfb-run` or `Xvfb` will do).

```
./gradlew :jme3-quality:run --args="compare"
./gradlew :jme3-quality:run --args="motion --scenes=shadows,post"
./gradlew :jme3-quality:run --args="time --a=/path/to/other/checkout"
./gradlew :jme3-quality:run --args="assets"
./gradlew :jme3-quality:checkApi
```

A command fails when it finds a problem. `compare` and `motion` also write a page with pictures to
`jme3-quality/build/quality/<command>/index.html`. Look at it: numbers do not show that a scene is
wrong in both versions.

## Choosing what to compare

`compare`, `time` and `assets` take two engines, `--a` (default `release`) and `--b` (default
`current`), written as `version:renderer`.

* The version is `current`, `release`, or the directory of another checkout in which
  `./gradlew classes` was run.
* The renderer is a name from `AppSettings`, such as `LWJGL-OpenGL45` (the default). `none` runs all of
  the engine's own code but draws nothing.

So this compares another renderer with OpenGL: `compare --a=current --b=current:Name-Of-Renderer`.
`motion` takes a single `--engine`.

`-Pquality.release=3.9.0-stable` selects another release.

## Scenes

`--scenes=a,b` selects scenes, and `scenes` lists them. The name of any class on the classpath that
implements `QualityScene` works too. A scene must depend only on the time it is given.

Other options, with their defaults: `--size=480x270`, `--frames=24` recorded, `--warmup=12` frames drawn
first, `--hold=16` frames for a picture to settle, `--fps=60` scene speed.

## What the numbers mean

**compare**: *differ* counts pixels that differ by more than 3/255. *Beyond a pixel shift* leaves out
those that an edge moved by one pixel explains, because two correct rasterizers can disagree by that
much. *FLIP* estimates how visible the difference is to a person, from 0 to 1. Limits:
`--max-unexplained=0.001`, `--max-flip=0.02`.

**motion** draws every frame twice: once as in a game, and once held still until the picture has
settled. What differs is an artifact of motion. Noise and flicker are in steps of 1/255; *p99.9* catches
fireflies too small to move the average. Ghosting is the opacity with which earlier frames show through.
Limits: `--max-noise=1`, `--max-flicker=1`, `--max-ghosting=0.05`. Effects without memory score 0.
To find shimmering edges as well, which holding still does not reveal, use `--supersample=4`: the
reference is then drawn at four times the resolution. Even a perfect renderer without anti-aliasing
scores high there, so compare two results instead of using the limits.

**time** runs both engines in turns, each time in a new process, and gives the change with a 95%
confidence range. The default renderer is `none`, which measures the engine's own code; the garbage it
creates per frame is exact and repeatable. With a real renderer name it measures the driver too. On a
machine without a GPU that is software rendering: use it only to compare before and after, never as the
speed of a real GPU. Do not run anything else meanwhile.

**assets** loads every model, material and texture of jme3-testdata, and also loads the models that
the first engine saved as j3o.

**checkApi** lists changes that break the source or binary compatibility of public and protected API.
Intended ones go into `accepted-api-changes.txt` with a reason.
