#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Octahedron.glsllib"

// Computes the mean of the distance around each direction, and of its square.

uniform sampler2D m_Distances;

in vec2 texel;
// The tile, and the distance between probes. 0 to clear the tile.
flat in vec4 tileValue;

const float INNER = 14.0;
const int TILE_SIZE = 16;

void main() {
    gl_FragColor = vec4(-1.0, 1.0, 0.0, 1.0);
    if (tileValue.w == 0.0) {
        return;
    }
    vec3 direction = Octahedron_decode(Octahedron_wrap((floor(texel) - 0.5) / INNER));
    ivec2 corner = ivec2(tileValue.xy) * TILE_SIZE;
    // Farther than any place that reads it.
    float limit = tileValue.w * 2.6;
    vec2 sum = vec2(0.0);
    float weights = 0.0;
    float backs = 0.0;
    float all = 0.0;
    for (int y = 0; y < TILE_SIZE; y++) {
        for (int x = 0; x < TILE_SIZE; x++) {
            vec3 point = Octahedron_decodePoint((vec2(x, y) + 0.5) / float(TILE_SIZE));
            float solidAngle = Octahedron_solidAngle(point);
            float distance = texelFetch(m_Distances, corner + ivec2(x, y), 0).r;
            all += solidAngle;
            if (distance < 0.0) {
                backs += solidAngle;
                // Keeps light from coming in from behind a wall.
                distance *= -0.2;
            }
            float weight = pow(max(dot(normalize(point), direction), 0.0), 50.0) * solidAngle;
            distance = min(distance, limit);
            sum += vec2(distance, distance * distance) * weight;
            weights += weight;
        }
    }
    if (backs > all * 0.25) {
        // Inside of something.
        return;
    }
    gl_FragColor = vec4(sum / weights, 0.0, 1.0);
}
