#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

uniform COLORTEXTURE m_Texture;
uniform float m_Contrast;
uniform float m_Saturation;
uniform float m_Turn;
varying vec2 texCoord;

void main() {
    float across = texCoord.x;
    if (m_Turn != 1.0) {
        across = (across - 0.5) / (abs(m_Turn) < 0.01 ? 0.01 : m_Turn) + 0.5;
        if (across < 0.0 || across > 1.0) {
            // The curtain of the circus beside the turning picture.
            float fold = sin(texCoord.x * 90.0 + 0.6 * sin(texCoord.y * 5.0));
            gl_FragColor = vec4(vec3(0.42, 0.015, 0.02) * (0.62 + 0.38 * fold), 1.0);
            return;
        }
    }
    vec4 color = getColor(m_Texture, vec2(across, texCoord.y));
    vec3 c = clamp(color.rgb, 0.0, 1.0);
    // A curve around middle gray: brighter colors stay, darker ones get deeper.
    float light = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c *= pow(light + 1e-4, m_Contrast - 1.0);
    light = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = max(mix(vec3(light), c, m_Saturation), 0.0);
    gl_FragColor = vec4(c, color.a);
}
