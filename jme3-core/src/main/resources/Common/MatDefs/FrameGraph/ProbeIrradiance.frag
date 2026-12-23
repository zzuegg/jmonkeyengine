#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Octahedron.glsllib"

// Adds up the light that arrives at a surface from all directions.

uniform sampler2D m_Radiance;
uniform vec2 m_TexelSize;

in vec2 texel;
// The tile, and how much of the new light to use, or -1 to clear the tile.
flat in vec4 tileValue;

const float INNER = 6.0;
const float TILE_SIZE = 16.0;

void main() {
    if (tileValue.w < 0.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec3 normal = Octahedron_decode(Octahedron_wrap((floor(texel) - 0.5) / INNER));
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    // Filtering reads four texels at once.
    for (float y = 1.0; y < TILE_SIZE; y += 2.0) {
        for (float x = 1.0; x < TILE_SIZE; x += 2.0) {
            vec2 place = vec2(x, y);
            vec3 point = Octahedron_decodePoint(place / TILE_SIZE);
            float weight = max(dot(normalize(point), normal), 0.0) * Octahedron_solidAngle(point);
            if (weight > 0.0) {
                sum += textureLod(m_Radiance, (tileValue.xy * TILE_SIZE + place) * m_TexelSize, 0.0).rgb * weight;
                weights += weight;
            }
        }
    }
    gl_FragColor = vec4(sum / weights, tileValue.w);
}
