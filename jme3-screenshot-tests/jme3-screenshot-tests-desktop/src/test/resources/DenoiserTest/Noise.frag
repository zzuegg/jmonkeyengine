#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"

layout(location = 0) out vec4 outSignal;
layout(location = 1) out vec4 outSurface;

in vec2 texCoord;

uniform float m_Seed;
uniform bool m_Swapped;

float hash(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

void main() {
    float probability = (texCoord.x < 0.5) != m_Swapped ? 0.3 : 0.8;
    outSignal = vec4(hash(vec3(gl_FragCoord.xy, m_Seed)) < probability ? 1.0 : 0.0);
    // A plane that faces the camera. The packed normal of (0, 0, 1) is (0, 0).
    outSurface = vec4(10.0, 0.0, 0.0, 0.0);
}
