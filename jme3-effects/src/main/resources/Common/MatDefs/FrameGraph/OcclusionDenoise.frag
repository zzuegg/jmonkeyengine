#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Blurs occlusion along surfaces. Several of these with a growing step make a wide blur.

uniform sampler2D m_Texture;
#ifdef BENT_NORMALS
    uniform sampler2D m_Distance;
#endif
uniform int m_Step;

ivec2 size;

/** Returns visibility and distance, or visibility and direction. */
vec4 fetch(ivec2 texel, out float distance) {
    vec4 value = texelFetch(m_Texture, texel, 0);
    #ifdef BENT_NORMALS
        distance = texelFetch(m_Distance, texel, 0).r;
    #else
        distance = value.g;
    #endif
    return value;
}

float fetchDistance(ivec2 texel) {
    #ifdef BENT_NORMALS
        return texelFetch(m_Distance, texel, 0).r;
    #else
        return texelFetch(m_Texture, texel, 0).g;
    #endif
}

/** Returns a value that changes linearly along a flat surface. */
float linearize(float distance) {
    #ifdef ORTHOGRAPHIC
        return distance;
    #else
        return 1.0 / distance;
    #endif
}

float slope(ivec2 texel, ivec2 direction, float center) {
    float a = fetchDistance(max(texel - direction, ivec2(0)));
    float b = fetchDistance(min(texel + direction, size - 1));
    float slopeA = a == 0.0 ? 1e10 : center - linearize(a);
    float slopeB = b == 0.0 ? 1e10 : linearize(b) - center;
    // At the edge of the screen, one of them is 0 because there is no neighbor.
    if (any(lessThan(texel - direction, ivec2(0)))) {
        slopeA = slopeB;
    } else if (any(greaterThan(texel + direction, size - 1))) {
        slopeB = slopeA;
    }
    float result = abs(slopeA) < abs(slopeB) ? slopeA : slopeB;
    return abs(result) > 1e9 ? 0.0 : result;
}

void main() {
    size = textureSize(m_Texture, 0);
    ivec2 texel = ivec2(gl_FragCoord.xy);
    float distance;
    vec4 center = fetch(texel, distance);
    if (distance == 0.0) {
        gl_FragColor = center;
        return;
    }
    float linear = linearize(distance);
    vec2 slopes = vec2(slope(texel, ivec2(1, 0), linear), slope(texel, ivec2(0, 1), linear));
    float tolerance = Occlusion_tolerance(distance);
    #ifndef ORTHOGRAPHIC
        tolerance /= distance * distance;
    #endif

    vec4 sum = center * 4.0;
    float weights = 4.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 offset = ivec2(x, y) * m_Step;
            ivec2 other = texel + offset;
            if (offset == ivec2(0) || any(lessThan(other, ivec2(0))) || any(greaterThanEqual(other, size))) {
                continue;
            }
            float otherDistance;
            vec4 value = fetch(other, otherDistance);
            if (otherDistance == 0.0) {
                continue;
            }
            float expected = linear + dot(slopes, vec2(offset));
            float weight = Occlusion_depthWeight(linearize(otherDistance) - expected, tolerance)
                    * float((2 - abs(x)) * (2 - abs(y)));
            sum += value * weight;
            weights += weight;
        }
    }
    sum /= weights;
    #ifndef BENT_NORMALS
        sum.g = distance;
    #endif
    gl_FragColor = vec4(Occlusion_round(sum.r), sum.gba);
}
