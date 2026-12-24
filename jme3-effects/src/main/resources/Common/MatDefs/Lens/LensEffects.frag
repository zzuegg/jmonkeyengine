#import "Common/ShaderLib/GLSLCompat.glsllib"

// Color fringes, dark corners and film grain, in this order, like on the way through a camera.

uniform sampler2D m_Texture;
#ifdef FRINGE_SAMPLES
    // How far the outermost samples are away at the corners, relative to the height
    uniform float m_Fringes;
#endif
uniform float m_Vignette;
#ifdef GRAIN
    uniform float m_Grain;
    // The size of a grain in pixels
    uniform float m_GrainSize;
    uniform int m_Seed;
#endif

varying vec2 texCoord;

#ifdef FRINGE_SAMPLES
    vec3 getColor(vec2 fromCenter, float aspect) {
        vec2 corner = vec2(aspect, 1.0);
        vec2 position = fromCenter * corner;
        // Grows with the square of the distance, so the center stays sharp.
        vec2 shift = fromCenter * m_Fringes * 4.0 * length(position) / dot(corner, corner);
        vec3 sum = vec3(0.0);
        vec3 weights = vec3(0.0);
        for (int i = 0; i < FRINGE_SAMPLES; i++) {
            // Goes through the colors of the rainbow, from red to blue.
            float t = float(i) / float(FRINGE_SAMPLES - 1) * 2.0 - 1.0;
            vec3 weight = vec3(max(-t, 0.0), 1.0 - abs(t), max(t, 0.0));
            sum += textureLod(m_Texture, texCoord + shift * t, 0.0).rgb * weight;
            weights += weight;
        }
        return sum / weights;
    }
#endif

#ifdef GRAIN
    uint hash(uint x) {
        // PCG, from Jarzynski and Olano, "Hash Functions for GPU Rendering"
        uint state = x * 747796405u + 2891336453u;
        uint word = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
        return (word >> 22u) ^ word;
    }

    /** Returns a random number with a bell curve, an average of 0 and a deviation of 1. */
    float getRandom(ivec2 cell) {
        uint h = hash(uint(cell.x) + hash(uint(cell.y) + hash(uint(m_Seed))));
        // The sum of 4 random bytes.
        float sum = float((h & 255u) + ((h >> 8u) & 255u) + ((h >> 16u) & 255u) + (h >> 24u));
        return (sum - 510.0) / 147.8;
    }

    float getGrain() {
        vec2 position = gl_FragCoord.xy / m_GrainSize;
        ivec2 cell = ivec2(floor(position));
        #ifdef ROUND_GRAINS
            // Dividing by the length of the weights keeps the strength the same everywhere
            // between the random numbers.
            float sum = 0.0;
            float squares = 0.0;
            for (int y = -1; y <= 1; y++) {
                for (int x = -1; x <= 1; x++) {
                    vec2 offset = vec2(x, y) + 0.5 - fract(position);
                    float weight = exp(-2.5 * dot(offset, offset));
                    sum += getRandom(cell + ivec2(x, y)) * weight;
                    squares += weight * weight;
                }
            }
            return sum / sqrt(squares);
        #else
            return getRandom(cell);
        #endif
    }
#endif

void main() {
    vec2 size = vec2(textureSize(m_Texture, 0));
    float aspect = size.x / size.y;
    vec2 fromCenter = texCoord - 0.5;
    // Not from gl_FragCoord, because in a split screen the picture starts elsewhere in the window.
    vec4 color = texelFetch(m_Texture, ivec2(texCoord * size), 0);
    #ifdef FRINGE_SAMPLES
        color.rgb = getColor(fromCenter, aspect);
    #endif
    // The natural loss of light in a lens, with the 4th power of the cosine of the angle.
    vec2 position = fromCenter * vec2(aspect, 1.0);
    float distance2 = dot(position, position) * 4.0 / (aspect * aspect + 1.0);
    float cosine2 = 1.0 / (1.0 + m_Vignette * distance2);
    color.rgb *= cosine2 * cosine2;
    #ifdef GRAIN
        // Strongest in the middle tones, as seen on a display. It multiplies the light, so on
        // average the picture stays as bright as it was. For that, the limits of the display
        // must cut off as much above as below, also in the brightest channel.
        float brightest = max(max(color.r, max(color.g, color.b)), 1e-4);
        float strength = m_Grain * 2.2 * 4.0 * (1.0 - pow(min(brightest, 1.0), 1.0 / 2.2));
        float limit = clamp(1.0 / brightest - 1.0, 0.0, 1.0);
        color.rgb *= 1.0 + clamp(getGrain() * strength, -limit, limit);
    #endif
    gl_FragColor = vec4(clamp(color.rgb, 0.0, 1.0), color.a);
}
