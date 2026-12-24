#import "Common/ShaderLib/GLSLCompat.glsllib"

// A Gaussian blur in one direction. RADIUS texels at each side count, two with each sample.

uniform sampler2D m_Texture;
uniform vec2 m_Direction;
varying vec2 texCoord;

float weight(int distance) {
    // Ends at zero. Otherwise a bright light would show that the area is a square.
    float x = float(distance) / float(RADIUS + 1);
    return x < 1.0 ? (exp(-5.0 * x * x) - 0.0067) / 0.9933 : 0.0;
}

void main() {
    vec2 texel = m_Direction / vec2(textureSize(m_Texture, 0));
    vec3 sum = textureLod(m_Texture, texCoord, 0.0).rgb;
    float total = 1.0;
    for (int i = 1; i <= RADIUS; i += 2) {
        float first = weight(i);
        float second = weight(i + 1);
        float both = first + second;
        vec2 offset = texel * (float(i) + second / both);
        sum += both * (textureLod(m_Texture, texCoord - offset, 0.0).rgb
                + textureLod(m_Texture, texCoord + offset, 0.0).rgb);
        total += 2.0 * both;
    }
    gl_FragColor = vec4(sum / total, 1.0);
}
