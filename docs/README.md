# Guides

This fork is jMonkeyEngine 3.10 with a Vulkan renderer, modern lighting, a user interface toolkit and more.
Your existing game keeps working: the new parts are optional, and each one is turned on by itself.

**Start here:** [Move an existing game over](moving-a-game.md)

## What is new

| Area | In short | Guide |
|---|---|---|
| Vulkan | A second renderer beside OpenGL. Same scenes, materials and shaders | [Vulkan](vulkan.md) |
| Shaders | Write shaders once in Slang, for Vulkan, OpenGL and OpenGL ES | [Slang materials](slang-materials.md) |
| Lighting | Choose how a scene is lit: hundreds of lights, soft shadows, reflections, fog, bloom, and techniques of your own | [Frame graph and lighting](lighting.md) |
| Assets | Load in the background, reload changed files, stream textures, more of glTF, KTX2, levels of detail | [Assets and streaming](assets.md) |
| Animation | State machines, blending, feet on stairs, swinging tails, crowds | [Animation and crowds](animation.md) |
| Worlds and effects | Endless terrain, forests, sky and clouds, ocean, particles, decals | [Worlds and effects](worlds.md) |
| User interfaces | Menus, game displays, panels in the 3D world, editors | [User interfaces](user-interfaces.md) |
| Navigation | Characters find their way through levels and terrain | [Navigation](navigation.md) |
| Physics | Jolt Physics behind the classes you know | [Physics with Jolt](physics.md) |
| Networking | One encrypted UDP connection, objects in sync, prediction, finding and joining games | [Networking](networking.md) |
| Audio and input | Volume groups, sounds behind walls, text input, menus with a gamepad | [Audio and input](audio-and-input.md) |
| Threads | Update controls and app states on all processor cores | [Multi-threading](multi-threading.md) |

The areas with the most changes at the moment are lighting, user interfaces and worlds. Their guides describe what works
today, and new parts will be added.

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
