# Jaime and the Lost Lanterns

A 3D platformer made with jMonkeyEngine. [DESIGN.md](DESIGN.md) describes the whole game; today there are Mango Cove,
Ember Caldera, Clockwork Carnival, Sunken Temple, and a test level, the playground, with all the moves.

    cd games
    ../gradlew :monkey-platformer:run                      # play
    ../gradlew :monkey-platformer:run --args=playground    # play in the playground
    ../gradlew :monkey-platformer:run --args=toy-box       # a small bonus level, made with the scene editor
    ../gradlew :monkey-platformer:packages                 # downloads with their own Java, see ../shared/packaging
    ../gradlew :monkey-platformer:test                     # movement tests, no graphics needed
    ../gradlew :monkey-platformer:film -Pfilm="playground 34 640 360 20 build/film"   # a scripted run as pictures

The models, textures, pictures and sounds are made by the scripts in `assets-src` and `../shared/assets-src`; see
[CREDITS.md](CREDITS.md).

After such a script, make the files small again. Without this step the assets take three times the space:

    ../gradlew :shared:compressModels                      # models and levels, with meshoptimizer
    ../gradlew :shared:compressTextures                    # *_Color.png and *_Surface.png become .ktx2

The first one also joins the parts of a model that share a material and bones, because every part is drawn on its own.
A part that the game shows or hides by its name has to be in the list `--apart` in `../shared/build.gradle`.

A script that reads a finished model, such as `../shared/assets-src/monkey/build.py` for a single costume, needs the
plain file first: `../gradlew :shared:compressModels -Pmodels="--expand shared/src/main/resources/Models/Monkey"`.

## Toy Box

This level is an ordinary scene, `Levels/ToyBox/ToyBox.j3o`, and was built only with the [scene editor](../../jme3-editor/README.md).
Open it there to change it (from the folder of the engine):

    ./gradlew :jme3-editor:run --args="games/monkey-platformer/src/main/resources:games/shared/src/main/resources Levels/ToyBox/ToyBox.j3o"

Empty nodes with the value "kind" become things of the game, as in the other levels. It is not part of the story: with eight lanterns the toy chest
in Lantern Harbor opens, and leads there and back.
