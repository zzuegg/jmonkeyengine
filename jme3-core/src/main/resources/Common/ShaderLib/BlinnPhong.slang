/**
 * The Blinn-Phong lighting of Lighting.j3md, and the falloff of its lights.
 * All positions and directions must be in the same space.
 */
module BlinnPhong;

/**
 * Finds how a light reaches a point.
 *
 * @param type 0 for a directional light, 1 for a point light, 2 for a spotlight
 * @param light the position of the light and 1 / radius, or the direction of a
 *     directional light
 * @return the direction to the light with a length of 1, and in w the part of
 *     the light that arrives
 */
public float4 getLightDirection(float type, float4 light, float3 point) {
    bool isDirectional = type < 0.5;
    float3 toLight = isDirectional ? -light.xyz : light.xyz - point;
    float distance = length(toLight);
    if (distance <= 0) {
        return 0;
    }
    float amount = 1;
    if (!isDirectional) {
#ifdef SRGB
        amount = saturate((1 - light.w * distance) / (1 + light.w * distance * distance));
#else
        amount = saturate(1 - light.w * distance);
#endif
    }
    return float4(toLight / distance, amount);
}

/**
 * Returns the part of a spotlight that arrives at an angle from its center.
 *
 * @param spot the direction of the spotlight, and in w its packed angles, or 0
 *     for other lights
 * @param toLight a vector to the light, of any length
 */
public float getSpotFalloff(float4 spot, float3 toLight) {
    if (spot.w == 0) {
        return 1;
    }
    // Holds floor(1000 * inner cosine) + outer cosine.
    float innerCosine = floor(spot.w) * 0.001;
    float outerCosine = frac(spot.w);
    float cosine = dot(-normalize(toLight), normalize(spot.xyz));
    float amount = saturate((cosine - outerCosine) / max(innerCosine - outerCosine, 0.0001));
#ifdef SRGB
    amount *= amount;
    amount *= amount;
#endif
    return amount;
}

/**
 * Computes how strongly a surface shines in a light.
 *
 * @param shininess the exponent of the highlight, which is off up to 1
 * @return the diffuse part in x, and the specular part in y
 */
public float2 getBlinnPhong(float3 normal, float3 viewDirection, float3 lightDirection,
        float shininess) {
    float diffuse = saturate(dot(normal, lightDirection));
    float specular = 0;
    if (shininess > 1) {
        float3 halfway = normalize(viewDirection + lightDirection);
        specular = pow(saturate(dot(halfway, normal)), shininess) * diffuse;
    }
    return float2(diffuse, specular);
}
