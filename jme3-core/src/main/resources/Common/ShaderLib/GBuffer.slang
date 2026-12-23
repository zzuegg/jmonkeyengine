/**
 * Writes the G-buffer. The layout is described in GBuffer.glsllib, which has to
 * stay in sync with this.
 */
module GBuffer;

public static const float GBUFFER_MODEL_STANDARD = 1;
/** The light model of the Lighting material, see GBuffer.glsllib. */
public static const float GBUFFER_MODEL_PHONG = 2;

public struct GBufferSurface {
    public float3 baseColor;
    public float occlusion;
    /** In world space, with a length of 1. */
    public float3 normal;
    public float metallic;
    /** Perceptual, its square is the width of the highlight. */
    public float roughness;
    /** What is reflected from the front where not metallic (F0). */
    public float reflectance;
    public float shadingModel;
    /** One bit for each of 4 layers of decals that do not reach this surface. */
    public float excludedDecalLayers;
    /** Light that is added as it is, including baked light. */
    public float3 emission;

    public __init(float3 normal) {
        this.normal = normal;
        baseColor = 1;
        occlusion = 1;
        metallic = 0;
        roughness = 1;
        reflectance = 0.04;
        shadingModel = GBUFFER_MODEL_STANDARD;
        excludedDecalLayers = 0;
        emission = 0;
    }

    /**
     * Sets the color from a diffuse and a specular color. Exact for gray specular
     * colors and for surfaces without diffuse color. For others, the sum of both
     * stays right.
     */
    [mutating]
    public void setDiffuseAndSpecular(float3 diffuse, float3 specular) {
        diffuse = saturate(diffuse);
        specular = saturate(specular);
        reflectance = min(min(specular.r, specular.g), specular.b);
        float d = max(max(diffuse.r, diffuse.g), diffuse.b);
        float c = max(max(specular.r, specular.g), specular.b) - reflectance;
        float b = d + c - reflectance;
        float root = sqrt(b * b + 4 * reflectance * c);
        metallic = 0;
        if (c > 0) {
            metallic = saturate(b > 0 ? 2 * c / (b + root) : (root - b) / (2 * reflectance));
        }
        baseColor = diffuse + specular - reflectance * (1 - metallic);
    }

    /**
     * Sets the color for the light model of the Lighting material.
     *
     * @param ambient how much ambient light the diffuse color reflects, 0 to 1
     */
    [mutating]
    public void setPhong(float3 diffuse, float ambient, float3 specular, float shininess) {
        shadingModel = GBUFFER_MODEL_PHONG;
        baseColor = diffuse;
        occlusion = saturate(ambient);
        // Without a shininess, there are no highlights.
        emission = shininess > 1 ? specular : 0;
        // The width of the highlight is the same as with physical light models.
        roughness = sqrt(sqrt(2 / (max(shininess, 0) + 2)));
    }
};

public struct GBufferOutput {
    public float4 color : SV_Target0;
    public float4 normal : SV_Target1;
    public float4 material : SV_Target2;
    public float4 emissive : SV_Target3;
};

float2 packNormal(float3 normal) {
    float3 n = normal / (abs(normal.x) + abs(normal.y) + abs(normal.z));
    if (n.z >= 0) {
        return n.xy;
    }
    return (1 - abs(n.yx)) * float2(n.x >= 0 ? 1 : -1, n.y >= 0 ? 1 : -1);
}

float3 packEmission(float3 emission, float2 pixel) {
    float noise = frac(52.9829189 * frac(dot(pixel, float2(0.06711056, 0.00583715)))) - 0.5;
    return clamp(emission, 0, 64000) * (1 + noise * float3(0.0110, 0.0110, 0.0221));
}

/**
 * Packs a surface.
 *
 * @param pixel SV_Position.xy
 */
public GBufferOutput packGBuffer(GBufferSurface surface, float2 pixel) {
    GBufferOutput output;
    output.color = float4(sqrt(saturate(surface.baseColor)), surface.occlusion);
    output.normal = float4(packNormal(surface.normal), 0, 0);
    output.material = float4(surface.metallic, surface.roughness, sqrt(saturate(surface.reflectance)),
            (surface.shadingModel + surface.excludedDecalLayers * 16) / 255);
    output.emissive = float4(packEmission(surface.emission, pixel), 1);
    return output;
}
