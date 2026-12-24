#import "Common/ShaderLib/GLSLCompat.glsllib"

// Finds the shape of each edge for SMAA, and how much of the pixels beside it the smooth edge
// would cover. Adapted from SMAA 1x, https://github.com/iryoku/smaa. SmaaArea.png and
// SmaaSearch.png are its lookup tables. Here is the license:
//
// Copyright (C) 2013 Jorge Jimenez (jorge@iryoku.com)
// Copyright (C) 2013 Jose I. Echevarria (joseignacioechevarria@gmail.com)
// Copyright (C) 2013 Belen Masia (bmasia@unizar.es)
// Copyright (C) 2013 Fernando Navarro (fernandn@microsoft.com)
// Copyright (C) 2013 Diego Gutierrez (diegog@unizar.es)
// 
// Permission is hereby granted, free of charge, to any person obtaining a copy
// this software and associated documentation files (the "Software"), to deal in
// the Software without restriction, including without limitation the rights to
// use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
// the Software, and to permit persons to whom the Software is furnished to do so,
// subject to the following conditions:
// 
// The above copyright notice and this permission notice shall be included in all
// copies or substantial portions of the Software. As clarification, there is no
// requirement that the copyright notice and permission be included in binary
// distributions of the Software.
// 
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
// FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
// COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER
// IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN
// CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

uniform sampler2D m_Edges;
uniform sampler2D m_Area;
uniform sampler2D m_Search;

varying vec2 texCoord;

#if QUALITY == 0
    const int SEARCH_STEPS = 4;
#elif QUALITY == 1
    const int SEARCH_STEPS = 8;
#elif QUALITY == 2
    const int SEARCH_STEPS = 16;
    const int DIAGONAL_STEPS = 8;
#else
    const int SEARCH_STEPS = 32;
    const int DIAGONAL_STEPS = 16;
#endif
#if QUALITY >= 1
    #define CORNERS
#endif
#if QUALITY >= 2
    #define DIAGONALS
#endif
const float CORNER_ROUNDING = 0.25;
const float SHORTEST_DIAGONAL = 6.0;
const float DIAGONAL_STRENGTH = 0.75;

const float AREA_DISTANCE = 16.0;
const float AREA_DISTANCE_DIAGONAL = 20.0;
const vec2 AREA_TEXEL = 1.0 / vec2(160.0, 80.0);
const vec2 SEARCH_SIZE = vec2(66.0, 33.0);
const vec2 SEARCH_PACKED_SIZE = vec2(64.0, 16.0);

vec2 texel;

vec2 edges(vec2 place) {
    return texture2DLod(m_Edges, place, 0.0).rg;
}

vec2 edges(vec2 place, vec2 offset) {
    return texture2DLod(m_Edges, place + offset * texel, 0.0).rg;
}

