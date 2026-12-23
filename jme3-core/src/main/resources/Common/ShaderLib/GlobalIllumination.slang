/**
 * Reads bounced light from the grid of FrameKeys.GLOBAL_ILLUMINATION. Material
 * definitions need these parameters, and this define:
 *
 *     Texture2D IlluminationMap
 *     Texture2D IlluminationDistance
 *     Vector4Array IlluminationData
 *
 *     GLOBAL_ILLUMINATION : IlluminationMap
 *
 * GlobalIllumination.glsllib describes them. That is the same in GLSL. Change
 * both together.
 */
module GlobalIllumination;

/**
 * Maps a direction to a square, see Octahedron.glsllib.
 */
public float2 encodeOctahedron(float3 direction) {
    float3 n = direction / (abs(direction.x) + abs(direction.y) + abs(direction.z));
    float2 signs = float2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
    float2 p = n.z >= 0.0 ? n.xy : (1.0 - abs(n.yx)) * signs;
    return p * 0.5 + 0.5;
}

#ifdef GLOBAL_ILLUMINATION
Sampler2D m_IlluminationMap;
Sampler2D m_IlluminationDistance;
uniform float4 m_IlluminationData[16];

// Texels of a tile, with and without the border.
static const float LIGHT_TILE = 8.0;
static const float LIGHT_INNER = 6.0;
static const float DISTANCE_TILE = 16.0;
static const float DISTANCE_INNER = 14.0;

float2 getPlace(float2 tile, float3 direction, float size, float inner) {
    return (tile + (1.0 + encodeOctahedron(direction) * inner) / size) * m_IlluminationData[2].xy;
}

/**
 * Returns the light of a level. Alpha is 0 outside of the level, and where it
 * has no probes that are ready.
 *
 * @param trust how many of the probes see the position, from 0 to 1
 */
float4 sampleLevel(int level, float3 position, float3 normal, float3 viewDirection, out float trust) {
    trust = 0.0;
    float4 first = m_IlluminationData[4 + level * 2];
    float3 firstTile = m_IlluminationData[5 + level * 2].xyz;
    float3 count = m_IlluminationData[1].xyz;
    float spacing = first.w;

    // Fades out around the middle, and not at the edges of the grid, which move in steps.
    float3 reach = count * 0.5 - 1.0 - abs(position - m_IlluminationData[3].xyz) / spacing;
    float fade = saturate(min(min(reach.x, reach.y), reach.z));
    if (fade == 0.0) {
        return 0.0;
    }
    // Off the surface, because the distances are not exact enough to look at it directly.
    float3 place = position + (normal * 0.2 + viewDirection * 0.1) * spacing;
    float3 grid = clamp((place - first.xyz) / spacing, 0.0, count - 1.001);
    float3 cell = floor(grid);
    float3 part = grid - cell;

    float3 sum = 0.0;
    float weights = 0.0;
    float usable = 0.0;
    for (int i = 0; i < 8; i++) {
        float3 corner = float3(int3(i, i >> 1, i >> 2) & 1);
        float3 probe = cell + corner;
        // Never negative
        float3 slot = probe + firstTile;
        slot -= floor(slot / count) * count;
        float2 tile = float2(slot.x + slot.y * count.x, slot.z + float(level) * count.z);
        float3 probePosition = first.xyz + probe * spacing;

        float3 fromProbe = place - probePosition;
        float distance = max(length(fromProbe), 1e-5 * spacing);
        float2 seen = m_IlluminationDistance.SampleLevel(getPlace(tile, fromProbe / distance,
                DISTANCE_TILE, DISTANCE_INNER), 0.0).rg;
        if (seen.x <= 0.0) {
            // Not ready, or inside of something.
            continue;
        }
        float3 axis = lerp(1.0 - part, part, corner);
        float near = axis.x * axis.y * axis.z;
        usable += near;

        // Probes behind the surface know less about its light.
        float facing = dot(normalize(probePosition - position), normal) * 0.5 + 0.5;
        float weight = facing * facing + 0.05;
        // How likely it is that nothing is between the probe and this place.
        if (distance > seen.x) {
            float variance = abs(seen.y - seen.x * seen.x);
            float excess = distance - seen.x;
            float chance = variance / (variance + excess * excess);
            float visible = chance * chance * chance;
            weight *= max(visible, 1e-4);
            trust += near * visible;
        } else {
            trust += near;
        }
        // Very low weights only matter when all are low.
        weight = max(weight, 1e-6);
        if (weight < 0.2) {
            weight *= weight * weight / 0.04;
        }
        weight *= near + 1e-4;

        float3 light = m_IlluminationMap.SampleLevel(getPlace(tile, normal, LIGHT_TILE, LIGHT_INNER), 0.0).rgb;
        // Close to how the eye sees brightness, which hides the grid better.
        sum += sqrt(max(light, 0.0)) * weight;
        weights += weight;
    }
    if (weights <= 0.0) {
        return 0.0;
    }
    float3 mean = sum / weights;
    return float4(mean * mean, fade * saturate(usable * 4.0));
}
#endif

/**
 * Returns the bounced light that arrives at a surface, divided by pi like that
 * of light probes, so multiply it with the diffuse color. Alpha tells how much
 * is known about it. Use other light for the rest. It is 0 without the define.
 *
 * @param position relative to the camera, but not turned with it
 * @param normal in world space, length 1
 * @param viewDirection from the surface to the camera in world space, length 1
 */
public float4 getBouncedLightRelative(float3 position, float3 normal, float3 viewDirection) {
#ifdef GLOBAL_ILLUMINATION
    float3 sum = 0.0;
    float weights = 0.0;
    float known = 0.0;
    int levels = int(m_IlluminationData[0].w);
    for (int level = 0; level < levels; level++) {
        float trust;
        float4 light = sampleLevel(level, position, normal, viewDirection, trust);
        // If hardly any probe sees this place, the next level may know more.
        float weight = light.a * (1.0 - weights) * clamp(trust * 4.0, 0.001, 1.0);
        sum += light.rgb * weight;
        weights += weight;
        known = max(known, light.a);
        if (weights > 0.99) {
            break;
        }
    }
    return weights > 0.0 ? float4(sum * m_IlluminationData[1].w / weights, known) : 0.0;
#else
    return 0.0;
#endif
}

/** Like getBouncedLightRelative(), for a position in the world. */
public float4 getBouncedLight(float3 position, float3 normal, float3 viewDirection) {
#ifdef GLOBAL_ILLUMINATION
    return getBouncedLightRelative(position - m_IlluminationData[0].xyz, normal, viewDirection);
#else
    return 0.0;
#endif
}
