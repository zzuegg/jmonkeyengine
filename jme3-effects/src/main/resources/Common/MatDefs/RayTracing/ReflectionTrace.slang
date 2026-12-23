/**
 * Traces one ray from each pixel into a direction that its surface reflects light from. What the
 * ray hits is taken from the picture if it is visible there, and lit again otherwise.
 */
import Common.ShaderLib.Depth;
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.GBuffer;
import Common.ShaderLib.HitSurfaces;
import Common.ShaderLib.LightProbes;
import Common.ShaderLib.Lights;
import Common.ShaderLib.PBR;
import Common.ShaderLib.RayTracing;
import Common.MatDefs.RayTracing.Surface;

static const int MAX_LIGHTS = 16;
/** The distance of the sky. The textures can't hold much larger numbers. */
static const float FAR = 1e4;

uniform RaytracingAccelerationStructure m_Scene;
Sampler2D m_GBufferColor;
Sampler2D m_GBufferMaterial;
Sampler2D m_AmbientSpecular;
Sampler2D m_SceneColor;
Sampler2D m_BlueNoise;
#ifdef HAS_SKY
SamplerCube m_Sky;
uniform float3x3 m_SkyRotation;
#endif
uniform float4x4 m_ViewProjection;
uniform int m_Frame;
uniform float m_MaxRoughness;
uniform float m_MaxDistance;
uniform float m_DistanceShift;
uniform float4 m_Lights[MAX_LIGHTS * 3];
uniform int m_LightCount;
uniform float3 m_AmbientLight;

struct Output {
    /** The reflected light, and the distance that it comes from. */
    float4 reflection : SV_Target0;
    /** Distance from the camera plane, or 0 for no reflection, packed normal, roughness. */
    float4 surface : SV_Target1;
}

/**
 * Returns a normal of a microfacet that is visible from a direction, by Dupuy and Benyoub,
 * "Sampling Visible GGX Normals with Spherical Caps". The Z axis is the normal of the surface.
 */
float3 sampleVisibleNormal(float3 view, float alpha, float2 random) {
    float3 stretched = normalize(float3(view.xy * alpha, view.z));
    float angle = 6.28318530718 * random.x;
    float z = (1.0 - random.y) * (1.0 + stretched.z) - stretched.z;
    float radius = sqrt(saturate(1.0 - z * z));
    float3 halfVector = float3(radius * cos(angle), radius * sin(angle), z) + stretched;
    return normalize(float3(halfVector.xy * alpha, max(halfVector.z, 1e-6)));
}

float luminance(float3 color) {
    return dot(color, float3(0.2126, 0.7152, 0.0722));
}

/** Returns the place in the picture, with z = 0 if it is outside. */
float3 project(float4 worldPosition) {
    float4 clip = mul(m_ViewProjection, worldPosition);
    float2 texCoord = clip.xy / clip.w * 0.5 + 0.5;
    bool isInside = clip.w > 0.0 && all(texCoord > 0.0) && all(texCoord < 1.0);
    return float3(texCoord, isInside ? 1.0 : 0.0);
}

/**
 * Finds a point in the picture.
 *
 * @param position the point
 * @param tolerance how far away the visible surface may be
 */
bool findInPicture(float3 position, float tolerance, out float3 color) {
    color = 0;
    float3 place = project(float4(position, 1));
    if (place.z == 0.0) {
        return false;
    }
    uint width;
    uint height;
    m_Depth.GetDimensions(width, height);
    float2 size = float2(width, height);
    int2 pixel = int2(place.xy * size);
    float3 visible = getPosition(pixel, size, m_Depth.Load(int3(pixel, 0)).r);
    if (distance(visible, position) > tolerance) {
        return false;
    }
    color = m_SceneColor.SampleLevel(place.xy, 0).rgb;
    return true;
}

LightData getLight(int i) {
    LightData light;
    light.colorAndType = m_Lights[i * 3];
    light.position = m_Lights[i * 3 + 1];
    light.spot = m_Lights[i * 3 + 2];
    return light;
}

