# Assets and streaming

Everything still goes through the asset manager. Your `.j3o`, `.j3m`, `.gltf` and image files load as before.

## Load in the background

`loadModel` stops the game until the model is there. `loadModelAsync` returns at once, and calls you back when
the textures and meshes of the model are on the graphics card:

```java
assetManager.loadModelAsync("Models/Tank/tank.j3o")
        .onReady(tank -> rootNode.attachChild(tank))
        .onFailed(error -> System.err.println("No tank: " + error));
```

The files are read on other threads, and sent to the graphics card in small steps. The callbacks run on the
main thread, so they can change the scene.

Shaders are prepared as well, except those of `PBRLighting` and other materials that use light probes. A short pause
can remain when the first object with such a shader is drawn.

There are also `loadTextureAsync` and `loadMaterialAsync`, and `loadAssetAsync` for any `AssetKey`. Keep the
returned request for a loading screen, to cancel it, or to change what is loaded first:

<!-- given: float distance -->
```java
AssetRequest<Spatial> request = assetManager.loadAssetAsync(new ModelKey("Models/Tank/tank.j3o"), -distance);
float progress = request.getProgress();
request.setPriority(10f); // higher numbers first
request.cancel();
```

A game that extends `SimpleApplication` or `LegacyApplication` needs nothing else. Any other application must
call `assetManager.updateAsyncLoading(renderManager)` in each frame.

## See changes while the game runs

Turn on hot reload before anything is loaded. The asset folder of your project has to come before the classpath,
which holds copies of the same files:

```java
assetManager.unregisterLocator("/", ClasspathLocator.class);
assetManager.registerLocator("src/main/resources", FileLocator.class);
assetManager.registerLocator("/", ClasspathLocator.class);
assetManager.setHotReload(true);
```

The path is relative to the folder in which the game is started. Save a texture, material, shader or model, and
the running game shows it within a second. A file with an error
is reported in the log, and the last good version stays. Values that your code has set are kept.

Two things to know: files inside a JAR are not watched, and the parts and controls of an animated model are new
objects after a reload. Look them up again in `AssetEventListener.assetReloaded`. This is meant for
development, so leave it off in the released game.

## glTF

More files load, and they look closer to what their authors saw. Among the extensions are texture transforms,
material variants, instancing, visibility, compressed meshes, animated materials and KTX2 textures.

Clear coat, sheen, iridescence, anisotropy and glass work too, but only with [Slang](slang-materials.md). Without it,
they are left out without a message. Glass shows a bent image of what is behind it only when a frame graph
draws the scene, the new way to put together lighting and effects (`jme3test.post.TestFrameGraph`).

Models with material variants, such as a shoe in several colors, can be switched:

<!-- given: Spatial shoe -->
```java
Set<String> names = MaterialVariantControl.findVariants(shoe);
MaterialVariantControl.selectVariant(shoe, "blue");
```

Cameras are loaded and can move, but animations of their settings, such as the field of view, are not.

## Compressed textures

KTX2 files stay compressed on the graphics card, so they need much less memory than PNG or JPEG images. They
load like any other texture:

```java
Texture rock = assetManager.loadTexture("Textures/Rock.ktx2");
```

Create them on your development computer, in the folder of the engine:

```bash
./gradlew :jme3-ktx:compressTextures --args="--tiling /full/path/to/colors"
./gradlew :jme3-ktx:compressTextures --args="--normal --tiling /full/path/to/normal-maps"
```

This writes a `.ktx2` file next to each image. The default, `uastc`, has high quality and works everywhere.
`--encoding etc1s` makes very small files with visible losses. Use `--linear` for data such as roughness, and
`--normal` for normal maps, or they get the wrong brightness. For textures of glTF models and for cube maps, add
`--top-row-first`. Other options are listed when you start it
without files. `TextureCompressor` does the same from Java.

## Load texture detail when it is needed

Large worlds have more texture data than memory. Mark textures as streamed, and the engine first loads the
small versions, then the detail that the camera can see:

<!-- given: Material material -->
```java
TextureKey key = new TextureKey("Textures/Rock.ktx2");
key.setStreamed(true);
material.setTexture("BaseColorMap", assetManager.loadTexture(key));

TextureStreamer streamer = new TextureStreamer();
streamer.setMemoryLimit(256L * 1024 * 1024);
stateManager.attach(streamer);
```

For a glTF model with KTX2 textures, call `setStreamTextures(true)` on its `GltfModelKey`. Only KTX2 files with
mipmaps can be streamed. Others are loaded completely, as they are on renderers without
`Caps.TextureLevelStreaming`.

Call `Image.loadAllLevels()` before you read the pixels of a streamed texture.

## Levels of detail

`jme3-meshopt` prepares a model when you import it. Distant objects are then drawn with fewer triangles:

<!-- import java.io.File; given: -->
```java
Spatial model = assetManager.loadModel("Models/Teapot/Teapot.j3o");
new ModelOptimizer().optimize(model);
BinaryExporter.getInstance().save(model, new File("assets/Models/Teapot.j3o"));
```

This also adds a `LodControl` that chooses the level, and small groups of triangles called meshlets, which
`VisibilityBuffer`, an optional way to draw scenes with many triangles, uses to skip hidden parts. Do it once on
a development computer. The saved file loads
everywhere. Prepare a model before you batch it.

## Limits

* Creating KTX2 files and preparing models needs native code for Windows, Linux or macOS. Loading them doesn't.
* Tested without a real graphics card, and not on Android or iOS.
* KTX2 files with ready-made BC7, ETC2 or ASTC data can't be flipped while loading. They have to start with the
  bottom row, or with the top row for glTF models and cube maps. Otherwise they are upside down.
