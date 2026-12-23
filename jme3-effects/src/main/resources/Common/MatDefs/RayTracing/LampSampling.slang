/**
 * What the passes of RayTracedLampShadows share: how a pixel sees the lamps, and reservoirs.
 * <p>
 * A reservoir holds one lamp that was chosen at random, in proportion to the light that a pixel
 * gets from it. Reservoirs of other frames and pixels can be combined to a better choice without
 * looking at all lamps again. See "Spatiotemporal reservoir resampling for real-time ray tracing
 * with dynamic direct lighting" by Bitterli and others.
 */
module LampSampling;

import Common.ShaderLib.AreaLights;
import Common.ShaderLib.BlinnPhong;
import Common.ShaderLib.GBuffer;
import Common.ShaderLib.Lights;
import Common.ShaderLib.PBR;
import Common.ShaderLib.RayTracing;
import Common.MatDefs.RayTracing.Surface;

uniform RaytracingAccelerationStructure m_Scene;
Sampler2D m_GBufferColor;
Sampler2D m_GBufferMaterial;
Sampler2D m_GBufferEmissive;
/** The radius of point and spot lights. */
uniform float m_LampRadius;

/** A pixel with everything that decides how much light it reflects. */
public struct LitSurface {
    public Surface surface;
    /** How much the diffuse light counts for choosing lamps, next to the reflections. */
    public float diffuse;
    public float3 f0;
    public float roughness;
    public float normalDotView;
    /** Whether it has the light model of Lighting.j3md. */
    public bool isPhong;
}

/** A point of a lamp. */
public struct LampPoint {
    /** The position in the light texture, or -1 for none. */
    public int lamp;
    /** The place on the lamp, from 0 to 1. */
    public float2 place;
}

public struct Reservoir {
    public LampPoint point;
    /**
     * Which part of the light of all lamps arrives, judging by the choices so far. Divided by the
     * chance of this lamp, it gives the weight of the lamp. That way the number still fits after
     * lamps have moved. 0 if this lamp is not visible.
     */
    public float visible;
    /** How many choices this one stands for. */
    public float count;

    public float4 pack() {
        // A float holds whole numbers up to 2^24.
        uint2 place = uint2(saturate(point.place) * 4095.0 + 0.5);
        return float4(float(point.lamp), float(place.x * 4096 + place.y), visible, count);
    }
}

public Reservoir unpackReservoir(float4 data) {
    Reservoir result;
    result.point.lamp = int(round(data.x));
    uint place = uint(data.y);
    result.point.place = float2(float(place >> 12), float(place & 4095)) / 4095.0;
    result.visible = data.z;
    result.count = data.w;
    return result;
}

/**
 * Returns how much each part of the light counts when lamps are chosen. The sum is 1.
 *
 * @param total the light of all lamps, see getLampLight()
 */
public float4 getImportance(float4 total, LitSurface lit) {
    float shine = total.a / max(dot(total.rgb, 1.0 / 3.0) * lit.diffuse + total.a, 1e-20);
    // Each part gets some choices, because weak ones can be all that is left in a shadow.
    shine = clamp(shine, 0.1, 0.7);
    float4 result = select(total > 0.0, float4(float3((1.0 - shine) / 3.0), shine), 0.0);
    return result / max(dot(result, 1.0), 1e-20);
}

/** Returns which part of the light of all lamps these are, for each color and for reflections. */
public float4 getParts(float4 light, float4 total) {
    return select(total > 0.0, light / max(total, 1e-30), 0.0);
}

/**
 * Returns how likely a lamp is chosen. The sum for all lamps is 1. Since each color counts on
 * its own, a weak lamp still gets its share if it is the only one with its color.
 */
public float getChance(float4 light, float4 total, LitSurface lit) {
    return dot(getParts(light, total), getImportance(total, lit));
}

/** Stores light in half floats, which can't hold the highlights of polished metal. */
public float4 packLight(float4 light) {
    return min(sqrt(light), 65000.0);
}

