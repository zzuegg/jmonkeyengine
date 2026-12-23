#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

uniform sampler2D m_Texture;
#ifdef SCENE_EXPOSURE
    uniform sampler2D m_SceneExposure;
#endif
uniform mat3 m_WhiteBalance;
uniform float m_Contrast;
uniform float m_Saturation;
uniform float m_MiddleGray;
// In stops.
uniform vec3 m_Shadows;
uniform vec3 m_Midtones;
uniform vec3 m_Highlights;
varying vec2 texCoord;

const vec3 LUMINANCE = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec4 source = texture2D(m_Texture, texCoord);
    float scale = 1.0 / m_MiddleGray;
    #ifdef SCENE_EXPOSURE
        scale *= texelFetch(m_SceneExposure, ivec2(0), 0).r;
    #endif
    // From here on, middle gray is 1.
    vec3 color = max(m_WhiteBalance * cleanColor(source.rgb), 0.0) * scale;
    color = pow(color, vec3(m_Contrast));

    float stops = log2(max(dot(color, LUMINANCE), 1e-6));
    vec3 change = mix(m_Midtones, m_Shadows, smoothstep(0.0, 3.0, -stops));
    change = mix(change, m_Highlights, smoothstep(0.0, 3.0, stops));
    color *= exp2(change);

    color = mix(vec3(dot(color, LUMINANCE)), color, m_Saturation);
    gl_FragColor = vec4(cleanColor(color / scale), source.a);
}
