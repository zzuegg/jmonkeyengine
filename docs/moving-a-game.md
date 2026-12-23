# Move an existing game over

A game made for jMonkeyEngine 3.10 should compile and run without changes. Do it in two steps: first switch
the engine and check that everything still works, then turn on new features one by one.

## 1. Use this engine

This fork is not on Maven Central, so your game has to use its source. Clone it next to your game. The new
parts are not on the `master` branch, which follows the official engine, but on the branch with these guides:

```bash
git clone -b claude/project-thread-vt3pkg https://github.com/zzuegg/jmonkeyengine.git
```

Then choose one of two ways.

**Build it together with your game.** Add one line to the `settings.gradle` of the game. Gradle then replaces
the jars of `org.jmonkeyengine` with this source, whatever version your `build.gradle` asks for:

```groovy
includeBuild '../jmonkeyengine'
```

[Slang shaders](slang-materials.md#turn-it-on) need a few more lines this way.

**Or install it once** in your local Maven repository:

```bash
cd jmonkeyengine
./gradlew publishToMavenLocal
```

Then add `mavenLocal()` as the first repository of the game, and use the version `3.10.0-SNAPSHOT`.

Building the engine needs JDK 17 or newer, as described in the [README](../README.md#how-to-build-the-engine-from-source).
Games still run on Java 11. If Gradle asks for an Android SDK, install one, for example with Android Studio.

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
| Terrain | Lights, highlights and normal maps on terrain are corrected, so terrain can look a bit different |

## 3. Turn on what you need

| You want | Do this | More |
|---|---|---|
| The Vulkan renderer | `settings.setRenderer(AppSettings.LWJGL_VULKAN)` | [Vulkan](vulkan.md) |
| Loading without pauses | `loadModelAsync` instead of `loadModel` | [Assets](assets.md) |
| Shorter updates of large scenes | `stateManager.attach(new MultiThreadingAppState())` | [Multi-threading](multi-threading.md) |
| Faster, steadier physics | `jme3-jolt` instead of `jme3-jbullet` in `build.gradle` | [Physics](physics.md) |
| Hundreds of characters | Put them into a `CrowdNode` | [Crowds](animation.md#crowds) |
| Reliable online play | `UdpNetwork` instead of `Network` | [Networking](networking.md) |

Your own GLSL shaders and `.j3md` files keep working, also with Vulkan. There is no need to port them to Slang.

## Check your own changes

[jme3-quality](../jme3-quality/README.md) compares this engine with the released one: pictures, speed, loading
of assets, and whether existing games still compile.