/** Computes the light that a hit reflects back along the ray. */
float3 shadeHit(RayHit hit, float3 position, float3 direction, float width, float bias, float random) {
    float3x3 toObject = float3x3(hit.worldToObject[0].xyz, hit.worldToObject[1].xyz, hit.worldToObject[2].xyz);
    HitSurface surface = loadHitSurface(hit.customId, hit.triangle, hit.barycentrics,
            width * length(mul(toObject, direction)));
    if ((surface.flags & UNSHADED) != 0) {
        return surface.color + surface.emission;
    }
    float3 normal = normalize(mul(surface.normal, toObject)) * (hit.isFront ? 1.0 : -1.0);
    float facing = dot(normal, direction);
    if (facing > -0.01) {
        // The normals between vertices can point away although the triangle doesn't.
        normal = normalize(normal - direction * (facing + 0.01));
    }
    float3 litNormal = !hit.isFront && surface.isBackLitAsFront() ? -normal : normal;
    bool isPhong = (surface.flags & PHONG) != 0;
    float3 diffuseColor = surface.color * (1.0 - surface.metallic);
    float3 specularColor = lerp(surface.reflectance, surface.color, surface.metallic);
    float normalDotView = clamp(dot(normal, -direction), 0.001, 1.0);
    // Highlights in reflections would only add noise, so they are a bit wider.
    float alpha = max(surface.roughness * surface.roughness, 0.05);

    // One light gets a shadow ray. The more light arrives from it, the more likely it is chosen.
    float3 chosen = 0;
    float chosenWeight = 0;
    float weightSum = 0;
    float3 toLight = 0;
    float range = FAR;
    for (int i = 0; i < min(m_LightCount, MAX_LIGHTS); i++) {
        LightData data = getLight(i);
        LightSample light = sampleLight(data, position);
        Reflection reflection = reflectLight(litNormal, light.direction, -direction, normalDotView,
                specularColor, alpha);
        float3 arriving = light.color * light.attenuation
                * (isPhong ? diffuseColor * saturate(dot(litNormal, light.direction))
                        : diffuseColor * reflection.diffuse + reflection.specular);
        float weight = luminance(arriving);
        if (weight <= 0.0) {
            continue;
        }
        weightSum += weight;
        float part = weight / weightSum;
        if (random < part) {
            random /= part;
            chosen = arriving;
            chosenWeight = weight;
            toLight = light.direction;
            range = light.type == LightType::Directional ? FAR : distance(data.position.xyz, position);
        } else {
            random = (random - part) / (1.0 - part);
        }
    }
    float3 result = surface.emission;
    if (weightSum > 0.0 && !isBlocked(m_Scene, CASTS_SHADOW, position + normal * bias, toLight,
            range - bias, width)) {
        result += chosen * (weightSum / chosenWeight);
    }
    if (isPhong) {
        return result + surface.color * m_AmbientLight;
    }
    Environment environment = Environment(position, normal);
    return result + environment.getDiffuse(normal) * diffuseColor
            + environment.getReflection(-direction, normal, surface.roughness)
                    * environmentBrdf(specularColor, surface.roughness, normalDotView);
}

/**
 * Returns the roughness of a pixel. Anti-aliasing makes outlines of smooth objects very rough,
 * and without reflections they would get a dotted border. They take the roughness next to them.
 */
float getRoughness(int2 pixel, float viewDistance, float3 normal, float roughness) {
    if (roughness <= 0.75 * m_MaxRoughness) {
        return roughness;
    }
    const int2 offsets[4] = {int2(1, 0), int2(-1, 0), int2(0, 1), int2(0, -1)};
    for (int i = 0; i < 4; i++) {
        int3 place = int3(pixel + offsets[i], 0);
        // Outside of the picture, everything is 0.
        float distance = m_AmbientSpecular.Load(place).a;
        distance = distance == 0.0 ? 0.0 : distance + m_DistanceShift;
        if (distance > 0.0 && abs(distance - viewDistance) < 0.03 * viewDistance
                && dot(unpackNormal(m_Normals.Load(place).rg), normal) > 0.7) {
            roughness = min(roughness, m_GBufferMaterial.Load(place).g);
        }
    }
    return roughness;
}

