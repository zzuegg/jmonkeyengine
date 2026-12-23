/**
 * The shadows of point and spot lights, rendered by LampShadows.java. Works with the
 * clustered lights of Lights.slang. Materials need the parameter LampShadowMap, and the
 * define LAMP_SHADOWS, see LampShadows.glsllib. That is the same in GLSL. Change both
 * together.
 */
module LampShadows;

import Common.ShaderLib.Lights;

#if defined(LAMP_SHADOWS) && defined(CLUSTERED_LIGHTS)
Sampler2D m_LampShadowMap;

// These must match LampShadowMap.java.
static const int LAMP_SHADOW_UNITS = 64;
static const float LAMP_SHADOW_DEPTH = 65535.0 / 65536.0;
// Each row is an axis of the cube.
static const float3x3 LAMP_SHADOW_CUBE = float3x3(21.0 / 31.0, -6.0 / 31.0, 22.0 / 31.0,
        14.0 / 31.0, 27.0 / 31.0, -6.0 / 31.0, -18.0 / 31.0, 14.0 / 31.0, 21.0 / 31.0);
static const float3 LAMP_SHADOW_CONE_SIDE = float3(0.381966, 0.618034, 1.0);

/** A point on a surface, as seen from the light through one face of its map. */
struct Receiver {
    int2 tile;        // the first texel of the face
    int size;         // of the face in texels
    float2 center;    // the texel of the point
    float texelSize;  // for a distance of 1
    float depthScale; // from depths to 1 / distance, relative to that of the point
    float2 slope;     // how 1 / distance changes on the surface, relative to that of the point
    float bias;
};

/**
 * Reads 1 / distance of 2x2 texels, relative to that of the receiver, in the order of
 * Gather: (0, 1), (1, 1), (1, 0), (0, 0).
 */
float4 fetch(Receiver receiver, int2 texel) {
    int2 first = clamp(texel, int2(0, 0), int2(receiver.size - 2, receiver.size - 2)) + receiver.tile;
#ifdef JME_GLSL300
    float4 depths = float4(m_LampShadowMap.Load(int3(first + int2(0, 1), 0)).r,
            m_LampShadowMap.Load(int3(first + int2(1, 1), 0)).r,
            m_LampShadowMap.Load(int3(first + int2(1, 0), 0)).r,
            m_LampShadowMap.Load(int3(first, 0)).r);
#else
    float2 size;
    m_LampShadowMap.GetDimensions(size.x, size.y);
    float4 depths = m_LampShadowMap.Gather((float2(first) + 1.0) / size);
#endif
    return (1.0 - depths * LAMP_SHADOW_DEPTH) * receiver.depthScale;
}

/**
 * Returns 1 / distance of the surface at 2x2 texels, relative to the receiver. It changes
 * evenly on a flat surface. Comparing with it allows wide filters without shadows of the
 * surface on itself.
 */
float4 getPlane(Receiver receiver, float4 x, float4 y) {
    // Another surface can meet this one, such as a wall on the ground. The part of it next
    // to the way to the light is no shadow, even if the smallest filter reaches it.
    float4 change = max(receiver.slope.x * x + receiver.slope.y * y, sqrt(x * x + y * y));
    return 1.0 + change * receiver.texelSize + receiver.bias;
}

/**
 * Looks for surfaces between the receiver and the light.
 *
 * @return the sum of their 1 / distance, how many there are, how many texels were read
 */
float3 findBlockers(Receiver receiver, float reach, int steps) {
    float2 found = float2(0.0, 0.0);
    for (int i = 0; i < steps; i++) {
        float angle = float(i) * 2.39996323;
        float2 offset = float2(cos(angle), sin(angle)) * sqrt((float(i) + 0.5) / float(steps)) * reach;
        float2 texel = floor(receiver.center + offset - 0.5);
        float4 values = fetch(receiver, int2(texel));
        float2 first = texel + 0.5 - receiver.center;
        float4 blocks = step(getPlane(receiver, first.x + float4(0.0, 1.0, 1.0, 0.0),
                first.y + float4(1.0, 1.0, 0.0, 0.0)), values);
        found += float2(dot(blocks, values), dot(blocks, float4(1.0, 1.0, 1.0, 1.0)));
    }
    return float3(found, float(steps * 4));
}

/**
 * Averages the light over a disk. Reads every texel of it with weights that fall to zero
 * at the edge, so the result changes smoothly and has neither steps nor noise.
 */
float filterLight(Receiver receiver, float reach) {
    float2 start = floor(receiver.center - reach);
    int blocks = int(ceil(reach + 0.5));
    float2 sum = float2(0.0, 0.0);
    for (int y = 0; y < blocks; y++) {
        for (int x = 0; x < blocks; x++) {
            float2 texel = start + float2(x, y) * 2.0;
            float2 first = texel + 0.5 - receiver.center;
            float4 dx = first.x + float4(0.0, 1.0, 1.0, 0.0);
            float4 dy = first.y + float4(1.0, 1.0, 0.0, 0.0);
            float4 weights = max(1.0 - (dx * dx + dy * dy) / (reach * reach), 0.0);
            float4 lit = 1.0 - step(getPlane(receiver, dx, dy),
                    fetch(receiver, int2(texel)));
            sum += float2(dot(weights, lit), dot(weights, float4(1.0, 1.0, 1.0, 1.0)));
        }
    }
    return sum.x / sum.y;
}

