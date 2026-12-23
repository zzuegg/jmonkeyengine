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

## Toy Box

This level is an ordinary scene, `Levels/ToyBox/ToyBox.j3o`, and was built only with the [scene editor](../../jme3-editor/README.md).
Open it there to change it (from the folder of the engine):

    ./gradlew :jme3-editor:run --args="games/monkey-platformer/src/main/resources:games/shared/src/main/resources Levels/ToyBox/ToyBox.j3o"

Empty nodes with the value "kind" become things of the game, as in the other levels. It is not part of the story.
