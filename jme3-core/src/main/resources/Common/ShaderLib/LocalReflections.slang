/**
 * Finds the light probes around a point, and mixes what they see. The same as
 * LocalReflections.glsllib, which describes the data and the parameters. Change
 * both together.
 *
 * Defines: LOCAL_REFLECTIONS, and CLUSTERED_LIGHTS with it. With ALL_LOCAL_PROBES, every point
 * looks at all probes, for places outside of the view. ReflectionProbeData.java sets that up.
 */
module LocalReflections;

import Common.ShaderLib.World;
import Common.ShaderLib.Lights;
import Common.ShaderLib.PBR;
import Common.ShaderLib.GlobalIllumination;

#ifdef LOCAL_REFLECTIONS
Sampler2D m_LocalReflectionMap;
/**
 * The first probe in the light texture, the last probe counted from there (-1
 * without probes), how far light fades outside of an area, the start of the
 * lists in the index texture.
 */
uniform float4 m_LocalReflectionInfo;

/** The most probes that are mixed at a point. The least important ones are left out. */
static const int MAX_MIXED = 8;

float4 loadProbe(int probe, int texel) {
    // Four lights take the place of a probe.
    return loadClusterTexel((int(m_LocalReflectionInfo.x) + probe * 4) * 3 + texel);
}

float3 rotate(float4 q, float3 v) {
    return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v);
}

/**
 * Returns how much of a probe to use: all in its area, and less with the
 * distance to it.
 */
float getProbeWeight(int probe, float3 position, float3 normal) {
    float4 center = loadProbe(probe, 0);
    float4 extent = loadProbe(probe, 1);
    float3 local = position - center.xyz;
    float3 outside;
    if (extent.w > 0.5) {
        float4 rotation = loadProbe(probe, 2);
        local = rotate(rotation, local);
        normal = rotate(rotation, normal);
        outside = max(abs(local) - extent.xyz, 0.0) * sign(local);
    } else {
        float radius = length(local);
        outside = local * (max(radius - extent.x, 0.0) / max(radius, 1e-6));
    }
    float distance = length(outside);
    if (distance == 0.0) {
        return center.w;
    }
    // A surface that is turned away can be on the other side of a wall.
    float away = saturate(dot(outside / distance, normal));
    float reach = m_LocalReflectionInfo.z * lerp(1.0, 0.2, away);
    return (1.0 - smoothstep(0.0, 1.0, distance / max(reach, 1e-4))) * center.w;
}

float3 sampleProbeLevel(float3 direction, float level, float4 place, float size) {
    // As in LocalReflections.java, in parts of the width of the largest square.
    float width = exp2(-min(level, 3.0));
    float2 corner = level < 0.5 ? float2(0.0, 0.0)
            : level < 1.5 ? float2(1.0, 0.0)
            : level < 2.5 ? float2(1.0, 0.5)
            : level < 6.5 ? float2(1.25 + 0.125 * fmod(level - 3.0, 2.0), level < 4.5 ? 0.5 : 0.625)
            : float2(1.0, 0.75);
    float border = 1.0 / size;
    float2 inside = border + encodeOctahedron(direction) * (width - 2.0 * border);
    return m_LocalReflectionMap.SampleLevel(place.xy + (corner + inside) * place.zw, 0.0).rgb;
}

/**
 * The probes for a point, and how much each one adds.
 */
public struct LocalProbes {
    internal int count;
    internal int indices[MAX_MIXED];
    internal float weights[MAX_MIXED];

    /**
     * Returns the light that a white surface with this normal reflects evenly.
     */
    public float3 getDiffuse(float3 n) {
        float3 light = 0.0;
        for (int i = 0; i < count; i++) {
            int probe = indices[i];
            light += weights[i] * max(loadProbe(probe, 3).rgb
                    + loadProbe(probe, 4).rgb * n.y
                    + loadProbe(probe, 5).rgb * n.z
                    + loadProbe(probe, 6).rgb * n.x
                    + loadProbe(probe, 7).rgb * (n.y * n.x)
                    + loadProbe(probe, 8).rgb * (n.y * n.z)
                    + loadProbe(probe, 9).rgb * (3.0 * n.z * n.z - 1.0)
                    + loadProbe(probe, 10).rgb * (n.z * n.x)
                    + loadProbe(probe, 11).rgb * (n.x * n.x - n.y * n.y), 0.0);
        }
        return light;
    }

    /**
     * Returns the light from a direction, blurred as much as reflections with the
     * roughness are.
     *
     * @param isReflection true if the direction was reflected at the normal
     */
    public float3 getLight(float3 position, float3 direction, float3 normal, float roughness,
            bool isReflection) {
        float3 light = 0.0;
        roughness = saturate(roughness);
        for (int i = 0; i < count; i++) {
            float3 corrected = correct(indices[i], position, direction);
            if (isReflection) {
                corrected = dominantReflection(normal, corrected, roughness * roughness);
            }
            light += weights[i] * sample(indices[i], corrected, roughness);
        }
        return light;
    }

