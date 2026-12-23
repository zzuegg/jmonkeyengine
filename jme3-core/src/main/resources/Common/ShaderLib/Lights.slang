/**
 * The lights that the engine passes to materials with the light mode
 * SinglePassAndImageBased, in world space. (SinglePass passes them in the
 * space of the camera.)
 *
 *     LightRange lights = findLights(worldPosition);
 *     for (int i = 0; i < lights.count; i++) {
 *         LightSample light = lights.sample(i, worldPosition);
 *         color += light.color * light.attenuation * ...
 *     }
 *
 * This includes the lights of Forward+ lighting, which only exist in fragment
 * shaders. A material gets them if its technique has the define CLUSTERED_LIGHTS, see
 * ClusteredLights.glsllib for the parameters. getLightCount(), getLightData() and
 * sampleLight() leave them out.
 *
 * Defines: NB_LIGHTS, CLUSTERED_LIGHTS.
 */
module Lights;

import Common.ShaderLib.World;

#ifdef NB_LIGHTS
// Three values for each light, see SinglePassAndImageBasedLightingLogic.
uniform float4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
#endif

/**
 * False in passes that add more lights to an object. What does not depend on
 * lights, such as emission or the color of fog, belongs to the first pass.
 */
public uniform bool g_IsFirstLightPass;

public enum LightType {
    Directional = 0,
    Point = 1,
    Spot = 2
}

/**
 * A light as a point in the world receives it.
 */
public struct LightSample {
    public LightType type;
    public float3 color;
    /** From the point to the light, with a length of 1. */
    public float3 direction;
    /** The part of the light that arrives, more than 1 near small lights. */
    public float attenuation;
    /** From the light to the point. 0 for directional lights. */
    public float3 fromLight;
    /** A number for getLampLight(), or 0 without a shadow map. */
    public int shadowMap;
}

public int getLightCount() {
#ifdef NB_LIGHTS
    return min(g_LightCount, NB_LIGHTS / 3);
#else
    return 0;
#endif
}

/**
 * The values of a light as the engine sends them.
 */
public struct LightData {
    /** The color, and in w the number of the {@link LightType}. */
    public float4 colorAndType;
    /** The position and 1 / radius, or the direction of a directional light. */
    public float4 position;
    /** The direction of a spotlight and its packed angles, or 0. */
    public float4 spot;
    /** A number for getLampLight(), or 0 without a shadow map. */
    public int shadowMap;
}

/**
 * Returns a light in the space that the light mode uses: SinglePass sends the
 * lights relative to the camera, SinglePassAndImageBased in the world.
 *
 * @param index 0 to getLightCount() - 1
 */
public LightData getLightData(int index) {
    LightData result = {};
#ifdef NB_LIGHTS
    result.colorAndType = g_LightData[index * 3];
    result.position = g_LightData[index * 3 + 1];
    result.spot = g_LightData[index * 3 + 2];
#endif
    return result;
}

/**
 * Computes how a light arrives at a point, with physical falloff.
 *
 * @param index 0 to getLightCount() - 1
 */
public LightSample sampleLight(int index, float3 worldPosition) {
    return sampleLight(getLightData(index), worldPosition);
}

/**
 * Computes how a light arrives at a point, with physical falloff.
 *
 * @param light a light in the same space as the position
 */
public LightSample sampleLight(LightData light, float3 position) {
    LightSample result = {};
    result.type = LightType(int(light.colorAndType.w + 0.5));
    result.color = light.colorAndType.rgb;
    bool isDirectional = result.type == LightType::Directional;
    float3 toLight = isDirectional ? -light.position.xyz : light.position.xyz - position;
    float distanceSquared = dot(toLight, toLight);
    result.direction = distanceSquared > 0.0 ? toLight * rsqrt(distanceSquared) : 0.0;
    if (isDirectional) {
        result.attenuation = 1.0;
        return result;
    }

    result.fromLight = -toLight;
    result.shadowMap = light.shadowMap;
    // position.w is 1 / radius, or 0 if the light has no end.
    float relative = distanceSquared * light.position.w * light.position.w;
    result.attenuation = saturate(1.0 - relative * relative) / max(distanceSquared, 1e-10);
    if (result.type == LightType::Spot) {
        // Holds floor(1000 * inner cosine) + outer cosine.
        float innerCosine = floor(light.spot.w) * 0.001;
        float outerCosine = frac(light.spot.w);
        float cosine = dot(-result.direction, normalize(light.spot.xyz));
        result.attenuation *= saturate((cosine - outerCosine)
                / max(innerCosine - outerCosine, 0.0001));
    }
    return result;
}

#ifdef CLUSTERED_LIGHTS
// Written by LightClusters.java, which must match these numbers.
static const int3 CLUSTER_COUNT = int3(16, 9, 24);
static const int CLUSTER_LIGHTS_PER_ROW = 256;
static const int CLUSTER_INDICES_PER_ROW = 2048;

Sampler2D m_ClusterLights;
Sampler2D m_ClusterIndices;
/** From the space of the camera to column * w, row * w, distance and w. */
uniform float4x4 m_ClusterMatrix;
/**
 * The scale and offset of the slices, the number of lights in all clusters, 1 for
 * slices of the same depth.
 */
