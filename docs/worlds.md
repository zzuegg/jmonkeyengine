# Worlds and effects

Large landscapes with plants, sky, clouds and sea, and effects such as particles and decals. The parts work alone or
together. `TerrainQuad`, `WaterFilter`, `SkyFactory` and `ParticleEmitter` are still there and unchanged.

Most effects here exist twice: as a technique for the [frame graph](lighting.md), and as a filter for a
`FilterPostProcessor`. Use the technique if you have a graph, because some features only work there.

Land and plants are in the module `jme3-terrain`, everything else is in `jme3-effects`, except for the particles, which
are in `jme3-core`. The example takes a texture from `jme3-testdata`. Use one of your own instead.

## Land, sea and sky

```java
public class WorldGame extends SimpleApplication {

    private StreamingTerrain terrain;

    public static void main(String[] args) {
        new WorldGame().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setMoveSpeed(50f);
        cam.setFrustumPerspective(60f, cam.getAspect(), 0.5f, 30000f);
        cam.setLocation(new Vector3f(0f, 60f, 0f));

        // Sky: moves the sun, and lights the scene to match
        DirectionalLight sun = new DirectionalLight();
        rootNode.addLight(sun);
        AtmosphereState sky = new AtmosphereState(assetManager, sun);
        EnvironmentProbeControl probe = new EnvironmentProbeControl(assetManager, 128);
        rootNode.addControl(probe);
        sky.setSkyProbe(probe);
        sky.setSunAngles(2f, 0.6f);
        stateManager.attach(sky);

        // Endless land, made up while the camera moves
        terrain = new StreamingTerrain("Land", new NoiseTileSource(128, 6, 3, 900f, 160f));
        terrain.setMaterial(createGround());
        terrain.setTextureRepeat(128f);
        terrain.setCamera(cam);
        terrain.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        rootNode.attachChild(terrain);

        Ocean ocean = new Ocean();
        ocean.setAtmosphere(sky.getAtmosphere());
        ocean.getWaves().getSpectrum().setWindSpeed(6f);

        CloudsTechnique clouds = new CloudsTechnique(sky.getAtmosphere());
        FrameGraph graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.SHADOWS, new CloudShadowTechnique(clouds)); // before the next one
        graph.addTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.setTechnique(RenderSlots.ATMOSPHERE, new AerialPerspectiveTechnique(sky.getAtmosphere()));
        graph.setTechnique(RenderSlots.CLOUDS, clouds);
        graph.setTechnique(RenderSlots.WATER, new OceanTechnique(ocean));
        graph.setTechnique(RenderSlots.EXPOSURE, new AutoExposure());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);
    }

    private Material createGround() {
        Material material = new Material(assetManager, "Common/MatDefs/Terrain/PBRTerrain.j3md");
        Texture color = assetManager.loadTexture("Textures/Terrain/PBR/Ground037_1K_Color.png");
        color.setWrap(Texture.WrapMode.Repeat);
        material.setTexture("AlbedoMap_0", color);
        material.setFloat("AlbedoMap_0_scale", 32f);
        material.setFloat("Roughness_0", 1f);
        material.setFloat("Metallic_0", 0f);
        material.setBoolean("HideTiling", true);
        return material;
    }

    @Override
    public void simpleUpdate(float tpf) {
        // Keep the camera above the ground. The height is not known before the first tiles arrive.
        Vector3f location = cam.getLocation();
        float ground = terrain.getHeight(new Vector2f(location.x, location.z));
        if (!Float.isNaN(ground) && location.y < ground + 2f) {
            cam.setLocation(location.setY(ground + 2f));
        }
    }
}
```

The land starts to load when the game starts, so the first frames show only sea and sky.
The shadows of the sun end 200 units from the camera. `setDistance` changes that.

## Terrain

`StreamingTerrain` keeps only the surroundings of the camera in memory. The rest comes from a source:

| Source | Use |
|---|---|
| `NoiseTileSource` | Endless land from a number |
| `HeightMapTileSource` | A height map that is in memory |
| `ImageGridTileSource` | Many height maps next to each other, for example from a terrain tool. Save them as tiles |
| `AssetTileSource` | A folder of tiles in your assets, for large worlds |
| Your own `TerrainTileSource` | Anything else. It is called from background threads |

`AssetTileSource.save` writes the folder, for example from a height map:

```java
import com.jme3.terrain.streaming.*;
import java.io.File;
import java.io.IOException;

public class SaveIsland {

    static void save(float[] heights) throws IOException {
        TerrainTileSource source = new HeightMapTileSource(heights, 128); // tiles of 128 x 128
        AssetTileSource.save(source, new File("assets/Terrains/Island"), 0.01f); // exact to 0.01
    }
}
```

For a world that is made of many images, use this source instead. It never needs all of them in memory:

