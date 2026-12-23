/**
 * Writes the G-buffer. The layout is described in GBuffer.glsllib, which has to
 * stay in sync with this.
 */
module GBuffer;

public static const float GBUFFER_MODEL_STANDARD = 1;
/** The light model of the Lighting material, see GBuffer.glsllib. */
public static const float GBUFFER_MODEL_PHONG = 2;
/** Like the standard model, and light from behind shines through. See GBuffer.glsllib. */
public static const float GBUFFER_MODEL_LEAF = 3;
/** The first of 8 models, one for each profile of surfaces that light gets into. */
public static const float GBUFFER_MODEL_SUBSURFACE = 8;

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
    /** Strength of the scattering below the surface, 0 for none. */
    public float subsurface;
    /** 0 where the object is thick, 1 where it is very thin. */
    public float translucency;
    /** 0 to 7. */
    public float subsurfaceProfile;
    /** For leaves, the part of the diffuse color that light keeps in them. */
    public float3 transmission;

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
        subsurface = 0;
        translucency = 0;
        subsurfaceProfile = 0;
        transmission = 0;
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

    /**
     * Lets light shine through a thin leaf. Leaves have no emission and no scattering light.
     *
     * @param transmission is multiplied with the diffuse color and the light from behind
     */
    [mutating]
    public void setLeaf(float3 transmission) {
        shadingModel = GBUFFER_MODEL_LEAF;
        this.transmission = transmission;
        emission = 0;
        subsurface = 0;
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

bool isSubsurface(float4 material) {
    return fmod(round(material.w * 255), 16) >= GBUFFER_MODEL_SUBSURFACE;
}

/** Returns how metallic a surface is, from the texture with the material. */
public float getMetallic(float4 material) {
    return isSubsurface(material) ? 0 : material.x;
}

/** Returns what a surface reflects from the front where it is not metallic (F0). */
public float getReflectance(float4 material) {
    return isSubsurface(material) ? 0.04 : material.z * material.z;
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
    // Light does not get into metal. There is no room for both, so it fades out early.
    float subsurface = surface.subsurface * saturate(1 - 2 * surface.metallic);
    // Weaker scattering would be stored as 0.
    if (subsurface * 255 >= 0.5) {
        output.material = float4(surface.translucency, surface.roughness, subsurface,
                (GBUFFER_MODEL_SUBSURFACE + clamp(surface.subsurfaceProfile, 0, 7)
                + surface.excludedDecalLayers * 16) / 255);
    }
    output.emissive = float4(packEmission(surface.emission + surface.transmission, pixel), 1);
    return output;
}
