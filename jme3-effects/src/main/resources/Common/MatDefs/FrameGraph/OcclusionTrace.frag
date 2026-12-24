#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"
#import "Common/MatDefs/FrameGraph/OcclusionNormal.glsllib"

// Measures how much of the sky each surface sees, see Jimenez et al., "Practical Realtime
// Strategies for Accurate Indirect Occlusion". The noise, the falloff and the bent normals
// follow XeGTAO by Intel (MIT license).

uniform sampler2D m_Distance0;
#ifndef PATTERN
    uniform sampler2D m_Distance1;
    uniform sampler2D m_Distance2;
    uniform float m_NoiseIndex;
#endif

// Directions, and samples on each side of them. The pattern has only one side, because its
// other texels look the other way. More steps are better than more directions.
#ifdef PATTERN
    #define SIDES 1
#else
    #define SIDES 2
#endif
#ifndef SLICES
    #define SLICES 1
#endif
#ifndef STEPS
    #define STEPS 8
#endif

const float PI = 3.14159265;
// The part of the radius over which occluders lose their effect.
const float FALLOFF = 0.615;

// The mean direction of a surface without occluders.
const vec3 OPEN_DIRECTION = vec3(0.0, 0.0, 2.0 / 3.0);

ivec2 size0;
ivec2 size1;
ivec2 size2;

#ifdef PATTERN
/**
 * Returns two numbers that repeat every 4x4 texels. Each of 16 values occurs once. Every row,
 * column and square of 2x2 texels has numbers from all four quarters, so that the mean is
 * still good at edges, where a part of the 4x4 texels belongs to another surface.
 */
vec2 noise(ivec2 pixel) {
    // Two orthogonal Latin squares, from multiplications in the field with 4 elements.
    ivec2 p = pixel & 3;
    int twice = (((p.y >> 1) ^ (p.y & 1)) << 1) | (p.y >> 1);
    int coarse = p.x ^ twice;
    int fine = p.x ^ twice ^ p.y;
    int index = coarse * 4 + fine;
    // The second one is the same with the bits in reverse order.
    int reversed = (index & 1) * 8 + (index & 2) * 2 + (index & 4) / 2 + (index & 8) / 8;
    return (vec2(index, reversed) + 0.5) / 16.0;
}
#else
/** Returns two well spread random numbers, different for each pixel and frame. */
vec2 noise(ivec2 pixel) {
    // Position on a Hilbert curve, so that neighbors get different values.
    int x = pixel.x & 63;
    int y = pixel.y & 63;
    int index = 0;
    for (int s = 32; s > 0; s /= 2) {
        int rx = (x & s) > 0 ? 1 : 0;
        int ry = (y & s) > 0 ? 1 : 0;
        index += s * s * ((3 * rx) ^ ry);
        if (ry == 0) {
            if (rx == 1) {
                x = 63 - x;
                y = 63 - y;
            }
            int swap = x;
            x = y;
            y = swap;
        }
    }
    return fract(0.5 + (float(index) + m_NoiseIndex) * vec2(0.754877666, 0.569840291));
}
#endif

vec3 fetchPosition(ivec2 texel, int level) {
    float distance;
    if (level == 0) {
        texel = clamp(texel, ivec2(0), size0 - 1);
        distance = texelFetch(m_Distance0, texel, 0).r;
    }
    #ifndef PATTERN
    else if (level == 1) {
        texel = clamp(texel >> 1, ivec2(0), size1 - 1);
        distance = texelFetch(m_Distance1, texel, 0).r;
        texel = Occlusion_source(texel, size0);
    } else {
        texel = clamp(texel >> 2, ivec2(0), size2 - 1);
        distance = texelFetch(m_Distance2, texel, 0).r;
        texel = Occlusion_source(Occlusion_source(texel, size1), size0);
    }
    #endif
    vec2 uv = (vec2(Occlusion_source(texel, fullSize)) + 0.5) / vec2(fullSize);
    return Occlusion_position(uv, distance);
}

/** Integrates the visible part of a slice up to the angle h. Both angles start at the view vector. */
float integrate(float h, float n) {
    return 0.25 * (cos(n) + 2.0 * h * sin(n) - cos(2.0 * h - n));
}

/** The mean visible direction of a slice, along the slice and towards the camera. */
vec2 meanDirection(float h0, float h1, float n) {
    return vec2(6.0 * sin(h0 - n) - sin(3.0 * h0 - n) + 6.0 * sin(h1 - n) - sin(3.0 * h1 - n)
                + 16.0 * sin(n) - 3.0 * (sin(h0 + n) + sin(h1 + n)),
            -cos(3.0 * h0 - n) - cos(3.0 * h1 - n) + 8.0 * cos(n)
                - 3.0 * (cos(h0 + n) + cos(h1 + n))) / 12.0;
}

/** The mean visible direction is relative to the surface, and gets shorter where less is visible. */
void write(float visibility, vec3 direction) {
    #ifdef PATTERN
        // A single side can hide more than everything. Cut off only after the blur.
        visibility = visibility * 0.5 + 0.5;
    #endif
    vec4 result = vec4(Occlusion_round(visibility), direction);
    // Would spread to its surroundings and stay in the history.
    gl_FragColor = any(isnan(result)) ? vec4(1.0, OPEN_DIRECTION) : result;
}

