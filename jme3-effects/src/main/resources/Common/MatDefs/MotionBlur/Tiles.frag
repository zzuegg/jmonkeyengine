#import "Common/ShaderLib/GLSLCompat.glsllib"

// Finds the longest streak in each tile of the picture, or, when given such tiles, the
// longest one that can reach a tile from the tiles around.

uniform sampler2D m_Texture;

void main() {
    ivec2 last = textureSize(m_Texture, 0) - 1;
    ivec2 tile = ivec2(gl_FragCoord.xy);
    vec2 longest = vec2(0.0);
    #ifdef TILE_SIZE
        ivec2 start = tile * TILE_SIZE;
        for (int y = 0; y < TILE_SIZE; y++) {
            for (int x = 0; x < TILE_SIZE; x++) {
                vec2 streak = texelFetch(m_Texture, min(start + ivec2(x, y), last), 0).rg;
                longest = dot(streak, streak) > dot(longest, longest) ? streak : longest;
            }
        }
    #else
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec2 streak = texelFetch(m_Texture, clamp(tile + ivec2(x, y), ivec2(0), last), 0).rg;
                // A tile at a corner matters only if its streak points here.
                bool reaches = x * y == 0 || float(x * y) * streak.x * streak.y > 0.0;
                longest = reaches && dot(streak, streak) > dot(longest, longest) ? streak : longest;
            }
        }
    #endif
    gl_FragColor = vec4(longest, 0.0, 1.0);
}