#ifdef DIAGONALS

    // Reads two edges at once from between two pixels.
    vec2 decode(vec2 e) {
        e.r *= abs(5.0 * e.r - 5.0 * 0.75);
        return round(e);
    }

    vec4 decode(vec4 e) {
        e.rb *= abs(5.0 * e.rb - 5.0 * 0.75);
        return round(e);
    }

    /** Returns the distance to the end of a diagonal line, and whether there was still an edge. */
    vec2 searchDiagonal1(vec2 place, vec2 direction, out vec2 e) {
        float steps = -1.0;
        float found = 1.0;
        e = vec2(0.0);
        for (int i = 0; i < DIAGONAL_STEPS && found > 0.9; i++) {
            place += texel * direction;
            steps += 1.0;
            e = edges(place);
            found = dot(e, vec2(0.5));
        }
        return vec2(steps, found);
    }

    vec2 searchDiagonal2(vec2 place, vec2 direction, out vec2 e) {
        float steps = -1.0;
        float found = 1.0;
        e = vec2(0.0);
        place.x += 0.25 * texel.x;
        for (int i = 0; i < DIAGONAL_STEPS && found > 0.9; i++) {
            place += texel * direction;
            steps += 1.0;
            e = decode(edges(place));
            found = dot(e, vec2(0.5));
        }
        return vec2(steps, found);
    }

    vec2 getDiagonalArea(vec2 distance, vec2 e) {
        vec2 place = (AREA_DISTANCE_DIAGONAL * e + distance + 0.5) * AREA_TEXEL;
        // These are in the right half of the texture.
        place.x += 0.5;
        return DIAGONAL_STRENGTH * texture2DLod(m_Area, place, 0.0).rg;
    }

    vec2 getDiagonalWeights(vec2 place, vec2 e) {
        vec2 weights = vec2(0.0);
        vec4 d = vec4(0.0);
        vec2 end;
        if (e.r > 0.0) {
            d.xz = searchDiagonal1(place, vec2(-1.0, 1.0), end);
            d.x += end.y > 0.9 ? 1.0 : 0.0;
        }
        d.yw = searchDiagonal1(place, vec2(1.0, -1.0), end);
        if (d.x + d.y > SHORTEST_DIAGONAL) {
            vec4 coords = place.xyxy + vec4(-d.x + 0.25, d.x, d.y, -d.y - 0.25) * texel.xyxy;
            vec4 c;
            c.xy = edges(coords.xy, vec2(-1.0, 0.0));
            c.zw = edges(coords.zw, vec2(1.0, 0.0));
            c.yxwz = decode(c.xyzw);
            vec2 crossing = 2.0 * c.xz + c.yw;
            // If the end was not found, nothing is known about it.
            crossing *= 1.0 - step(vec2(0.9), d.zw);
            weights += getDiagonalArea(d.xy, crossing);
        }

        d = vec4(0.0);
        d.xz = searchDiagonal2(place, vec2(-1.0, -1.0), end);
        if (edges(place, vec2(1.0, 0.0)).r > 0.0) {
            d.yw = searchDiagonal2(place, vec2(1.0, 1.0), end);
            d.y += end.y > 0.9 ? 1.0 : 0.0;
        }
        if (d.x + d.y > SHORTEST_DIAGONAL) {
            vec4 coords = place.xyxy + vec4(-d.x, -d.x, d.y, d.y) * texel.xyxy;
            vec4 c;
            c.x = edges(coords.xy, vec2(-1.0, 0.0)).g;
            c.y = edges(coords.xy, vec2(0.0, -1.0)).r;
            c.zw = edges(coords.zw, vec2(1.0, 0.0)).gr;
            vec2 crossing = 2.0 * c.xz + c.yw;
            crossing *= 1.0 - step(vec2(0.9), d.zw);
            weights += getDiagonalArea(d.xy, crossing).gr;
        }
        return weights;
    }
#endif

/** Returns how many pixels of the last step of a search belong to the line. */
float getSearchLength(vec2 e, float offset) {
    vec2 scale = SEARCH_SIZE * vec2(0.5, -1.0) + vec2(-1.0, 1.0);
    vec2 bias = SEARCH_SIZE * vec2(offset, 1.0) + vec2(0.5, -0.5);
    float result = texture2DLod(m_Search, (scale * e + bias) / SEARCH_PACKED_SIZE, 0.0).r;
    return 3.25 - 255.0 / 127.0 * result;
}

/**
 * Follows an edge from pixel to pixel, two at a time. The place lies between four pixels, so
 * that the filtered value tells which of them have an edge.
 */
float searchX(vec2 place, float direction) {
    vec2 e = vec2(0.0, 1.0);
    for (int i = 0; i < SEARCH_STEPS && e.g > 0.8281 && e.r == 0.0; i++) {
        e = edges(place);
        place.x += 2.0 * direction * texel.x;
    }
    return place.x - direction * texel.x * getSearchLength(e, direction < 0.0 ? 0.0 : 0.5);
}

