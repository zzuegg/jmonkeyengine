#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"
// It always needs them.
#define NORMALS 1
#import "Common/MatDefs/FrameGraph/OcclusionNormal.glsllib"
#import "Common/MatDefs/FrameGraph/OcclusionNoise.glsllib"

// Measures how much light arrives from the surfaces in the image, and how much of the
// surroundings they leave visible. Each pixel looks along a few lines in the image, and
// notes in the bits of a number from which angles something was found. See Therrien et al.,
// "Screen Space Indirect Lighting with Visibility Bitmask".

uniform sampler2D m_Distance0;
uniform sampler2D m_Distance1;
uniform sampler2D m_Distance2;
uniform sampler2D m_Light0;
uniform sampler2D m_Light1;
uniform sampler2D m_Light2;
uniform mat3 m_ViewToWorld;
uniform float m_NoiseIndex;
uniform float m_Thickness;

// Directions, and samples on both sides of each.
#ifndef SLICES
    #define SLICES 1
#endif
#ifndef STEPS
    #define STEPS 8
#endif

const float PI = 3.14159265;
// How far a sample can be from the plane of the next one on the same surface, relative to their
// distance.
const float JOIN = 0.2;

ivec2 size0;
ivec2 size1;
ivec2 size2;

/** Returns the position, and in texel the one of the full resolution. */
vec3 fetchPosition(inout ivec2 texel, int level) {
    float distance;
    if (level == 0) {
        distance = texelFetch(m_Distance0, texel, 0).r;
    } else if (level == 1) {
        texel = min(texel >> 1, size1 - 1);
        distance = texelFetch(m_Distance1, texel, 0).r;
        texel = Occlusion_source(texel, size0);
    } else {
        texel = min(texel >> 2, size2 - 1);
        distance = texelFetch(m_Distance2, texel, 0).r;
        texel = Occlusion_source(Occlusion_source(texel, size1), size0);
    }
    texel = Occlusion_source(texel, fullSize);
    return Occlusion_position((vec2(texel) + 0.5) / vec2(fullSize), distance);
}

vec3 fetchLight(ivec2 texel, int level) {
    return level == 0 ? texelFetch(m_Light0, texel, 0).rgb
            : level == 1 ? texelFetch(m_Light1, min(texel >> 1, size1 - 1), 0).rgb
            : texelFetch(m_Light2, min(texel >> 2, size2 - 1), 0).rgb;
}

/** The light that a slice gets from between the view vector and the angle h, if n is the normal. */
float integrate(float h, float n) {
    return 0.25 * (cos(n) + 2.0 * h * sin(n) - cos(2.0 * h - n));
}

int countBits(uint bits) {
    bits -= (bits >> 1u) & 0x55555555u;
    bits = (bits & 0x33333333u) + ((bits >> 2u) & 0x33333333u);
    return int((((bits + (bits >> 4u)) & 0x0F0F0F0Fu) * 0x01010101u) >> 24u);
}

/** Returns a number whose first bits are set. */
uint firstBits(int count) {
    return count >= 32 ? 0xFFFFFFFFu : (1u << uint(max(count, 0))) - 1u;
}

