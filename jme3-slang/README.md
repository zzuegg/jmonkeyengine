# jme3-slang

Compiles the Slang shaders of materials while a game runs, on Windows, Linux and macOS. Add the library
and the natives jar of each desktop platform to the game. Without them, the engine uses precompiled
Slang shaders, or the GLSL shaders of a material.

```groovy
dependencies {
    runtimeOnly "org.jmonkeyengine:jme3-slang:$jmeVersion"
    ['linux-x64', 'linux-arm64', 'windows-x64', 'windows-arm64', 'macos-x64', 'macos-arm64'].each { platform ->
        runtimeOnly("org.jmonkeyengine:jme3-slang:$jmeVersion") {
            capabilities { requireFeature("natives-$platform") }
        }
    }
}
```

This works with the published engine and with `includeBuild` of its source. `requireFeature` needs
Gradle 8.11. In Maven, the platform is the
classifier, such as `natives-linux-x64`.

## Compiled shaders are kept on disk

A program is compiled when it is first used, and then kept in `~/.jme3/slang-cache`. It is compiled
again when one of its files, its definitions, or the version of the compiler, of this module or of LWJGL
changes. The compiler is only started when there is something to compile. `SlangCache.setFolder` chooses
another folder, and `SlangCache.setFolder(null)` turns this off.

## Precompiled shaders for Android and other platforms without the compiler

1. Make a list of the programs that the game uses: run it on a desktop computer with
   `-Djme3.slang.record=shaders.txt`, and visit everything there is to see. New programs are added to the
   file, so this can be repeated. Keep the file under version control.
2. Compile the list into the assets when the game is built:

```groovy
tasks.register('precompileShaders', JavaExec) {
    classpath = sourceSets.main.runtimeClasspath
    mainClass = 'com.jme3.shader.slang.lwjgl.SlangPrecompiler'
    args '--variants=shaders.txt', '--assets=src/main/resources',
            "--output=${layout.buildDirectory.dir('precompiled').get()}"
}
```

   The output folder has to become part of the assets. It holds one `.slangc` file next to where each
   `.slang` file belongs. In the engine's own build, the task is `:jme3-slang:precompileShaders`, with the
   properties `slang.variants`, `slang.output`, `slang.assets` and `slang.targets`.

The default targets are `SpirV` for Vulkan, `GLSL330` for OpenGL and `GLSL300` for OpenGL ES. A later
version, as in `--target=GLSL310`, is only needed for shaders that use its features.

A game that comes with precompiled shaders does not need the `.slang` files. Without them, it uses the
precompiled shaders on every platform. Code that loads a program itself has to call `SlangPrograms.load`
for that, because `assetManager.loadAsset` only finds programs whose source is there.

If the compiler cannot start on a player's computer, the renderer loses `Caps.Slang`, and materials use
their GLSL shaders from then on.

If a program is missing on a platform without the compiler, the engine logs its line for the list and
draws the material with its GLSL shaders. If the material has none, it throws a
`SlangProgramMissingException`.
