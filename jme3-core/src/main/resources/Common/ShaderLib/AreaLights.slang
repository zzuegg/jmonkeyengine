/**
 * Lights with a size, AreaLight.java, which are among the clustered lights. Materials need
 * the define AREA_LIGHTS and its parameter, see AreaLights.glsllib. That is the same in GLSL,
 * change both together.
 *
 *     #ifdef AREA_LIGHTS
 *         AreaLight area;
 *         if (readAreaLight(lights, i, area)) {
 *             AreaView view = AreaView(area, position);
 *             ...
 *             continue;
 *         }
 *     #endif
 */
module AreaLights;

import Common.ShaderLib.Lights;

#if defined(AREA_LIGHTS) && defined(CLUSTERED_LIGHTS)
Sampler2D m_AreaLightTable;

static const float TABLE_SIZE = 64.0;

public struct AreaLight {
    public float3 color;
    /** 0 rectangle, 1 disk, 2 ball, 3 tube */
    public float shape;
    public float3 center;
    public float invRange;
    public float3 halfWidth;
    public bool twoSided;
    public float3 halfHeight;
    /** For AreaShadows.slang, or 0 */
    public int shadowMap;

    /** Turns the light from the world to the space of the camera. */
    [mutating]
    public void toView(float4x4 viewMatrix) {
        center = mul(viewMatrix, float4(center, 1.0)).xyz;
        halfWidth = mul(viewMatrix, float4(halfWidth, 0.0)).xyz;
        halfHeight = mul(viewMatrix, float4(halfHeight, 0.0)).xyz;
    }
}

/**
 * Reads a light with a size.
 *
 * @param index 0 to lights.count - 1
 * @return false if it is a light of another kind
 */
public bool readAreaLight(LightRange lights, int index, out AreaLight light) {
    return readAreaLight(lights.getClusterIndex(index), light);
}

/**
 * Reads a light with a size.
 *
 * @param place a result of LightRange.getClusterIndex()
 * @return false if it is a light of another kind
 */
public bool readAreaLight(int place, out AreaLight light) {
    light = {};
    if (place < 0) {
        return false;
    }
    float4 data0 = loadClusterLight(place, 0);
    float more = floor(data0.w * 0.01);
    if (data0.w - more * 100.0 != 5.0) {
        return false;
    }
    float4 data1 = loadClusterLight(place, 1);
    float4 data2 = loadClusterLight(place, 2);
    light.color = data0.rgb;
    light.shape = floor(data2.w * 0.5);
    light.twoSided = data2.w - light.shape * 2.0 > 0.5;
    light.center = data1.xyz;
    light.invRange = data1.w;
    light.halfWidth = data2.xyz;
    float4 rest = loadClusterLight(int(more) - 1, 0);
    light.halfHeight = rest.xyz;
    light.shadowMap = int(rest.w);
    return true;
}

/** The part of an integral over a polygon that belongs to an edge between two directions. */
float integrateEdge(float3 a, float3 b) {
    // The angle divided by its sine and 2 pi, without the errors of acos().
    float x = dot(a, b);
    float y = abs(x);
    float v = (0.8543985 + (0.4965155 + 0.0145206 * y) * y) / (3.4175940 + (4.1616724 + y) * y);
    float scale = x > 0.0 ? v : 0.5 * rsqrt(max(1.0 - x * x, 1e-7)) - v;
    return (a.x * b.y - a.y * b.x) * scale;
}

/**
 * Returns how much of the light of a cosine lobe around the z axis comes from a polygon,
 * from 0 to 1. The corners are on an ellipse.
 *
 * @param corner the first corner, as factors of right and up
 * @param turn the cosine and sine of the angle between two corners
 */
float integratePolygon(float3 center, float3 right, float3 up, float2 corner, int corners, float2 turn) {
    float sum = 0.0;
    float3 leaving = 0.0;
    float3 entering = 0.0;
    float3 first = center + right * corner.x + up * corner.y;
    float3 last = first;
    for (int i = 0; i < corners; i++) {
        corner = float2(corner.x * turn.x - corner.y * turn.y, corner.x * turn.y + corner.y * turn.x);
        // Exactly the first one again at the end, or a corner on the horizon could be above it only once.
        float3 next = i == corners - 1 ? first : center + right * corner.x + up * corner.y;
        if (last.z > 0.0 || next.z > 0.0) {
            float3 a;
            float3 b;
            if (last.z <= 0.0) {
                a = normalize(lerp(last, next, last.z / (last.z - next.z)));
                entering = a;
            } else {
                a = normalize(last);
            }
            if (next.z <= 0.0) {
                b = normalize(lerp(last, next, last.z / (last.z - next.z)));
                leaving = b;
            } else {
                b = normalize(next);
            }
            sum += integrateEdge(a, b);
        }
        last = next;
    }
    // Where the horizon cuts the polygon, it is an edge too.
    sum += integrateEdge(leaving, entering);
    return saturate(abs(sum));
}

