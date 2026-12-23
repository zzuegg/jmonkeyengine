import Common.ShaderLib.World;

uniform RaytracingAccelerationStructure m_Scene;
[[vk::image_format("rgba16f")]]
RWTexture2D<float4> m_Target;
uniform float3 m_LightDirection;
uniform float4 m_MatteColor;
uniform float4 m_SkyColor;

struct Path {
    float3 color;
    float distance;
    float3 normal;
    bool isMirror;
};

struct Shadow {
    bool isLit;
};

[shader("raygeneration")]
void generate() {
    uint2 pixel = DispatchRaysIndex().xy;
    float2 place = (float2(pixel) + 0.5) / float2(DispatchRaysDimensions().xy) * 2.0 - 1.0;
    RayDesc ray;
    ray.Origin = float3(0, 1.5, 6);
    ray.Direction = normalize(float3(place.x * 0.8, place.y * 0.45 - 0.1, -1));
    ray.TMin = 0;
    ray.TMax = 1000;
    float3 weight = 1;
    float3 light = 0;
    for (int bounce = 0; bounce < 4; bounce++) {
        Path path = {};
        TraceRay(m_Scene, RAY_FLAG_NONE, 0xff, 0, 0, 0, ray, path);
        if (path.distance < 0) {
            light += weight * path.color;
            break;
        }
        ray.Origin += ray.Direction * path.distance + path.normal * 0.001;
        ray.TMin = 0;
        if (path.isMirror) {
            weight *= path.color;
            ray.Direction = reflect(ray.Direction, path.normal);
        } else {
            Shadow shadow = {};
            RayDesc toLight = ray;
            toLight.Direction = -m_LightDirection;
            TraceRay(m_Scene, RAY_FLAG_ACCEPT_FIRST_HIT_AND_END_SEARCH | RAY_FLAG_SKIP_CLOSEST_HIT_SHADER,
                    0xff, 0, 0, 1, toLight, shadow);
            float strength = shadow.isLit ? max(0.0, dot(path.normal, -m_LightDirection)) : 0.0;
            light += weight * path.color * (0.2 + 0.8 * strength);
            break;
        }
    }
    m_Target[pixel] = float4(light, 1);
}

[shader("miss")]
void missSky(inout Path path) {
    path.color = m_SkyColor.rgb;
    path.distance = -1;
}

[shader("miss")]
void missLight(inout Shadow shadow) {
    shadow.isLit = true;
}

/** The objects are spheres around their origin, except for the ground with the number 0. */
float3 findNormal() {
    float3 place = WorldRayOrigin() + WorldRayDirection() * RayTCurrent();
    float3 center = mul(ObjectToWorld3x4(), float4(0, 0, 0, 1));
    return InstanceID() == 0 ? float3(0, 1, 0) : normalize(place - center);
}

[shader("closesthit")]
void hitMatte(inout Path path, BuiltInTriangleIntersectionAttributes attributes) {
    path.color = m_MatteColor.rgb;
    path.distance = RayTCurrent();
    path.normal = findNormal();
}

[shader("closesthit")]
void hitMirror(inout Path path, BuiltInTriangleIntersectionAttributes attributes) {
    path.color = 0.9;
    path.distance = RayTCurrent();
    path.normal = findNormal();
    path.isMirror = true;
}

[shader("anyhit")]
void cutHoles(inout Path path, BuiltInTriangleIntersectionAttributes attributes) {
    float3 place = ObjectRayOrigin() + ObjectRayDirection() * RayTCurrent();
    if (frac(place.y * 4.0) < 0.5) {
        IgnoreHit();
    }
}
