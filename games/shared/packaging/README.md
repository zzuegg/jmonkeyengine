# Downloads of the games

    cd games
    ../gradlew :monkey-kart:packages :monkey-platformer:packages

builds a download for Windows, Linux and macOS (Intel and Apple) of each game, on any of these systems, into
`<game>/build/packages`. For only one system, use for example `:monkey-kart:packageWindowsX64`. Players don't have to install
anything, because every download has its own Java.

`../package.gradle` does the work:

- Java comes from [conda-forge](https://conda-forge.org) and is compared with a checksum. For a new version, change the version,
  builds and checksums there.
- `jlink` keeps only the parts of Java that are needed. The Java for Linux can't be reduced like this, so it is larger.
- Windows and macOS start the game with the starter of Java's own `jpackage` tool, Linux with `start.sh`.
- Native libraries of other systems are left out.
- `licenses` holds the texts for all libraries. A library that is not listed in `package.gradle` stops the build.

A game sets `ext.packageTitle`, applies `package.gradle` and has a `packaging/README.txt` for its players, in which `@START@`
becomes the matching `start-*.txt`. Its main method calls `GameStart.run`, which writes the log and shows errors.

Not done: the programs are not signed, so Windows warns about them and macOS blocks them at first, and they have no icons.

To try another renderer, start the game with the environment variable `JDK_JAVA_OPTIONS=-Dgame.renderer=opengl` (or `vulkan`)
on Linux, or add the line `java-options=-Dgame.renderer=opengl` at the end of `app/<name>.cfg` on Windows and macOS.
