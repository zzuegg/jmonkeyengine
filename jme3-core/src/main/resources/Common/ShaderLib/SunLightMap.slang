/**
 * The light of the sun that gets through the clouds. Materials need the parameters
 * SunLightMap and SunLightMapData, and the define SUN_LIGHT_MAP, see SunLightMap.glsllib.
 * That is the same in GLSL. Change both together.
 */
module SunLightMap;

Sampler2D m_SunLightMap;
/*
 * 0 and 1: from positions relative to the camera to texture coordinates: scale, offset
 * 2: scale and offset from the height above the camera to the height in the clouds, which
 *    is 0 at the base and 1 at the top; texels of the map per distance that a pixel covers
 */
uniform float4 m_SunLightMapData[3];

/**
 * Returns the share of the light that gets to a point, from 0 to 1.
 *
 * @param fromCamera the position relative to the camera, with the axes of the world
 * @param facing how much the surface looks to the camera, from 0 to 1. The map gets coarser
 *     for surfaces seen at a low angle, so that they do not flicker.
 */
public float getLightThroughClouds(float3 fromCamera, float facing) {
    float height = fromCamera.y * m_SunLightMapData[2].x + m_SunLightMapData[2].y;
    if (height >= 1.0) {
        return 1.0;
    }
    float2 coord = float2(dot(m_SunLightMapData[0].xyz, fromCamera), dot(m_SunLightMapData[1].xyz, fromCamera))
            + float2(m_SunLightMapData[0].w, m_SunLightMapData[1].w);
    float lod = log2(max(length(fromCamera) * m_SunLightMapData[2].z * pow(max(facing, 0.03), -0.75), 1.0));
    float light = m_SunLightMap.SampleLevel(clamp(coord, 0.0, 1.0), lod).r;
    // Beyond the map, the average continues.
    float2 fromCenter = abs(coord * 2.0 - 1.0);
    float outside = smoothstep(0.8, 0.98, max(fromCenter.x, fromCenter.y));
    if (outside > 0.0) {
        light = lerp(light, m_SunLightMap.SampleLevel(float2(0.5, 0.5), 20.0).r, outside);
    }
    return lerp(light, 1.0, smoothstep(0.0, 1.0, height));
}

/**
 * Returns the share of the light that gets to a point in the air, from 0 to 1.
 *
 * @param fromCamera the position relative to the camera, with the axes of the world
 */
public float getLightThroughClouds(float3 fromCamera) {
    return getLightThroughClouds(fromCamera, 1.0);
}
