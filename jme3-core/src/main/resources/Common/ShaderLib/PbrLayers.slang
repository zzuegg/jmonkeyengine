/**
 * Effects of thin layers on or in a surface: the fibers of cloth, and films in
 * which light interferes with itself.
 */
module PbrLayers;

import Common.ShaderLib.PBR;

/**
 * The part of the light that fibers standing up from a surface reflect, to be
 * multiplied by their color. By Estevez and Kulla, with the visibility of
 * Ashikhmin.
 */
public float reflectLightSheen(float3 normal, float3 lightDirection, float3 viewDirection,
        float normalDotView, float roughness) {
    float normalDotLight = max(dot(normal, lightDirection), 0.0);
    float normalDotHalf = saturate(dot(normal, normalize(lightDirection + viewDirection)));
    float inverseAlpha = 1.0 / (roughness * roughness);
    float sine2 = max(1.0 - normalDotHalf * normalDotHalf, 1e-6);
    float distribution = (2.0 + inverseAlpha) * pow(sine2, inverseAlpha * 0.5) / (2.0 * PI);
    float visibility = 1.0
            / (4.0 * max(normalDotLight + normalDotView - normalDotLight * normalDotView, 1e-3));
    return distribution * visibility * normalDotLight;
}

/**
 * Approximates how much light the fibers reflect from all directions.
 *
 * It was fitted to the integral of reflectLightSheen for a roughness of 0.1 to
 * 1, with a root mean square error of 0.017.
 */
public float sheenAlbedo(float cosine, float roughness) {
    float3 basis = float3(1.0, roughness, 1.0 / roughness);
    float exponent = dot(basis, float3(-0.41, -0.359, 0.223))
            + dot(basis, float3(1.889, -1.882, -1.786)) * cosine
            + dot(basis, float3(-3.091, 2.868, 0.715)) * cosine * cosine;
    return exp(min(exponent, 0.0));
}

// Converts CIE XYZ to linear sRGB.
static const float3x3 XYZ_TO_RGB = float3x3(
        3.2404542, -1.5371385, -0.4985314,
        -0.9692660, 1.8760108, 0.0415560,
        0.0556434, -0.2040259, 1.0572252);

/**
 * How the eye sees light whose waves are shifted against each other.
 *
 * @param pathDifference in nanometers
 */
float3 evaluateInterference(float pathDifference, float3 shift) {
    float phase = 2.0 * PI * pathDifference * 1e-9;
    float3 height = float3(5.4856e-13, 4.4201e-13, 5.2481e-13);
    float3 position = float3(1.6810e+06, 1.7953e+06, 2.2084e+06);
    float3 variance = float3(4.3278e+09, 9.3046e+09, 6.6121e+09);
    float3 xyz = height * sqrt(2.0 * PI * variance) * cos(position * phase + shift)
            * exp(-phase * phase * variance);
    xyz.x += 9.7470e-14 * sqrt(2.0 * PI * 4.5282e+09) * cos(2.2399e+06 * phase + shift.x)
            * exp(-4.5282e+09 * phase * phase);
    return mul(XYZ_TO_RGB, xyz / 1.0685e-7);
}

float3 squared(float3 value) {
    return value * value;
}

/**
 * Computes how much light a surface below a thin film reflects.
 *
 * See Belcour and Barla, A Practical Extension to Microfacet Theory for the
 * Modeling of Varying Iridescence, https://belcour.github.io/blog/research/publication/2017/05/01/brdf-thin-film.html
 *
 * @param filmIor the index of refraction of the film
 * @param thickness of the film in nanometers
 * @param cosine of the angle between the view and the normal
 * @param f0 what the surface below reflects from the front in air
 */
public float3 fresnelIridescent(float filmIor, float thickness, float cosine, float3 f0) {
    // A film without thickness has no effect.
    filmIor = lerp(1.0, filmIor, smoothstep(0.0, 30.0, thickness));
    float sine2 = (1.0 - cosine * cosine) / (filmIor * filmIor);
    float filmCosine2 = 1.0 - sine2;
    if (filmCosine2 < 0.0) {
        return 1.0;
    }
    float filmCosine = sqrt(filmCosine2);

    // From air to the film.
    float filmF0 = squared((filmIor - 1.0) / (filmIor + 1.0)).x;
    float reflected1 = fresnel(cosine, filmF0).x;
    float passed = 1.0 - reflected1;
    float shift1 = filmIor < 1.0 ? PI : 0.0;

    // From the film to the surface below.
    float3 rootF0 = sqrt(clamp(f0, 0.0, 0.9999));
    float3 baseIor = (1.0 + rootF0) / (1.0 - rootF0);
    float3 reflected2 = fresnel(filmCosine, squared((baseIor - filmIor) / (baseIor + filmIor)));
    float3 shift2 = select(baseIor < filmIor, float3(PI), float3(0.0));

    float pathDifference = 2.0 * filmIor * thickness * filmCosine;
    float3 shift = PI - shift1 + shift2;
    float3 both = clamp(reflected1 * reflected2, 1e-5, 0.9999);
    float3 single = passed * passed * reflected2 / (1.0 - both);
    float3 result = reflected1 + single;
    float3 factor = single - passed;
    [ForceUnroll]
    for (int m = 1; m <= 2; m++) {
        factor *= sqrt(both);
        result += factor * 2.0 * evaluateInterference(m * pathDifference, m * shift);
    }
    return max(result, 0.0);
}

/**
 * Finds what a surface reflects from the front, if it reflects this much at an
 * angle.
 */
public float3 fresnelToF0(float3 reflected, float cosine) {
    float weight = min(exp2((-5.55473 * cosine - 6.98316) * cosine), 0.9999);
    return saturate((reflected - weight) / (1.0 - weight));
}
