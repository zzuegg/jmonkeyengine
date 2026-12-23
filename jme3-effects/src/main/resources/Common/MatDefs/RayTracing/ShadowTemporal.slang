/**
 * Averages the visibility of each surface point over the last frames.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.RayTracing;

Sampler2D m_Visibility;
Sampler2D m_Surface;
Sampler2D m_PreviousSurface;
Sampler2D m_PreviousVisibility;
Sampler2D m_PreviousLength;
Sampler2D m_Depth;
#ifdef HAS_VELOCITY
Sampler2D m_Velocity;
#endif
uniform float4x4 m_InverseViewProjection;
uniform float4x4 m_PreviousViewProjection;
uniform float3 m_PreviousLocation;
uniform float3 m_PreviousForward;
uniform bool m_HistoryValid;
uniform float m_MaxLength;

static const int RADIUS = 3;
/** By how many standard deviations the surroundings may change before the history is dropped. */
static const float NOISE_LIMIT = 1.5;

struct Output {
    float4 visibility : SV_Target0;
    /** How many frames the visibility was averaged over. */
    float4 length : SV_Target1;
}

/**
 * Reads the history with a Catmull-Rom filter. Reading it with a linear one would blur it a
 * little more in each frame while the camera moves.
 */
float4 readSharp(float2 place, float2 size) {
    float2 corner = place * size - 0.5;
    float2 base = floor(corner);
    float2 f = corner - base;
    float2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    float2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    float2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    float2 w3 = f * f * (-0.5 + 0.5 * f);
    // The two pixels in the middle are read at once, between them.
    float2 w12 = w1 + w2;
    float2 p0 = (base - 0.5) / size;
    float2 p12 = (base + 0.5 + w2 / w12) / size;
    float2 p3 = (base + 2.5) / size;
    // The corners hardly count, so they are left out.
    float4 sum = m_PreviousVisibility.SampleLevel(p12, 0.0) * (w12.x * w12.y);
    sum += m_PreviousVisibility.SampleLevel(float2(p0.x, p12.y), 0.0) * (w0.x * w12.y);
    sum += m_PreviousVisibility.SampleLevel(float2(p3.x, p12.y), 0.0) * (w3.x * w12.y);
    sum += m_PreviousVisibility.SampleLevel(float2(p12.x, p0.y), 0.0) * (w12.x * w0.y);
    sum += m_PreviousVisibility.SampleLevel(float2(p12.x, p3.y), 0.0) * (w12.x * w3.y);
    return saturate(sum / (w12.x * w12.y + (w0.x + w3.x) * w12.y + w12.x * (w0.y + w3.y)));
}

/** Reads the history between four pixels, leaving out those that show another surface. */
bool readHistory(float2 place, int2 size, float expectedDistance, float3 normal, out float4 visibility,
        out float length) {
    float2 corner = place * float2(size) - 0.5;
    int2 base = int2(floor(corner));
    float2 blend = corner - float2(base);
    visibility = 0;
    length = 0;
    float sum = 0;
    [ForceUnroll]
    for (int i = 0; i < 4; i++) {
        int2 offset = int2(i & 1, i >> 1);
        int2 q = base + offset;
        if (any(q < 0) || any(q >= size)) {
            continue;
        }
        float4 surface = m_PreviousSurface.Load(int3(q, 0));
        if (surface.x <= 0.0 || abs(surface.x - expectedDistance) > 0.02 * expectedDistance + 0.02
                || dot(unpackNormal(surface.yz), normal) < 0.8) {
            continue;
        }
        float2 w = select(offset == 1, blend, 1.0 - blend);
        float weight = w.x * w.y;
        visibility += weight * m_PreviousVisibility.Load(int3(q, 0));
        length += weight * m_PreviousLength.Load(int3(q, 0)).r;
        sum += weight;
    }
    if (sum < 0.01) {
        return false;
    }
    visibility /= sum;
    length /= sum;
    if (sum > 0.999) {
        visibility = readSharp(place, float2(size));
    }
    return true;
}

[shader("fragment")]
Output temporalFragment(FullscreenVaryings input) {
    int2 pixel = int2(input.position.xy);
    uint width;
    uint height;
    m_Surface.GetDimensions(width, height);
    int2 size = int2(width, height);
    float4 current = m_Visibility.Load(int3(pixel, 0));
    float4 surface = m_Surface.Load(int3(pixel, 0));
    Output output;
    output.visibility = current;
    output.length = 0;
    if (surface.x <= 0.0) {
        return output;
    }
    float3 normal = unpackNormal(surface.yz);

    float depth = m_Depth.Load(int3(pixel, 0)).r;
    float4 world = mul(m_InverseViewProjection, float4(input.texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0));
    world.xyz /= world.w;
    float expectedDistance = dot(world.xyz - m_PreviousLocation, m_PreviousForward);
#ifdef HAS_VELOCITY
    float2 place = input.texCoord - m_Velocity.Load(int3(pixel, 0)).rg;
#else
    float4 clip = mul(m_PreviousViewProjection, float4(world.xyz, 1.0));
    float2 place = clip.xy / clip.w * 0.5 + 0.5;
#endif

    // What the surroundings look like now, and what they looked like in the history. Both
    // cover the same surface, so they differ only by noise unless the shadow has moved.
    float4 mean = 0;
    float4 oldMean = 0;
    float count = 0;
    for (int y = -RADIUS; y <= RADIUS; y++) {
        for (int x = -RADIUS; x <= RADIUS; x++) {
            int2 q = clamp(pixel + int2(x, y), 0, size - 1);
            float4 other = m_Surface.Load(int3(q, 0));
            if (abs(other.x - surface.x) < 0.03 * surface.x && dot(unpackNormal(other.yz), normal) > 0.8) {
                mean += m_Visibility.Load(int3(q, 0));
                oldMean += m_PreviousVisibility.SampleLevel(place + float2(q - pixel) / float2(size), 0.0);
                count += 1;
            }
        }
    }
    mean /= count; // the pixel itself always counts
    oldMean /= count;

    float4 history;
    float length;
    if (m_HistoryValid && expectedDistance > 0.0
            && readHistory(place, size, expectedDistance, normal, history, length)) {
        // Rays only return 0 and 1, so the mean also tells how much they vary. Even if all
        // rays agree, a few in a hundred may still have a different result.
        float4 middle = saturate(0.5 * (mean + oldMean));
        float4 noise = sqrt((middle * (1.0 - middle) + 0.25 / count) / count);
        float4 excess = saturate(abs(mean - oldMean) / (NOISE_LIMIT * noise) - 1.0);
        float stale = max(max(excess.x, excess.y), max(excess.z, excess.w));
        float4 margin = sqrt(mean * (1.0 - mean)) + 2.0 / (count + 2.0);
        history = clamp(history, mean - margin, mean + margin);
        // A shadow that moved on needs new values soon.
        length = min(length, m_MaxLength) * (1.0 - stale);
        output.visibility = lerp(history, current, 1.0 / (length + 1.0));
        output.length = length + 1.0;
        // Few frames are still noisy, so start from the surroundings.
        output.visibility = lerp(mean, output.visibility, saturate(output.length.x / 4.0));
    } else {
        output.visibility = mean;
        output.length = 1;
    }
    return output;
}
