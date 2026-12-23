/**
 * The shadows of the sun, rendered by CascadedSunShadows. Materials need the parameters
 * SunShadowMap and SunShadowData, and the define SUN_SHADOWS, see SunShadows.glsllib.
 * That is the same in GLSL. Change both together.
 */
module SunShadows;

#ifdef SUN_SHADOWS
#ifdef SUN_LIGHT_MAP
import Common.ShaderLib.SunLightMap;
#endif

Sampler2D m_SunShadowMap;
/*
 * 0: right of the light, tangent of half the angle of the sun
 * 1: up of the light, depth per world unit
 * 2: direction of the light, depth at the camera
 * 3: number of cascades, distance where shadows end, 1 / length of the fading,
 *    size of a cascade in texels
 * 4 to 7: a cascade: scale and offset to its texture coordinates, size of a texel in
 *    the world
 * 8: largest radius of a soft edge, size of a pixel per distance, plus a constant
 * 9: position of the camera
 */
uniform float4 m_SunShadowData[10];

struct Receiver {
    float3 position;  // in the space of the light, relative to the camera, in world units
    float2 slope;     // change of the depth on the surface, in world units
    float depth;    // as in the shadow map
    float bias;     // in world units
};

/**
 * Reads the depth of 2x2 texels of a cascade, in the order of Gather:
 * (0, 1), (1, 1), (1, 0), (0, 0).
 */
float4 fetch(int cascade, int2 texel) {
    int count = int(m_SunShadowData[3].x);
    int size = int(m_SunShadowData[3].w);
    int2 tiles = int2(count > 1 ? 2 : 1, count > 2 ? 2 : 1);
    int2 first = clamp(texel, int2(0, 0), int2(size - 2, size - 2)) + int2(cascade % 2, cascade / 2) * size;
#ifdef JME_GLSL300
    return float4(m_SunShadowMap.Load(int3(first + int2(0, 1), 0)).r,
            m_SunShadowMap.Load(int3(first + int2(1, 1), 0)).r,
            m_SunShadowMap.Load(int3(first + int2(1, 0), 0)).r,
            m_SunShadowMap.Load(int3(first, 0)).r);
#else
    return m_SunShadowMap.Gather((float2(first) + 1.0) / float2(tiles * size));
#endif
}

float2 getTexel(int cascade, float3 position) {
    float4 data = m_SunShadowData[4 + cascade];
    return (position.xy * data.x + data.yz) * m_SunShadowData[3].w;
}

/**
 * Returns the depth of the surface at 2x2 texels. Comparing each texel with the plane
 * of the surface allows wide filters without shadows of the surface on itself.
 */
float4 getPlane(Receiver receiver, float texelSize, float4 x, float4 y) {
    float bias = receiver.bias + texelSize * (0.1 + 0.15 * length(receiver.slope));
    // Another surface can meet this one, such as a wall on the ground. The part of it next
    // to the way to the sun is no shadow, even if the smallest filter reaches it.
    float4 change = min((receiver.slope.x * x + receiver.slope.y * y) * texelSize, -sqrt(x * x + y * y) * texelSize);
    return receiver.depth + (change - bias) * m_SunShadowData[1].w;
}

/**
 * Looks for surfaces between the receiver and the sun.
 *
 * @return the sum of their depths, how many there are, how many texels were read
 */
float3 findBlockers(int cascade, Receiver receiver, float radius, int steps) {
    float texelSize = m_SunShadowData[4 + cascade].w;
    float2 center = getTexel(cascade, receiver.position);
    float reach = clamp(radius / texelSize, 1.5, 10.0);
    float2 found = float2(0.0, 0.0);
    for (int i = 0; i < steps; i++) {
        float angle = float(i) * 2.39996323;
        float2 offset = float2(cos(angle), sin(angle)) * sqrt((float(i) + 0.5) / float(steps)) * reach;
        float2 texel = floor(center + offset - 0.5);
        float4 depths = fetch(cascade, int2(texel));
        float2 first = texel + 0.5 - center;
        float4 plane = getPlane(receiver, texelSize,
                first.x + float4(0.0, 1.0, 1.0, 0.0), first.y + float4(1.0, 1.0, 0.0, 0.0));
        float4 blocks = 1.0 - step(plane, depths);
        found += float2(dot(blocks, depths), dot(blocks, float4(1.0, 1.0, 1.0, 1.0)));
    }
    return float3(found, float(steps * 4));
}

