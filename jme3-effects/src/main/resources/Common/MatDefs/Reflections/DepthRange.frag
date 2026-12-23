/*
 * Finds the nearest and the farthest distance in each square of 4 x 4 pixels.
 */

#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Source;
#ifdef FROM_DEPTH
    #import "Common/ShaderLib/Depth.glsllib"
    /** From the distances of the camera to those of the reflections. */
    uniform float m_DistanceShift;
#endif

/** The distance of the sky, which half floats can hold. */
const float FARTHEST = 65000.0;

vec2 readRange(ivec2 pixel) {
    vec4 value = texelFetch(m_Source, pixel, 0);
    #ifdef FROM_DEPTH
        if (Depth_isBackground(value.r)) {
            return vec2(FARTHEST);
        }
        return vec2(min(Depth_toDistance(value.r) + m_DistanceShift, FARTHEST));
    #else
        return value.rg;
    #endif
}

void main() {
    ivec2 corner = ivec2(gl_FragCoord.xy) * 4;
    ivec2 last = textureSize(m_Source, 0) - 1;
    vec2 range = vec2(FARTHEST, 0.0);
    for (int y = 0; y < 4; y++) {
        for (int x = 0; x < 4; x++) {
            vec2 other = readRange(min(corner + ivec2(x, y), last));
            range = vec2(min(range.x, other.x), max(range.y, other.y));
        }
    }
    gl_FragColor = vec4(range, 0.0, 1.0);
}