void main() {
    fullSize = textureSize(m_Depth, 0);
    size0 = textureSize(m_Distance0, 0);
    #ifndef PATTERN
        size1 = textureSize(m_Distance1, 0);
        size2 = textureSize(m_Distance2, 0);
    #endif

    ivec2 texel = ivec2(gl_FragCoord.xy);
    float distance = texelFetch(m_Distance0, texel, 0).r;
    if (distance == 0.0) {
        write(1.0, OPEN_DIRECTION);
        return;
    }
    vec3 position = fetchPosition(texel, 0);
    vec3 normal = Occlusion_normal(Occlusion_source(texel, fullSize), position);
    #ifdef ORTHOGRAPHIC
        vec3 view = vec3(0.0, 0.0, 1.0);
    #else
        vec3 view = normalize(-position);
    #endif

    vec2 radius = m_Radius * m_PixelsPerUnit;
    #ifndef ORTHOGRAPHIC
        radius /= distance;
    #endif
    float pixels = min(radius.x, radius.y);
    // Too small to be measured. Fades out before that.
    float fade = smoothstep(1.5, 4.0, pixels);
    if (fade == 0.0) {
        write(1.0, OPEN_DIRECTION);
        return;
    }
    // The nearest samples would hit the pixel itself.
    float nearest = 1.3 / pixels;
    // Hides rounding errors of the depth buffer.
    #ifdef ORTHOGRAPHIC
        float bias = 0.08 * m_PixelSize + m_DepthError;
    #else
        float bias = distance * 2e-4;
    #endif

    vec2 random = noise(texel);
    float occluded = 0.0;
    vec3 bent = vec3(0.0);
    for (int slice = 0; slice < SLICES; slice++) {
        float phi = (float(slice) + random.x) * PI * float(3 - SIDES) / float(SLICES);
        vec3 direction = vec3(cos(phi), sin(phi), 0.0);
        vec3 along = normalize(direction - view * dot(direction, view));
        vec3 axis = cross(along, view);
        vec3 projected = normal - axis * dot(normal, axis);
        float projectedLength = max(length(projected), 1e-4);
        float n = atan(dot(projected, along), dot(projected, view));

        // Keeps the samples on the slice and in the image.
        vec2 line = direction.xy * radius;
        vec2 reach = max(abs(line), 1e-6);
        vec2 before = vec2(texel) / reach;
        vec2 behind = vec2(size0 - 1 - texel) / reach;
        vec2 limits;
        limits.x = min(line.x > 0.0 ? behind.x : before.x, line.y > 0.0 ? behind.y : before.y);
        limits.y = min(line.x > 0.0 ? before.x : behind.x, line.y > 0.0 ? before.y : behind.y);
        limits = min(limits, 1.0);

        // The highest occluder on both sides, as the sine of its angle above the surface.
        vec2 highest = vec2(0.0);
        for (int i = 0; i < STEPS; i++) {
            float s = fract(random.y + float(slice + i * STEPS) * 0.618034);
            s = (float(i) + s) / float(STEPS);
            s *= s;
            for (int side = 0; side < SIDES; side++) {
                vec2 offset = (s * limits[side] + nearest) * (side == 0 ? line : -line);
                #ifdef PATTERN
                    int level = 0;
                #else
                    int level = clamp(int(log2(max(abs(offset.x), abs(offset.y))) - 3.0), 0, 2);
                #endif
                vec3 delta = fetchPosition(texel + ivec2(floor(offset + 0.5)), level) - position;
                if (delta.z == -position.z) {
                    continue; // the background
                }
                float len = max(length(delta), 1e-10);
                // Measured from the surface instead of the view vector. Samples are not exactly
                // on the slice, and this way a flat surface still never occludes itself.
                float sine = min((dot(delta, normal) - bias) / (len * projectedLength), 1.0);
                float weight = clamp((1.0 - len / m_Radius) / FALLOFF, 0.0, 1.0);
                highest[side] = max(highest[side], sine * weight);
            }
        }
        float h0 = n - 0.5 * PI + asin(highest.y);
        float h1 = n + 0.5 * PI - asin(highest.x);
        // Counts what is missing compared to the same slice without occluders. Together, slices
        // without occluders are exactly 1, but not each on its own. This way, only occluders
        // cause noise.
        occluded += projectedLength * (cos(n) + n * sin(n) - integrate(h0, n) - integrate(h1, n));
        #ifdef BENT_NORMALS
            vec2 missing = meanDirection(n - 0.5 * PI, n + 0.5 * PI, n) - meanDirection(h0, h1, n);
            bent -= (along * missing.x + view * missing.y) * projectedLength;
        #endif
    }
    occluded *= float(3 - SIDES);
    bent *= float(3 - SIDES);
    occluded /= float(SLICES);
    #ifndef PATTERN
        occluded = clamp(occluded, 0.0, 1.0);
    #endif
    float visibility = 1.0 - fade * occluded;
    // Relative to the surface, so that blurring does not mix the directions of its sides at an edge.
    write(visibility, OPEN_DIRECTION + bent * Occlusion_basis(normal) * fade / float(SLICES));
}