uniform float4 m_ClusterInfo;

public int readClusterIndex(int i) {
    return int(m_ClusterIndices.Load(int3(i % CLUSTER_INDICES_PER_ROW,
            i / CLUSTER_INDICES_PER_ROW, 0)).r + 0.5);
}

/**
 * Reads what LightClusters.java has written for a light or a shadow map.
 */
public float4 loadClusterLight(int index, int part) {
    return m_ClusterLights.Load(int3((index % CLUSTER_LIGHTS_PER_ROW) * 3 + part,
            index / CLUSTER_LIGHTS_PER_ROW, 0));
}

/** Reads one of the texels, which are three for each index. */
public float4 loadClusterTexel(int texel) {
    int columns = CLUSTER_LIGHTS_PER_ROW * 3;
    return m_ClusterLights.Load(int3(texel % columns, texel / columns, 0));
}
#endif

#ifdef CLUSTERED_LIGHTS
/**
 * Returns the number of the cluster of a point relative to the camera.
 */
public int getCluster(float3 viewPosition) {
    float4 position = mul(m_ClusterMatrix, float4(viewPosition, 1));
    float depth = m_ClusterInfo.w > 0.5 ? position.z : log2(max(position.z, 1e-6));
    float3 cell = float3(position.xy / max(position.w, 1e-6),
            depth * m_ClusterInfo.x + m_ClusterInfo.y);
    int3 cluster = int3(clamp(cell, 0.0, float3(CLUSTER_COUNT) - 0.5));
    return cluster.x + CLUSTER_COUNT.x * (cluster.y + CLUSTER_COUNT.y * cluster.z);
}

/**
 * Reads a light in world space.
 *
 * @param index a result of LightRange.getClusterIndex()
 */
public LightData readClusterLight(int index) {
    LightData light;
    light.colorAndType = loadClusterLight(index, 0);
    light.position = loadClusterLight(index, 1);
    light.spot = loadClusterLight(index, 2);
    // Hundreds of the type hold the number of the shadow map.
    light.shadowMap = int(floor(light.colorAndType.w * 0.01));
    light.colorAndType.w -= float(light.shadowMap) * 100.0;
    return light;
}
#endif

/**
 * The lights that can reach a point.
 */
public struct LightRange {
    /** The number of lights. */
    public int count;
#ifdef CLUSTERED_LIGHTS
    internal int batchCount;
    internal int first;
#endif

#ifdef CLUSTERED_LIGHTS
    /**
     * Returns where loadClusterLight() finds a light, or -1 if it is not a clustered light.
     *
     * @param index 0 to count - 1
     */
    public int getClusterIndex(int index) {
        int i = index - batchCount;
        // Lights that reach most clusters come first and are not listed.
        int globalCount = int(m_ClusterInfo.z);
        return i < 0 ? -1 : i < globalCount ? i : readClusterIndex(first + i - globalCount);
    }
#endif

    /**
     * Returns a light in the space that the light mode uses, see
     * {@link getLightData}.
     *
     * @param isView true if the light mode is SinglePass
     */
    internal LightData getData(int index, bool isView) {
#ifdef CLUSTERED_LIGHTS
        if (index >= batchCount) {
            int i = getClusterIndex(index);
            LightData light;
            light = readClusterLight(i);
            if (light.colorAndType.w == 5.0) {
                // Lights with a size need AreaLights.slang.
                light.colorAndType = float4(0.0, 0.0, 0.0, 1.0);
                light.shadowMap = 0;
            }
            if (isView) {
                light.position.xyz = mul(g_ViewMatrix, float4(light.position.xyz, 1)).xyz;
                light.spot.xyz = mul(g_ViewMatrix, float4(light.spot.xyz, 0)).xyz;
            }
            return light;
        }
#endif
        return getLightData(index);
    }

    /**
     * Returns a light relative to the camera, for materials with the light mode
     * SinglePass.
     *
     * @param index 0 to count - 1
     */
    public LightData getViewData(int index) {
        return getData(index, true);
    }

    /**
     * Computes how a light arrives at a point in the world, with physical
     * falloff, for materials with the light mode SinglePassAndImageBased.
     *
     * @param index 0 to count - 1
     */
    public LightSample sample(int index, float3 worldPosition) {
        return sampleLight(getData(index, false), worldPosition);
    }
}

/**
 * Finds the lights for a point relative to the camera.
 */
public LightRange findViewLights(float3 viewPosition) {
    LightRange result;
    result.count = getLightCount();
#ifdef CLUSTERED_LIGHTS
    result.batchCount = result.count;
    result.first = 0;
    if (g_IsFirstLightPass) {
        int index = getCluster(viewPosition);
        result.first = readClusterIndex(index * 2);
        result.count += readClusterIndex(index * 2 + 1) + int(m_ClusterInfo.z);
    }
#endif
    return result;
}

/**
 * Finds the lights for a point in the world.
 */
public LightRange findLights(float3 worldPosition) {
#ifdef CLUSTERED_LIGHTS
    return findViewLights(mul(g_ViewMatrix, float4(worldPosition, 1)).xyz);
#else
    return findViewLights(worldPosition);
#endif
}
