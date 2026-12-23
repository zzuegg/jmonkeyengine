/**
 * Traces one ray from each pixel to each light. Also stores what the filters need to
 * know about the surface.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.RayTracing;

uniform RaytracingAccelerationStructure m_Scene;
Sampler2D m_Depth;
#ifdef HAS_NORMALS
Sampler2D m_Normals;
#endif
Sampler2D m_BlueNoise;
uniform float4x4 m_InverseViewProjection;
uniform float3 m_CameraLocation;
uniform float3 m_CameraForward;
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
    /** Distance from the camera plane, 0 for the sky, and the packed normal. */
    float4 surface : SV_Target1;
}

float3 getPosition(int2 pixel, float2 size, float depth) {
    float4 clip = float4((float2(pixel) + 0.5) / size * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    float4 world = mul(m_InverseViewProjection, clip);
    return world.xyz / world.w;
}

/**
 * Returns how far the depth is from what two neighbors predict. On a plane, the depth buffer
 * changes evenly from pixel to pixel, so this is 0 if all three show the same plane.
 */
float getDeviation(int2 pixel, int2 step, int2 size, float depth) {
    int2 far = pixel + 2 * step;
    if (any(far < 0) || any(far >= size)) {
        return 10.0;
    }
    return abs(2.0 * m_Depth.Load(int3(pixel + step, 0)).r - m_Depth.Load(int3(far, 0)).r - depth);
}

/** Returns the step to the neighbor that is most likely on the same surface. */
float3 getSlope(int2 pixel, int2 step, float2 size, float3 center, float depth) {
    bool useA = getDeviation(pixel, -step, int2(size), depth) < getDeviation(pixel, step, int2(size), depth);
    int2 q = useA ? pixel - step : pixel + step;
    float3 other = getPosition(q, size, m_Depth.Load(int3(q, 0)).r);
    return useA ? center - other : other - center;
}

float traceLight(int i, int2 pixel, float3 position, float3 normal, float bias) {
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
    return isBlocked(m_Scene, CASTS_SHADOW, position + normal * bias, direction, range - bias) ? 0 : 1;
}

[shader("fragment")]
Output traceFragment(FullscreenVaryings input) {
    int2 pixel = int2(input.position.xy);
    uint width;
    uint height;
    m_Depth.GetDimensions(width, height);
    float2 size = float2(width, height);
    float depth = m_Depth.Load(int3(pixel, 0)).r;
    Output output;
    output.visibility = 1;
    output.surface = 0;
    if (depth >= 1.0) {
        return output;
    }
    float3 position = getPosition(pixel, size, depth);
    float3 normal = normalize(cross(getSlope(pixel, int2(1, 0), size, position, depth),
            getSlope(pixel, int2(0, 1), size, position, depth)));
    float3 toCamera = m_CameraLocation - position;
    if (dot(normal, toCamera) < 0.0) {
        normal = -normal;
    }
#ifdef HAS_NORMALS
    // The depth gives the normals of the flat triangles, which suit rays best, but it can't
    // tell where a surface is only one pixel wide.
    float3 shadingNormal = unpackNormal(m_Normals.Load(int3(pixel, 0)).rg);
    if (dot(normal, shadingNormal) < 0.5) {
        normal = shadingNormal;
    }
#endif
    float distance = length(toCamera);
    for (int i = 0; i < m_LightCount; i++) {
        output.visibility[i] = traceLight(i, pixel, position, normal, 0.001 * distance + 0.0005);
    }
    output.surface = float4(dot(-toCamera, m_CameraForward), packNormal(normal), 0);
    return output;
}
