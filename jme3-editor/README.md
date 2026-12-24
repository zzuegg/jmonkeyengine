# Scene editor

Opens j3o scenes and models, and glTF, GLB, OBJ and Ogre `.scene` models, and saves j3o scenes. It is made with
[jme3-ui](../jme3-ui/README.md) and shows scenes with the lighting of the frame graph. Games do not need this module.

    ./gradlew :jme3-editor:run --args="path/to/assets Scenes/MyScene.j3o"

Both arguments can be left out. The editor then opens the asset folder that it used last. Everything is loaded through
the asset manager, so choose the folder that is the root of your assets, for example `src/main/resources`. If a game has several such folders, separate them like a class path, or use
"File / Add another asset folder...". If two have the same file, the first folder counts.

## Use

- Drag models from the asset browser into the view, or double-click one to open it. Drop a j3m file on an object to
  give it that material, and a picture to put it there as a decal.
- `W` moves, `E` turns and `R` scales what is selected. `F` shows it, `P` selects its parent.
- Models are added as links: the scene keeps the name of the file, and shows it as it is when the scene is loaded.
  "Make own copy" in the properties lets you change the parts, and "Add / Insert models as links" switches it off.
- `Ctrl+C`, `Ctrl+X` and `Ctrl+V` copy, cut and paste, also into another scene, at the same place in the world.
- Hold `Ctrl` while you drag a handle to move in steps. `End` puts what is selected on what is below it.
- Nodes without anything in them, which games use to mark places, are shown as small squares. Click one to select it.
  "View / Names of empty nodes" shows which is which.
- "User data" holds the values that games read, such as what a marker is for. Extras of glTF files are kept there.
- Select a model and open the panel "Animation" to play its clips, also those of old models with a skeleton.
- `F5` plays the scene: all controls, animations and particles run as in a game. What moves is a copy, so nothing of it
  gets into the scene. `F5` again goes back to it. Controls that need more of the game than the scene stop playing with
  a message.
- `Ctrl+Z` undoes and `Ctrl+Shift+Z` does it again. `Ctrl+D` duplicates, `Ctrl+G` groups, `Delete` deletes.
- Hold the right mouse button and drag to look around, or fly with `W`, `A`, `S`, `D`. The middle button pans, and the
  wheel comes closer.
- Scenes without lights are shown with a studio light that is not saved. "View / Modern lighting" switches shadows,
  ambient occlusion and bloom off.

## Materials

- A material that came with a scene belongs to it and is saved in it. "Make a material file" writes it into a j3m file
  that other objects and scenes can use too.
- A material from a j3m file is always loaded from that file, so it can't be changed in the scene alone. "Edit the file"
  changes it for all objects that use it, here at once and in other scenes when they are loaded. The file is written
  with the next save of the scene, or with "Save the file". "Edit a copy" gives the object its own material instead.
- Only the values that you changed are replaced in the file. Comments, order and everything else stay. The version
  before is kept as `.MyMaterial.j3m.backup`. If the file could not be read back exactly, or another program
  has changed it in the meantime, it is left as it is. The scene is saved all the same, and you can discard the changes.
- Shapes have white vertex colors, so that materials which multiply with them, as those of the sample games do, are not
  black. Textures stretch on scaled shapes, unless the material projects them, for example with "Triplanar".

## Terrain

- "Add / Terrain..." opens the panel "Terrain". Choose how many squares it has and how large they are, flat or with hills.
- Then choose a brush: raise, lower, smooth, flatten, paint or erase. Hold the left button on the ground. `Shift` does the opposite,
  such as lowering instead of raising. `Ctrl` and the wheel change the radius. "Flatten" makes everything as high as where you began.
- "Paint" shows the chosen layer where you draw, such as earth on grass, and "Erase" shows what is below it. There are up
  to four layers on each other. Each has a color or a picture, a normal map, and the size of its picture in the scene.
- An older terrain, or one with a material from a file, gets such layers with "Give it layers". Those of `PBRTerrain`
  stay as they are. What you have painted is saved inside of the scene. A copy of a terrain has layers of its own.
  The brush can't paint terrains with more than four layers.
