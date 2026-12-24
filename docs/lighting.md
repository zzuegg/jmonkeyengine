# Frame graph and lighting

A frame graph draws a view port in steps, and each step has a slot. You choose which technique goes into a slot:
another kind of lighting, another bloom, or one of your own. Techniques find what they need from each other, so
changing one is a single line.

It is optional. A view port without a graph works as before, and a new graph without techniques draws the same
picture.

Most techniques are in the module `jme3-effects`. The example takes its light probe from `jme3-testdata`. Use one of
your own instead.

## A scene with modern lighting

```java
public class LightingGame extends SimpleApplication {

    public static void main(String[] args) {
        new LightingGame().start();
    }

    @Override
    public void simpleInitApp() {
        DirectionalLight sun = new DirectionalLight(
                new Vector3f(-1f, -0.8f, -0.6f).normalizeLocal(), new ColorRGBA(4f, 3.6f, 3f, 1f));
        rootNode.addLight(sun);
        LightProbe probe = (LightProbe) assetManager.loadAsset("Scenes/LightProbes/quarry_Probe.j3o");
        probe.getArea().setRadius(1000f);
        rootNode.addLight(probe);

        add(new Box(20f, 0.1f, 20f), ColorRGBA.LightGray, 0f, -0.1f, 0f);
        add(new Sphere(32, 32, 1f), ColorRGBA.Orange, -1.2f, 1f, 0f);
        add(new Box(1f, 1f, 1f), ColorRGBA.Cyan, 1.2f, 1f, 0f);
        rootNode.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        cam.setLocation(new Vector3f(0f, 3f, 8f));
        cam.lookAt(new Vector3f(0f, 1f, 0f), Vector3f.UNIT_Y);

        FrameGraph graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new GroundTruthAmbientOcclusion());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);
    }

    private void add(Mesh mesh, ColorRGBA color, float x, float y, float z) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.6f);
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        rootNode.attachChild(geometry);
    }
}
```

Give `setTechnique` alternatives after the first technique, like `ForwardLighting` here. The graph uses the first one
that the computer supports. If it supports none, the slot stays empty. Only the `LIGHTING` slot then gets
`ForwardLighting`, which works everywhere.