/**
 * Averages the light over a large disk, with reads that are spread evenly. In every
 * direction they are less than a texel or two apart, so that edges have no steps.
 */
float filterWide(Receiver receiver, float reach) {
    float2 sum = float2(0.0, 0.0);
    for (int i = 0; i < 48; i++) {
        float angle = float(i) * 2.39996323;
        float distance = (float(i) + 0.5) / 48.0;
        float2 position = receiver.center + float2(cos(angle), sin(angle)) * sqrt(distance) * reach - 0.5;
        float2 texel = floor(position);
        float2 part = position - texel;
        float2 first = texel + 0.5 - receiver.center;
        float4 lit = 1.0 - step(getPlane(receiver, first.x + float4(0.0, 1.0, 1.0, 0.0),
                first.y + float4(1.0, 1.0, 0.0, 0.0)), fetch(receiver, int2(texel)));
        float2 rows = lerp(lit.wx, lit.zy, part.x);
        float weight = 1.0 - distance;
        sum += float2(lerp(rows.x, rows.y, part.y) * weight, weight);
    }
    return sum.x / sum.y;
}

/**
 * Finds a point in the maps of a light.
 *
 * @param receiver receives the point, without slope and bias
 * @param position receives the point relative to the light, with the axes of the face
 * @param faceNormal receives the normal with the axes of the face
 * @param sizes receives a part of the record of the map
 * @param radius receives the size of the lamp
 * @param border receives how many texels the filter can reach outside of the face
 * @param coordinates receives a number larger than the coordinates of the light
 * @return how much light there is if this is known without the map, or -1
 */
float find(int shadowMap, float3 fromLight, float3 normal, inout Receiver receiver,
        out float3 position, out float3 faceNormal, out float4 sizes, out float radius, out float border, out float coordinates) {
    position = fromLight;
    faceNormal = normal;
    sizes = float4(0.0, 0.0, 0.0, 0.0);
    radius = 0.0;
    border = 0.0;
    coordinates = 1.0;
    if (shadowMap == 0) {
        return 1.0;
    }
    // How far the light has moved since its map was rendered and the near distance, the
    // tiles of two faces each and the size, the direction of a cone and the radius of the
    // lamp. Lights without a cone have 2 plus a bit for each missing face as direction.
    float4 data0 = loadClusterLight(shadowMap - 1, 0);
    sizes = loadClusterLight(shadowMap - 1, 1);
    float4 data2 = loadClusterLight(shadowMap - 1, 2);

    // The place in the map, which can be older than the light.
    fromLight += data0.xyz;
    int face = 0;
    float tangent = data2.x < 2.0 ? length(data2.xyz) : 0.0;
    radius = data2.w;
    if (tangent > 0.0) {
        float3 direction = data2.xyz / tangent;
        float3 right = cross(direction, LAMP_SHADOW_CONE_SIDE);
        right = normalize(dot(right, right) < 1e-6 ? cross(direction, float3(1.0, 0.0, 0.0)) : right);
        float3x3 axes = float3x3(right, cross(right, direction), direction);
        position = mul(axes, fromLight);
        if (max(abs(position.x), abs(position.y)) > position.z * tangent * 1.05) {
            // The cone does not reach this point, or did not when the map was rendered.
            return 0.0;
        }
        faceNormal = mul(axes, normal);
    } else {
        tangent = 1.0;
        float3 p = mul(LAMP_SHADOW_CUBE, fromLight);
        float3 n = mul(LAMP_SHADOW_CUBE, normal);
        float3 size = abs(p);
        float side;
        if (size.x >= size.y && size.x >= size.z) {
            side = p.x < 0.0 ? -1.0 : 1.0;
            position = p.yzx;
            faceNormal = n.yzx;
        } else if (size.y >= size.z) {
            face = 2;
            side = p.y < 0.0 ? -1.0 : 1.0;
            position = p.zxy;
            faceNormal = n.zxy;
        } else {
            face = 4;
            side = p.z < 0.0 ? -1.0 : 1.0;
            position = p;
            faceNormal = n;
        }
        face += side < 0.0 ? 1 : 0;
        if ((int(data2.x) - 2) / (1 << face) % 2 == 1) {
            // The light did not reach this face when the map was rendered.
            return 0.0;
        }
        position.xz *= float2(-side, side);
        faceNormal.xz *= float2(-side, side);
    }
    if (position.z <= data0.w) {
        return 1.0;
    }

    float2 mapSize;
    m_LampShadowMap.GetDimensions(mapSize.x, mapSize.y);
    int tiles = int(sizes[face / 2]);
    int tile = face % 2 == 0 ? tiles % 4096 : tiles / 4096;
    // Both are powers of two. The second one is larger than the coordinates of the light.
    int code = int(sizes.w);
    receiver.size = 1 << code % 16;
    coordinates = float(1 << code / 16);
    receiver.tile = int2(tile % LAMP_SHADOW_UNITS, tile / LAMP_SHADOW_UNITS)
            * (int(mapSize.x) / LAMP_SHADOW_UNITS);
    // What the filter can reach outside of the face.
    border = max(11.0, float(receiver.size) / 32.0);
    float inner = float(receiver.size) - 2.0 * border;
    receiver.texelSize = 2.0 * tangent / inner;
    receiver.center = position.xy / (position.z * receiver.texelSize) + float(receiver.size) * 0.5;
    receiver.depthScale = position.z / data0.w;
    return -1.0;
}

