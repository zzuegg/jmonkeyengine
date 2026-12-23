/**
 * What is visible at a pixel, from the depth buffer and the normals of the G-buffer if there
 * are any.
 */
module Surface;

import Common.ShaderLib.RayTracing;

public Sampler2D m_Depth;
#ifdef HAS_NORMALS
public Sampler2D m_Normals;
#endif
uniform float4x4 m_InverseViewProjection;
/** For parallel cameras, a point in front of the near plane, so that all distances are positive. */
public uniform float3 m_CameraLocation;
uniform float3 m_CameraForward;

public struct Surface {
    /** False for the sky. */
    public bool exists;
    public float3 position;
    /** The normal of the flat triangle. */
    public float3 normal;
    /** The normal of the G-buffer if there is one, with the details of normal maps. */
    public float3 shadingNormal;
    /** Direction towards the camera. */
    public float3 view;
    /** How far rays have to start from the surface to not hit it. */
    public float bias;
    /** The width of a pixel at this distance. */
    public float pixelSize;
    /** For the denoiser: distance from the camera plane, 0 for the sky, and the packed normal. */
    public float4 packed;
}

/** Returns the point that a depth value of a pixel stands for. */
public float3 getPosition(int2 pixel, float2 size, float depth) {
    float4 clip = float4((float2(pixel) + 0.5) / size * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    float4 world = mul(m_InverseViewProjection, clip);
    return world.xyz / world.w;
}

/** Returns the direction towards the camera, which is the same everywhere for parallel cameras. */
float3 getViewDirection(int2 pixel, float2 size) {
    return normalize(getPosition(pixel, size, 0.0) - getPosition(pixel, size, 1.0));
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

/**
 * Meshes can have normals without a length, which turn into numbers that are not finite. In a
 * history, those would spread from pixel to pixel.
 */
bool isValid(float3 normal) {
    return dot(normal, normal) > 0.5;
}

public Surface getSurface(int2 pixel) {
    uint width;
    uint height;
    m_Depth.GetDimensions(width, height);
    float2 size = float2(width, height);
    float depth = m_Depth.Load(int3(pixel, 0)).r;
    Surface surface = {};
    if (depth >= 1.0) {
        return surface;
    }
    float3 position = getPosition(pixel, size, depth);
    float3 normal = normalize(cross(getSlope(pixel, int2(1, 0), size, position, depth),
            getSlope(pixel, int2(0, 1), size, position, depth)));
    float3 toCamera = m_CameraLocation - position;
    float3 view = getViewDirection(pixel, size);
    surface.view = view;
    if (dot(normal, view) < 0.0) {
        normal = -normal;
    }
    if (!isValid(normal)) {
        normal = view;
    }
    surface.shadingNormal = normal;
#ifdef HAS_NORMALS
    // The depth gives the normals of the flat triangles, which suit rays best, but it can't
    // tell where a surface is only one pixel wide.
    float3 stored = unpackNormal(m_Normals.Load(int3(pixel, 0)).rg);
    if (isValid(stored)) {
        surface.shadingNormal = stored;
    }
    if (dot(normal, surface.shadingNormal) < 0.5) {
        normal = surface.shadingNormal;
    }
#endif
    surface.exists = true;
    surface.position = position;
    surface.normal = normal;
    surface.bias = 0.001 * length(toCamera) + 0.0005;
    surface.pixelSize = distance(getPosition(pixel + int2(1, 0), size, depth), position);
    surface.packed = float4(dot(-toCamera, m_CameraForward), packNormal(normal), 0);
    return surface;
}
