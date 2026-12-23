# Jaime and the Lost Lanterns

A 3D platformer made with jMonkeyEngine. [DESIGN.md](DESIGN.md) describes the whole game; today there are the first
level, Mango Cove, and a test level, the playground, with all the moves.

    cd games
    ../gradlew :monkey-platformer:run                      # play in the playground
    ../gradlew :monkey-platformer:run --args=MangoCove     # play on the island
    ../gradlew :monkey-platformer:test                     # movement tests, no graphics needed
    ../gradlew :monkey-platformer:film -Pfilm="playground 34 640 360 20 build/film"   # a scripted run as pictures

The models, textures, pictures and sounds are made by the scripts in `assets-src` and `../shared/assets-src`; see
[CREDITS.md](CREDITS.md).