/**
 * Returns how much of a light reaches a surface, from 0 to 1.
 *
 * @param shadowMap the number from LightSample or LightData
 * @param fromLight the position relative to the light, with the axes of the world
 * @param normal the normal of the mesh in the world, without a normal map
 * @param error how far the position can be wrong, in world units
 */
public float getLampLight(int shadowMap, float3 fromLight, float3 normal, float error) {
    Receiver receiver = {};
    float3 position;
    float3 faceNormal;
    float4 sizes;
    float lampRadius;
    float border;
    float coordinates;
    float known = find(shadowMap, fromLight, normal, receiver, position, faceNormal, sizes,
            lampRadius, border, coordinates);
    if (known >= 0.0) {
        return known;
    }

    float facing = dot(faceNormal, position);
    float least = 1e-3 * position.z;
    receiver.slope = faceNormal.xy * position.z / (facing < 0.0 ? min(facing, -least) : max(facing, least));
    float slope = length(receiver.slope);
    receiver.slope *= min(1.0, 40.0 / max(slope, 1e-6));
    slope = min(slope, 40.0);
    error += coordinates * 6e-7;
    receiver.bias = receiver.texelSize * (0.1 + 0.15 * slope)
            + (error / position.z + 2e-4) * (1.0 + min(slope, 8.0)) + receiver.depthScale * 2.4e-7;

    // The filter gets wider before the resolution changes, so that this can't be seen.
    float coarseness = 1.0 / frac(sizes.w);
    float smallest = 2.5 * min(coarseness, 2.2);
    float largest = clamp(0.06 / receiver.texelSize, smallest * 1.15, border - 1.5);
    if (lampRadius == 0.0) {
        return filterLight(receiver, smallest);
    }
    // The edges of a shadow get wider with the distance to its object. The factor makes up
    // for the weights of the filter, which are lower at its edge.
    float softness = 1.22 * lampRadius / (position.z * receiver.texelSize);
    float search = clamp(softness * 3.5, smallest * 1.15, largest);
    float3 close = findBlockers(receiver, smallest, 4);
    float3 wide = findBlockers(receiver, search, 16);
    if (close.y + wide.y == 0.0) {
        return 1.0;
    }
    if (close.y == close.z && wide.y == wide.z) {
        return 0.0;
    }
    float3 blockers = close.y > 0.0 ? close : wide;
    // What the search can't see must not be in the filter, because it would end abruptly.
    float radius = clamp(softness * (blockers.x / blockers.y - 1.0), smallest, search / 1.15);
    return radius > 6.0 ? filterWide(receiver, radius) : filterLight(receiver, radius);
}

/**
 * Returns how much of a light reaches a point that is not on a surface. A cheap version for
 * many samples in fog, with hard edges.
 *
 * @param shadowMap the number from LightSample or LightData
 * @param fromLight the position relative to the light, with the axes of the world
 */
public float getLampLightInAir(int shadowMap, float3 fromLight) {
    Receiver receiver = {};
    float3 position;
    float3 faceNormal;
    float4 sizes;
    float lampRadius;
    float border;
    float coordinates;
    float known = find(shadowMap, fromLight, float3(0.0, 0.0, 0.0), receiver, position, faceNormal, sizes,
            lampRadius, border, coordinates);
    if (known >= 0.0) {
        return known;
    }
    float2 texel = floor(receiver.center - 0.5);
    float2 part = receiver.center - 0.5 - texel;
    float4 lit = 1.0 - step(1.0 + 2e-4 + receiver.depthScale * 2.4e-7, fetch(receiver, int2(texel)));
    float2 rows = lerp(lit.wx, lit.zy, part.x);
    return lerp(rows.x, rows.y, part.y);
}
#else
/** Without shadows, all light arrives. */
public float getLampLight(int shadowMap, float3 fromLight, float3 normal, float error) {
    return 1.0;
}

public float getLampLightInAir(int shadowMap, float3 fromLight) {
    return 1.0;
}
#endif