- Each stroke is one step of undo. `Esc` puts the brush away, so that a click selects again.
- The terrain is a `TerrainQuad` with a control that draws fewer triangles far away. All brushes also work on older ones.
  A game that gives it a collision shape has to do that after loading the scene, and also `generateEntropy` if it uses
  `PerspectiveLodCalculator`.

## Plants

- "Add / Plants..." opens the panel "Plants". "Add grass" covers the terrain with grass, "Add a model" with trees, stones or
  anything else. A model stays a link to its file.
- "Grows on" keeps plants to one of the painted layers. They follow the brush: paint earth on the grass, and the grass is gone.
- Everything is placed by rules: density, sizes, the steepest slope, and groups. The same scene always gets the same plants.
- "Flat pictures far away" makes forests fast: only the trees near the camera are models, and the others are pictures of
  them from all sides. "Models up to" says where the pictures begin. They add about 4 MB to the scene for each plant. Make
  them again after the model has changed.
- Plants stand on the terrain that they were made for, and are deleted with it. The terrain can be moved and scaled, but
  not turned. Plants don't take part in collisions, and baked light probes don't see them.
- Plants only grow around a camera, and a file can't hold one. A game gives it to them after loading the scene:

```java
scene.depthFirstTraversal(part -> {
    if (part instanceof Vegetation) {
        ((Vegetation) part).setCamera(cam);
    }
});
```

## Decals

- Drag a picture from the assets onto a surface to put it there as a decal, such as a sign, a crack or dirt. A j3m file
  that is made for decals works in the same way. "Add / Decal" puts one without a picture in the middle of the view.
- Decals are shown as small circles. "Size" is width, height and how deep it reaches. If the file holds several pictures
  in columns and rows, choose one with "Picture". Where decals overlap, the one with the higher "Order" is on top.
- Also set "Order" where a decal overlaps one of a linked model. The engine loads the model again each time, so nothing else
  says which one is on top.
- `End` puts a decal flat on what it looks at, after you have moved or turned it.
- A game only shows decals with `DecalTechnique` in its frame graph, or with a `DecalFilter`. Lighting settings that are
  saved with the scene have it. Older ones get it with "Decals" in the panel "Lighting".

## Lighting

- "Add / Light / Light probe" adds a probe that has seen the scene from where it is. Move it and press "Look at the
  scene again", or bake all probes from the menu after the scene has changed. A probe only sees the scene itself, so
  without a sky there is no light from above.
- The panel "Lighting" chooses the techniques and effects of the frame graph: how lights reach surfaces, shadows,
  ambient occlusion, bounced light, reflections, fog, glow, exposure, colors and more. "Save settings with the scene"
  starts with those of the editor. All of it can be undone.
- Most stages of the picture have several techniques to choose from, for example temporal smoothing, SMAA or FXAA for
  smooth edges. The next one takes over the values that both have. "Picture quality" is for all stages, and each stage
  can also have a quality of its own.
- With less "Resolution in %", the scene is drawn with fewer pixels, which is faster. "Smooth edges" makes the picture
  large again.
- Computers without ray tracing use another technique instead, which the panel names. It is saved with the scene.
- "Flat mirrors" need objects that are mirrors: switch on "Flat mirror" in their properties. Reflections need deferred
  lighting.

The settings are the frame graph itself, kept as user data of the scene. A game shows the scene like this:

```java
Spatial scene = assetManager.loadModel("Scenes/MyScene.j3o");
FrameGraph graph = scene.getUserData("FrameGraph");
CascadedSunShadows shadows = graph.getTechnique(CascadedSunShadows.class);
if (shadows != null) {
    // The loaded scene is a copy with its own lights, so tell the shadows which one is their sun.
    for (Light light : scene.getLocalLightList()) {
        if (light instanceof DirectionalLight
                && ((DirectionalLight) light).getDirection().equals(shadows.getLight().getDirection())) {
            shadows.setLight((DirectionalLight) light);
        }
    }
}
viewPort.setPipeline(graph);
```

A menu for players can change the quality of all stages without one of their own with
`graph.setQuality(Quality.HIGH)`.

`graph` is null if the scene has no settings of its own. Lights of child nodes are in the light lists of these nodes.
Games need the module jme3-effects for the effects. Copies of a scene from the asset manager share one frame graph.

## Sky