/** Keeps broken colors, for example from normals without a length, out of the history. */
float3 makeFinite(float3 color) {
    return all(color >= 0.0) && all(color < 65000.0) ? color : 0.0;
}

/** Returns the light from the sky. */
float3 getSky(float3 direction, float3 ambient) {
    float3 place = project(float4(direction, 0));
    if (place.z > 0.0) {
        uint width;
        uint height;
        m_Depth.GetDimensions(width, height);
        if (isDepthBackground(m_Depth.Load(int3(int2(place.xy * float2(width, height)), 0)).r)) {
            return m_SceneColor.SampleLevel(place.xy, 0).rgb;
        }
    }
#ifdef HAS_SKY
    return m_Sky.SampleLevel(mul(m_SkyRotation, direction), 0).rgb;
#else
    return ambient;
#endif
}

[shader("fragment")]
Output traceFragment(FullscreenVaryings input) {
    int2 pixel = int2(input.position.xy);
    Output output;
    output.reflection = 0;
    output.surface = 0;
    Surface surface = getSurface(pixel);
    float4 ambient = m_AmbientSpecular.Load(int3(pixel, 0));
    float4 material = m_GBufferMaterial.Load(int3(pixel, 0));
    float viewDistance = surface.packed.x;
    // The lighting measures it from the location of the camera.
    float litDistance = ambient.a + m_DistanceShift;
    float3 normal = surface.shadingNormal;
    float roughness = getRoughness(pixel, viewDistance, normal, material.g);
    // Objects that are not in the G-buffer can cover others that are.
    if (!surface.exists || ambient.a == 0.0 || abs(litDistance - viewDistance) > 0.01 * viewDistance
            || roughness >= m_MaxRoughness) {
        return output;
    }
    output.surface = float4(viewDistance, packNormal(normal), roughness);

    float3 view = surface.view;
    float3 tangent;
    float3 bitangent;
    createBasis(normal, tangent, bitangent);
    float3 localView = float3(dot(view, tangent), dot(view, bitangent), max(dot(view, normal), 1e-3));
    float3 microNormal = sampleVisibleNormal(normalize(localView), roughness * roughness,
            blueNoise(m_BlueNoise, pixel, m_Frame, 0));
    float3 direction = reflect(-view, tangent * microNormal.x + bitangent * microNormal.y
            + normal * microNormal.z);
    // Normal maps and rough surfaces can reflect into the surface. The normal from the depth
    // buffer is wrong at outlines, where even a small error turns the ray around.
    float3 flatNormal = dot(surface.normal, normal) > 0.95 ? surface.normal : normal;
    direction -= flatNormal * min(0.0, 2.0 * dot(direction, flatNormal));
    direction = normalize(direction);

    // Without another sky, what the light probes gave is the best guess.
    float3 baseColor = m_GBufferColor.Load(int3(pixel, 0)).rgb;
    float3 specularColor = lerp(getReflectance(material), baseColor * baseColor,
            getMetallic(material));
    float3 ambientLight = ambient.rgb / max(environmentBrdf(specularColor, roughness,
            clamp(abs(dot(normal, view)), 0.001, 1.0)), 1e-3);

    RayHit hit = traceNearest(m_Scene, VISIBLE, surface.position + surface.normal * surface.bias,
            direction, m_MaxDistance, surface.pixelSize);
    if (!hit.found) {
        output.reflection = float4(makeFinite(getSky(direction, ambientLight)), FAR);
        return output;
    }
    float3 position = surface.position + surface.normal * surface.bias + direction * hit.distance;
    // Rays spread on rough surfaces, and pixels get larger with the distance.
    float total = distance(m_CameraLocation, surface.position) + hit.distance;
    float width = surface.pixelSize * total / (total - hit.distance) + hit.distance * roughness * roughness * 0.25;
    float bias = 0.001 * total + 0.0005;
    float3 color;
    if (!findInPicture(position, 2.0 * bias + 0.004 * distance(m_CameraLocation, position), color)) {
        color = shadeHit(hit, position, direction, width, bias, blueNoise(m_BlueNoise, pixel, m_Frame, 1).x);
    }
    output.reflection = float4(makeFinite(color), min(hit.distance, FAR));
    return output;
}
