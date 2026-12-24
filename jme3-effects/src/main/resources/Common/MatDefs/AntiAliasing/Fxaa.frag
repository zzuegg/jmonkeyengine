#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/AntiAliasing/DisplayColor.glsllib"

// Fast approximate anti-aliasing. Follows each edge to both of its ends, and mixes the pixels
// beside it by the distance to the closer one. The method is the one of FXAA 3.11 by
// Timothy Lottes, written anew for this engine.

uniform sampler2D m_Texture;
uniform sampler2D m_Display; // brightness in alpha

varying vec2 texCoord;

// How far the search goes in each step, in pixels. Longer steps look at two pixels at once.
#if QUALITY == 0
    const int STEPS = 4;
    const float STEP[STEPS] = float[STEPS](1.0, 1.5, 3.0, 12.0);
    const float THRESHOLD = 0.166;
    const float SMALLEST = 0.0833;
#elif QUALITY == 1
    const int STEPS = 8;
    const float STEP[STEPS] = float[STEPS](1.0, 1.5, 2.0, 2.0, 2.0, 2.0, 4.0, 8.0);
    const float THRESHOLD = 0.166;
    const float SMALLEST = 0.0625;
#elif QUALITY == 2
    const int STEPS = 12;
    const float STEP[STEPS] = float[STEPS](1.0, 1.5, 2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 4.0, 8.0);
    const float THRESHOLD = 0.125;
    const float SMALLEST = 0.0312;
#else
    const int STEPS = 20;
    const float STEP[STEPS] = float[STEPS](1.0, 1.0, 1.0, 1.0, 1.0, 1.5, 2.0, 2.0, 2.0, 2.0,
            2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 4.0, 4.0, 8.0);
    const float THRESHOLD = 0.063;
    const float SMALLEST = 0.0312;
#endif

uniform float m_Smoothing;

float brightness(vec2 place) {
    return texture2DLod(m_Display, place, 0.0).a;
}

void main() {
    vec2 size = vec2(textureSize(m_Texture, 0));
    vec2 texel = 1.0 / size;
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 place = (vec2(pixel) + 0.5) * texel;
    vec4 color = texelFetch(m_Texture, pixel, 0);

    float m = brightness(place);
    float n = brightness(place + vec2(0.0, texel.y));
    float s = brightness(place - vec2(0.0, texel.y));
    float e = brightness(place + vec2(texel.x, 0.0));
    float w = brightness(place - vec2(texel.x, 0.0));
    float largest = max(m, max(max(n, s), max(e, w)));
    float range = largest - min(m, min(min(n, s), min(e, w)));
    if (range < max(SMALLEST, largest * THRESHOLD)) {
        gl_FragColor = color;
        return;
    }

    float ne = brightness(place + texel);
    float sw = brightness(place - texel);
    float nw = brightness(place + vec2(-texel.x, texel.y));
    float se = brightness(place + vec2(texel.x, -texel.y));

    // Things as small as a pixel are softened, no matter if there is an edge.
    float around = (2.0 * (n + s + e + w) + ne + nw + se + sw) / 12.0;
    float small = smoothstep(0.0, 1.0, clamp(abs(around - m) / range, 0.0, 1.0));
    small *= small * m_Smoothing;

    float horizontal = abs(nw + sw - 2.0 * w) + 2.0 * abs(n + s - 2.0 * m) + abs(ne + se - 2.0 * e);
    float vertical = abs(nw + ne - 2.0 * n) + 2.0 * abs(w + e - 2.0 * m) + abs(sw + se - 2.0 * s);
    bool isHorizontal = horizontal >= vertical;
    float before = isHorizontal ? s : w;
    float after = isHorizontal ? n : e;
    vec2 across = isHorizontal ? vec2(0.0, texel.y) : vec2(texel.x, 0.0);
    vec2 along = isHorizontal ? vec2(texel.x, 0.0) : vec2(0.0, texel.y);
    float other = after;
    if (abs(before - m) >= abs(after - m)) {
        across = -across;
        other = before;
    }

    // Walks between the two rows of pixels, until the brightness is no longer the one here.
    float middle = 0.5 * (m + other);
    float limit = 0.25 * abs(other - m);
    vec2 start = place + 0.5 * across;
    float distanceA = 0.0;
    float distanceB = 0.0;
    float endA = 0.0;
    float endB = 0.0;
    bool doneA = false;
    bool doneB = false;
    for (int i = 0; i < STEPS && !(doneA && doneB); i++) {
        if (!doneA) {
            distanceA += STEP[i];
            endA = brightness(start - along * distanceA) - middle;
            doneA = abs(endA) >= limit;
        }
        if (!doneB) {
            distanceB += STEP[i];
            endB = brightness(start + along * distanceB) - middle;
            doneB = abs(endB) >= limit;
        }
    }
    float end = distanceA < distanceB ? endA : endB;
    float part = 0.0;
    // Only one of the two rows has to be mixed at each end.
    if ((end < 0.0) != (m < middle)) {
        part = 0.5 - min(distanceA, distanceB) / (distanceA + distanceB);
    }
    part = max(part, small);

    ivec2 beside = clamp(pixel + ivec2(sign(across)), ivec2(0), ivec2(size) - 1);
    vec4 a = DisplayColor_clean(color);
    vec4 b = DisplayColor_clean(texelFetch(m_Texture, beside, 0));
    float exposure = DisplayColor_getExposure();
    float weightA = (1.0 - part) * DisplayColor_getWeight(a.rgb, exposure);
    float weightB = part * DisplayColor_getWeight(b.rgb, exposure);
    gl_FragColor = (a * weightA + b * weightB) / (weightA + weightB);
}
