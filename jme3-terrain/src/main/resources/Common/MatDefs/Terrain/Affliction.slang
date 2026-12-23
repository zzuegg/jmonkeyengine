/**
 * Changes terrain where an affliction map says so: the red channel of the map
 * takes the color out of the ground, and the green channel covers it with a
 * splat texture of its own.
 *
 * Defines: AFFLICTIONTEXTURE for the affliction map, TILELOCATION if it covers
 * a tile of the world instead of the terrain, USE_SPLAT_NOISE for irregular
 * edges, TRI_PLANAR_MAPPING, and AFFLICTIONALBEDOMAP, AFFLICTIONNORMALMAP,
 * AFFLICTIONROUGHNESSMETALLICMAP and AFFLICTIONEMISSIVEMAP for the splat.
 */
module Affliction;

import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.TriPlanar;

Sampler2D m_AfflictionAlphaMap;
Sampler2D m_SplatAlbedoMap;
Sampler2D m_SplatNormalMap;
Sampler2D m_SplatRoughnessMetallicMap;
Sampler2D m_SplatEmissiveMap;

uniform float m_SplatNoiseVar;
uniform float m_TileWidth;
uniform float3 m_TileLocation;
uniform int m_AfflictionSplatScale;
uniform float m_AfflictionRoughnessValue;
uniform float m_AfflictionMetallicValue;
uniform float4 m_AfflictionEmissiveColor;

public struct Affliction {
    /** How much color is left, 0 to 1. */
    public float liveliness;
    /** How much of the ground is covered, 0 to 1. */
    public float strength;
}

/**
 * Reads the affliction of a point.
 *
 * @param worldCoord the x and z coordinates of the point in the world
 * @param texCoord the texture coordinates of the terrain
 */
public Affliction readAffliction(TextureCoord worldCoord, TextureCoord texCoord) {
#ifdef TILELOCATION
    float2 scale = float2(1, -1) / m_TileWidth;
    TextureCoord mapCoord = worldCoord.scale(scale)
            .moveTo((worldCoord.uv - m_TileLocation.xz) * scale + 0.5);
#else
    TextureCoord mapCoord = texCoord;
#endif
    float2 values = mapCoord.sample(m_AfflictionAlphaMap).rg;
    return { values.r, values.g };
}

/**
 * Takes the color out of ground.
 *
 * @param mode 0 for ground that keeps its color, such as stones, or a higher
 *     number for ground that keeps a little more of it
 */
public float3 fadeColor(float3 color, float liveliness, int mode) {
    if (mode <= 0) {
        return color;
    }
    float amount = clamp(1 - liveliness - mode * 0.033, 0, 0.99);
    float hueChange = amount * 0.34;
    color *= 1 + hueChange * float3(1.8, -1, -5);
    return lerp(color, dot(float3(0.2126, 0.7152, 0.0722), color), amount);
}

float hashPoint(float3 point) {
    return frac(sin(dot(point, float3(12.9898, 78.233, 144.7272))) * 43758.5453);
}

float getNoise(float3 position, float wavelength) {
    float3 point = position / wavelength;
    float3 corner = floor(point);
    float3 inCell = smoothstep(0, 1, frac(point));

    float4 near = float4(hashPoint(corner), hashPoint(corner + float3(1, 0, 0)),
            hashPoint(corner + float3(0, 1, 0)), hashPoint(corner + float3(1, 1, 0)));
    float4 far = float4(hashPoint(corner + float3(0, 0, 1)), hashPoint(corner + float3(1, 0, 1)),
            hashPoint(corner + float3(0, 1, 1)), hashPoint(corner + 1));
    float4 corners = lerp(near, far, inCell.z);
    float2 edges = lerp(corners.xz, corners.yw, inCell.x);
    return lerp(edges.x, edges.y, inCell.y);
}

/**
 * Returns the strength that affliction needs to cover a point fully.
 */
float getThreshold(float3 position, float strength) {
#ifdef USE_SPLAT_NOISE
    float fine = getNoise(position, 0.8);
    float result = (getNoise(position, 28) + getNoise(position, 3)) * 0.4
            + fine * 0.2 * strength * m_SplatNoiseVar;
    if (result > 0.7) {
        result -= fine * 0.07;
    }
    return saturate(result);
#else
    return 1;
#endif
}

