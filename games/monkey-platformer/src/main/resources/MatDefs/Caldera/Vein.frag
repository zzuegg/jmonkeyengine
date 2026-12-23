#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "ShaderLib/SceneSurface.glsllib"

uniform vec4 m_Color;
uniform float m_Heat;

#ifdef SCENE_SURFACE
    varying vec3 toCamera;
#else
    const vec3 toCamera = vec3(0.0, 1.0, 0.0);
#endif

void main(){
    // Dark rock when cold, and paler the hotter it gets
    vec3 c = vec3(0.03, 0.022, 0.02) + m_Color.rgb * m_Heat * 0.85 + vec3(0.10, 0.10, 0.03) * m_Heat * m_Heat * 0.5;
    SceneSurface_writeGlow(c, toCamera);
}
