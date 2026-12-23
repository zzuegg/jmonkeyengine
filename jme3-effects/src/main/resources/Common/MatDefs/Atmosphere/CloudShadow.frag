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

const int STEPS = 32;

void main() {
    vec3 start = vec3((texCoord.x - 0.5) * m_MapWidth, 0.0, (texCoord.y - 0.5) * m_MapWidth);
    float depth = 0.0;
    for (int i = 0; i < STEPS; i++) {
        float height = (float(i) + 0.5) / float(STEPS) * m_CloudLayer.y;
        depth += Clouds_extinction(start + m_SunSlope * height, m_CloudLayer.x + height, 0.5);
    }
    depth *= length(m_SunSlope) * m_CloudLayer.y / float(STEPS);
    outColor = vec4(exp(-depth));
}
