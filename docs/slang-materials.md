# Slang materials

[Slang](https://shader-slang.org) is a shader language with modules and functions that can be shared. One file
works with Vulkan, OpenGL and OpenGL ES. The engine's own materials, such as `PBRLighting`, `Lighting` and
`Unshaded`, come in Slang and in GLSL. Your GLSL materials keep working next to them.

## Turn it on

Add the compiler and its native library for each desktop platform of your game:

```groovy
def jmeVersion = '3.10.0-SNAPSHOT'
dependencies {
    runtimeOnly "org.jmonkeyengine:jme3-slang:$jmeVersion"
    ['linux-x64', 'linux-arm64', 'windows-x64', 'windows-arm64', 'macos-x64', 'macos-arm64'].each { platform ->
        runtimeOnly("org.jmonkeyengine:jme3-slang:$jmeVersion") {
            capabilities { requireFeature("natives-$platform") }
        }
    }
}
```

This needs Gradle 8.11 or newer. In Maven, and in older versions of Gradle, the platform is the classifier, such as
`natives-linux-x64`.

Without the compiler, materials use their GLSL shaders. Most things look the same then, but the GLSL version of
`PBRLighting` leaves out some newer effects, such as clear coat and glass. `Caps.Slang` tells whether the compiler is
available.

## The first start takes longer

Shaders are compiled when they are first used, on every renderer. When you start a game for the first time, the window
can stay black for several seconds, and the log doesn't say why. The same happens after changes to shaders or the
engine. Compiled Slang shaders are kept on disk, and with Vulkan all shaders are, so later starts are faster. With
OpenGL and ANGLE, GLSL shaders are compiled at every start, unless the graphics driver keeps them.

To hide this from players, show a loading screen first, and let the game draw the scene once behind it. Shaders of
objects that the camera doesn't see yet are still compiled later, when they come into view.

## Write a material

A material definition names Slang files like GLSL files. This is `MatDefs/Stripes.j3md`:

```
MaterialDef Stripes {
    MaterialParameters {
        Color Color
        Float Speed : 1.0
    }

    Technique {
        VertexShader   Slang : MatDefs/Stripes.slang
        FragmentShader Slang : MatDefs/Stripes.slang
    }
}
```

Both stages can be in one file, `MatDefs/Stripes.slang`:

```hlsl
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.World;

uniform float4 m_Color;
uniform float m_Speed;

struct VertexInput {
    float3 inPosition;
    float2 inTexCoord;
};

struct VertexOutput {
    float4 position : SV_Position;
    float2 texCoord;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    float3 position = input.inPosition;
    transform.deform(position);
    output.position = transform.toClip(position);
    output.texCoord = input.inTexCoord;
    return output;
}

[shader("fragment")]
float4 fragmentMain(float2 texCoord) : SV_Target {
    float stripe = step(0.5, frac(texCoord.y * 8.0 + g_Time * m_Speed));
    return float4(m_Color.rgb * lerp(0.3, 1.0, stripe), m_Color.a);
}
```

Use it like any other material:

```java
Geometry ball = new Geometry("Ball", new Sphere(32, 32, 1f));
Material stripes = new Material(assetManager, "MatDefs/Stripes.j3md");
stripes.setColor("Color", ColorRGBA.Orange);
ball.setMaterial(stripes);
```

What to know:

* **Names:** material parameters are globals that start with `m_`, engine values start with `g_`, and vertex
  inputs are named like the vertex buffers, for example `inNormal`. It is the same as in GLSL.
* **Engine values** come from `Common.ShaderLib.World`. There is no need to list them as `WorldParameters`.
* **`VertexTransform`** applies the world matrix. With the right parameters and defines, it also handles bones,
  morph targets and instancing. Copy them from `Common/MatDefs/Misc/Unshaded.j3md`.
* **Textures** are declared as `Sampler2D m_ColorMap;` and read with `m_ColorMap.Sample(texCoord)`.
* **Imports** go through the asset manager, so modules can be in your assets, and may import the engine's.
* **Positions** on the screen follow OpenGL, on every renderer. Don't flip anything.
* Matrices from the engine are used as `mul(g_WorldMatrix, float4(position, 1))`.

Lit materials can import `Common.ShaderLib.Lights`, `Shadows`, `Fog` and more from `Common/ShaderLib`. Their
comments describe how to use them.

## Offer GLSL too

A technique in Slang and one in GLSL can have the same name. The engine takes the Slang one where it works, and the
GLSL one everywhere else. Their order doesn't matter. Without a GLSL technique, a material needs the compiler or
precompiled
shaders on every platform.

## Edit shaders while the game runs

Hot reload works for `.slang` files, and for the files they import. See
[Assets](assets.md#see-changes-while-the-game-runs). A file with an error is reported in the log, and the last
good version stays in use.

## Ship the game

Compiled shaders are kept in `~/.jme3/slang-cache`, so only the first start takes longer. For Android and iOS,
which have no compiler, compile the shaders while building the game:
[jme3-slang](../jme3-slang/README.md#precompiled-shaders-for-android-and-other-platforms-without-the-compiler)
describes how.

## Limits

* Entry points can't have `uniform` parameters, and there are no push constants. Use globals.
* Precompiled shaders have not been tried on a real phone.
