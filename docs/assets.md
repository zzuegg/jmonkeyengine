# Assets and streaming

Everything still goes through the asset manager. Your `.j3o`, `.j3m`, `.gltf` and image files load as before.

## Load in the background

`loadModel` stops the game until the model is there. `loadModelAsync` returns at once, and calls you back when
the model can be drawn without a pause:

```java
assetManager.loadModelAsync("Models/Tank/tank.j3o")
        .onReady(tank -> rootNode.attachChild(tank))
        .onFailed(error -> System.err.println("No tank: " + error));
```

The files are read on other threads, and sent to the graphics card in small steps. The callbacks run on the
main thread, so they can change the scene.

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

Turn on hot reload before anything is loaded, and register the asset folder of your project first:

```java
assetManager.registerLocator("src/main/resources", FileLocator.class);
assetManager.setHotReload(true);
```

Save a texture, material, shader or model, and the running game shows it within a second. A file with an error
is reported in the log, and the last good version stays. Values that your code has set are kept.

Two things to know: files inside a JAR are not watched, and the parts and controls of an animated model are new
objects after a reload. Look them up again in `AssetEventListener.assetReloaded`. This is meant for
development, so leave it off in the released game.

## glTF

More files load, and they look closer to what their authors saw. Among the extensions are clear coat, sheen,
iridescence, anisotropy, transmission and volume (glass), texture transforms, material variants, instancing, visibility, compressed
meshes, animated materials and KTX2 textures.

Models with material variants, such as a shoe in several colors, can be switched:

<!-- given: Spatial shoe -->
```java
Set<String> names = MaterialVariantControl.findVariants(shoe);
MaterialVariantControl.selectVariant(shoe, "blue");
```

Glass needs [Slang](slang-materials.md). It only shows a bent image of what is behind it when the frame graph
draws the scene. Animated cameras are not loaded.

## Compressed textures

KTX2 files stay compressed on the graphics card, so they need much less memory than PNG or JPEG images. They
load like any other texture:

```java
Texture rock = assetManager.loadTexture("Textures/Rock.ktx2");
```

Create them on your development computer:

```bash
./gradlew :jme3-ktx:compressTextures --args="--tiling path/to/colors"
./gradlew :jme3-ktx:compressTextures --args="--normal --tiling path/to/normal-maps"
```

This writes a `.ktx2` file next to each image. The default, `uastc`, has high quality and works everywhere.
`--encoding etc1s` makes very small files with visible losses. Use `--linear` for data such as roughness, and
`--normal` for normal maps, or they get the wrong brightness. Other options are listed when you start it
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

This also adds a `LodControl` that chooses the level, and small groups of triangles called meshlets, which the
visibility buffer uses to skip hidden parts. Do it once on a development computer. The saved file loads
everywhere. Prepare a model before you batch it.

## Limits

* Creating KTX2 files and preparing models needs native code for Windows, Linux or macOS. Loading them doesn't.
* Tested without a real graphics card, and not on Android or iOS.
* KTX2 files with ready-made BC7, ETC2 or ASTC data can't be flipped. Create them with the bottom row first,
  as `compressTextures` does, or they are upside down.
