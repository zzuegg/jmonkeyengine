/**
 * Puts fog in front of transparent objects. The fog and the light in it are in
 * a grid in front of the camera, see FogGrid.java. The material definition
 * needs these parameters, and this define:
 *
 *     Texture2D FogGrid
 *     Vector4Array FogGridData
 *
 *     FOG_GRID : FogGrid
 *
 * FogGrid.glsllib describes the parameters. Keep it the same.
 */
module FogGrid;

#ifdef FOG_GRID
Sampler2D m_FogGrid;
uniform float4 m_FogGridData[5];

/**
 * Returns the position in the grid along the view direction, from 0 to 1.
 */
float getFogSlice(float distance) {
    float4 mapping = m_FogGridData[1];
    if (mapping.w > 0.5) {
        return (distance - mapping.y) * mapping.x;
    }
    return log(max(distance, 0.0) * mapping.x + 1.0) * mapping.y;
}

/**
 * The opposite of getFogSlice.
 */
float getFogDistance(float slice) {
    float4 mapping = m_FogGridData[1];
    if (mapping.w > 0.5) {
        return slice / mapping.x + mapping.y;
    }
    return (exp(slice / mapping.y) - 1.0) / mapping.x;
}

/**
 * Reads one slice, with linear filtering.
 */
float4 readFog(float2 cell, float slice) {
    float4 grid = m_FogGridData[0];
    cell = clamp(cell, 0.5, grid.xy - 0.5);
    float row = floor((slice + 0.5) / grid.w);
    float2 tile = float2(slice - row * grid.w, row) * grid.xy;
    float2 size = grid.xy * float2(grid.w, ceil(grid.z / grid.w - 0.01));
    return m_FogGrid.SampleLevel((tile + cell) / size, 0.0);
}

/**
 * Reads one slice with a wider filter, which hides the cells.
 */
float4 readFogSmooth(float2 cell, float slice) {
    // Four reads between the texels have the weights of a cubic B-spline.
    float2 center = floor(cell - 0.5) + 0.5;
    float2 f = cell - center;
    float2 g = 1.0 - f;
    float2 w0 = g * g * g / 6.0;
    float2 w3 = f * f * f / 6.0;
    float2 w1 = 2.0 / 3.0 - 0.5 * f * f * (2.0 - f);
    float2 w2 = 1.0 - w0 - w1 - w3;
    float2 low = w0 + w1;
    float2 high = w2 + w3;
    float2 a = center - 1.0 + w1 / low;
    float2 b = center + 1.0 + w3 / high;
    return low.y * (low.x * readFog(a, slice) + high.x * readFog(float2(b.x, a.y), slice))
            + high.y * (low.x * readFog(float2(a.x, b.y), slice) + high.x * readFog(b, slice));
}

/**
 * Returns the light that the fog in front of a point sends to the camera in
 * rgb, and how much of the light of the point gets through in a.
 */
float4 getFog(float2 uv, float distance, bool smoothCells) {
    float count = m_FogGridData[0].z;
    float slice = min(floor(saturate(getFogSlice(distance)) * count), count - 1.0);
    float start = getFogDistance(slice / count);
    float end = getFogDistance((slice + 1.0) / count);
    float part = saturate((distance - start) / (end - start));
    float2 cell = uv * m_FogGridData[0].xy;
    float4 before = float4(0.0, 0.0, 0.0, 1.0);
    if (slice > 0.5) {
        before = smoothCells ? readFogSmooth(cell, slice - 1.0) : readFog(cell, slice - 1.0);
    }
    float4 behind = smoothCells ? readFogSmooth(cell, slice) : readFog(cell, slice);
    // Exact if the fog and its light are the same in the whole slice
    float through = clamp(behind.a / max(before.a, 1e-6), 1e-6, 1.0);
    float partThrough = pow(through, part);
    float amount = through > 0.999 ? part : (1.0 - partThrough) / (1.0 - through);
    return float4(lerp(before.rgb, behind.rgb, amount), before.a * partThrough);
}
#endif

/**
 * Puts the fog in front of an object on its color, in the way that its blend
 * mode needs.
 *
 * @param pixel SV_Position.xyz
 * @param addLight false in further light passes, because the first one adds the
 *     light of the fog
 * @param smoothCells true to hide the cells better, for four times the texture
 *     reads
 */
public float4 applyFogGrid(float4 color, float3 pixel, bool addLight, bool smoothCells) {
#ifdef FOG_GRID
    float2 uv = (pixel.xy - m_FogGridData[2].xy) * m_FogGridData[2].zw;
    float4 toDistance = m_FogGridData[3];
    float distance = (toDistance.x + toDistance.y * pixel.z) / (toDistance.z + toDistance.w * pixel.z);
    float4 fog = getFog(uv, distance, smoothCells);
    float4 blending = m_FogGridData[4];
    color.rgb *= fog.a;
    if (addLight) {
        // The object must only change the light from behind it, but blending
        // changes the light of the fog in front too. How much depends on what
        // is behind: a brightness of 1 for objects that multiply, and 0 for
        // those that darken by their color.
        if (blending.z > 0.0) {
            color.rgb = (color.rgb + blending.z * fog.rgb) / max(fog.rgb + fog.a, 1e-6);
        } else if (blending.w > 0.0) {
            color.rgb /= max(1.0 - fog.rgb, max(fog.a, 1e-6));
        } else {
            color.rgb += fog.rgb * (blending.x + blending.y * color.a);
        }
    }
#endif
    return color;
}
