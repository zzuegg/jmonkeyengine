#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/MotionVectors.glsllib"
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

// Bends a plant and shrinks it in the distance. origin is where it grows.
vec3 place(vec3 world, vec3 origin, vec3 camera, float time, inout vec4 weights){
    #ifdef FADE
        // Each plant shrinks at its own distance, so there is no visible border.
        float d = distance(origin, camera);
        float keep = 1.0 - smoothstep(m_FadeDistance.x, m_FadeDistance.y, d + (weights.b - 0.5) * 6.0);
        world = mix(origin, world, keep);
        weights.r *= keep;
    #endif
    return Wind_applyAt(world, wNormal, weights, time);
}

void main(){
    wNormal = TransformWorldNormal(inNormal);
    // Plants that share a mesh still get their own phase and tint.
    vec3 origin = TransformWorld(vec4(0.0, 0.0, 0.0, 1.0)).xyz;
    vec4 weights = inColor;
    weights.b = fract(weights.b + dot(origin.xz, vec2(0.371, 0.713)));
    vec4 now = weights;
    #ifdef FADE
        vec3 camera = g_CameraPosition;
    #else
        vec3 camera = vec3(0.0);
    #endif
    wPosition = place(TransformWorld(vec4(inPosition, 1.0)).xyz, origin, camera, g_Time, now);
    uv = inTexCoord;
    shade = now;
    gl_Position = g_ViewProjectionMatrix * vec4(wPosition, 1.0);
    #ifdef MOTION_VECTORS
        // The phase stays that of now: plants do not walk, and those that are carried would jump.
        vec3 before = MotionVectors_getPreviousWorld(vec4(inPosition, 1.0));
        vec3 root = MotionVectors_getPreviousWorld(vec4(0.0, 0.0, 0.0, 1.0));
        MotionVectors_set(wPosition, place(before, root, m_MotionData[12].xyz, MotionVectors_getPreviousTime(), weights));
    #endif
}