"Add / Sky" gives the scene a physical sky, and a sun if there is none. Its settings are in the panel "Lighting".

- "Time of day" moves the sun, which rises at 6 and sets at 18 o'clock. "Sun at noon" is its height in degrees, and with
  more than 90 it stands on the other side. "Turned by" turns the whole path. Turning the light of the sun moves the sun too.
- The first sun of the scene becomes the sun of the sky, and other suns stay as they are. If it is deleted, "Use the sun
  of the scene" chooses another one.
- The sky decides the color of the sunlight. It also lights the scene, as long as there are no light probes. Bake those
  again when the time has changed. Old materials (`Lighting.j3md`) only get light from the sky with an ambient light.
- "Clouds", "Their shadows" and "Haze far away" are techniques of the lighting settings, so the scene gets some if it has
  none. In a small scene, choose fewer "Units in 1 km" to see haze.
- "Moon and stars" lights the night. The moon follows the sun by "Age of the moon", the days since new moon, and is full
  after 14.8 days.
  When the sun is about 8 degrees below the horizon, its light becomes the light of the moon, together with its shadows.
  Then only the rows of this panel move it. By hand, the sun can't be turned further than to dusk. Without this switch,
  nights are black.

The sky is an `Atmosphere` in the user data of the scene, which clouds and haze share. A game shows it like this:

```java
Atmosphere atmosphere = scene.getUserData("Atmosphere");
if (atmosphere != null) {
    DirectionalLight sun = null;
    for (Light light : scene.getLocalLightList()) {
        if (light instanceof DirectionalLight && ((DirectionalLight) light).getDirection().negate()
                .distance(atmosphere.getLightDirection(null)) < 0.001f) {
            sun = (DirectionalLight) light;
        }
    }
    AtmosphereState sky = new AtmosphereState(assetManager, sun, atmosphere);
    // Only if the scene has no light probes.
    EnvironmentProbeControl light = new EnvironmentProbeControl(assetManager, 128);
    rootNode.addControl(light);
    sky.setSkyProbe(light);
    stateManager.attach(sky);
}
```

## Own classes

Scenes with controls or other classes of a game need these classes. Add the jar with
"File / Add classes of the game...", or start with `--classes path/to/game.jar`. Without them the scene is not opened,
because the unknown parts would be missing after the next save. Controls only run
while the scene is played. Those that turn something to the camera while it is drawn still do, and the editor takes
that back before it saves.

## How it protects scenes

- Before a file is replaced, the editor reads what it is about to write, and compares all of it with the scene. If
  anything would be lost, it says what, and leaves the file as it is.
- The version before is kept beside the scene, as `.MyScene.j3o.backup`.
- If a part of a scene can't be read, such as a missing texture, the editor tells you, and only saves under another
  name. Such a scene keeps the names of missing textures, and is complete again when the files are back.
- Changes to material files are checked and backed up in the same way.
- Linked models (`AssetLinkNode`) and instanced nodes can be moved, but their insides can't be changed.
- Changes that are not saved are kept every two minutes, and when the editor has to stop because of an error, in
  `.MyScene.j3o.autosave`. The editor offers them when you open the scene again. A backup that
  you have not decided about is never replaced: it becomes a scene such as `MyScene backup 1.j3o`.

## Limits

- Changes to material files are not in the automatic backups, only those of the scene.
- Levels that a game builds from its own files, or fills with models while it loads them, look as empty as their file.
- It has not been tried on a real graphics card, Windows or macOS.

## Tests

`./gradlew :jme3-editor:test` checks opening, saving and all commands. This one uses the editor with a mouse and a
keyboard, and saves pictures of every screen:

    ./gradlew :jme3-editor:editorPictures -Ppictures="build/pictures 1600 960"

Add `saves` to check that drawing a scene does not change what is saved, `first` to start without a folder, or `motion`
for frames with a moving camera, `work` for links, the clipboard and backups, `play` for animations, `light` for
lighting, `material` for material files, `decal` for decals, `terrain` for terrain, `plants` for plants, or
`sky` for the sky.
`tour path/to/assets Scenes/MyScene.j3o`
opens a scene of your own, saves it as `Scenes/Tour.j3o` and prints how long that takes. Use a copy of the folder.