/**
 * Covers a surface with the splat.
 *
 * @param coord the point relative to the terrain
 * @param worldCoord the x and z coordinates of the point in the world
 */
public void applyAffliction(inout PbrSurface surface, Affliction affliction,
        TriPlanarCoord coord, TextureCoord worldCoord) {
    float strength = affliction.strength;
    float threshold = getThreshold(surface.position, strength);
    // Outside of the threshold there is an edge that fades.
    bool isCovered = strength >= threshold;
    bool isEdge = !isCovered && strength > max(threshold - 0.4 * strength - 0.04, 0.05);
    float belowEdge = isEdge ? (threshold - strength) / strength : 0;

    float splatScale = m_AfflictionSplatScale;
#ifdef TRI_PLANAR_MAPPING
    coord = coord.scale(splatScale / 256);
#else
    // Leaves out the edge of the textures.
    TextureCoord splatCoord = worldCoord.scale(1 / splatScale);
    float2 splatUv = splatCoord.uv - 0.985 * floor(splatCoord.uv / 0.985);
    coord = coord.scale(splatScale);
#endif

    float3 albedo = 1;
#ifdef AFFLICTIONALBEDOMAP
#ifdef TRI_PLANAR_MAPPING
    albedo = coord.sample(m_SplatAlbedoMap, 1).rgb;
#else
    albedo = splatCoord.sampleAt(m_SplatAlbedoMap, splatUv).rgb;
#endif
#endif

    float3 normal = surface.geometryNormal;
#ifdef AFFLICTIONNORMALMAP
#ifdef TRI_PLANAR_MAPPING
    normal = coord.sample(m_SplatNormalMap, 1).rgb;
#else
    normal = splatCoord.sampleAt(m_SplatNormalMap, splatUv).rgb;
#endif
    normal = normalize(normal * 2 - 1);
#endif

    float roughness = m_AfflictionRoughnessValue;
    float metallic = m_AfflictionMetallicValue;
    float occlusion = 1;
#ifdef AFFLICTIONROUGHNESSMETALLICMAP
    // red: occlusion, green: roughness, blue: metallic
    float3 packedValues = coord.sample(m_SplatRoughnessMetallicMap, 1).rgb;
    occlusion = packedValues.r;
    roughness *= packedValues.g;
    metallic *= packedValues.b;
#endif

    float3 emission = m_AfflictionEmissiveColor.rgb;
#ifdef AFFLICTIONEMISSIVEMAP
    emission *= coord.sample(m_SplatEmissiveMap, 1).rgb;
#endif

    float albedoAmount = strength;
    float normalAmount = saturate(threshold * strength);
    float materialAmount = 0;
    float occlusionAmount = strength;
    if (isCovered) {
        albedoAmount = min(strength * 0.2 + 0.8, 1);
        normalAmount = 1;
        materialAmount = 1;
        occlusionAmount = 1;
    } else if (isEdge) {
        albedoAmount = 1 - belowEdge;
        normalAmount = belowEdge;
        materialAmount = 1 - belowEdge;
        occlusionAmount = 1 - belowEdge;
    }
    surface.albedo = lerp(surface.albedo, albedo, albedoAmount);
    surface.normal = lerp(surface.normal, applyGroundNormal(surface.geometryNormal, normal),
            normalAmount);
    surface.roughness = min(lerp(surface.roughness, roughness, materialAmount), 1);
    surface.metallic = min(lerp(surface.metallic, metallic, materialAmount), 1);
    surface.occlusion = lerp(surface.occlusion, occlusion, occlusionAmount);
    surface.emission = lerp(surface.emission, emission, strength);
}

/**
 * Turns a normal from a texture to the ground. Terrain has no tangents, but its
 * textures always lie in the same direction.
 *
 * @param groundNormal the normal of the ground, with a length of 1
 * @param normal the normal from the texture
 */
public float3 applyGroundNormal(float3 groundNormal, float3 normal) {
    float3 base = groundNormal + float3(0, 0, 1);
    normal.x = -normal.x;
    return normalize(base * dot(base, normal) / base.z - normal);
}
