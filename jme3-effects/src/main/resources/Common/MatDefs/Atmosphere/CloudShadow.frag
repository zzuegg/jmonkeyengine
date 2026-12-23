#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp sampler3D;
#endif
#import "Common/MatDefs/Atmosphere/Clouds.glsllib"

// Finds how much sunlight gets through the clouds. The map lies in the base of the layer.

uniform vec3 m_SunSlope;
uniform float m_MapWidth;

in vec2 texCoord;
out vec4 outColor;

const int MIN_STEPS = 32;
const int MAX_STEPS = 128;

void main() {
    vec3 start = vec3((texCoord.x - 0.5) * m_MapWidth, 0.0, (texCoord.y - 0.5) * m_MapWidth);
    // The light of a low sun has a long way through the clouds.
    float slope = length(m_SunSlope);
    int steps = min(int(float(MIN_STEPS) * slope), MAX_STEPS);
    float depth = 0.0;
    for (int i = 0; i < steps; i++) {
        float height = (float(i) + 0.5) / float(steps) * m_CloudLayer.y;
        // Coarser levels have less detail, which makes clouds larger.
        depth += Clouds_extinction(start + m_SunSlope * height, m_CloudLayer.x + height, 0.0);
    }
    depth *= slope * m_CloudLayer.y / float(steps);
    outColor = vec4(exp(-depth));
}