<!-- given: java.io.File folder -->
```java
ImageGrid images = new ImageGrid("HeightMaps/island_x%d_y%d.png", 16, 16); // columns and rows
images.setFirstNumber(1);                                                   // the first file is island_x1_y1.png
TerrainTileSource source = new ImageGridTileSource(assetManager, images, 128, 0f, 900f); // black and white in units

AssetTileSource.save(source, folder, 0.02f);
```

Use 16-bit PNG files, or .raw files with 16-bit heights. With 8 bits, mountains get steps. `ImageGridWeightSource` does the
same for painted textures.

Then load the folder with `new AssetTileSource(assetManager, "Terrains/Island")`. A height map must be a square with 256, 512,
1024 and so on samples on each side, or one more.

* The material definitions in `Common/MatDefs/Terrain` work. `HideTiling` hides that textures repeat.
* Change the ground with `setHeight` and `adjustHeight`. The changes are saved with the terrain.
* `collideWith` finds the ground for rays and bounding volumes, as far as it is loaded.

Textures are painted with alpha maps, which tell how strong each layer is. For large terrain, stream them too, instead
of setting `AlphaMap` in the material:

<!-- given: StreamingTerrain terrain, com.jme3.terrain.streaming.TerrainTileSource source, Texture alphaMap, java.io.File folder -->
```java
ImageWeightSource painted = new ImageWeightSource(source, alphaMap.getImage());
AssetWeightSource.save(painted, source, folder);  // once, in a tool. It can be the folder of the heights

terrain.setWeightSource(new AssetWeightSource(assetManager, "Terrains/Island"));
```

`terrain.getLayerWeights(position, 0)` then tells how strong the first four layers are, for example to choose the sound
of steps. Plants can grow where a layer is painted: `grass.addMask(new TerrainLayerMask(terrain, 1), false)`.

## Grass, trees and rocks

<!-- given: StreamingTerrain terrain, Spatial pine -->
```java
GrassTuft tuft = new GrassTuft();
VegetationType grass = new VegetationType("grass");
grass.addModel(tuft.create(assetManager, 3), 20f); // 3 segments for each blade, up to 20 units away
grass.addModel(tuft.create(assetManager, 1), 90f);
grass.setDensity(5f);                              // for each square unit
grass.setHeightRange(2f, 500f, 5f);                // not in the sea
grass.setSlopeRange(0f, 0.7f, 0.2f);
grass.setThinningStart(0.2f);
grass.setAlignment(VegetationType.Alignment.Shear);

VegetationType trees = new VegetationType("trees");
trees.addModel(pine, 80f);
trees.setImpostor(new ImpostorBaker(assetManager).bake(renderManager, pine), 1500f); // flat pictures far away
trees.setDensity(0.02f);
trees.setHeightRange(5f, 120f, 20f);
trees.setPatches(120f, 0.5f);                      // forests with clearings

Vegetation vegetation = new Vegetation("Plants", assetManager, terrain);
vegetation.addType(grass);
vegetation.addType(trees);
vegetation.setCamera(cam);
rootNode.attachChild(vegetation);
```

Plants grow at the same places in every run. They work on a `TerrainQuad` too, but not on a `TerrainGrid`. After you
have changed the ground, call `refresh` with the area. Baking an impostor takes time, so do it once and save it as
`.j3o`.

Nothing collides with plants. If the player should bump into trees, place those yourself.

## Sky, air and clouds

`AtmosphereState` draws the sky and sets the color of the sun. If your materials are `Lighting` instead of
`PBRLighting`, call `setPhysicallyBasedLight(false)`, and use `setSkyLight` with an `AmbientLight` instead of a probe.

The sky is much brighter than a screen, so it needs tone mapping.

| Effect | Technique | Filter |
|---|---|---|
| Distant things fade into the air | `AerialPerspectiveTechnique` | `AerialPerspectiveFilter` |
| Clouds | `CloudsTechnique` | `CloudsFilter` |
| Shafts of light behind mountains | `AirShadowTechnique` | `AirShadowFilter` |
| Shadows of clouds | `CloudShadowTechnique`, in the slot of `CascadedSunShadows` and before it | none |

`AirShadowTechnique` goes after the water: `graph.addTechnique(RenderSlots.WATER, new AirShadowTechnique(...))`.
If there is an ocean, call its `setSeaLevel(0f)`. If the camera flies above the clouds, put
`CloudsTechnique` into `RenderSlots.VOLUMETRICS`.

<!-- given: AtmosphereState sky, CloudsTechnique clouds -->
```java
sky.getAtmosphere().getParameters().setHaze(4f); // 1 is a clear day
clouds.getParameters().setCoverage(0.6f);
```

### Moon and stars

A sky has no moon and no stars until you add a `NightSky`:

<!-- given: AtmosphereState sky -->
```java
NightSky night = new NightSky();
night.setMoonDirection(new Vector3f(0.3f, 0.5f, -0.8f)); // full if the sun is on the other side
night.setMoonBrightness(0.02f); // relative to the sun
sky.getAtmosphere().setNightSky(night);
```

