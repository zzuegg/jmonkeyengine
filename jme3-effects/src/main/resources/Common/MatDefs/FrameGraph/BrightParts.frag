#import "Common/ShaderLib/GLSLCompat.glsllib"

// Keeps only what is brighter than a threshold.

uniform sampler2D m_Texture;
#ifdef SCENE_EXPOSURE
    uniform sampler2D m_SceneExposure;
#endif
uniform float m_Threshold;
uniform float m_Softness;
uniform float m_Limit;
varying vec2 texCoord;

void main() {
    vec3 color = max(texture2D(m_Texture, texCoord).rgb, 0.0);
    float exposure = 1.0;
    #ifdef SCENE_EXPOSURE
        exposure = texelFetch(m_SceneExposure, ivec2(0), 0).r;
    #endif
    float brightness = max(color.r, max(color.g, color.b)) * exposure;
    // Starts smoothly, so that nothing pops in and out.
    float knee = max(m_Threshold * m_Softness, 1e-4);
    float soft = clamp(brightness - m_Threshold + knee, 0.0, 2.0 * knee);
    float part = max(soft * soft / (4.0 * knee), brightness - m_Threshold);
    // A lamp and the sun glow in a similar way.
    part = min(part, m_Limit);
    gl_FragColor = vec4(color * (part / max(brightness, 1e-4)), 1.0);
}
