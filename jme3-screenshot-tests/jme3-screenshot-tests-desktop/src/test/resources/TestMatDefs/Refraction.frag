#import "Common/ShaderLib/GLSLCompat.glsllib"
#ifdef USE_OPAQUE_COLOR_MAP
    #import "Common/ShaderLib/OpaqueScene.glsllib"
#endif

uniform vec2 m_Offset;
uniform float m_Strength;
uniform float m_Level;
uniform vec4 m_Tint;

varying vec4 clipPosition;
varying vec3 viewNormal;
varying float viewDistance;

void main() {
    vec3 color = vec3(1.0, 0.0, 1.0);
    #ifdef USE_OPAQUE_COLOR_MAP
        if (OpaqueScene_isAvailable()) {
            vec2 here = clipPosition.xy / clipPosition.w * 0.5 + 0.5;
            vec2 there = here + m_Offset - normalize(viewNormal).xy * m_Strength;
            #ifdef SHOW_DISTANCE
                color = vec3(OpaqueScene_distance(there));
            #else
                color = OpaqueScene_refractedColor(here, there, viewDistance, m_Level) * m_Tint.rgb;
            #endif
        }
    #endif
    gl_FragColor = vec4(color, 1.0);
}