There is one light for day and night. When the sun is about 8 degrees below the horizon, the `DirectionalLight` of
`AtmosphereState` moves to the moon. It is dark at that moment, so nothing jumps. Shadows, clouds, haze and the ocean
follow this light, and you don't have to change them. If you move your own light, take `getLightDirection` and
`getLightColor` of the `Atmosphere` instead of those of the sun.

The stars turn with `setStarRotation`, not by themselves. `AutoExposure` makes a night almost as bright as a day:
`setLimits(-6f, 2f)` keeps it dark.

## Ocean

One unit is one meter. Boats float on the waves, and the hull stays dry inside:

<!-- given: Ocean ocean, Node boat -->
```java
OceanFloatControl floating = new OceanFloatControl(ocean.getWaves(), 5f, 2f); // length and width
boat.addControl(floating);
ocean.addDryVolume(HullVolume.attachTo(boat));
ocean.setWaterType(WaterType.Tropical);
ocean.setShadowDistance(200f); // shadows on the water, off by default
```

The model has to point along its Z axis. The control replaces its rotation in every frame, so turn the boat with
`floating.setHeading(angle)`.

For a boat with physics, `ocean.getWaves().getHeight(x, z)` tells the height of the water. The camera can go below the
surface. Without a frame graph, add `new OceanFilter(ocean)` to the `FilterPostProcessor`, before all
other filters except for the `AerialPerspectiveFilter`, which comes first.

## Particles

`GpuParticleEmitter` creates and moves particles on the graphics card, so a hundred thousand are no work for the
processor. It is an object of the scene like the old emitter:

```java
GpuParticleEmitter sparks = new GpuParticleEmitter("Sparks", assetManager, 20_000);
sparks.setLifetime(1f, 3f);
sparks.setParticlesPerSec(6_000f); // times the longest lifetime, this must fit into the 20,000
sparks.setInitialVelocity(new Vector3f(0f, 8f, 0f));
sparks.setVelocityVariation(0.3f);
sparks.setGravity(new Vector3f(0f, 9.81f, 0f));
sparks.setSizeOverLife(ParticleCurve.linear(0.05f, 0.01f));
sparks.setColorOverLife(ParticleGradient.of(ColorRGBA.Yellow, ColorRGBA.Red));
sparks.setCollisionEnabled(true);
rootNode.attachChild(sparks);
```

As with `ParticleEmitter`, a positive Y in the gravity pulls particles down. `GpuParticleEmitter.fromParticleEmitter`
converts an existing emitter.

**Collisions and soft edges need the depth of the scene.** Put `new GpuParticlesTechnique()` into
`RenderSlots.PARTICLES`, or add `new TranslucentBucketFilter(true)` to your `FilterPostProcessor`. Particles only
collide with what is visible in the picture.

`jme3test.effect.TestGpuParticles` has fire, smoke and trails.

## Decals

Bullet holes, dirt, footprints and signs. A decal is a box that puts a picture on everything inside it:

<!-- given: FrameGraph graph, Texture picture, CollisionResult hit -->
```java
graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());

Material holes = new Material(assetManager, Decal.MATERIAL);
holes.setTexture("ColorMap", picture);

Decal hole = new Decal("Hole", holes, 0.2f, 0.2f, 0.1f);
hole.placeOn(hit.getContactPoint(), hit.getContactNormal(), 0f);
hole.setLifetime(60f, 5f); // gone after a minute, fading in the last 5 seconds
rootNode.attachChild(hole);
```

Use one material for many decals, with their pictures in one texture (`setAtlasTile`). `DecalLayers.receiveNone` keeps
them off a character. Without deferred lighting, or with `DecalFilter`, decals work too, but shadows may be missing on
them. With deferred lighting, objects that it draws with their own shaders get no decals, for example terrain with
`TerrainLighting`.

## Limits

* Ocean, particles, clouds, decals and vegetation need OpenGL 3.3, OpenGL ES 3.0 or Vulkan. `Clouds`, `Atmosphere` and
  `GpuParticleEmitter` have a method `isSupported` to ask before you use them.
* Fog, clouds and air are drawn before transparent objects, so distant ones look too clear. With `CloudsTechnique` in
  `VOLUMETRICS`, clouds can also cover transparent objects that are closer.
* Ray traced techniques don't know the shape of a `StreamingTerrain`, and don't see plants.
* The classes for physics have no shape for `StreamingTerrain` yet.
* `Lighting` materials get no light from the night sky without `setSkyLight`. The moon doesn't move by itself.
* Thin grass can shimmer without anti-aliasing. `TemporalAntiAliasing` helps, also while the wind moves the plants.
* There are no measurements on real graphics cards. Clouds, dense grass and the ocean are the parts to watch.
