#import "Common/ShaderLib/GLSLCompat.glsllib"

// Finds the edges for SMAA. Red: an edge to the pixel on the left. Green: an edge to the pixel
// in the row before. Adapted from SMAA, see SmaaWeights.frag for its license.

uniform sampler2D m_Display; // brightness in alpha

varying vec2 texCoord;

#if QUALITY == 0
    const float THRESHOLD = 0.15;
#elif QUALITY < 3
    const float THRESHOLD = 0.1;
#else
    const float THRESHOLD = 0.05;
#endif
// An edge next to one that is more than this many times as strong is not visible.
const float ADAPTATION = 2.0;

ivec2 last;

vec4 load(ivec2 pixel) {
    return texelFetch(m_Display, clamp(pixel, ivec2(0), last), 0);
}

float difference(vec4 a, vec4 b) {
    #if QUALITY < 2
        return abs(a.a - b.a);
    #else
        vec3 d = abs(a.rgb - b.rgb);
        return max(d.r, max(d.g, d.b));
    #endif
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    last = textureSize(m_Display, 0) - 1;
    vec4 center = load(pixel);
    vec4 left = load(pixel - ivec2(1, 0));
    vec4 top = load(pixel - ivec2(0, 1));
    vec2 delta = vec2(difference(center, left), difference(center, top));
    vec2 edges = step(vec2(THRESHOLD), delta);
    if (edges.x + edges.y > 0.0) {
        float largest = max(delta.x, delta.y);
        largest = max(largest, difference(center, load(pixel + ivec2(1, 0))));
        largest = max(largest, difference(center, load(pixel + ivec2(0, 1))));
        largest = max(largest, difference(left, load(pixel - ivec2(2, 0))));
        largest = max(largest, difference(top, load(pixel - ivec2(0, 2))));
        edges *= step(vec2(largest), ADAPTATION * delta);
    }
    gl_FragColor = vec4(edges, 0.0, 0.0);
}
