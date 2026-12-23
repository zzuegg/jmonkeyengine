/**
 * Reads the shadow maps that the shadow renderers and filters give to a
 * material.
 *
 * Defines:
 *   PSSM              shadows of a directional light, with up to 4 splits
 *   POINTLIGHT        shadows of a point light, with 6 maps
 *   (neither)         shadows of a spotlight
 *   HARDWARE_SHADOWS  the shadow maps compare the depth themselves
 *   FILTER_MODE       the number of the EdgeFilteringMode
 *   PCFEDGE           the distance between the samples, in texels
 *   SHADOWMAP_SIZE    the width of a shadow map, in texels
 *   FADE              the shadows fade out in the distance
 */
module Shadows;

#ifdef HARDWARE_SHADOWS
typealias ShadowMap = Sampler2DShadow;
#else
typealias ShadowMap = Sampler2D;
#endif

ShadowMap m_ShadowMap0;
ShadowMap m_ShadowMap1;
ShadowMap m_ShadowMap2;
ShadowMap m_ShadowMap3;
ShadowMap m_ShadowMap4;
ShadowMap m_ShadowMap5;

uniform float4x4 m_LightViewProjectionMatrix0;
uniform float4x4 m_LightViewProjectionMatrix1;
uniform float4x4 m_LightViewProjectionMatrix2;
uniform float4x4 m_LightViewProjectionMatrix3;
uniform float4x4 m_LightViewProjectionMatrix4;
uniform float4x4 m_LightViewProjectionMatrix5;
uniform float3 m_LightPos;
uniform float3 m_LightDir;
uniform float4 m_Splits;
uniform float2 m_FadeInfo;
uniform float m_ShadowIntensity;

static const float TEXEL_SIZE = 1.0 / SHADOWMAP_SIZE;

/**
 * Returns 1 if a place is lit, and 0 if something is in front of it.
 *
 * @param coord the place in the shadow map, and its depth
 */
float compareDepth(ShadowMap map, float3 coord) {
#ifdef HARDWARE_SHADOWS
    return map.SampleCmpLevelZero(coord.xy, coord.z);
#else
    return step(coord.z, map.SampleLevel(coord.xy, 0).r);
#endif
}

float compareDepth(ShadowMap map, float3 coord, float2 offset) {
    return compareDepth(map, float3(coord.xy + offset, coord.z));
}

/**
 * Blends the results of the 4 nearest texels.
 */
float filterBilinear(ShadowMap map, float3 coord) {
#ifdef HARDWARE_SHADOWS
    return compareDepth(map, coord);
#else
    float2 position = coord.xy * SHADOWMAP_SIZE - 0.5;
    float2 weight = frac(position);
    float2 texel = (floor(position) + 0.5) * TEXEL_SIZE;
    float3 first = float3(texel, coord.z);
    float2 bottom = float2(compareDepth(map, first),
            compareDepth(map, first, float2(TEXEL_SIZE, 0)));
    float2 top = float2(compareDepth(map, first, float2(0, TEXEL_SIZE)),
            compareDepth(map, first, float2(TEXEL_SIZE, TEXEL_SIZE)));
    float2 row = lerp(bottom, top, weight.y);
    return lerp(row.x, row.y, weight.x);
#endif
}

/**
 * Takes 4 samples, at places that alternate between neighboring pixels.
 */
float filterDither(ShadowMap map, float3 coord, float texel, float2 pixel) {
    float2 shift = floor(pixel) % 2.0;
    float sum = compareDepth(map, coord, (float2(-1.5, 1.5) + shift) * texel)
            + compareDepth(map, coord, (float2(0.5, 1.5) + shift) * texel)
            + compareDepth(map, coord, (float2(-1.5, -0.5) + shift) * texel)
            + compareDepth(map, coord, (float2(0.5, -0.5) + shift) * texel);
    return sum / 4;
}

/**
 * Takes a square grid of samples.
 */
float filterGrid<let width : int>(ShadowMap map, float3 coord, float texel) {
    float sum = 0;
    for (int y = 0; y < width; y++) {
        for (int x = 0; x < width; x++) {
            float2 offset = float2(x, y) - (width - 1) / 2.0;
            sum += compareDepth(map, coord, offset * PCFEDGE * texel);
        }
    }
    return sum / (width * width);
}

static const float2 POISSON_DISK[12] = {
    float2(-0.1711046, -0.425016),
    float2(-0.7829809, 0.2162201),
    float2(-0.2380269, -0.8835521),
    float2(0.4198045, 0.1687819),
    float2(-0.684418, -0.3186957),
    float2(0.6026866, -0.2587841),
    float2(-0.2412762, 0.3913516),
    float2(0.4720655, -0.7664126),
    float2(0.9571564, 0.2680693),
    float2(-0.5238616, 0.802707),
    float2(0.5653144, 0.60262),
    float2(0.0123658, 0.8627419)
};

/**
 * Takes 12 samples that are spread evenly in a circle.
 */
