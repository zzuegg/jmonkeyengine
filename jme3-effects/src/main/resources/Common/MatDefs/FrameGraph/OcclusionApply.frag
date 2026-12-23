#import "Common/ShaderLib/GLSLCompat.glsllib"

// Darkens a finished image, for lighting that cannot use occlusion itself.

uniform sampler2D m_Texture;
uniform sampler2D m_Occlusion;
#ifdef AMBIENT_SHARE_IN_ALPHA
    uniform highp sampler2D m_Depth;
    uniform float m_UnknownShare;
#endif
varying vec2 texCoord;

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    float light = texture2D(m_Occlusion, texCoord).r;
    #ifdef AMBIENT_SHARE_IN_ALPHA
        // The background keeps its alpha, which can let another view port through.
        float depth = texture2D(m_Depth, texCoord).r;
        if (depth > 0.0 && depth < 1.0) {
            light = mix(1.0, light, color.a > 0.99 ? m_UnknownShare : max(color.a, 0.0));
            color.a = 1.0;
        }
    #endif
    gl_FragColor = vec4(color.rgb * light, color.a);
}
