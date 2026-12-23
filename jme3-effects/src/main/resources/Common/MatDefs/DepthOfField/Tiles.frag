#import "Common/ShaderLib/GLSLCompat.glsllib"

// Finds the largest disk of close objects in each tile of the picture, or, when given such
// tiles, in the tiles around. A disk is never larger than a tile, so the result tells how
// far a pixel has to look.

uniform sampler2D m_Texture;

void main() {
    ivec2 last = textureSize(m_Texture, 0) - 1;
    ivec2 tile = ivec2(gl_FragCoord.xy);
    float largest = 0.0;
    #ifdef TILE_SIZE
        ivec2 start = tile * TILE_SIZE;
        for (int y = 0; y < TILE_SIZE; y++) {
            for (int x = 0; x < TILE_SIZE; x++) {
                largest = max(largest, texelFetch(m_Texture, min(start + ivec2(x, y), last), 0).a);
            }
        }
    #else
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                largest = max(largest, texelFetch(m_Texture, clamp(tile + ivec2(x, y), ivec2(0), last), 0).r);
            }
        }
    #endif
    gl_FragColor = vec4(largest, 0.0, 0.0, 1.0);
}
