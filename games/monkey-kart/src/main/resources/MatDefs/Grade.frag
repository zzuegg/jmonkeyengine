#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

uniform COLORTEXTURE m_Texture;
uniform float m_Contrast;
uniform float m_Saturation;
varying vec2 texCoord;

void main() {
    vec4 color = getColor(m_Texture, texCoord);
    vec3 c = clamp(color.rgb, 0.0, 1.0);
    // A curve around middle gray: brighter colors stay, darker ones get deeper.
    float light = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c *= pow(light + 1e-4, m_Contrast - 1.0);
    light = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = max(mix(vec3(light), c, m_Saturation), 0.0);
    gl_FragColor = vec4(c, color.a);
}
