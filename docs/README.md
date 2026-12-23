# Guides

This fork is jMonkeyEngine 3.10 with a Vulkan renderer, modern lighting, a user interface toolkit and more.
Your existing game keeps working: the new parts are optional, and each one is turned on by itself.

**Start here:** [Move an existing game over](moving-a-game.md)

## What is new

| Area | In short | Guide |
|---|---|---|
| Vulkan | A second renderer beside OpenGL. Same scenes, materials and shaders | [Vulkan](vulkan.md) |
| Shaders | Write shaders once in Slang, for Vulkan, OpenGL and OpenGL ES | [Slang materials](slang-materials.md) |
| Assets | Load in the background, reload changed files, stream textures, more of glTF, KTX2, levels of detail | [Assets and streaming](assets.md) |
| Animation | State machines, blending, feet on stairs, swinging tails, crowds | [Animation and crowds](animation.md) |
| Physics | Jolt Physics behind the classes you know | [Physics with Jolt](physics.md) |
| Networking | One encrypted UDP connection, objects in sync, prediction | [Networking](networking.md) |
| Audio and input | Volume groups, sounds behind walls, text input, menus with a gamepad | [Audio and input](audio-and-input.md) |
| Threads | Update controls and app states on all processor cores | [Multi-threading](multi-threading.md) |

These areas are still changing. Until they have a guide, start with their examples:

| Area | Where to look |
|---|---|
| Frame graph, lighting, shadows, bloom, reflections | `jme3test.post.TestFrameGraph`, `jme3test.light.TestDeferredLighting`, `jme3test.light.TestSunShadows` |
| User interfaces | [jme3-ui](../jme3-ui/README.md), `jme3test.ui.TestUiGame`, `jme3test.ui.TestUiEditor` |
| Large terrain, grass and trees | `jme3test.terrain.StreamingTerrainTest`, `jme3test.terrain.VegetationTest` |
| Sky, ocean, particles, decals | `jme3test.post.TestAtmosphere`, `jme3test.water.TestOcean`, `jme3test.effect.TestGpuParticles`, `jme3test.effect.TestDecals` |

Run an example with

```bash
./gradlew :jme3-examples:runExamples -Pexample=jme3test.post.TestFrameGraph
```

Two complete games show how it fits together: [a platformer](../games/monkey-platformer/README.md) and
[a kart racer](../games/monkey-kart/README.md).

## What has not been tried yet

The new parts were developed on Linux machines without a graphics card, where the processor does the drawing.
That is good for checking that pictures are right. It says nothing about real speed, and drivers of real
graphics cards may still show problems. In particular, nobody has tried these yet:

* The new rendering features and the Vulkan renderer on a real graphics card.
* The new parts on Windows, macOS, Android or iOS.
* A real gamepad, a real input method and real headphones with the new input and audio features.
* The new networking over a real internet connection.

If you try one of them, please report what you find, also if it works.

## For authors

A test compiles the Java examples in these guides and checks the links between files. Examples in other languages, such
as Slang and Gradle, have to be tried by hand:

```bash
./gradlew :jme3-examples:test --tests '*GuideExamplesTest'
```

Its Javadoc tells how to write an example.
