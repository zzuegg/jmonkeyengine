# Vulkan

The Vulkan renderer draws the same scenes as the OpenGL renderers, with the same materials, GLSL shaders,
post effects and shadow renderers. Some new features need it, such as ray tracing.

## Turn it on

It is part of `jme3-lwjgl3`. Choose it before the game starts:

```java
public class VulkanGame extends SimpleApplication {

    public static void main(String[] args) {
        AppSettings settings = new AppSettings(true);
        settings.setRenderer(AppSettings.LWJGL_VULKAN);

        VulkanGame game = new VulkanGame();
        game.setSettings(settings);
        game.start();
    }

    @Override
    public void simpleInitApp() {
        Geometry box = new Geometry("Box", new Box(1f, 1f, 1f));
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setTexture("ColorMap", assetManager.loadTexture("Interface/Logo/Monkey.jpg"));
        box.setMaterial(material);
        rootNode.attachChild(box);
    }
}
```

The computer needs a driver for Vulkan 1.3. Without one, the game doesn't start: there is no automatic
change to OpenGL. Let players choose the renderer in your settings, and keep OpenGL as the default for now.
A running game can't switch between OpenGL and Vulkan, so ask the player to restart it.

## Find out what the computer can do

Ask for a feature, not for the renderer:

```java
Collection<Caps> caps = renderer.getCaps();
boolean canTraceRays = caps.contains(Caps.RayQuery);
boolean canCompute = caps.contains(Caps.ComputeShader);
boolean isVulkan = caps.contains(Caps.Vulkan);
```

Vulkan also reports the capabilities of the OpenGL and GLSL versions that it covers. So code that asks for
`Caps.OpenGL40`, for example, takes the same path as before.

## Your own shaders

GLSL shaders are translated when they are first used, and kept on disk for the next start.
[The first start takes longer](slang-materials.md#the-first-start-takes-longer) for that reason. Keep to the rules of
OpenGL: the same depth range, and textures that start with the bottom row. Nothing has to be flipped.
New shaders are easier to write in [Slang](slang-materials.md).

## Find mistakes

```java
AppSettings settings = new AppSettings(true);
settings.setRenderer(AppSettings.LWJGL_VULKAN);
settings.setGraphicsDebug(true);
```

This writes the messages of Vulkan's validation layer to the log. The layer has to be installed, for example
with the Vulkan SDK. If it is missing, the log says so.

Start Java with `-Djme.vulkan.rayTracing=false` to see how the game looks on a computer without ray tracing.

## Limits

* It was tested with the software driver of Mesa only. Real graphics cards, Windows and macOS are untested.
* It can't draw into an AWT canvas yet. A game that does this gets OpenGL, and a warning in the log.
* Lines, and pixels exactly between two texels, can differ by a pixel from OpenGL.
