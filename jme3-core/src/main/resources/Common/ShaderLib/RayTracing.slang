/**
 * Helpers for tracing rays with ray queries, and for what every ray traced effect
 * needs around them. Requires the capability RayQuery. Declare the scene in the
 * material definition as "AccelerationStructure Scene", and in the shader as
 *
 *     uniform RaytracingAccelerationStructure m_Scene;
 */
module RayTracing;

/** The mask bits that RayTracingWorld gives to instances. */
public static const uint CASTS_SHADOW = 1;
public static const uint VISIBLE = 2;

/**
 * The nearest hit of a ray.
 */
public struct RayHit {
    public bool found;
    public float distance;
    public uint customId;
    public uint triangle;
    public float2 barycentrics;
    public bool isFront;
}

/**
 * Tests whether something is between two points. Faster than finding the nearest hit.
 */
public bool isBlocked(RaytracingAccelerationStructure scene, uint mask, float3 origin,
        float3 direction, float maxDistance) {
    RayDesc ray;
    ray.Origin = origin;
    ray.Direction = direction;
    ray.TMin = 0;
    ray.TMax = maxDistance;
    RayQuery<RAY_FLAG_ACCEPT_FIRST_HIT_AND_END_SEARCH | RAY_FLAG_FORCE_OPAQUE> query;
    query.TraceRayInline(scene, RAY_FLAG_NONE, mask, ray);
    query.Proceed();
    return query.CommittedStatus() != COMMITTED_NOTHING;
}

/**
 * Finds the nearest hit.
 */
public RayHit traceNearest(RaytracingAccelerationStructure scene, uint mask, float3 origin,
        float3 direction, float maxDistance) {
    RayDesc ray;
    ray.Origin = origin;
    ray.Direction = direction;
    ray.TMin = 0;
    ray.TMax = maxDistance;
    RayQuery<RAY_FLAG_FORCE_OPAQUE> query;
    query.TraceRayInline(scene, RAY_FLAG_NONE, mask, ray);
    query.Proceed();
    RayHit hit = {};
    if (query.CommittedStatus() != COMMITTED_NOTHING) {
        hit.found = true;
        hit.distance = query.CommittedRayT();
        hit.customId = query.CommittedInstanceID();
        hit.triangle = query.CommittedPrimitiveIndex();
        hit.barycentrics = query.CommittedTriangleBarycentrics();
        hit.isFront = query.CommittedTriangleFrontFace();
    }
    return hit;
}

/**
 * Returns two random numbers from 0 to 1. Neighboring pixels and following frames get
 * very different ones, so that little filtering is needed.
 *
 * @param noise the texture Common/Textures/BlueNoise128.png
 * @param index distinguishes several calls for the same pixel
 */
public float2 blueNoise(Sampler2D noise, int2 pixel, int frame, int index) {
    int2 place = (pixel + int2(47, 31) * index) & 127;
    float2 value = noise.Load(int3(place, 0)).rg * (255.0 / 256.0) + 0.5 / 256.0;
    // Steps of the plastic number spread the values of one pixel evenly over time.
    return frac(value + float2(0.7548776662, 0.5698402910) * float(frame & 1023));
}

/** Creates two directions at right angles to a normal and to each other. */
public void createBasis(float3 normal, out float3 tangent, out float3 bitangent) {
    float s = normal.z >= 0.0 ? 1.0 : -1.0;
    float a = -1.0 / (s + normal.z);
    float b = normal.x * normal.y * a;
    tangent = float3(1.0 + s * normal.x * normal.x * a, s * b, -s * normal.x);
    bitangent = float3(b, s + normal.y * normal.y * a, -normal.y);
}

/** Returns a point in a circle with the radius 1, all equally likely. */
public float2 sampleDisk(float2 random) {
    float angle = random.y * 6.28318530718;
    return sqrt(random.x) * float2(cos(angle), sin(angle));
}

/** Returns a direction around a normal, more likely the closer to the normal. */
public float3 sampleHemisphere(float3 normal, float2 random) {
    float3 tangent;
    float3 bitangent;
    createBasis(normal, tangent, bitangent);
    float2 disk = sampleDisk(random);
    return normalize(tangent * disk.x + bitangent * disk.y + normal * sqrt(max(0.0, 1.0 - random.x)));
}

public float2 packNormal(float3 n) {
    n /= abs(n.x) + abs(n.y) + abs(n.z);
    return n.z >= 0.0 ? n.xy : (1.0 - abs(n.yx)) * select(n.xy >= 0.0, 1.0, -1.0);
}

public float3 unpackNormal(float2 p) {
    float3 n = float3(p, 1.0 - abs(p.x) - abs(p.y));
    float t = max(-n.z, 0.0);
    n.xy += select(n.xy >= 0.0, -t, t);
    return normalize(n);
}