/**
 * Averages the light over a disk. Reads every texel of it with weights that fall to zero
 * at the edge, so the result changes smoothly and has neither steps nor noise.
 */
float filterLight(int cascade, Receiver receiver, float radius) {
    float texelSize = m_SunShadowData[4 + cascade].w;
    float2 center = getTexel(cascade, receiver.position);
    float reach = clamp(radius / texelSize, 2.5, 9.5);
    float2 start = floor(center - reach);
    int blocks = int(ceil(reach + 0.5));
    float2 sum = float2(0.0, 0.0);
    for (int y = 0; y < blocks; y++) {
        for (int x = 0; x < blocks; x++) {
            float2 texel = start + float2(x, y) * 2.0;
            float2 first = texel + 0.5 - center;
            float4 dx = first.x + float4(0.0, 1.0, 1.0, 0.0);
            float4 dy = first.y + float4(1.0, 1.0, 0.0, 0.0);
            float4 weights = max(1.0 - (dx * dx + dy * dy) / (reach * reach), 0.0);
            float4 lit = step(getPlane(receiver, texelSize, dx, dy),
                    fetch(cascade, int2(texel)));
            sum += float2(dot(weights, lit), dot(weights, float4(1.0, 1.0, 1.0, 1.0)));
        }
    }
    return sum.x / sum.y;
}

/**
 * Returns the first cascade at or after one that has at most the given number of
 * texels in a radius. Soft edges do not need more, and stay cheap this way.
 */
int coarsen(int cascade, float radius, float texels) {
    int last = int(m_SunShadowData[3].x) - 1;
    for (int i = 0; i < 3; i++) {
        if (cascade < last && radius > texels * m_SunShadowData[4 + cascade].w) {
            cascade++;
        }
    }
    return cascade;
}

float sampleCascade(int cascade, Receiver receiver, float pixelSize) {
    float tangent = m_SunShadowData[0].w;
    float depthScale = m_SunShadowData[1].w;
    // Smaller filters would alias.
    float smallest = pixelSize * 0.75;
    float largest = max(min(receiver.depth / depthScale * tangent, m_SunShadowData[8].x), smallest);

    int nearCascade = coarsen(cascade, smallest, 4.0);
    if (m_SunShadowData[8].x == 0.0) {
        // All edges are equally sharp, so there is no need to look for what throws the shadow.
        return filterLight(nearCascade, receiver, smallest);
    }
    float3 close = findBlockers(nearCascade, receiver, smallest, 4);
    float3 wide = findBlockers(coarsen(nearCascade, largest, 8.0), receiver,
            largest, 12);
    if (close.y + wide.y == 0.0) {
        return 1.0;
    }
    if (close.y == close.z && wide.y == wide.z) {
        return 0.0;
    }
    float3 blockers = close.y > 0.0 ? close : wide;
    // The factor makes up for the weights of the filter, which are lower at its edge.
    float radius = 1.22 * tangent * (receiver.depth - blockers.x / blockers.y) / depthScale;
    radius = clamp(radius, smallest, max(m_SunShadowData[8].x, smallest));
    return filterLight(coarsen(nearCascade, radius, 7.0), receiver, radius);
}

/**
 * Returns the distance from a point to the edge of a cascade, as a part of its size.
 */
float getEdge(int cascade, float3 position) {
    float4 data = m_SunShadowData[4 + cascade];
    float2 fromCenter = abs(position.xy * data.x + data.yz - 0.5);
    // The filter must not leave the cascade.
    return 0.5 - max(fromCenter.x, fromCenter.y) - 10.0 / m_SunShadowData[3].w;
}

float fadeOut(float light, float cameraDistance) {
    return lerp(1.0, light, clamp((m_SunShadowData[3].y - cameraDistance) * m_SunShadowData[3].z, 0.0, 1.0));
}

