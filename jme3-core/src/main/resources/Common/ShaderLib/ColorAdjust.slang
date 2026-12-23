/**
 * Changes the hue, saturation and brightness of colors.
 */
module ColorAdjust;

public float3 rgbToHsv(float3 color) {
    float4 k = float4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
    float4 p = lerp(float4(color.bg, k.wz), float4(color.gb, k.xy), step(color.b, color.g));
    float4 q = lerp(float4(p.xyw, color.r), float4(color.r, p.yzx), step(p.x, color.r));
    float d = q.x - min(q.w, q.y);
    float e = 1.0e-10;
    return float3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
}

public float3 hsvToRgb(float3 color) {
    float4 k = float4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    float3 p = abs(frac(color.xxx + k.xyz) * 6.0 - k.www);
    return color.z * lerp(k.xxx, saturate(p - k.xxx), color.y);
}

/**
 * Adds to the hue, saturation and brightness of a color.
 */
public float3 offsetHsv(float3 color, float3 offset) {
    float3 hsv = rgbToHsv(color) + offset;
    return hsvToRgb(float3(frac(hsv.x), saturate(hsv.yz)));
}

/**
 * Moves a color towards gray.
 *
 * @param amount 0 keeps the color, 1 makes it gray
 */
public float3 desaturate(float3 color, float amount) {
    return lerp(color, dot(float3(0.2126, 0.7152, 0.0722), color).xxx, amount);
}
