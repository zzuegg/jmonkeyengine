/**
 * The physically based reflection model of the engine: a GGX specular lobe
 * over a Lambert diffuse lobe.
 *
 * Roughness is the value that artists set, and alpha is its square.
 */
module PBR;

public static const float PI = 3.14159265358979323846;

// Keeps the highlights of very smooth surfaces at a height that drivers can
// compute.
static const float MIN_ALPHA = 0.0064;

/**
 * The part of the light that is reflected at the surface, by Schlick.
 *
 * @param f0 the part from the front
 * @param f90 the part at grazing angles
 */
public float3 fresnel(float viewDotHalf, float3 f0, float3 f90 = 1.0) {
    return lerp(f0, f90, exp2((-5.55473 * viewDotHalf - 6.98316) * viewDotHalf));
}

/**
 * How many microfacets point to the half vector, by Trowbridge and Reitz.
 */
public float distributionGgx(float normalDotHalf, float alpha) {
    float alpha2 = alpha * alpha;
    float sum = normalDotHalf * normalDotHalf * (alpha2 - 1.0) + 1.0;
    return alpha2 / (PI * sum * sum);
}

/**
 * How many microfacets hide each other, divided by
 * 4 * normalDotLight * normalDotView.
 *
 * See http://graphicrants.blogspot.co.uk/2013/08/specular-brdf-reference.html
 */
public float visibilitySchlickGgx(float normalDotLight, float normalDotView, float alpha) {
    float k = alpha * 0.5;
    float view = normalDotView + sqrt((normalDotView - normalDotView * k) * normalDotView + k);
    float light = normalDotLight
            + sqrt((normalDotLight - normalDotLight * k) * normalDotLight + k);
    return 1.0 / max(view * light, 0.01);
}

/**
 * Like distributionGgx, for surfaces that are rougher along their tangent than
 * along their bitangent, by Burley.
 *
 * @param half the half vector in the space of the tangents
 * @param alpha the values along the tangent and the bitangent
 */
public float distributionGgxAnisotropic(float3 half, float2 alpha) {
    float product = alpha.x * alpha.y;
    float3 v = float3(alpha.y * half.x, alpha.x * half.y, product * half.z);
    float w = product / dot(v, v);
    return product * w * w / PI;
}

/**
 * Like visibilitySchlickGgx, for surfaces with a direction, by Heitz.
 */
public float visibilityGgxAnisotropic(float3 light, float3 view, float2 alpha) {
    float viewPart = light.z * length(float3(alpha * view.xy, view.z));
    float lightPart = view.z * length(float3(alpha * light.xy, light.z));
    return 0.5 / max(viewPart + lightPart, 1e-4);
}

/**
 * The light that a surface reflects from one light source.
 */
public struct Reflection {
    /** To be multiplied by the diffuse color. */
    public float3 diffuse;
    public float3 specular;
}

/**
 * Computes the reflection of a light with a color of 1.
 *
 * @param normalDotView must be more than 0
 */
public Reflection reflectLight(float3 normal, float3 lightDirection, float3 viewDirection,
        float normalDotView, float3 f0, float alpha, float3 f90 = 1.0) {
    alpha = max(alpha, MIN_ALPHA);
    float3 halfVector = normalize(lightDirection + viewDirection);
    float normalDotLight = max(dot(normal, lightDirection), 0.0);
    float normalDotHalf = max(dot(normal, halfVector), 0.0);
    float viewDotHalf = max(dot(viewDirection, halfVector), 0.0);

    float3 reflected = fresnel(viewDotHalf, f0, f90);
    Reflection result;
    result.diffuse = normalDotLight / PI * (1.0 - reflected);
    result.specular = distributionGgx(normalDotHalf, alpha)
            * visibilitySchlickGgx(normalDotLight, normalDotView, alpha) * normalDotLight
            * reflected;
    return result;
}

/**
 * Like reflectLight, for surfaces with a direction such as brushed metal.
 *
 * @param tangent the direction in which the highlight is longer
 * @param alpha the values along the tangent and the bitangent
 */
public Reflection reflectLightAnisotropic(float3 tangent, float3 bitangent, float3 normal,
        float3 lightDirection, float3 viewDirection, float normalDotView, float3 f0,
        float2 alpha, float3 f90 = 1.0) {
    alpha = max(alpha, MIN_ALPHA);
    float3 halfVector = normalize(lightDirection + viewDirection);
    float3x3 toTangent = float3x3(tangent, bitangent, normal);
    float3 half = mul(toTangent, halfVector);
    float3 light = mul(toTangent, lightDirection);
    float3 view = float3(mul(toTangent, viewDirection).xy, normalDotView);
    light.z = max(light.z, 0.0);

    float3 reflected = fresnel(max(dot(viewDirection, halfVector), 0.0), f0, f90);
    Reflection result;
    result.diffuse = light.z / PI * (1.0 - reflected);
    result.specular = distributionGgxAnisotropic(half, alpha)
            * visibilityGgxAnisotropic(light, view, alpha) * light.z * reflected;
    return result;
}

/**
 * Makes surfaces rougher where their normals change quickly on the screen, so
 * that their highlights do not flicker.
 *
 * See http://www.jp.square-enix.com/tech/library/pdf/ImprovedGeometricSpecularAA(slides).pdf
 *
 * @param dx the change of the normal to the next pixel on the right
 * @param dy the change of the normal to the next pixel above
 * @param strength 0 to 1
 * @param threshold the largest change of alpha squared
 * @return the new alpha
 */
public float antiAliasSpecular(float3 dx, float3 dy, float alpha, float strength,
        float threshold) {
    float variance = strength * strength * (dot(dx, dx) + dot(dy, dy));
    return sqrt(alpha * alpha + min(threshold, variance));
}

/**
 * Approximates how much light a surface reflects from all directions.
 */
public float3 environmentBrdf(float3 specularColor, float roughness, float normalDotView,
        float3 f90 = 1.0) {
    float4 r = roughness * float4(-1, -0.0275, -0.572, 0.022) + float4(1, 0.0425, 1.04, -0.04);
    float a = min(r.x * r.x, exp2(-9.28 * normalDotView)) * r.x + r.y;
    float2 scaleAndBias = float2(-1.04, 1.04) * a + r.zw;
    return specularColor * scaleAndBias.x + f90 * scaleAndBias.y;
}

/**
 * Computes the occlusion of specular light from that of diffuse light.
 */
public float specularOcclusion(float occlusion, float roughness, float normalDotView) {
    float exponent = exp2(-16.0 * roughness - 1.0);
    return saturate(pow(normalDotView + occlusion, exponent) - 1.0 + occlusion);
}

/**
 * Finds the direction that rough surfaces reflect most of the light from.
 *
 * See https://seblagarde.files.wordpress.com/2015/07/course_notes_moving_frostbite_to_pbr_v32.pdf
 */
public float3 dominantReflection(float3 normal, float3 reflected, float alpha) {
    float smoothness = 1.0 - alpha;
    return lerp(normal, reflected, smoothness * (sqrt(smoothness) + alpha));
}