The graph changes to an alternative without a message. If a picture isn't what you expect, ask after the first frame
which technique is in use, for example with `graph.getTechnique(RenderSlots.SHADOWS)`. It returns the first
technique of the slot, or null if none is supported, and `graph.describe(viewPort)` names all of them. Often only the
[Slang compiler](slang-materials.md#turn-it-on) is missing.

The slots have a fixed order, whatever the order of your calls is. Techniques within one slot run in the order in which
you added them. You can change the graph while the game runs:

<!-- given: FrameGraph graph, DirectionalLight lamp -->
```java
graph.setTechnique(RenderSlots.BLOOM, new FftBloom(), new MipBloom()); // replace
graph.setTechnique(RenderSlots.BLOOM, null);                          // empty the slot
graph.addTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(lamp)); // one more in this slot
graph.getTechnique(ToneMapping.class).setExposure(0.5f);              // change a setting
System.out.println(graph.describe(viewPort));                         // after the first frame: all steps
```

## Which technique for what

| Slot | Techniques |
|---|---|
| `GEOMETRY` | `GBufferGeometry`, or `VisibilityBuffer` for scenes with very many objects and triangles. That one needs the [Slang compiler](slang-materials.md#turn-it-on), so name `GBufferGeometry` as the alternative. With Vulkan, `setMeshShaders(true)` draws with mesh shaders if the graphics card has them. The picture is the same, so measure which one is faster. The slot can stay empty for `DeferredLighting`, which then fills it by itself |
| `SHADOWS` | `CascadedSunShadows` for one light such as the sun, up to 200 units away (`setDistance`), `LampShadows` for point, spot and area lights, `RayTracedShadows` for up to four lights, `RayTracedLampShadows` for all lamps |
| `GLOBAL_ILLUMINATION` | `ProbeGlobalIllumination`: light that surfaces reflect onto each other. `ScreenSpaceGlobalIllumination`: the same for what is in the picture. [Both together](#bounced-light) look best |
| `LOCAL_REFLECTIONS` | `LocalReflections`: rooms reflect themselves, with one light probe for each |
| `AMBIENT_OCCLUSION` | `GroundTruthAmbientOcclusion`, `FastAmbientOcclusion` for slow and mobile hardware, `RayTracedAmbientOcclusion` |
| `LIGHTING` | `ForwardLighting` (the default), `ForwardPlusLighting`, `DeferredLighting` |
| `SUBSURFACE_SCATTERING` | `SubsurfaceScattering`: soft light in skin, wax and leaves. `DiscSubsurfaceScattering`: the same with less memory |
| `REFLECTIONS` | `ScreenSpaceReflections`, `RayTracedReflections`, and `PlanarReflections` for [mirrors and polished floors](#mirrors-and-polished-floors) |
| `VOLUMETRICS` | `VolumetricLight`: fog with beams of light. `HeightFog`: the same for the sun alone, and [much cheaper](#fog) |
| `ANTI_ALIASING` | `TemporalAntiAliasing`: the calmest picture, from several frames. `Smaa`, `Fxaa`: [only smooth edges](#smooth-edges-without-blur). `SpatialUpscaling`: only [upscales](#more-frames-per-second-with-upscaling), which the others do too |
| `DEPTH_OF_FIELD` | `DepthOfField`: blurs what is not in focus. `FastDepthOfField` takes less time and has softer highlights |
| `MOTION_BLUR` | `MotionBlur`: blurs what moves. `FastMotionBlur` takes less time, but moving objects keep a sharp outline |
| `EXPOSURE` | `AutoExposure`: adapts to dark and bright places, like eyes do. `AverageExposure`: simpler, for older hardware. `CameraExposure`: fixed, with f-stop, exposure time and ISO |
| `BLOOM` | `MipBloom` (fast), `FftBloom` (with the streaks of a lens), `ThresholdBloom` (a strong glow only around bright things, like neon) |
| `LENS_FLARES` | `LensFlares`: reflections of bright lights inside the lens |
| `COLOR_GRADING` | `ColorGrading`: white balance, contrast, and colors for shadows and highlights |
| `TONE_MAPPING` | `ToneMapping`, with the curves AGX, AGX_PUNCHY, ACES, NEUTRAL, FILMIC, REINHARD and CLAMP. `LocalToneMapping`: the same curves, and also shows details in shadows and highlights at the same time |
| `SHARPENING` | `Sharpening`: takes back the small blur of anti-aliasing, upscaling and movement |
| `FINISHING` | `ColorLookup`: a look from a `.cube` file |
| `LENS_EFFECTS` | `LensEffects`: vignette, color fringes and film grain |

[Worlds and effects](worlds.md) has the techniques for air, clouds, water, particles and decals.

### Quality

One line sets how much time all techniques may take, for example from the settings menu of your game. A technique can
have its own quality, and values that you set one by one stay as they are:

<!-- given: FrameGraph graph -->
```java
graph.setQuality(Quality.HIGH);                                     // LOW, MEDIUM (the default), HIGH, ULTRA
graph.getTechnique(LampShadows.class).setQuality(Quality.LOW);      // only this one
graph.getTechnique(CascadedSunShadows.class).setMapSize(4096);      // stays, whatever the quality is
```

`TechniqueCatalog` lists the choices for each slot, so a menu can offer them without knowing the classes. You can add
your own:

<!-- given: FrameGraph graph, Renderer renderer -->
```java
for (TechniqueCatalog.Choice choice : new TechniqueCatalog().getChoices(RenderSlots.BLOOM)) {
    if (choice.isSupported(renderer)) {
        System.out.println(choice.getName()); // choice.use(graph) puts it into the slot
    }
}
```

`jme3test.post.TestTechniqueCatalog` has such a menu, to compare everything in one scene.

### Many lights

`ForwardPlusLighting` and `DeferredLighting` both allow hundreds of point and spot lights. **Give each light a
radius**, because a light without one is computed for every pixel.

* `DeferredLighting` lights each pixel once. Screen space reflections, contact shadows and the best ambient
  occlusion need it.
* `ForwardPlusLighting` needs less memory and works with all features of the materials.

Attach lights to the root node if you can. Deferred lighting works for the largest group of objects that have the same
lights and light probes. All others are drawn with their own shaders, without reflections, contact shadows and decals.

`jme3test.light.TestDeferredLighting` switches between them, with 300 lights.

Shadows for these lights are one more line. The maps are kept until a lamp or an object near it moves, so hundreds of
lamps are possible. Objects need the shadow mode `Cast` or `CastAndReceive`:

<!-- given: FrameGraph graph -->
```java
graph.addTechnique(RenderSlots.SHADOWS, new LampShadows());
```

Where the map of a lamp is much too coarse, the parts of it that the screen shows get a higher resolution. So the shadow
of a large lamp stays sharp close to the camera. That costs some time per pixel, and `setTiled(false)` turns it off.
Small lamps and lamps that move all the time only have the coarser maps.

### Shadows of the sun across a landscape

<!-- given: FrameGraph graph, DirectionalLight sun -->
```java
CascadedSunShadows shadows = new CascadedSunShadows(sun);
shadows.setDistance(1000f);
shadows.setTiled(true);
graph.setTechnique(RenderSlots.SHADOWS, shadows);
```

The further shadows reach, the blurrier they get close to the camera. `setTiled(true)` renders finer parts of the maps
where the screen shows something. It is meant for a sun that stands still or moves in steps that are more than a second
apart. While the sun moves all the time, you get the same shadows as without it. It needs `DeferredLighting` and 64 MB
more memory for each view port.

The parts are kept as long as nothing in them changes. Materials that move vertices in their shader, such as leaves in
the wind, need a technique named `MotionVectors`, or their shadows stand still. After you change the alpha map of a
material, call `shadows.refreshStaticObjects()`.

### Lights with a size

An `AreaLight` is a rectangle, a disk, a ball or a tube. Its reflections have its shape, and light near it is soft. Use it
for windows, screens, ceiling panels and neon tubes, with `DeferredLighting` or `ForwardPlusLighting`:

<!-- given: Node rootNode -->
```java
AreaLight window = new AreaLight(AreaLight.Shape.Rectangle, 2f, 1.5f);
window.setPosition(new Vector3f(0f, 2f, -3f));
window.setDirection(Vector3f.UNIT_Z, Vector3f.UNIT_Y);
window.setColor(ColorRGBA.White.mult(4f)); // the brightness of the area
rootNode.addLight(window);
```

The light itself is invisible. Add a mesh with the material `Unshaded` and the same color if players can see it. `jme3test.light.TestAreaLights`
shows all shapes.

`LampShadows` also give them soft shadows, which follow the shape of the light: sharp where an object touches the ground,
and softer further away from it. One light takes about nine times as long as the shadow of a point light, so choose the
important ones with `setLightFilter` if there are many. [Ray tracing](#ray-tracing) can do more of them.

### Reflections

<!-- given: FrameGraph graph -->
```java
graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections(), new ScreenSpaceReflections());
```

Only objects that `DeferredLighting` lights itself show these reflections. Screen space reflections can only show
what is in the picture. Light probes fill in the rest, so they should look like the surroundings. In buildings, add
[`LocalReflections`](#rooms-that-reflect-themselves), and both kinds use the light probe of the right room.

### Mirrors and polished floors

Flat surfaces can reflect everything exactly, also what is outside of the picture or hidden in it:

<!-- given: FrameGraph graph, Spatial floor -->
```java
graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
graph.setTechnique(RenderSlots.REFLECTIONS, new PlanarReflections());
graph.addTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections()); // for everything else

floor.addControl(new FlatMirror());
```

The material decides how the mirror looks. Give it a low `Roughness`, and a `Metallic` of 1 for a mirror made of glass or
metal. Rougher ones are blurry, more so for things that are farther away from them. Above a roughness of 0.6 the light
probes are used instead (`setMaxRoughness`).

The scene is drawn once more for each plane with a mirror in view, so use few of them. Objects in the same plane count
once, such as the tiles of a floor. By default the two closest planes reflect (`setMaxMirrors`, or by the quality). To
save more time, give the mirrors a simpler frame graph with `setFrameGraph`. That is also the place to add an
[atmosphere, clouds or water](worlds.md) to them. A mirror that is seen in a mirror shows its light probes, and there is
no fog on the way from a mirror to what it shows. `jme3test.light.TestPlanarReflections` shows a floor and a mirror.

### Rooms that reflect themselves

A light probe is a picture of the surroundings. Normally an object uses the closest probes for all of its surface, so a
floor through several rooms reflects the wrong things. With `LocalReflections` each pixel uses the probe of its room, and
the reflections are where they belong:

<!-- given: FrameGraph graph, Node rootNode -->
```java
graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
graph.setTechnique(RenderSlots.LOCAL_REFLECTIONS, new LocalReflections());

// The space between the walls: center, and half of the size
BoundingBox room = new BoundingBox(new Vector3f(0f, 1.5f, 0f), 3f, 1.5f, 4f);
rootNode.addLight(LocalReflections.createRoomProbe(renderManager, assetManager, room, rootNode));
```

Do this for each room when the scene is complete, and add one more probe with a large area for everything outside. End
the areas at the inner sides of the walls. Reflections fade over 0.3 units outside of an area, so doors look right.
Change that with `setBlendDistance`. If an area lies in another one, the inner one counts. 32 probes can be in use at
once, those near the camera first (`setMaxProbes`).

It works with `DeferredLighting` and `ForwardPlusLighting`, also for transparent objects. Objects that are not in the
G-buffer need the material `PBRLighting`, or one that reads the probes in the same way (see `LocalReflections.slang` or
`.glsllib`). Objects with other materials, and those below nodes with light probes of their own, use the closest probes
as before. `jme3test.light.TestLocalReflections` shows three rooms.

### Bounced light

<!-- given: FrameGraph graph -->
```java
graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
```

Light reflected by walls and floors, light of glowing objects and light of the sky, without anything to prepare. Lights
and objects can move, and no ray tracing is needed. Lamps and area lights do not shine through walls here, also without
`LampShadows`. All lighting techniques show bounced light, also on transparent objects. Objects that are not in the
G-buffer need `PBRLighting`, `Lighting`, or a material that reads it (see `GlobalIllumination.slang` or `.glsllib`).
Walls should be at least a fifth as thick as the distance between probes (`setSpacing`), or light comes through.

Large scenes with many plants and props take long until their light is complete. `setSmallestObject` leaves small objects
out: they are lit, but reflect nothing. `setFilter` does the same for objects of your choice. Meshes with levels of detail
are drawn with a coarse one, as long as its triangles are smaller than the distance between probes.

`ScreenSpaceGlobalIllumination` takes the light from the picture instead. It draws nothing again, so the number of
objects does not matter, and small objects count too. But light is missing if its source is outside of the picture or
behind something. It can also add these small objects to the light probes:

<!-- given: FrameGraph graph -->
```java
graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
graph.addTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ScreenSpaceGlobalIllumination());
```

It darkens corners by itself. A technique in `AMBIENT_OCCLUSION` adds smaller details, and nothing gets dark twice.
With `ForwardPlusLighting` or `ForwardLighting` it needs `GBufferGeometry` in the slot `GEOMETRY`, and does not darken
corners. Without a G-buffer it does nothing, and the log says so.
`jme3test.light.TestGlobalIllumination` switches between all three.

### Skin, wax and leaves

Light enters these materials and leaves them nearby, which makes them look soft. Ears and leaves glow with the sun behind
them. It needs `DeferredLighting` and the material `PBRLighting`:

<!-- given: FrameGraph graph, Material material -->
```java
graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, new SubsurfaceScattering());

material.setFloat("Subsurface", 1f);
material.setInt("SubsurfaceProfile", SubsurfaceScattering.SKIN);
material.setFloat("SubsurfaceTranslucency", 0.7f); // for thin parts
```

A `SubsurfaceMap` makes parts of an object different: red is the strength, green lets light through. The sizes are real
ones for a world in which a unit is a meter. For others, and for small characters, use `setScale`.
`jme3test.light.TestSubsurfaceScattering` shows skin, wax, marble and leaves.

`DiscSubsurfaceScattering` is another way to do the same, with the same settings. It needs less than half of the
memory, and bright spots very close to the camera are smoother.

### Fog

<!-- given: FrameGraph graph -->
```java
VolumetricLight fog = new VolumetricLight();
fog.setDensity(0.02f);
graph.setTechnique(RenderSlots.VOLUMETRICS, fog);

FogVolume mist = new FogVolume("Mist", FogVolume.Shape.Box, new Vector3f(10f, 1f, 10f));
mist.setDensity(0.2f);
rootNode.attachChild(mist);
```

With `CascadedSunShadows` in the graph, the sun throws beams through windows and trees. `LampShadows` do the same for
lamps and area lights, and `CloudShadowTechnique` for gaps between clouds. The fog ends 100 units from the
camera, which `setDistance` changes. If there is an [ocean](worlds.md#ocean), call `fog.setSeaLevel(0f)`.

`HeightFog` is a cheaper choice with the same settings, for landscapes and slow computers:

<!-- given: FrameGraph graph -->
```java
HeightFog haze = new HeightFog();
haze.setDensity(0f);              // the same everywhere
haze.setHeightFog(0.05f, 0f, 5f); // on the ground: density, height of the ground, how high it reaches
graph.setTechnique(RenderSlots.VOLUMETRICS, haze);
```

Lamps don't light it, and it ignores `FogVolume` objects. Its shafts of sunlight come from `CascadedSunShadows`. Without
them, they come from the picture, so an object outside of the picture casts none. `setShafts(HeightFog.Shafts.OFF)`
leaves them out. `jme3test.light.TestVolumetricLight` switches between both kinds of fog.

### Depth of field and motion blur

<!-- given: FrameGraph graph -->
```java
DepthOfField depthOfField = new DepthOfField(); // focuses on the center of the picture
depthOfField.setFStop(0.5f);                    // smaller blurs more
graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, depthOfField);
graph.setTechnique(RenderSlots.MOTION_BLUR, new MotionBlur());
```

The blur is that of a real camera, for a world in which a unit is a meter. Set the scale with `setUnitsPerMeter` if yours
is different. For scenes that you direct yourself, set a fixed focus with `setFocusDistance`. When the camera jumps to
another place, call `resetFocus()` on the depth of field and `reset()` on the motion blur, or the first picture there is
smeared.

Give players a switch for motion blur, because some feel sick from it: `motionBlur.setEnabled(false)`.
`jme3test.post.TestCameraEffects` shows both.

For slower computers there are `FastDepthOfField` and `FastMotionBlur`, with the same settings except the shape of the
aperture. They fit into the same slots.

### Lens flares, vignette, color fringes and film grain

<!-- given: FrameGraph graph -->
```java
graph.setTechnique(RenderSlots.LENS_FLARES, new LensFlares());

LensEffects lens = new LensEffects();
lens.setVignette(0.4f);   // 40 % less light at the corners
lens.setFringes(0f);      // no color fringes
lens.setGrain(0.02f);
graph.setTechnique(RenderSlots.LENS_EFFECTS, lens);
```

Everything that is much brighter than the rest of the picture gets lens flares, so lights need no setup. Use them together
with `ToneMapping`. `LensEffects` does its three effects in one pass, after anti-aliasing and sharpening. Grain
practically never makes the picture brighter or darker, and changes 24 times a second at all frame rates.

### Color grading

<!-- given: FrameGraph graph -->
```java
ColorGrading grading = new ColorGrading();
grading.setTemperature(8500f);                             // warmer, below 6500 is colder
grading.setContrast(1.15f);
grading.setShadows(new ColorRGBA(0.8f, 1f, 1.25f, 1f));    // blue shadows
graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
```

All settings can change in every frame, for example to fade to another mood. The contrast keeps middle gray, and takes
`AutoExposure` into account. If you make the picture brighter with `ToneMapping.setExposure` instead, tell the grading
with `setMiddleGray`: half of the default 0.18 for an exposure of 1.

To use a look from a program for photos or videos, save it as a three-dimensional `.cube` file. It must be made for normal
sRGB pictures, not for the logarithmic colors of film cameras:

<!-- given: FrameGraph graph, AssetManager assetManager -->
```java
ColorLookup look = new ColorLookup(assetManager.loadTexture("Looks/Night.cube"));
look.setStrength(0.7f);
graph.setTechnique(RenderSlots.FINISHING, look);
```

`jme3test.post.TestCameraEffects` shows both.

### Ray tracing

Ray traced techniques need the [Vulkan renderer](vulkan.md), the [Slang compiler](slang-materials.md#turn-it-on) and a
graphics card that supports ray tracing, so always name an alternative. To see the picture that other players get,
start with `-Djme.vulkan.rayTracing=false`.

<!-- given: FrameGraph graph, DirectionalLight sun, ProbeGlobalIllumination illumination -->
```java
graph.setTechnique(RenderSlots.SHADOWS, new RayTracedShadows(sun), new CascadedSunShadows(sun));
graph.addTechnique(RenderSlots.SHADOWS, new RayTracedLampShadows(), new LampShadows());
illumination.setSource(new RayTracedProbeSource()); // draws the surroundings of probes without ray tracing
```

`RayTracedLampShadows` gives soft shadows to all point, spot and area lights on objects that `DeferredLighting` lights
itself. The number of rays does not depend on the number of lamps, and all of them can move. A mesh around a lamp, such as
a light bulb, needs the shadow mode `Off`, or it blocks the light. With it, no lamps shine through ears and leaves from
behind, as they do with `LampShadows`.

### More frames per second with upscaling

`TemporalAntiAliasing` can make the full picture from several frames with fewer pixels. All techniques before it then have
much less to do. Text and the GUI keep the full resolution:

<!-- given: FrameGraph graph -->
```java
graph.setRenderScale(0.67f); // of the width and height, so less than half of the pixels
graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
```

Pictures that stand still or move slowly look nearly like the full resolution. Fast movement is a bit softer, and very
thin lines can get lost in it. Start with 0.67, and don't go below 0.5. On OpenGL ES, textures stay softer.

`Smaa` and `Fxaa` also fill the full resolution. They use only one frame, so nothing can leave a trail, but the picture has
fewer details and flickers more. With [multisampling](#smooth-edges-without-blur), use `SpatialUpscaling` instead, because
the edges are smooth already. `Sharpening` makes all of these crisper:

<!-- given: FrameGraph graph -->
```java
graph.setTechnique(RenderSlots.SHARPENING, new Sharpening());
graph.getTechnique(Sharpening.class).setStrength(0.7f); // 0 to 1
```

### Smooth edges without blur

Multisampling (MSAA) smooths the edges of objects, and leaves everything else as sharp as it is. In the graph it also works
with a bright sky and tone mapping:

<!-- given: FrameGraph graph -->
```java
graph.setSamples(4); // for each pixel
```

It is for `ForwardLighting` and `ForwardPlusLighting`. `DeferredLighting` ignores it, and so do phones. Small highlights
and holes in textures, such as those of leaves, still flicker. `TemporalAntiAliasing` smooths these too, and both work
together. The edges of transparent objects are only smooth if nothing before them changes or reads the picture, such as fog
or water.

`Smaa` and `Fxaa` find the edges in the finished picture instead. They work with every way of lighting, on phones, and with
transparent objects and leaves. `Fxaa` is the fastest and makes textures a little softer. `Smaa` keeps them sharper. In
movement, thin lines and small highlights still flicker with both:

<!-- given: FrameGraph graph -->
```java
graph.setTechnique(RenderSlots.ANTI_ALIASING, new Smaa());
```

## Filters and shadow renderers that you already use

A `FilterPostProcessor` and other scene processors of the view port still work, and run after the graph. That is too
late if the graph does the tone mapping. Put a filter or a shadow renderer into a slot instead, and don't add it to a
processor or the view port as well:

<!-- import com.jme3.post.Filter; given: FrameGraph graph, Filter waterFilter, SpotLightShadowRenderer lampShadows -->
```java
graph.setTechnique(RenderSlots.WATER, new FilterTechnique(waterFilter));
graph.addTechnique(RenderSlots.SHADOWS, new ProcessorTechnique(lampShadows)); // beside other shadows
```

Shadow renderers darken the lit picture, so in the `SHADOWS` slot, `ProcessorTechnique` waits for the lighting by itself.
It can also be the alternative for `RayTracedShadows`.

## Your own technique

A technique describes its steps, called passes, and the textures that they read and write. The graph creates the
textures and shares their memory. This one makes the corners of the picture darker:

```java
import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.*;

public class Vignette extends RenderTechnique {

    private Material material;

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "MatDefs/Vignette.j3md");
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture result = builder.createTexture("Vignette", TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Vignette").write(result).fullscreen(material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .param("Strength", 0.6f);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }
}
```

This is `MatDefs/Vignette.j3md`:

```
MaterialDef Vignette {
    MaterialParameters {
        Texture2D Texture
        Float Strength
    }

    Technique {
        VertexShader   GLSL310 GLSL300 GLSL150 : Common/MatDefs/Blit/Blit.vert
        FragmentShader GLSL310 GLSL300 GLSL150 : MatDefs/Vignette.frag
    }
}
```

And this is `MatDefs/Vignette.frag`:

```
#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Texture;
uniform float m_Strength;
varying vec2 texCoord;

void main() {
    vec2 fromCenter = texCoord - 0.5;
    gl_FragColor = texture2D(m_Texture, texCoord);
    gl_FragColor.rgb *= 1.0 - m_Strength * 2.0 * dot(fromCenter, fromCenter);
}
```

Use it like the others, with `graph.setTechnique(RenderSlots.LENS_EFFECTS, new Vignette())`.

What to know:

* `build` runs when the graph changes, not in every frame. Call `invalidate()` after changing which passes there are.
  Values that change in every frame belong into `prepare` of a pass.
* Never write into a texture that another technique has published. Write a new one and publish that, as above.
* `FrameKeys` lists what techniques exchange. The scene is linear, and can be brighter than 1, until tone mapping.
* `addSlotBefore` and `addSlotAfter` add slots of your own.

## Your own materials

`PBRLighting`, `Lighting` and the PBR terrain work with all lighting techniques. Other materials are always drawn, but take
part in fewer techniques:

* Without a technique named `GBuffer`, deferred lighting draws an object with its own shader and lights.
* If your vertex shader moves vertices, add a technique named `MotionVectors`. Otherwise temporal anti-aliasing blurs
  them. `Common/ShaderLib/MotionVectors.glsllib` tells how.

## Limits

* If the view port has a `FilterPostProcessor` or a shadow renderer, the translucent bucket is drawn after the whole
  graph, also after the tone mapping, and looks too bright. Use the transparent bucket, or `FilterTechnique` and
  `ProcessorTechnique` instead.
* With two `CascadedSunShadows` for two lights, objects that are drawn with their own shaders only show the shadows of
  the last one.
* Rays don't know the shape of a `StreamingTerrain`, and don't see `Vegetation`. Use `CascadedSunShadows` and
  `ScreenSpaceReflections` in such worlds.
* Area lights only light objects with the materials `PBRLighting` and `Lighting`.
* Multisampling has no effect once the graph has techniques that need the scene as a texture, such as bloom. Use
  `TemporalAntiAliasing`.
* Transparent objects show no reflections of these techniques, and get a little softer with temporal
  anti-aliasing while they move.
* Depth of field and motion blur treat a transparent object like what is behind it. Where two things move in very
  different directions close to each other, motion blur leaves out a part of the slower one.
* `ToneMapping` needs gamma correction, which is on by default in the application settings.
* A graph must only be changed on the render thread.
