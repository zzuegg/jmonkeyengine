#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/AntiAliasing/DisplayColor.glsllib"

// Makes a picture with more pixels from a single frame. Works with colors as seen on the
// display, so that bright pixels don't get dark rings.

uniform sampler2D m_Texture;

varying vec2 texCoord;

ivec2 last;
float exposure;

vec4 load(ivec2 pixel) {
    vec4 color = DisplayColor_clean(texelFetch(m_Texture, clamp(pixel, ivec2(0), last), 0));
    return vec4(DisplayColor_encode(color.rgb, exposure), color.a);
}

float brightness(vec4 color) {
    return dot(color.rgb, vec3(0.299, 0.587, 0.114));
}

/** The weights of a Catmull-Rom filter. */
vec4 cubic(float f) {
    return vec4(f * (-0.5 + f * (1.0 - 0.5 * f)), 1.0 + f * f * (1.5 * f - 2.5),
            f * (0.5 + f * (2.0 - 1.5 * f)), f * f * (0.5 * f - 0.5));
}

#if QUALITY == 0

    vec4 upscale(ivec2 corner, vec2 f) {
        vec4 x = cubic(f.x);
        vec4 y = cubic(f.y);
        vec4 sum = vec4(0.0);
        float weights = 0.0;
        vec4 smallest = vec4(1e10);
        vec4 largest = vec4(-1e10);
        for (int j = 0; j < 4; j++) {
            for (int i = 0; i < 4; i++) {
                bool isOuterX = i == 0 || i == 3;
                bool isOuterY = j == 0 || j == 3;
                if (isOuterX && isOuterY) {
                    continue; // hardly counts
                }
                vec4 color = load(corner + ivec2(i, j) - 1);
                float weight = x[i] * y[j];
                sum += color * weight;
                weights += weight;
                if (!isOuterX && !isOuterY) {
                    smallest = min(smallest, color);
                    largest = max(largest, color);
                }
            }
        }
        return clamp(sum / weights, smallest, largest);
    }

