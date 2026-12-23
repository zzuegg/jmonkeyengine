/**
 * Traces one ray from each pixel to each light. Also stores what the filters need to
 * know about the surface.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.RayTracing;
import Common.MatDefs.RayTracing.Surface;

uniform RaytracingAccelerationStructure m_Scene;
Sampler2D m_BlueNoise;
uniform int m_Frame;
uniform int m_LightCount;
/** For each light: direction to it, or its position if w is 1. */
uniform float4 m_LightPositions[4];
/** For each light: where a spot light points to, and the cosine of half its angle. */
uniform float4 m_LightCones[4];
/** For each light: its radius, or the tangent of its angular radius, and its range. */
uniform float4 m_LightShapes[4];

struct Output {
    float4 visibility : SV_Target0;
    float4 surface : SV_Target1;
}

float traceLight(int i, int2 pixel, float3 position, float3 normal, float bias, float width) {
    float3 toLight = m_LightPositions[i].xyz;
    float range = 1e6;
    float size = m_LightShapes[i].x;
    if (m_LightPositions[i].w > 0.5) {
        toLight -= position;
        range = length(toLight);
        toLight /= range;
        if (range > m_LightShapes[i].y || dot(-toLight, m_LightCones[i].xyz) < m_LightCones[i].w) {
            return 1; // the light doesn't get here anyway
        }
        size /= range;
    }
    // Surfaces that face away are not left out here. Their rays hit the object itself, and the
    // normal can be wrong at edges.
    float3 tangent;
    float3 bitangent;
    createBasis(toLight, tangent, bitangent);
    float2 disk = sampleDisk(blueNoise(m_BlueNoise, pixel, m_Frame, i)) * size;
    float3 direction = normalize(toLight + tangent * disk.x + bitangent * disk.y);
    return isBlocked(m_Scene, CASTS_SHADOW, position + normal * bias, direction, range - bias, width) ? 0 : 1;
}

[shader("fragment")]
Output traceFragment(FullscreenVaryings input) {
    int2 pixel = int2(input.position.xy);
    Surface surface = getSurface(pixel);
    Output output;
    output.visibility = 1;
    output.surface = surface.packed;
    if (surface.exists) {
        for (int i = 0; i < m_LightCount; i++) {
            output.visibility[i] = traceLight(i, pixel, surface.position, surface.normal, surface.bias,
                    surface.pixelSize);
        }
    }
    return output;
}
