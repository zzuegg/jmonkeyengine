#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Blurs occlusion along surfaces. Several of these with a growing step make a wide blur.

// Visibility, and for bent normals the mean visible direction.
uniform sampler2D m_Texture;
uniform sampler2D m_Distance;
uniform int m_Step;
#ifdef NORMALS
    #import "Common/ShaderLib/GBuffer.glsllib"
    // Keeps the sides of an edge apart, for results that differ a lot between them.
    uniform sampler2D m_Normals;
    ivec2 fullSize;

    vec3 fetchNormal(ivec2 texel) {
        return GBuffer_unpackNormal(texelFetch(m_Normals, Occlusion_source(texel, fullSize), 0).rg);
    }
#endif

ivec2 size;

float fetchDistance(ivec2 texel) {
    return texelFetch(m_Distance, texel, 0).r;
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
    float distance = fetchDistance(texel);
    vec4 center = texelFetch(m_Texture, texel, 0);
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

    #ifdef NORMALS
        fullSize = textureSize(m_Normals, 0);
        vec3 normal = fetchNormal(texel);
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
            float otherDistance = fetchDistance(other);
            if (otherDistance == 0.0) {
                continue;
            }
            float expected = linear + dot(slopes, vec2(offset));
            float weight = Occlusion_depthWeight(linearize(otherDistance) - expected, tolerance)
                    * float((2 - abs(x)) * (2 - abs(y)));
            #ifdef NORMALS
                weight *= Occlusion_normalWeight(normal, fetchNormal(other));
            #endif
            sum += texelFetch(m_Texture, other, 0) * weight;
            weights += weight;
        }
    }
    sum /= weights;
    gl_FragColor = vec4(Occlusion_round(sum.r), sum.gba);
}