#else

    // Stretches a sharp filter along edges, so that they get no steps. The method is the one of
    // the upscaling in FidelityFX Super Resolution 1 by Timothy Lottes (AMD), written anew for
    // this engine.

    #if QUALITY == 1
        const int FIRST = -1;
        const int COUNT = 4;
    #elif QUALITY == 2
        const int FIRST = -2;
        const int COUNT = 6;
    #else
        const int FIRST = -3;
        const int COUNT = 8;
    #endif

    #if QUALITY == 2
        const float SPREAD = 0.5;
        const float ALONG = 0.6;
    #elif QUALITY == 3
        const float SPREAD = 0.35;
        const float ALONG = 0.7;
    #else
        const float ALONG = 0.5;
    #endif

    vec4 colors[COUNT * COUNT];
    float lights[COUNT * COUNT];

    float light(int x, int y) {
        return lights[(y - FIRST) * COUNT + x - FIRST];
    }

    /** Adds the direction in which the brightness changes, and how much it is an edge and no line. */
    void addGradient(int x, int y, float weight, inout vec2 direction, inout float edge) {
        float center = light(x, y);
        vec2 before = vec2(light(x - 1, y), light(x, y - 1));
        vec2 after = vec2(light(x + 1, y), light(x, y + 1));
        vec2 change = after - before;
        vec2 steepest = max(abs(after - center), abs(center - before));
        vec2 part = clamp(abs(change) / max(steepest, vec2(1e-5)), 0.0, 1.0);
        direction += change * weight;
        edge += dot(part, part) * weight;
    }

    vec4 upscale(ivec2 corner, vec2 f) {
        for (int y = 0; y < COUNT; y++) {
            for (int x = 0; x < COUNT; x++) {
                vec4 color = load(corner + ivec2(x, y) + FIRST);
                colors[y * COUNT + x] = color;
                lights[y * COUNT + x] = brightness(color);
            }
        }
        #if QUALITY >= 2
            // Looks at more pixels, so that the direction hardly changes along an edge.
            vec3 tensor = vec3(0.0);
            for (int y = -1; y <= 2; y++) {
                for (int x = -1; x <= 2; x++) {
                    vec2 change = vec2(light(x + 1, y) - light(x - 1, y), light(x, y + 1) - light(x, y - 1));
                    vec2 offset = vec2(x, y) - f;
                    tensor += vec3(change.x * change.x, change.y * change.y, change.x * change.y)
                            * exp(-SPREAD * dot(offset, offset));
                }
            }
            float difference = tensor.x - tensor.y;
            float strength = sqrt(difference * difference + 4.0 * tensor.z * tensor.z);
            // The direction in which the brightness changes most
            vec2 direction = difference > 0.0 ? vec2(difference + strength, 2.0 * tensor.z)
                    : vec2(2.0 * tensor.z, strength - difference);
            float steepness = length(direction);
            direction = steepness < 1e-6 ? vec2(1.0, 0.0) : direction / steepness;
            // 1 for a straight edge, 0 if there are several directions
            float edge = strength / (tensor.x + tensor.y + 1e-5);
            edge *= edge;
        #else
            vec2 direction = vec2(0.0);
            float edge = 0.0;
            addGradient(0, 0, (1.0 - f.x) * (1.0 - f.y), direction, edge);
            addGradient(1, 0, f.x * (1.0 - f.y), direction, edge);
            addGradient(0, 1, (1.0 - f.x) * f.y, direction, edge);
            addGradient(1, 1, f.x * f.y, direction, edge);
            float steepness = length(direction);
            direction = steepness < 1e-4 ? vec2(1.0, 0.0) : direction / steepness;
            edge *= 0.5;
            edge *= edge;
        #endif
        // Diagonal lines need a longer filter to reach the same pixels.
        float stretch = 1.0 / max(abs(direction.x), abs(direction.y));
        vec2 scale = vec2(1.0 + (stretch - 1.0) * edge, 1.0 - ALONG * edge);
        // The smaller, the wider is the window. Along edges, more pixels are needed.
        float lobe = 0.5 - 0.29 * edge;
        float limit = 1.0 / lobe;

        // Where there are no edges, such as in many textures, a plain filter is closer to the truth.
        vec4 plainX = cubic(f.x);
        vec4 plainY = cubic(f.y);
        vec4 plain = vec4(0.0);
        vec4 sum = vec4(0.0);
        float weights = 0.0;
        vec4 smallest = vec4(1e10);
        vec4 largest = vec4(-1e10);
        for (int y = 0; y < COUNT; y++) {
            for (int x = 0; x < COUNT; x++) {
                vec2 offset = vec2(x + FIRST, y + FIRST) - f;
                offset = vec2(dot(offset, direction), dot(offset, vec2(-direction.y, direction.x))) * scale;
                float d = min(dot(offset, offset), limit);
                // About a Lanczos filter, without a sine
                float wave = 0.4 * d - 1.0;
                float window = lobe * d - 1.0;
                float weight = (1.5625 * wave * wave - 0.5625) * window * window;
                vec4 color = colors[y * COUNT + x];
                sum += color * weight;
                weights += weight;
                int column = x + FIRST + 1;
                int row = y + FIRST + 1;
                if (column >= 0 && column < 4 && row >= 0 && row < 4) {
                    plain += color * (plainX[column] * plainY[row]);
                }
                if ((x + FIRST == 0 || x + FIRST == 1) && (y + FIRST == 0 || y + FIRST == 1)) {
                    smallest = min(smallest, color);
                    largest = max(largest, color);
                }
            }
        }
        return clamp(mix(plain, sum / weights, edge), smallest, largest);
    }

#endif

void main() {
    vec2 size = vec2(textureSize(m_Texture, 0));
    last = ivec2(size) - 1;
    exposure = DisplayColor_getExposure();
    vec2 place = texCoord * size - 0.5;
    vec2 corner = floor(place);
    vec4 color = upscale(ivec2(corner), place - corner);
    gl_FragColor = vec4(DisplayColor_decode(color.rgb, exposure), color.a);
}