/**
 * A light with a size as a point sees it.
 */
public struct AreaView {
    /** The middle of a flat shape that looks like the light, relative to the point. */
    public float3 center;
    public float3 right;
    public float3 up;
    public bool isRound;
    /** The color at this distance, 0 if the light does not reach the point. */
    public float3 color;

    public __init(AreaLight light, float3 position) {
        center = light.center - position;
        right = light.halfWidth;
        up = light.halfHeight;
        isRound = light.shape > 0.5 && light.shape < 2.5;
        float relative = dot(center, center) * light.invRange * light.invRange;
        float fade = saturate(1.0 - relative * relative);
        color = light.color * fade * fade;
        if (light.shape < 1.5) {
            float side = dot(cross(right, up), center);
            if (side >= 0.0 && !(light.twoSided && side > 0.0)) {
                color = 0.0;
            }
            return;
        }
        float3 toLight = center;
        float radius = length(up);
        if (light.shape > 2.5) {
            float3 axis = normalize(right);
            toLight -= axis * dot(axis, toLight);
        }
        float distance = length(toLight);
        if (distance <= radius * 1.001) {
            color = 0.0;
            return;
        }
        toLight /= distance;
        // The visible part ends where lines from the point touch the surface.
        float sine = radius / distance;
        float size = radius * sqrt(1.0 - sine * sine);
        center -= toLight * radius * sine;
        if (light.shape > 2.5) {
            up = normalize(cross(right, toLight)) * size;
        } else {
            right = normalize(abs(toLight.y) < 0.9 ? float3(toLight.z, 0.0, -toLight.x)
                    : float3(0.0, -toLight.z, toLight.y)) * size;
            up = cross(toLight, right);
        }
    }

    float integrate(float3x3 toSpace, int corners) {
        float3 c = mul(toSpace, center);
        float3 r = mul(toSpace, right);
        float3 u = mul(toSpace, up);
        if (!isRound) {
            return integratePolygon(c, r, u, 1.0, 4, float2(0.0, 1.0));
        }
        // The polygon is as large as the ellipse.
        return corners == 8 ? integratePolygon(c, r, u, float2(1.0539074, 0.0), 8, 0.7071068)
                : integratePolygon(c, r, u, float2(1.0130016, 0.0), 16, float2(0.9238795, 0.3826834));
    }

    /**
     * Returns the part of the light for a surface that spreads it evenly, from 0 to 1.
     *
     * @param normal with a length of 1
     */
    public float getDiffuse(float3 normal) {
        float3 tangent = normalize(abs(normal.y) < 0.9 ? float3(normal.z, 0.0, -normal.x)
                : float3(0.0, -normal.z, normal.y));
        return integrate(float3x3(tangent, cross(normal, tangent), normal), 8);
    }

    /**
     * Returns the part of the light that gets to the camera in reflections.
     *
     * @param normal with a length of 1
     * @param viewDirection the direction to the camera, with a length of 1
     * @param roughness perceptual
     * @param share receives how much of all light the surface reflects, as a factor of the
     *     color of reflections from the front, and of that of reflections at low angles
     */
    public float getReflection(float3 normal, float3 viewDirection, float roughness, out float2 share) {
        float cosine = dot(normal, viewDirection);
        float3 tangent = viewDirection - normal * cosine;
        float tangentLength = length(tangent);
        tangent = tangentLength > 1e-4 ? tangent / tangentLength
                : normalize(abs(normal.y) < 0.9 ? float3(normal.z, 0.0, -normal.x)
                : float3(0.0, -normal.z, normal.y));
        float3x3 toSurface = float3x3(tangent, cross(normal, tangent), normal);

        float2 place = saturate(float2(roughness, sqrt(1.0 - saturate(abs(cosine)))));
        place = (place * (TABLE_SIZE - 1.0) + 0.5) / TABLE_SIZE;
        float4 lobe = m_AreaLightTable.SampleLevel(float2(place.x, place.y * 0.5), 0.0);
        share = m_AreaLightTable.SampleLevel(float2(place.x, place.y * 0.5 + 0.5), 0.0).xy;
        float3x3 toLobe = mul(float3x3(lobe.x, 0.0, lobe.y, 0.0, 1.0, 0.0, lobe.z, 0.0, lobe.w), toSurface);
        return integrate(toLobe, 16);
    }
}
#endif
