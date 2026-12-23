/**
 * Lets transparent materials see the opaque scene behind them, like
 * OpaqueScene.glsllib. The material definition needs these parameters, and
 * this define:
 *
 *     Boolean UseOpaqueColorMap
 *     Texture2D OpaqueColorMap
 *     Texture2D OpaqueDepthMap
 *     Vector3 OpaqueSceneInfo
 *
 *     USE_OPAQUE_COLOR_MAP : UseOpaqueColorMap
 *
 * A frame graph sets the last three while it draws the transparent bucket.
 */
module OpaqueScene;

#ifdef USE_OPAQUE_COLOR_MAP
Sampler2D m_OpaqueColorMap;
Sampler2D m_OpaqueDepthMap;
// The part of the textures that the screen fills, and the number of mip maps.
uniform float3 m_OpaqueSceneInfo;
#endif

/**
 * Tests whether the scene can be read. The other functions need that.
 */
public bool isOpaqueSceneAvailable() {
#ifdef USE_OPAQUE_COLOR_MAP
    return m_OpaqueSceneInfo.z > 0.0;
#else
    return false;
#endif
}

/**
 * Returns the distance from the camera along the view direction, in world
 * units.
 *
 * @param screenCoord 0 to 1 over the screen
 */
public float getOpaqueSceneDistance(float2 screenCoord) {
#ifdef USE_OPAQUE_COLOR_MAP
    return m_OpaqueDepthMap.SampleLevel(screenCoord * m_OpaqueSceneInfo.xy, 0.0).r;
#else
    return 0.0;
#endif
}

#ifdef USE_OPAQUE_COLOR_MAP
/**
 * Smooths between the pixels of a mip map, which would show as squares. Takes
 * the weights of a cubic B-spline, joined to four bilinear samples.
 */
float3 sampleSmooth(float2 uv, float level) {
    float width;
    float height;
    float levelCount;
    m_OpaqueColorMap.GetDimensions(uint(level), width, height, levelCount);
    float2 size = float2(width, height);
    float2 pixel = uv * size - 0.5;
    float2 f = frac(pixel);
    pixel = floor(pixel) + 0.5;

    float2 f2 = f * f;
    float2 f3 = f2 * f;
    float2 w0 = (1.0 - 3.0 * f + 3.0 * f2 - f3) / 6.0;
    float2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;
    float2 w3 = f3 / 6.0;
    float2 low = w0 + w1;
    float2 lowUv = (pixel - 1.0 + w1 / low) / size;
    float2 highUv = (pixel + 1.0 + w3 / (1.0 - low)) / size;
    float3 top = lerp(m_OpaqueColorMap.SampleLevel(highUv, level).rgb,
            m_OpaqueColorMap.SampleLevel(float2(lowUv.x, highUv.y), level).rgb, low.x);
    float3 bottom = lerp(m_OpaqueColorMap.SampleLevel(float2(highUv.x, lowUv.y), level).rgb,
            m_OpaqueColorMap.SampleLevel(lowUv, level).rgb, low.x);
    return lerp(top, bottom, low.y);
}
#endif

/**
 * Returns the color of the scene.
 *
 * @param level 0 for a sharp picture, each further one doubles the width of
 *     the blur
 */
public float3 getOpaqueSceneColor(float2 screenCoord, float level) {
#ifdef USE_OPAQUE_COLOR_MAP
    level = clamp(level, 0.0, m_OpaqueSceneInfo.z - 1.0);
    float2 uv = screenCoord * m_OpaqueSceneInfo.xy;
    float lower = floor(level);
    float3 color = lower < 1.0 ? m_OpaqueColorMap.SampleLevel(uv, 0.0).rgb
            : sampleSmooth(uv, lower);
    float part = level - lower;
    return part > 0.0 ? lerp(color, sampleSmooth(uv, lower + 1.0), part) : color;
#else
    return 0.0;
#endif
}

/**
 * Returns the blur of a rough surface.
 *
 * @param roughness the perceptual roughness, 0 to 1
 */
public float getOpaqueSceneBlur(float roughness, float ior) {
#ifdef USE_OPAQUE_COLOR_MAP
    // Glass blurs less than a mirror, and not at all if it does not bend light.
    return roughness * saturate(ior * 2.0 - 2.0) * (m_OpaqueSceneInfo.z - 1.0);
#else
    return 0.0;
#endif
}

/**
 * Returns the color at a refracted place. If something in front of the surface
 * is there, takes the unrefracted place, because the surface can't show it.
 */
public float3 getRefractedColor(float2 screenCoord, float2 refractedCoord, float surfaceDistance,
        float level) {
    refractedCoord = saturate(refractedCoord);
    bool isCovered = getOpaqueSceneDistance(refractedCoord) < surfaceDistance;
    return getOpaqueSceneColor(isCovered ? screenCoord : refractedCoord, level);
}