    /**
     * Returns the direction from the probe to what a ray hits on the border of the area. Points
     * outside see the same as those on the border next to them. The ray says nothing far away
     * from the area, so there its direction is used.
     */
    static float3 correct(int probe, float3 position, float3 direction) {
        float3 offset = position - loadProbe(probe, 0).xyz;
        float4 extent = loadProbe(probe, 1);
        float3 corrected;
        float distance;
        if (extent.w > 0.5) {
            float4 rotation = loadProbe(probe, 2);
            float3 local = rotate(rotation, offset);
            float3 start = clamp(local, -extent.xyz, extent.xyz);
            distance = length(local - start) / max(max(extent.x, extent.y), extent.z);
            float3 speed = rotate(rotation, direction);
            speed = select(speed >= 0.0, float3(1.0), float3(-1.0)) * max(abs(speed), 1e-6);
            float3 furthest = max((extent.xyz - start) / speed, (-extent.xyz - start) / speed);
            corrected = rotate(float4(-rotation.xyz, rotation.w), start)
                    + direction * min(min(furthest.x, furthest.y), furthest.z);
        } else {
            float3 start = offset / extent.x;
            float radius = length(start);
            distance = max(radius - 1.0, 0.0);
            start /= max(radius, 1.0);
            float along = dot(start, direction);
            corrected = start + direction * (sqrt(max(along * along + 1.0 - dot(start, start), 0.0)) - along);
        }
        // A ray that ends in the middle of the probe has no direction.
        float size = length(corrected);
        corrected = size > 1e-4 ? corrected / size : direction;
        corrected = lerp(corrected, direction, saturate(distance));
        size = length(corrected);
        return size > 1e-4 ? corrected / size : direction;
    }

    static float3 sample(int probe, float3 direction, float roughness) {
        float4 place = float4(loadProbe(probe, 3).w, loadProbe(probe, 4).w, loadProbe(probe, 5).w,
                loadProbe(probe, 6).w);
        float size = loadProbe(probe, 7).w;
        // The probes are made for the square of their relative level.
        float level = sqrt(roughness) * 7.0;
        float lower = min(floor(level), 6.0);
        return lerp(sampleProbeLevel(direction, lower, place, size),
                sampleProbeLevel(direction, lower + 1.0, place, size), level - lower);
    }
}

/**
 * Finds the probes for a point in the world.
 *
 * @param normal the normal without a normal map
 */
public LocalProbes findLocalProbes(float3 position, float3 normal) {
    LocalProbes result;
    result.count = 0;
    for (int i = 0; i < MAX_MIXED; i++) {
        result.indices[i] = 0;
        result.weights[i] = 0.0;
    }
    int last = int(m_LocalReflectionInfo.y);
    if (last < 0) {
        return result;
    }
#ifdef ALL_LOCAL_PROBES
    int listed = last;
#else
    int list = int(m_LocalReflectionInfo.w)
            + getCluster(mul(g_ViewMatrix, float4(position, 1)).xyz) * 2;
    int first = readClusterIndex(list);
    int listed = readClusterIndex(list + 1);
#endif
    float rest = 1.0;
    // Neighbors have the same layer and share the light. Larger areas around them have
    // later layers, and get what is left.
    int layerStart = 0;
    float layer = 0.0;
    float covered = 0.0;
    float shares = 0.0;
    for (int i = 0; i <= listed; i++) {
        bool isLast = i == listed;
#ifdef ALL_LOCAL_PROBES
        int probe = i;
#else
        int probe = isLast ? last : readClusterIndex(first + i);
#endif
        float weight = getProbeWeight(probe, position, normal);
        if (weight <= 0.0 && !isLast) {
            continue;
        }
        float probeLayer = loadProbe(probe, 8).w;
        if (probeLayer != layer && shares > 0.0) {
            float part = rest * min(covered, 1.0);
            for (int j = layerStart; j < result.count; j++) {
                result.weights[j] *= part / shares;
            }
            rest -= part;
            layerStart = result.count;
            covered = 0.0;
            shares = 0.0;
            if (rest < 0.004) {
                break;
            }
        }
        layer = probeLayer;
        // Squared, so that less light gets through thin walls.
        float share = weight * weight;
        int place = result.count;
        // The last probe always needs a place.
        if (!isLast && place == MAX_MIXED - 1) {
            float smallest = share;
            for (int j = layerStart; j < result.count; j++) {
                if (result.weights[j] < smallest) {
                    smallest = result.weights[j];
                    place = j;
                }
            }
            if (place == result.count) {
                continue;
            }
            covered -= sqrt(smallest);
            shares -= smallest;
        } else {
            result.count++;
        }
        result.indices[place] = probe;
        result.weights[place] = share;
        covered += weight;
        shares += share;
        if (isLast) {
            // It is used everywhere.
            float open = rest * (1.0 - min(covered, 1.0));
            for (int j = layerStart; j < result.count; j++) {
                result.weights[j] *= (rest - open) / max(shares, 1e-6);
            }
            result.weights[result.count - 1] += open;
        }
    }
    return result;
}
#endif
