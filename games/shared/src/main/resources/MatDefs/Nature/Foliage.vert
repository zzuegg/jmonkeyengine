#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "ShaderLib/Wind.glsllib"

#ifdef FADE
    uniform vec3 g_CameraPosition;
    uniform vec2 m_FadeDistance;
#endif

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
attribute vec4 inColor;

varying vec3 wPosition;
varying vec3 wNormal;
varying vec2 uv;
varying vec4 shade;

void main(){
    vec4 world = TransformWorld(vec4(inPosition, 1.0));
    wNormal = TransformWorldNormal(inNormal);
    vec4 weights = inColor;
    // Plants that share a mesh still get their own phase and tint.
    vec3 origin = TransformWorld(vec4(0.0, 0.0, 0.0, 1.0)).xyz;
    weights.b = fract(weights.b + dot(origin.xz, vec2(0.371, 0.713)));
    #ifdef FADE
        // Each plant shrinks at its own distance, so there is no visible border.
        float d = distance(origin, g_CameraPosition);
        float keep = 1.0 - smoothstep(m_FadeDistance.x, m_FadeDistance.y, d + (weights.b - 0.5) * 6.0);
        world.xyz = mix(origin, world.xyz, keep);
        weights.r *= keep;
    #endif
    world.xyz = Wind_apply(world.xyz, wNormal, weights);
    wPosition = world.xyz;
    uv = inTexCoord;
    shade = weights;
    gl_Position = g_ViewProjectionMatrix * vec4(world.xyz, 1.0);
}
