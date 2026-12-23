#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

// Finds the distance to focus on, for a single pixel. Distances are stored as one divided
// by the distance, where equal steps look equally blurred and the sky is 0.

uniform sampler2D m_Depth;
uniform sampler2D m_Previous;
uniform bool m_PreviousValid;
uniform vec2 m_Point;
uniform vec2 m_Area;
uniform float m_Adaptation;

const int SIZE = 7;
const int COUNT = SIZE * SIZE;

void main() {
    float values[COUNT];
    for (int i = 0; i < COUNT; i++) {
        vec2 offset = vec2(i % SIZE, i / SIZE) / float(SIZE - 1) * 2.0 - 1.0;
        float depth = textureLod(m_Depth, m_Point + offset * m_Area, 0.0).r;
        values[i] = Depth_isBackground(depth) ? 0.0 : 1.0 / Depth_toDistance(depth);
    }
    // The median. An average would focus between two objects, where nothing is.
    float focus = values[0];
    for (int i = 0; i < COUNT; i++) {
        int smaller = 0;
        int equal = 0;
        for (int j = 0; j < COUNT; j++) {
            smaller += values[j] < values[i] ? 1 : 0;
            equal += values[j] == values[i] ? 1 : 0;
        }
        if (smaller <= COUNT / 2 && smaller + equal > COUNT / 2) {
            focus = values[i];
            break;
        }
    }
    if (m_PreviousValid) {
        focus = mix(texelFetch(m_Previous, ivec2(0), 0).r, focus, m_Adaptation);
    }
    gl_FragColor = vec4(focus, 0.0, 0.0, 1.0);
}
