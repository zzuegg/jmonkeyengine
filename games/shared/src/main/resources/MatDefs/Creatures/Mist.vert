#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/Skinning.glsllib"

uniform vec4 m_BaseColor;
uniform float m_Inside;
uniform float m_Outside;
uniform vec3 g_CameraPosition;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
#ifndef CORE
attribute float inTexCoord8;   // this layer, 0 inside to 1 outside, one value per instance
#endif
attribute vec4 inColor;

varying vec3 wPosition;
varying vec3 wNormal;
varying vec4 wTangent;
varying vec2 texCoord;
varying vec4 Color;
varying vec3 place;
varying float layer;

#ifdef USE_FOG
    varying float fogDistance;
#endif

void main() {
    vec4 pos = vec4(inPosition, 1.0);
    vec3 normal = inNormal;
    #ifdef NUM_BONES
        Skinning_Compute(pos, normal);
    #endif
    wNormal = normalize(TransformWorldNormal(normal));
    float scale = length((g_WorldMatrix * vec4(0.0, 1.0, 0.0, 0.0)).xyz);
    #ifdef CORE
        layer = 0.0;
    #else
        layer = inTexCoord8;
    #endif
    // The alpha of the model says how far the mist may reach here, from 0.5 not at all to 1 in full. So thin parts stay
    // thin, and the layers do not cut through a face that lies on them.
    float reach = mix(-m_Inside, m_Outside, layer) * max(2.0 * inColor.a - 1.0, 0.0);
    wPosition = TransformWorld(pos).xyz + wNormal * reach * scale;
    place = inPosition;
    wTangent = vec4(0.0);
    texCoord = inTexCoord;
    Color = vec4(m_BaseColor.rgb * inColor.rgb, m_BaseColor.a);
    gl_Position = g_ViewProjectionMatrix * vec4(wPosition, 1.0);
    #ifdef USE_FOG
        fogDistance = distance(g_CameraPosition, wPosition);
    #endif
}
