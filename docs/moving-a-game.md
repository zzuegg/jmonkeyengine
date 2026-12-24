# Move an existing game over

A game made for jMonkeyEngine 3.10 should compile and run without changes. Do it in two steps: first switch
the engine and check that everything still works, then turn on new features one by one.

## 1. Use this engine

This fork is not on Maven Central, so your game has to use its source. Clone it next to your game. The new
parts are not on the `master` branch, which follows the official engine, but on the branch with these guides:

```bash
git clone --depth 1 -b inhouse https://github.com/zzuegg/jmonkeyengine.git
```

Keep `--depth 1`. The build takes its version from the tags in the repository, and with all of them it picks an old
one. Without them, the version is `3.10.0-SNAPSHOT`, as in these guides. Look for `Build Version` in the output of
Gradle if a game can't find the engine. `-PjmeVersionName=3.10.0-SNAPSHOT` sets it by hand.

Then choose one of two ways.

**Build it together with your game.** Add one line to the `settings.gradle` of the game. Gradle then replaces
the jars of `org.jmonkeyengine` with this source, whatever version your `build.gradle` asks for:

```groovy
includeBuild '../jmonkeyengine'
```

The engine is then built by the Gradle of your game, so use the version in the engine's
`gradle/wrapper/gradle-wrapper.properties`.

**Or install it once** in your local Maven repository:

```bash
cd jmonkeyengine
./gradlew publishToMavenLocal
```

Then add `mavenLocal()` as the first repository of the game, and use the version `3.10.0-SNAPSHOT`.

In both ways, [Slang shaders](slang-materials.md#turn-it-on) need a few more dependencies.

Building the engine needs JDK 17 or newer, as described in the [README](../README.md#how-to-build-the-engine-from-source).
Games still run on Java 11.

## 2. Check that the game still works

Run it before you turn on anything new. The renderer is still the one that your `AppSettings` choose.

If your game comes from a version before 3.10, read the
[release notes](https://github.com/jMonkeyEngine/jmonkeyengine/releases) of the versions in between first.
Most notably, 3.10 needs Java 11, opens windows with SDL instead of GLFW, and draws with OpenGL ES through
ANGLE unless you choose another renderer.

Many bugs of the original engine are fixed here. Look out for these changes if your game worked around them:

| Area | What changed |
|---|---|
| Gamepads | The ids of joysticks start at 0 and stay the same while they are connected |
| Gamepads | A stick counts once per frame. It counted double while it was moving, so controls can feel slower than you tuned them |
| Keys | `onAnalog` measures held keys correctly above 66 frames per second |
| Audio | Sounds are also updated while the game is paused or its `speed` is 0, and go on after the audio device changed |
| Audio | A sound that is `Playing` may have the channel -1: more sounds can play than are heard at once |
| Models | glTF files are read more exactly. Skinned meshes are placed by their joints, flat shading is used where normals are missing, and color textures with 16 bits are read as sRGB |
| Models | The parts of a skinned glTF model may hang somewhere else in the scene graph than before. Find them by name, not by their position |
| Lighting | Several mistakes of the `Lighting` material are fixed: colors that counted twice with single pass lighting per vertex, fog that got too dense with many lights, lights that were too weak on opaque objects, and a `HSVOffset` that did nothing |
| Lighting | A normal map on a mesh without tangents was almost black with the `Lighting` material. Now the mesh gets its normal light, but no bumps. To see the bumps, generate tangents: `MikktspaceTangentGenerator.generate(geometry)` |
| Lighting | Objects with a mirrored (negative) scale are lit correctly. If your game has its own copy of `Lighting.j3md`, add the line `MESH_VARYINGS` at the end of its `Defines` to get this and the change above |
| Lighting | Normal maps on objects and terrain with an uneven scale have their bumps on the right side. The light on them changes a little, or clearly if the scale is very uneven |
| Shadows | Objects that are scaled unevenly or animated no longer lose their shadows |
| Gamma | Surfaces that are rendered off screen get the right gamma correction |
| Terrain | Lights, highlights and normal maps on terrain are corrected, so terrain can look a bit different |

## 3. Turn on what you need

| You want | Do this | More |
|---|---|---|
| The Vulkan renderer | `settings.setRenderer(AppSettings.LWJGL_VULKAN)` | [Vulkan](vulkan.md) |
| Loading without pauses | `loadModelAsync` instead of `loadModel` | [Assets](assets.md) |
| Shorter updates of large scenes | `stateManager.attach(new MultiThreadingAppState())` | [Multi-threading](multi-threading.md) |
| Faster, steadier physics | `jme3-jolt` instead of `jme3-jbullet` in `build.gradle` | [Physics](physics.md) |
| Characters that find their way | Add `jme3-navigation` and build a `NavMesh` | [Navigation](navigation.md) |
| Hundreds of characters | Put them into a `CrowdNode` | [Crowds](animation.md#crowds) |
| Reliable online play | `UdpNetwork` instead of `Network` | [Networking](networking.md) |

Your own GLSL shaders and `.j3md` files keep working, also with Vulkan. There is no need to port them to Slang.

## If something looks different

Please report it. For work on the engine itself, [jme3-quality](../jme3-quality/README.md) compares it with the
released one: pictures, speed, loading of assets, and whether existing games still compile.
