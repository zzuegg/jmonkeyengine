#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Blurs occlusion along surfaces. Several of these with a growing step make a wide blur.

uniform sampler2D m_Texture;
uniform int m_Step;
uniform float m_Radius;

ivec2 size;

/** Returns a value that changes linearly along a flat surface. */
float linearize(float distance) {
    #ifdef ORTHOGRAPHIC
        return distance;
    #else
        return 1.0 / distance;
    #endif
}

float slope(ivec2 texel, ivec2 direction, float center) {
    float a = texelFetch(m_Texture, max(texel - direction, ivec2(0)), 0).g;
    float b = texelFetch(m_Texture, min(texel + direction, size - 1), 0).g;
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
    vec4 center = texelFetch(m_Texture, texel, 0);
    if (center.g == 0.0) {
        gl_FragColor = center;
        return;
    }
    float linear = linearize(center.g);
    vec2 slopes = vec2(slope(texel, ivec2(1, 0), linear), slope(texel, ivec2(0, 1), linear));
    float tolerance = 0.1 * m_Radius + 0.003 * center.g;
    #ifndef ORTHOGRAPHIC
        tolerance /= center.g * center.g;
    #endif

    float sum = center.r * 4.0;
    float weights = 4.0;
    #ifdef BENT_NORMALS
        vec3 bent = GBuffer_unpackNormal(center.ba) * 4.0;
    #endif
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 offset = ivec2(x, y) * m_Step;
            ivec2 other = texel + offset;
            if (offset == ivec2(0) || any(lessThan(other, ivec2(0))) || any(greaterThanEqual(other, size))) {
                continue;
            }
            vec4 value = texelFetch(m_Texture, other, 0);
            if (value.g == 0.0) {
                continue;
            }
            float expected = linear + dot(slopes, vec2(offset));
            float weight = Occlusion_depthWeight(linearize(value.g) - expected, tolerance)
                    * float((2 - abs(x)) * (2 - abs(y)));
            sum += value.r * weight;
            weights += weight;
            #ifdef BENT_NORMALS
                bent += GBuffer_unpackNormal(value.ba) * weight;
            #endif
        }
    }
    gl_FragColor = vec4(sum / weights, center.g, 0.0, 1.0);
    #ifdef BENT_NORMALS
        gl_FragColor.ba = GBuffer_packNormal(normalize(bent));
    #endif
}