public float4 unpackLight(float4 light) {
    return light * light;
}

public LitSurface getLitSurface(int2 pixel) {
    LitSurface result = {};
    result.surface = getSurface(pixel);
    float4 material = m_GBufferMaterial.Load(int3(pixel, 0));
    float4 color = m_GBufferColor.Load(int3(pixel, 0));
    if (material.w == 0.0) {
        // Something that is not lit through the G-buffer.
        result.surface.exists = false;
        result.surface.packed = 0;
    }
    if (!result.surface.exists) {
        return result;
    }
    float3 baseColor = color.rgb * color.rgb;
    float metallic = getMetallic(material);
    float shadingModel = fmod(round(material.w * 255.0), 16.0);
    result.roughness = clamp(material.g, 0.01, 1.0);
    result.isPhong = shadingModel == GBUFFER_MODEL_PHONG;
    if (result.isPhong) {
        metallic = 0.0;
        result.f0 = m_GBufferEmissive.Load(int3(pixel, 0)).rgb;
    } else {
        result.f0 = lerp(getReflectance(material), baseColor, metallic);
    }
    // Not 0, so that black surfaces and metals still help their neighbors.
    result.diffuse = max(dot(baseColor, 1.0 / 3.0) * (1.0 - metallic), 0.02);
    result.normalDotView = clamp(abs(dot(result.surface.shadingNormal, result.surface.view)), 0.001, 1.0);
    return result;
}

/** Finds the lamps that can reach a surface. */
public LightRange findLamps(Surface surface) {
    return findLights(surface.position);
}

/**
 * Computes the light of a lamp as if nothing was in its way, the same way as
 * DeferredLighting.frag does.
 *
 * @return the diffuse light on a white surface, and in alpha the brightness of the reflection
 */
public float4 getLampLight(int lamp, LitSurface lit) {
    if (lamp < 0) {
        return 0.0;
    }
    float4 result = computeLampLight(lamp, lit);
    // Without this, one broken lamp would make all others dark.
    return all(isfinite(result)) ? max(result, 0.0) : 0.0;
}

float4 computeLampLight(int lamp, LitSurface lit) {
    Surface surface = lit.surface;
#ifdef AREA_LIGHTS
    AreaLight area;
    if (readAreaLight(lamp, area)) {
        AreaView view = AreaView(area, surface.position);
        if (!any(view.color > 0.0)) {
            return 0.0;
        }
        float2 share;
        float reflection = view.getReflection(surface.shadingNormal, surface.view, lit.roughness, share);
        float3 reflected = lit.f0 * share.x + (lit.isPhong ? 0.0 : share.y);
        return float4(view.color * (1.0 - reflected) * view.getDiffuse(surface.shadingNormal),
                dot(view.color * reflected, 1.0 / 3.0) * reflection);
    }
#endif
    LightData data = readClusterLight(lamp);
    // Not the sun, and none of the lights that have other shadows, which are those above 10.
    if (data.colorAndType.w < 0.5 || data.colorAndType.w > 2.5) {
        return 0.0;
    }
    if (lit.isPhong) {
        float4 direction = getLightDirection(data.colorAndType.w, data.position, surface.position);
        float falloff = direction.w * (data.colorAndType.w > 1.5 ? getSpotFalloff(data.spot, direction.xyz) : 1.0);
        if (falloff <= 0.0) {
            return 0.0;
        }
        float alpha = lit.roughness * lit.roughness;
        float shininess = max(2.0 / max(alpha * alpha, 1e-6) - 2.0, 1.0001);
        float2 light = getBlinnPhong(surface.shadingNormal, surface.view, direction.xyz, shininess) * falloff;
        return float4(data.colorAndType.rgb * light.x, dot(data.colorAndType.rgb * lit.f0, 1.0 / 3.0) * light.y);
    }
    LightSample light = sampleLight(data, surface.position);
    if (light.attenuation <= 0.0 || dot(light.direction, surface.shadingNormal) <= 0.0) {
        return 0.0;
    }
    Reflection reflection = reflectLight(surface.shadingNormal, light.direction, surface.view, lit.normalDotView,
            lit.f0, lit.roughness * lit.roughness);
    return float4(light.color * light.attenuation * reflection.diffuse,
            dot(light.color * reflection.specular, 1.0 / 3.0) * light.attenuation);
}

