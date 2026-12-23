/**
 * Smooths the noise that is left where a shadow is soft, and keeps everything else. Runs
 * several times with growing steps.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.RayTracing;

Sampler2D m_Visibility;
Sampler2D m_Length;
Sampler2D m_Surface;
uniform int m_Step;
/** The size of a pixel at the distance 1. */
uniform float m_PixelSize;

[shader("fragment")]
float4 filterFragment(FullscreenVaryings input) : SV_Target {
    int2 pixel = int2(input.position.xy);
    uint width;
    uint height;
    m_Surface.GetDimensions(width, height);
    int2 size = int2(width, height);
    float4 center = m_Visibility.Load(int3(pixel, 0));
    float4 surface = m_Surface.Load(int3(pixel, 0));
    if (surface.x <= 0.0) {
        return center;
    }
    float3 normal = unpackNormal(surface.yz);
    // Longer averages have less noise. The first frames start from 7x7 pixels.
    float samples = max(m_Length.Load(int3(pixel, 0)).r, 8.0);

    // The value of one pixel can't tell how noisy its surroundings are.
    float4 mean = 0;
    [ForceUnroll]
    for (int i = 0; i < 9; i++) {
        int2 q = clamp(pixel + int2(i % 3 - 1, i / 3 - 1), 0, size - 1);
        mean += m_Visibility.Load(int3(q, 0)) / 9.0;
    }
    float4 deviation = sqrt(max(mean * (1.0 - mean), 0.0) / samples);
    float4 scale = 1.0 / (deviation * (4.0 / float(m_Step)) + 0.005);

    float4 sum = center * 0.25;
    float4 total = 0.25;
    [ForceUnroll]
    for (int i = 0; i < 9; i++) {
        int2 offset = int2(i % 3 - 1, i / 3 - 1);
        int2 q = pixel + offset * m_Step;
        if (i == 4 || any(q < 0) || any(q >= size)) {
            continue;
        }
        float4 other = m_Surface.Load(int3(q, 0));
        // Steep surfaces change their distance a lot from pixel to pixel.
        float slope = length(float2(offset)) * float(m_Step) * m_PixelSize * surface.x;
        float distanceWeight = other.x <= 0.0 ? 0.0
                : exp(-abs(other.x - surface.x) / (4.0 * slope + 0.002 * surface.x));
        float normalWeight = pow(saturate(dot(unpackNormal(other.yz), normal)), 32.0);
        float kernel = offset.x == 0 || offset.y == 0 ? 0.125 : 0.0625;
        float4 value = m_Visibility.Load(int3(q, 0));
        float4 weight = kernel * distanceWeight * normalWeight * exp(-abs(value - center) * scale);
        sum += value * weight;
        total += weight;
    }
    return sum / total;
}