void main() {
    fullSize = textureSize(m_Depth, 0);
    size0 = textureSize(m_Distance0, 0);
    size1 = textureSize(m_Distance1, 0);
    size2 = textureSize(m_Distance2, 0);

    // Visible part in red, light in the others, as OcclusionDenoise.frag expects it.
    gl_FragColor = vec4(1.0, 0.0, 0.0, 0.0);
    ivec2 texel = ivec2(gl_FragCoord.xy);
    float distance = texelFetch(m_Distance0, texel, 0).r;
    if (distance == 0.0) {
        return;
    }
    ivec2 pixel = texel;
    vec3 position = fetchPosition(pixel, 0);
    vec3 normal = Occlusion_normal(pixel, position);
    #ifdef ORTHOGRAPHIC
        vec3 view = vec3(0.0, 0.0, 1.0);
        float bias = 0.08 * m_PixelSize + m_DepthError;
    #else
        vec3 view = normalize(-position);
        float bias = distance * 2e-4;
    #endif
    vec2 radius = m_Radius * m_PixelsPerUnit;
    #ifndef ORTHOGRAPHIC
        radius /= distance;
    #endif
    float pixels = min(radius.x, radius.y);
    float fade = smoothstep(1.5, 4.0, pixels);
    if (fade == 0.0) {
        return;
    }
    float nearest = 1.3 / pixels;

    vec2 random = Occlusion_noise(texel, m_NoiseIndex);
    // Decides about angles between two bits, so that these are right on average.
    float randomBit = fract(random.x * 7.0 + random.y * 5.0);
    // How much is covered by surfaces.
    float covered = 0.0;
    vec3 light = vec3(0.0);
    for (int slice = 0; slice < SLICES; slice++) {
        float phi = (float(slice) + random.x) * PI / float(SLICES);
        vec3 direction = vec3(cos(phi), sin(phi), 0.0);
        vec3 along = normalize(direction - view * dot(direction, view));
        vec3 axis = cross(along, view);
        float normalAxis = dot(normal, axis);
        vec2 projected = vec2(dot(normal, along), dot(normal, view));
        float projectedLength = max(length(projected), 1e-4);
        projected /= projectedLength;
        float n = atan(projected.x, projected.y);
        // What the slice counts for, and where it starts.
        float whole = cos(n) + n * sin(n);
        float first = integrate(n - 0.5 * PI, n);

        // Keeps the samples on the slice and in the image.
        vec2 line = direction.xy * radius;
        vec2 reach = max(abs(line), 1e-6);
        vec2 before = vec2(texel) / reach;
        vec2 behind = vec2(size0 - 1 - texel) / reach;
        vec2 limits;
        limits.x = min(line.x > 0.0 ? behind.x : before.x, line.y > 0.0 ? behind.y : before.y);
        limits.y = min(line.x > 0.0 ? before.x : behind.x, line.y > 0.0 ? before.y : behind.y);
        limits = min(limits, 1.0);

        uint found = 0u;
        // Bits of surfaces that only show their back.
        int unknown = 0;
        // The samples before, on both sides. The angle is -10 if there is none.
        vec3 lastDelta[2];
        vec2 lastAngle = vec2(-10.0);
        for (int i = 0; i < STEPS; i++) {
            float s = fract(random.y + float(slice + i * STEPS) * 0.618034);
            s = (float(i) + s) / float(STEPS);
            s *= s;
            for (int side = 0; side < 2; side++) {
                vec2 offset = (s * limits[side] + nearest) * (side == 0 ? line : -line);
                int level = clamp(int(log2(max(abs(offset.x), abs(offset.y))) - 3.0), 0, 2);
                ivec2 other = clamp(texel + ivec2(floor(offset + 0.5)), ivec2(0), size0 - 1);
                ivec2 source = other;
                vec3 delta = fetchPosition(source, level) - position;
                if (delta.z == -position.z || dot(delta, delta) > m_Radius * m_Radius) {
                    lastAngle[side] = -10.0;
                    continue; // the background, or too far away
                }
                // In the plane of the slice. Samples are not exactly on it, so they are moved
                // along the normal, and a flat surface still never covers itself.
                vec2 front = vec2(dot(delta, along), dot(delta, view))
                        + projected * ((dot(delta, axis) * normalAxis - bias) / projectedLength);
                vec2 back = front - vec2(0.0, m_Thickness);
                vec2 angles = vec2(atan(front.x, front.y), atan(back.x, back.y));
                vec3 otherNormal = GBuffer_unpackNormal(texelFetch(m_Normals, source, 0).rg) * m_ViewToWorld;
                vec3 step = delta - lastDelta[side];
                // If both samples are on the same surface, everything between them is too.
                bool isJoined = lastAngle[side] > -9.0 && abs(dot(step, otherNormal)) < JOIN * length(step);
                float joined = isJoined ? lastAngle[side] : angles.x;
                lastDelta[side] = delta;
                lastAngle[side] = angles.x;
                angles = clamp(vec2(min(min(angles.x, angles.y), joined), max(max(angles.x, angles.y), joined)),
                        n - 0.5 * PI, n + 0.5 * PI);
                // Each bit stands for the same amount of light.
                vec2 parts = vec2(angles.x < 0.0 ? -integrate(angles.x, n) : integrate(angles.x, n),
                        angles.y < 0.0 ? -integrate(angles.y, n) : integrate(angles.y, n));
                ivec2 bits = ivec2(floor(clamp((parts + first) / whole, 0.0, 1.0) * 32.0 + randomBit));
                uint added = firstBits(bits.y) & ~firstBits(bits.x) & ~found;
                if (added == 0u) {
                    continue;
                }
                found |= added;
                // The back of an object is not in the image, so nobody knows its light.
                if (dot(otherNormal, delta) < 0.0) {
                    light += fetchLight(other, level) * (float(countBits(added)) * whole * projectedLength);
                }
                #ifdef KEEP_UNKNOWN
                    else {
                        unknown += countBits(added);
                    }
                #endif
            }
        }
        covered += float(countBits(found) - unknown) * whole * projectedLength;
    }
    vec4 result = vec4(covered, light) * (fade / (32.0 * float(SLICES)));
    if (!any(isnan(result))) {
        gl_FragColor = vec4(Occlusion_round(1.0 - min(result.x, 1.0)), min(result.yzw, vec3(60000.0)));
    }
}
