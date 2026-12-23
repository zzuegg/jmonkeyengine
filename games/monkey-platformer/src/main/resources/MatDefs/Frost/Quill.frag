#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "ShaderLib/SceneSurface.glsllib"

uniform float m_Glow;
varying vec2 tip;

#ifdef SCENE_SURFACE
    varying vec3 toCamera;
#else
    const vec3 toCamera = vec3(0.0, 1.0, 0.0);
#endif

void main(){
    vec3 cold = mix(vec3(0.10, 0.055, 0.04), vec3(0.62, 0.52, 0.42), smoothstep(0.35, 0.6, tip.x)) * (0.8 + 0.4 * tip.y);
    vec3 hot = mix(vec3(0.16, 0.03, 0.01), vec3(1.5, 0.34, 0.03), smoothstep(0.15, 0.7, tip.x));
    hot = mix(hot, vec3(1.9, 1.0, 0.25), smoothstep(0.75, 1.0, tip.x));
    SceneSurface_writeGlow(mix(cold, hot, m_Glow), toCamera);
}
