#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/Skinning.glsllib"

uniform vec4 m_BaseColor;
uniform float m_Length;
uniform float m_Lie;
uniform vec2 m_Fade;
uniform vec3 g_CameraPosition;
#ifdef WIND
    uniform vec3 m_Wind;
#endif

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
attribute vec2 inTexCoord2;    // the way the fur lies: x, y
attribute vec2 inTexCoord3;    // the way the fur lies: z; length of the hairs
attribute float inTexCoord8;   // height of this layer, 0..1, one value per instance
attribute vec4 inColor;

varying vec3 wPosition;
varying vec3 wNormal;
varying vec4 wTangent;
varying vec2 texCoord;
varying vec4 Color;
varying vec3 wStrand;
varying float layer;
varying float cover;

#ifdef USE_FOG
    varying float fogDistance;
#endif

void main() {
    vec4 pos = vec4(inPosition, 1.0);
    vec3 normal = inNormal;
    vec3 comb = vec3(inTexCoord2, inTexCoord3.x);
    #ifdef NUM_BONES
        Skinning_Compute(pos, normal, comb);
    #endif

    vec3 world = TransformWorld(pos).xyz;
    wNormal = normalize(TransformWorldNormal(normal));
    vec3 grain = TransformWorldNormal(comb);
    grain -= wNormal * dot(grain, wNormal);

    float away = 1.0 - smoothstep(m_Fade.x, m_Fade.y, distance(g_CameraPosition, world));
    float scale = length((g_WorldMatrix * vec4(0.0, 1.0, 0.0, 0.0)).xyz);
    float size = inTexCoord3.y * m_Length * scale * away;

    // the hair leaves the skin upright and bends over towards its tip
    vec3 bend = grain * m_Lie;
    #ifdef WIND
        bend += m_Wind - wNormal * dot(m_Wind, wNormal);
    #endif
    vec3 path = wNormal * inTexCoord8 + bend * inTexCoord8 * inTexCoord8;
    world += path * size / max(1.0, length(wNormal + bend));

    layer = inTexCoord8;
    wStrand = normalize(wNormal + 2.0 * layer * bend);
    // no layers where there is no fur
    cover = smoothstep(0.0004, 0.0025, size);
    wPosition = world;
    wTangent = vec4(0.0);
    texCoord = inTexCoord;
    Color = m_BaseColor * inColor;
    gl_Position = g_ViewProjectionMatrix * vec4(world, 1.0);
    #ifdef USE_FOG
        fogDistance = distance(g_CameraPosition, world);
    #endif
}