/**
 * Returns the position of a point of a lamp.
 *
 * @param normal receives the direction in which this part of the lamp shines, or 0 for all
 */
float3 getPosition(LampPoint point, float3 receiver, out float3 normal) {
    normal = 0.0;
#ifdef AREA_LIGHTS
    AreaLight area;
    if (readAreaLight(point.lamp, area)) {
        float2 square = point.place * 2.0 - 1.0;
        if (area.shape < 1.5) {
            normal = -normalize(cross(area.halfWidth, area.halfHeight));
            if (area.shape > 0.5) {
                square = sampleDisk(point.place);
            }
            return area.center + area.halfWidth * square.x + area.halfHeight * square.y;
        }
        float3 center = area.center;
        float radius = length(area.halfHeight);
        if (area.shape > 2.5) {
            // Across a tube, only the width counts that can be seen.
            center += area.halfWidth * square.x;
            float3 side = normalize(cross(area.halfWidth, receiver - center));
            return center + side * square.y * radius;
        }
        float3 tangent;
        float3 bitangent;
        createBasis(normalize(center - receiver), tangent, bitangent);
        float2 disk = sampleDisk(point.place) * radius;
        return center + tangent * disk.x + bitangent * disk.y;
    }
#endif
    float3 center = readClusterLight(point.lamp).position.xyz;
    float3 tangent;
    float3 bitangent;
    createBasis(normalize(center - receiver), tangent, bitangent);
    float2 disk = sampleDisk(point.place) * m_LampRadius;
    return center + tangent * disk.x + bitangent * disk.y;
}

/**
 * Chooses a point of a lamp. Parts of a large lamp that are close to the surface or in front
 * of it are more likely.
 */
public LampPoint choosePoint(int lamp, Surface surface, float2 random) {
    LampPoint result = {lamp, random};
#ifdef AREA_LIGHTS
    AreaLight area;
    if (readAreaLight(lamp, area)) {
        const int TRIES = 4;
        float sum = 0.0;
        float choice = frac(random.x * 61.0 + random.y * 97.0);
        for (int i = 0; i < TRIES; i++) {
            LampPoint candidate = {lamp, frac(random + float2(0.7548776662, 0.5698402910) * float(i))};
            float3 normal;
            float3 toLight = getPosition(candidate, surface.position, normal) - surface.position;
            float distanceSquared = max(dot(toLight, toLight), 1e-6);
            float weight = max(dot(toLight, surface.normal), 0.0) / (distanceSquared * sqrt(distanceSquared));
            if (any(normal != 0.0)) {
                weight *= abs(dot(toLight, normal)) / sqrt(distanceSquared);
            }
            sum += weight;
            float share = sum > 0.0 ? weight / sum : 0.0;
            if (choice < share) {
                result = candidate;
                choice /= share;
            } else {
                choice = (choice - share) / max(1.0 - share, 1e-6);
            }
        }
    }
#endif
    return result;
}

/** Traces a ray to a point of a lamp. */
public bool isVisible(LampPoint point, Surface surface) {
    float3 normal;
    float3 origin = surface.position + surface.normal * surface.bias;
    float3 toLight = getPosition(point, surface.position, normal) - origin;
    float distance = length(toLight);
    // Ends before the lamp, which can have a mesh in the same place.
    float end = distance * 0.998 - surface.bias;
    return end <= 0.0 || !isBlocked(m_Scene, CASTS_SHADOW, origin, toLight / distance, end, surface.pixelSize);
}
