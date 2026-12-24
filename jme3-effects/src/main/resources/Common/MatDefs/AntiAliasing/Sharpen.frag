#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Takes back a small blur of the finished picture. No pixel gets brighter or darker than the
// ones around it, so there are no bright or dark lines beside edges.

uniform sampler2D m_Texture;
uniform float m_Strength;

varying vec2 texCoord;

// What is added to the picture. Each is the sum of (1 - blur) to the powers of 1 to N. More of
// them restore smaller details. Only one quarter is stored, because all four are the same.
#if QUALITY == 0
    const int RADIUS = 1;
    const float FILTER[4] = float[4](1.75, -0.4375, -0.4375, 0.0);
#elif QUALITY == 1
    const int RADIUS = 1;
    const float FILTER[4] = float[4](1.27313, -0.21833, -0.21833, -0.09996);
#elif QUALITY == 2
    const int RADIUS = 2;
    const float FILTER[9] = float[9](1.73170, -0.36111, 0.02872, -0.36111, -0.14183, 0.01853,
            0.02872, 0.01853, 0.00424);
#else
    const int RADIUS = 3;
    const float FILTER[16] = float[16](2.18978, -0.45988, 0.07635, -0.00609, -0.45988, -0.25803, 0.05104,
            -0.00473, 0.07635, 0.05104, 0.01220, -0.00210, -0.00609, -0.00473, -0.00210, -0.00042);
#endif

void main() {
    // Not from gl_FragCoord, because in a split screen the picture starts elsewhere in the window.
    ivec2 pixel = ivec2(texCoord * vec2(textureSize(m_Texture, 0)));
    ivec2 last = textureSize(m_Texture, 0) - 1;
    vec4 color = texelFetch(m_Texture, pixel, 0);
    vec3 center = vec3(0.0);
    vec3 details = vec3(0.0);
    vec3 smallest = vec3(1e10);
    vec3 largest = vec3(0.0);
    for (int y = -RADIUS; y <= RADIUS; y++) {
        for (int x = -RADIUS; x <= RADIUS; x++) {
            #if QUALITY == 0
                if (x != 0 && y != 0) {
                    continue;
                }
            #endif
            // With equal steps for the eye
            vec3 c = cleanColor(texelFetch(m_Texture, clamp(pixel + ivec2(x, y), ivec2(0), last), 0).rgb);
            c = pow(c, vec3(1.0 / 2.2));
            details += c * FILTER[abs(y) * (RADIUS + 1) + abs(x)];
            if (abs(x) <= 1 && abs(y) <= 1) {
                smallest = min(smallest, c);
                largest = max(largest, c);
            }
            if (x == 0 && y == 0) {
                center = c;
            }
        }
    }
    // The tone mapping hides steps with a faint pattern, which must stay faint.
    vec3 range = largest - smallest;
    float visible = smoothstep(2.0 / 255.0, 7.0 / 255.0, max(range.r, max(range.g, range.b)));
    if (visible > 0.0) {
        vec3 sharp = clamp(center + details * (m_Strength * visible), smallest, largest);
        color.rgb = pow(sharp, vec3(2.2));
    }
    gl_FragColor = color;
}