float searchY(vec2 place, float direction) {
    vec2 e = vec2(1.0, 0.0);
    for (int i = 0; i < SEARCH_STEPS && e.r > 0.8281 && e.g == 0.0; i++) {
        e = edges(place);
        place.y += 2.0 * direction * texel.y;
    }
    return place.y - direction * texel.y * getSearchLength(e.gr, direction < 0.0 ? 0.0 : 0.5);
}

vec2 getArea(vec2 distance, float e1, float e2) {
    // The distances are stored as their square roots.
    vec2 place = AREA_DISTANCE * round(4.0 * vec2(e1, e2)) + sqrt(distance);
    return texture2DLod(m_Area, (place + 0.5) * AREA_TEXEL, 0.0).rg;
}

/** Returns how much of the weights is left at both ends, so that corners stay sharp. */
vec2 getRounding(vec2 d) {
    vec2 closer = step(d.xy, d.yx);
    return (1.0 - CORNER_ROUNDING) * closer / (closer.x + closer.y);
}

void main() {
    vec2 size = vec2(textureSize(m_Edges, 0));
    texel = 1.0 / size;
    vec2 pixel = floor(gl_FragCoord.xy) + 0.5;
    vec2 place = pixel * texel;
    vec4 weights = vec4(0.0);
    vec2 e = texelFetch(m_Edges, ivec2(gl_FragCoord.xy), 0).rg;

    if (e.g > 0.0) {
        #ifdef DIAGONALS
            weights.rg = getDiagonalWeights(place, e);
            if (weights.r + weights.g > 0.0) {
                e.r = 0.0;
            } else
        #endif
        {
            float left = searchX(place + vec2(-0.25, -0.125) * texel, -1.0);
            float right = searchX(place + vec2(1.25, -0.125) * texel, 1.0);
            vec2 d = abs(round(size.x * vec2(left, right) - pixel.x));
            float y = place.y - 0.25 * texel.y;
            float e1 = edges(vec2(left, y)).r;
            float e2 = edges(vec2(right, y), vec2(1.0, 0.0)).r;
            weights.rg = getArea(d, e1, e2);
            #ifdef CORNERS
                vec2 rounding = getRounding(d);
                vec2 a = vec2(left, place.y);
                vec2 b = vec2(right, place.y);
                vec2 factor = vec2(1.0);
                factor.x -= rounding.x * edges(a, vec2(0.0, 1.0)).r + rounding.y * edges(b, vec2(1.0, 1.0)).r;
                factor.y -= rounding.x * edges(a, vec2(0.0, -2.0)).r + rounding.y * edges(b, vec2(1.0, -2.0)).r;
                weights.rg *= clamp(factor, 0.0, 1.0);
            #endif
        }
    }

    if (e.r > 0.0) {
        float top = searchY(place + vec2(-0.125, -0.25) * texel, -1.0);
        float bottom = searchY(place + vec2(-0.125, 1.25) * texel, 1.0);
        vec2 d = abs(round(size.y * vec2(top, bottom) - pixel.y));
        float x = place.x - 0.25 * texel.x;
        float e1 = edges(vec2(x, top)).g;
        float e2 = edges(vec2(x, bottom), vec2(0.0, 1.0)).g;
        weights.ba = getArea(d, e1, e2);
        #ifdef CORNERS
            vec2 rounding = getRounding(d);
            vec2 a = vec2(place.x, top);
            vec2 b = vec2(place.x, bottom);
            vec2 factor = vec2(1.0);
            factor.x -= rounding.x * edges(a, vec2(1.0, 0.0)).g + rounding.y * edges(b, vec2(1.0, 1.0)).g;
            factor.y -= rounding.x * edges(a, vec2(-2.0, 0.0)).g + rounding.y * edges(b, vec2(-2.0, 1.0)).g;
            weights.ba *= clamp(factor, 0.0, 1.0);
        #endif
    }
    gl_FragColor = weights;
}