float filterPoisson(ShadowMap map, float3 coord, float texel) {
    float sum = 0;
    [ForceUnroll]
    for (int i = 0; i < 12; i++) {
        sum += compareDepth(map, coord, POISSON_DISK[i] * 4 * PCFEDGE * texel);
    }
    return sum / 12;
}

/**
 * Reads a shadow map with the filter that the application has chosen. Places
 * outside the map are lit.
 *
 * @param filterScale makes the filter smaller for the splits that cover more
 */
float readShadowMap(ShadowMap map, float3 coord, float filterScale, float2 pixel) {
    if (any(coord.xy <= 0) || any(coord.xy >= 1)) {
        return 1;
    }
    float texel = TEXEL_SIZE * filterScale;
#if FILTER_MODE == 1
    return filterBilinear(map, coord);
#elif FILTER_MODE == 2
    return filterDither(map, coord, texel, pixel);
#elif FILTER_MODE == 3
    return filterGrid<4>(map, coord, texel);
#elif FILTER_MODE == 4
    return filterPoisson(map, coord, texel);
#elif FILTER_MODE == 5
    return filterGrid<8>(map, coord, texel);
#else
    return compareDepth(map, coord);
#endif
}

/**
 * Finds a place in a shadow map, with its depth. All are from 0 to 1.
 */
float3 project(float4x4 lightViewProjection, float3 worldPosition) {
    float4 position = mul(lightViewProjection, float4(worldPosition, 1));
    return position.xyz / position.w * 0.5 + 0.5;
}

float readPointShadow(float3 worldPosition, float2 pixel) {
    float3 direction = worldPosition - m_LightPos;
    float3 size = abs(direction);
    float largest = max(size.x, max(size.y, size.z));
    if (largest == size.y) {
        if (direction.y < 0) {
            return readShadowMap(m_ShadowMap0,
                    project(m_LightViewProjectionMatrix0, worldPosition), 1, pixel);
        }
        return readShadowMap(m_ShadowMap1,
                project(m_LightViewProjectionMatrix1, worldPosition), 1, pixel);
    }
    if (largest == size.z) {
        if (direction.z < 0) {
            return readShadowMap(m_ShadowMap2,
                    project(m_LightViewProjectionMatrix2, worldPosition), 1, pixel);
        }
        return readShadowMap(m_ShadowMap3,
                project(m_LightViewProjectionMatrix3, worldPosition), 1, pixel);
    }
    if (direction.x < 0) {
        return readShadowMap(m_ShadowMap4,
                project(m_LightViewProjectionMatrix4, worldPosition), 1, pixel);
    }
    return readShadowMap(m_ShadowMap5,
            project(m_LightViewProjectionMatrix5, worldPosition), 1, pixel);
}

float readDirectionalShadow(float3 worldPosition, float depth, float2 pixel) {
    if (depth < m_Splits.x) {
        return readShadowMap(m_ShadowMap0,
                project(m_LightViewProjectionMatrix0, worldPosition), 1, pixel);
    }
    if (depth < m_Splits.y) {
        return readShadowMap(m_ShadowMap1,
                project(m_LightViewProjectionMatrix1, worldPosition), 0.5, pixel);
    }
    if (depth < m_Splits.z) {
        return readShadowMap(m_ShadowMap2,
                project(m_LightViewProjectionMatrix2, worldPosition), 0.25, pixel);
    }
    if (depth < m_Splits.w) {
        return readShadowMap(m_ShadowMap3,
                project(m_LightViewProjectionMatrix3, worldPosition), 0.125, pixel);
    }
    return 1;
}

float readSpotShadow(float3 worldPosition, float2 pixel) {
    float3 coord = project(m_LightViewProjectionMatrix0, worldPosition);
    float shadow = readShadowMap(m_ShadowMap0, coord, 1, pixel);
    // Fades out at the edge of the circle that the light can reach.
    float radius = length(coord.xy * 2 - 1);
    return lerp(shadow, 1, saturate((radius - 0.9) / 0.1));
}

/**
 * Returns the direction in which the light shines at a place in the world. Its
 * length has no meaning.
 */
public float3 getShadowLightDirection(float3 worldPosition) {
#ifdef PSSM
    return m_LightDir;
#else
    return worldPosition - m_LightPos;
#endif
}

/**
 * Returns how much light reaches a place in the world: 1 without shadow, and 1
 * minus the shadow intensity in full shadow.
 *
 * @param depth the z coordinate of the place in clip space
 * @param pixel the pixel that is drawn, from SV_Position
 */
public float getShadow(float3 worldPosition, float depth, float2 pixel) {
    float shadow;
#if defined(POINTLIGHT)
    shadow = readPointShadow(worldPosition, pixel);
#elif defined(PSSM)
    shadow = readDirectionalShadow(worldPosition, depth, pixel);
#else
    if (dot(m_LightDir, worldPosition - m_LightPos) < 0) {
        return 1; // behind the light
    }
    shadow = readSpotShadow(worldPosition, pixel);
#endif
#ifdef FADE
    shadow = max(0, lerp(shadow, 1, max(0, (depth - m_FadeInfo.x) * m_FadeInfo.y)));
#endif
    return lerp(1, shadow, m_ShadowIntensity);
}
