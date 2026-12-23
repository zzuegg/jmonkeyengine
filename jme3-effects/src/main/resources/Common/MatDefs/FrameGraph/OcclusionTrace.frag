#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Measures how much of the sky each surface sees, see Jimenez et al., "Practical Realtime
// Strategies for Accurate Indirect Occlusion". The noise, the falloff and the bent normals
// follow XeGTAO by Intel (MIT license).

uniform sampler2D m_Distance0;
uniform sampler2D m_Distance1;
uniform sampler2D m_Distance2;
#ifdef NORMALS
    uniform sampler2D m_Normals;
    uniform mat3 m_WorldToView;
#else
    uniform sampler2D m_Depth;
#endif
uniform float m_Radius;
uniform vec2 m_PixelsPerUnit;
uniform float m_NoiseIndex;

const float PI = 3.14159265;
// The part of the radius over which occluders lose their effect.
const float FALLOFF = 0.615;

ivec2 fullSize;
ivec2 size0;
ivec2 size1;
ivec2 size2;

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

vec3 fetchPosition(ivec2 texel, int level) {
    float distance;
    if (level == 0) {
        texel = clamp(texel, ivec2(0), size0 - 1);
        distance = texelFetch(m_Distance0, texel, 0).r;
    } else if (level == 1) {
        texel = clamp(texel >> 1, ivec2(0), size1 - 1);
        distance = texelFetch(m_Distance1, texel, 0).r;
        texel = Occlusion_source(texel, size0);
    } else {
        texel = clamp(texel >> 2, ivec2(0), size2 - 1);
        distance = texelFetch(m_Distance2, texel, 0).r;
        texel = Occlusion_source(Occlusion_source(texel, size1), size0);
    }
    vec2 uv = (vec2(Occlusion_source(texel, fullSize)) + 0.5) / vec2(fullSize);
    return Occlusion_position(uv, distance);
}

#ifndef NORMALS
    vec3 depthPosition(ivec2 pixel, float depth) {
        vec2 uv = (vec2(pixel) + 0.5) / vec2(fullSize);
        return Occlusion_position(uv, Occlusion_surfaceDistance(depth, uv));
    }

    /**
     * Returns the step to the neighbor on the same surface. That is the side whose next
     * two pixels are in line with this one.
     */
    vec3 surfaceStep(ivec2 pixel, ivec2 direction, float depth, vec3 position) {
        ivec2 last = fullSize - 1;
        ivec2 a = pixel - direction;
        ivec2 b = pixel + direction;
        float a1 = texelFetch(m_Depth, max(a, ivec2(0)), 0).r;
        float a2 = texelFetch(m_Depth, max(a - direction, ivec2(0)), 0).r;
        float b1 = texelFetch(m_Depth, min(b, last), 0).r;
        float b2 = texelFetch(m_Depth, min(b + direction, last), 0).r;
        float errorA = any(lessThan(a, ivec2(0))) ? 2.0 : abs(2.0 * a1 - a2 - depth);
        float errorB = any(greaterThan(b, last)) ? 2.0 : abs(2.0 * b1 - b2 - depth);
        return errorA < errorB ? position - depthPosition(a, a1) : depthPosition(b, b1) - position;
    }
#endif

vec3 fetchNormal(ivec2 pixel, vec3 position) {
    #ifdef NORMALS
        return normalize(m_WorldToView * GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg));
    #else
        float depth = texelFetch(m_Depth, pixel, 0).r;
        vec3 right = surfaceStep(pixel, ivec2(1, 0), depth, position);
        vec3 up = surfaceStep(pixel, ivec2(0, 1), depth, position);
        // Scaled up first, because the square of a tiny length would become 0.
        return normalize(cross(right * m_PixelsPerUnit.x, up * m_PixelsPerUnit.y));
    #endif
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

void write(float visibility, float distance, vec3 bentNormal) {
    #ifdef BENT_NORMALS
        gl_FragColor = vec4(visibility, distance, GBuffer_packNormal(bentNormal));
    #else
        gl_FragColor = vec4(visibility, distance, 0.0, 1.0);
    #endif
}

void main() {
    #ifdef NORMALS
        fullSize = textureSize(m_Normals, 0);
    #else
        fullSize = textureSize(m_Depth, 0);
    #endif
    size0 = textureSize(m_Distance0, 0);
    size1 = textureSize(m_Distance1, 0);
    size2 = textureSize(m_Distance2, 0);

    ivec2 texel = ivec2(gl_FragCoord.xy);
    float distance = texelFetch(m_Distance0, texel, 0).r;
    if (distance == 0.0) {
        write(1.0, 0.0, vec3(0.0, 0.0, 1.0));
        return;
    }
    vec3 position = fetchPosition(texel, 0);
    vec3 normal = fetchNormal(Occlusion_source(texel, fullSize), position);
    #ifdef ORTHOGRAPHIC
        vec3 view = vec3(0.0, 0.0, 1.0);
    #else
        vec3 view = normalize(-position);
    #endif
    // Normal maps and smooth normals can point away from the camera.
    normal = normalize(normal + view * max(0.01 - dot(normal, view), 0.0));

    vec2 radius = m_Radius * m_PixelsPerUnit;
    #ifndef ORTHOGRAPHIC
        radius /= distance;
    #endif
    float pixels = min(radius.x, radius.y);
    // Too small to be measured. Fades out before that.
    float fade = smoothstep(1.5, 4.0, pixels);
    if (fade == 0.0) {
        write(1.0, distance, normal);
        return;
    }
    // The nearest samples would hit the pixel itself.
    float nearest = 1.3 / pixels;
    // Hides rounding errors of the depth buffer.
    float bias = distance * 2e-4;

    vec2 random = noise(texel);
    float occluded = 0.0;
    vec3 bent = vec3(0.0);
    for (int slice = 0; slice < SLICES; slice++) {
        float phi = (float(slice) + random.x) * PI / float(SLICES);
        vec3 direction = vec3(cos(phi), sin(phi), 0.0);
        vec3 along = normalize(direction - view * dot(direction, view));
        vec3 axis = cross(along, view);
        vec3 projected = normal - axis * dot(normal, axis);
        float projectedLength = max(length(projected), 1e-4);
        float n = atan(dot(projected, along), dot(projected, view));

        // The highest occluder on both sides, as the sine of its angle above the surface.
        vec2 highest = vec2(0.0);
        for (int i = 0; i < STEPS; i++) {
            float s = fract(random.y + float(slice + i * STEPS) * 0.618034);
            s = (float(i) + s) / float(STEPS);
            s = s * s + nearest;
            vec2 offset = s * direction.xy * radius;
            int level = clamp(int(log2(max(abs(offset.x), abs(offset.y))) - 3.0), 0, 2);
            ivec2 step = ivec2(floor(offset + 0.5));
            for (int side = 0; side < 2; side++) {
                vec3 delta = fetchPosition(side == 0 ? texel + step : texel - step, level) - position;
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
    float visibility = 1.0 - fade * clamp(occluded / float(SLICES), 0.0, 1.0);
    #ifdef BENT_NORMALS
        // Without occluders, the mean direction is the normal with a length of 2/3.
        bent = normal * 2.0 / 3.0 + bent * fade / float(SLICES);
        bent = normalize(bent + normal * 1e-3);
    #endif
    write(visibility, distance, bent);
}