// Without the clouds
float getSunLightPastObjects(float3 fromCamera, float3 normal, float error) {
    float cameraDistance = length(fromCamera);
    int count = int(m_SunShadowData[3].x);
    if (count == 0 || cameraDistance >= m_SunShadowData[3].y) {
        return 1.0;
    }
    float3 lightNormal = float3(dot(m_SunShadowData[0].xyz, normal), dot(m_SunShadowData[1].xyz, normal),
            dot(m_SunShadowData[2].xyz, normal));
    Receiver receiver = {};
    receiver.position = float3(dot(m_SunShadowData[0].xyz, fromCamera),
            dot(m_SunShadowData[1].xyz, fromCamera), dot(m_SunShadowData[2].xyz, fromCamera));
    receiver.depth = receiver.position.z * m_SunShadowData[1].w + m_SunShadowData[2].w;
    receiver.slope = lightNormal.xy / (lightNormal.z < 0.0 ? max(-lightNormal.z, 1e-3) : min(-lightNormal.z, -1e-3));
    receiver.slope *= min(1.0, 40.0 / max(length(receiver.slope), 1e-6));
    receiver.bias = cameraDistance * 2e-4 + error
            + m_SunShadowData[9].w * (1.0 + min(length(receiver.slope), 8.0));
    // Surfaces seen from the side have more detail in a pixel.
    float facing = abs(dot(normal, fromCamera)) / max(cameraDistance, 1e-6);
    float pixelSize = (cameraDistance * m_SunShadowData[8].y + m_SunShadowData[8].z) * rsqrt(max(facing, 0.06));

    for (int cascade = 0; cascade < count; cascade++) {
        float edge = getEdge(cascade, receiver.position);
        if (edge > 0.0) {
            float light = sampleCascade(cascade, receiver, pixelSize);
            // Hides where the next cascade starts.
            float blend = edge / 0.05;
            if (blend < 1.0 && cascade < count - 1) {
                light = lerp(sampleCascade(cascade + 1, receiver, pixelSize), light, blend);
            }
            return fadeOut(light, cameraDistance);
        }
    }
    return 1.0;
}

/**
 * Returns how much of the light of the sun reaches a surface, from 0 to 1.
 *
 * @param fromCamera the position relative to the camera, with the axes of the world
 * @param normal the normal of the mesh, without a normal map
 * @param error how far the position can be wrong, in world units
 */
public float getSunLight(float3 fromCamera, float3 normal, float error) {
    float light = getSunLightPastObjects(fromCamera, normal, error);
#ifdef SUN_LIGHT_MAP
    light *= getLightThroughClouds(fromCamera,
            abs(dot(normal, fromCamera)) / max(length(fromCamera), 1e-6));
#endif
    return light;
}

// Without the clouds
float getSunLightPastObjects(float3 fromCamera) {
    float cameraDistance = length(fromCamera);
    float3 position = float3(dot(m_SunShadowData[0].xyz, fromCamera),
            dot(m_SunShadowData[1].xyz, fromCamera), dot(m_SunShadowData[2].xyz, fromCamera));
    float depth = position.z * m_SunShadowData[1].w + m_SunShadowData[2].w;
    for (int cascade = 0; cascade < int(m_SunShadowData[3].x); cascade++) {
        if (getEdge(cascade, position) > 0.0) {
            float4 lit = step(depth, fetch(cascade, int2(getTexel(cascade, position))));
            return fadeOut(lit.w, cameraDistance);
        }
    }
    return 1.0;
}

/**
 * Returns how much of the light of the sun reaches a point that is not on a surface. Behind
 * objects it is 0.
 *
 * @param fromCamera the position relative to the camera, with the axes of the world
 */
public float getSunLightInAir(float3 fromCamera) {
    float light = getSunLightPastObjects(fromCamera);
#ifdef SUN_LIGHT_MAP
    light *= getLightThroughClouds(fromCamera);
#endif
    return light;
}

/**
 * Tells the light with these shadows from others. Two directional lights with the same
 * direction have the same shadows, so comparing the direction is enough.
 *
 * @param direction the direction of a directional light in the world
 */
public bool isSun(float3 direction) {
    float3 difference = normalize(direction) - m_SunShadowData[2].xyz;
    return dot(difference, difference) < 1e-6;
}

/**
 * Like getSunLight(), for any light of the scene.
 *
 * @param lightType 0 for directional lights
 * @param lightDirection the direction of a directional light in the world
 * @param position the position in the world
 */
public float getSunLight(float lightType, float3 lightDirection, float3 position, float3 normal) {
    if (lightType > 0.5 || !isSun(lightDirection)) {
        return 1.0;
    }
    return getSunLight(position - m_SunShadowData[9].xyz, normal, 0.0);
}
#else
/** Without shadows, all light arrives. */
public float getSunLight(float lightType, float3 lightDirection, float3 position, float3 normal) {
    return 1.0;
}
#endif
