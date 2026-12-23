/**
 * Blinn-Phong lighting. All positions and directions are relative to the
 * camera.
 *
 * With SINGLE_PASS_LIGHTING, each pixel sums up all lights. Otherwise there is
 * a pass for each light, which finds the light at the vertices.
 */
import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.BlinnPhong;
import Common.ShaderLib.Fog;
import Common.ShaderLib.Lights;
import Common.ShaderLib.TextureCoord;
import Common.MatDefs.Light.PhongMaterial;

// PhongMaterial.slang has the same conditions for the values that it needs.
#ifndef VERTEX_LIGHTING
#if defined(NORMALMAP) || defined(PARALLAXMAP)
#define USE_TANGENTS
#endif
#ifdef USE_REFLECTION
#define USE_ENV_MAP
#endif
#endif

uniform float4 m_FogColor;
uniform float2 m_LinearFog;
uniform float m_ExpFog;
uniform float m_ExpSqFog;

#ifndef SINGLE_PASS_LIGHTING
// See MultiPassLightingLogic. The position is in the world, but the direction
// of a spotlight is relative to the camera.
uniform float4 g_LightColor;
uniform float4 g_LightPosition;
uniform float4 g_LightDirection;
#endif

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float2 inTexCoord;
#ifdef USE_TANGENTS
    float4 inTangent;
#endif
#ifdef SEPARATE_TEXCOORD
    float2 inTexCoord2;
#endif
#ifdef VERTEX_COLOR
    float4 inColor;
#endif
};

struct Varyings {
    float3 position;
    float2 texCoord;
#ifdef SEPARATE_TEXCOORD
    float2 texCoord2;
#endif
#ifdef VERTEX_COLOR
    float4 color;
#endif
#ifdef VERTEX_LIGHTING
#ifdef SINGLE_PASS_LIGHTING
    float3 diffuseLight;
    float3 specularLight;
#else
    float2 lightAmount;
#endif
#else
    float3 normal;
#ifdef USE_TANGENTS
    float4 tangent;
#endif
#ifndef SINGLE_PASS_LIGHTING
    float4 lightDirection; // and the part of the light that arrives
    float3 toLight;
#endif
#ifdef USE_ENV_MAP
    float4 reflection; // the direction, and how strong the reflection is
#endif
#endif
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

#ifndef SINGLE_PASS_LIGHTING
/**
 * Returns the light of this pass, relative to the camera.
 */
LightData getPassLight() {
    LightData light;
    light.colorAndType = g_LightColor;
    float w = g_LightColor.w > 0 ? 1 : 0;
    light.position = float4(mul(g_ViewMatrix, float4(g_LightPosition.xyz, w)).xyz,
            g_LightPosition.w);
    light.spot = g_LightDirection;
    return light;
}
#endif

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    float3 position = input.inPosition;
    float3 modelNormal = input.inNormal;
#ifdef USE_TANGENTS
    float3 tangent = input.inTangent.xyz;
    transform.deform(position, modelNormal, tangent);
    output.varyings.tangent = float4(transform.normalToView(tangent), input.inTangent.w);
#else
    transform.deform(position, modelNormal);
#endif
    output.position = transform.toClip(position);
    float3 viewPosition = transform.toView(position);
    float3 normal = normalize(transform.normalToView(modelNormal));

    output.varyings.position = viewPosition;
    output.varyings.texCoord = input.inTexCoord;
#ifdef SEPARATE_TEXCOORD
    output.varyings.texCoord2 = input.inTexCoord2;
#endif
#ifdef VERTEX_COLOR
    output.varyings.color = input.inColor;
#endif

#ifdef VERTEX_LIGHTING
#ifdef SINGLE_PASS_LIGHTING
    output.varyings.diffuseLight = 0;
    output.varyings.specularLight = 0;
    for (int i = 0; i < getLightCount(); i++) {
        LightData light = getLightData(i);
        float2 amount = getLightAmount(viewPosition, normal, light);
        output.varyings.diffuseLight += light.colorAndType.rgb * rampLight(amount.x);
        output.varyings.specularLight += light.colorAndType.rgb * rampLight(amount.y);
    }
#else
    output.varyings.lightAmount = getLightAmount(viewPosition, normal, getPassLight());
#endif
#else
    output.varyings.normal = normal;
#ifndef SINGLE_PASS_LIGHTING
    LightData light = getPassLight();
    output.varyings.lightDirection = getLightDirection(light.colorAndType.w, light.position,
            viewPosition);
    output.varyings.toLight = light.position.xyz - viewPosition;
#endif
#ifdef USE_ENV_MAP
    output.varyings.reflection = getReflection(transform.toWorld(position),
            normalize(transform.normalToWorld(modelNormal)));
#endif
#endif
    return output;
}

/**
 * Returns the light that a surface sends to the camera.
 */
float3 lightSurface(Varyings input, PhongSurface surface) {
#ifdef SINGLE_PASS_LIGHTING
#ifdef VERTEX_LIGHTING
    return shadeAmbient(surface) + surface.diffuse * input.diffuseLight
            + surface.specular * surface.specularMap * input.specularLight;
#else
    return shade(surface);
#endif
#else
    float3 color = shadeAmbient(surface);
#ifdef VERTEX_LIGHTING
    float2 amount = input.lightAmount;
#else
    float spotFalloff = getSpotFalloff(g_LightDirection, input.toLight);
    if (spotFalloff <= 0) {
        return color;
    }
    float2 amount = getLightAmount(input.position, surface.normal,
            normalize(input.lightDirection.xyz)) * input.lightDirection.w * spotFalloff;
    amount *= getSunLight(surface, g_LightColor.w, getPassLight().position.xyz);
#endif
#ifdef COLORRAMP
    color *= rampLight(amount.x);
#endif
    return color + shade(surface, g_LightColor.rgb, amount);
#endif
}

float3 applyFog(float3 color, float distance) {
    float4 result = float4(color, 1);
#ifdef USE_FOG
    // Other passes fade to black, as the first one draws the fog.
    float4 fogColor = g_IsFirstLightPass ? m_FogColor : float4(0, 0, 0, m_FogColor.a);
#ifdef FOG_LINEAR
    result = fogLinear(result, fogColor, m_LinearFog.x, m_LinearFog.y, distance);
#endif
#ifdef FOG_EXP
    result = fogExponential(result, fogColor, m_ExpFog, distance);
#endif
#ifdef FOG_EXPSQ
    result = fogExponentialSquared(result, fogColor, m_ExpSqFog, distance);
#endif
#endif
    return result.rgb;
}

[shader("fragment")]
float4 fragmentMain(Varyings input, bool isFrontFace : SV_IsFrontFace) : SV_Target {
    SurfaceInput point;
    point.position = input.position;
    point.texCoord = TextureCoord(input.texCoord);
#ifdef SEPARATE_TEXCOORD
    point.texCoord2 = TextureCoord(input.texCoord2);
#endif
#ifdef VERTEX_COLOR
    point.color = input.color;
#endif
#ifndef VERTEX_LIGHTING
    point.normal = input.normal;
#ifdef SINGLE_PASS_LIGHTING
    point.isFrontFace = isFrontFace;
#endif
#endif
#ifdef USE_TANGENTS
    point.tangent = input.tangent;
#endif
#ifdef USE_ENV_MAP
    point.reflection = input.reflection;
#endif

    PhongSurface surface;
    float alpha;
    if (!evaluateSurface(point, surface, alpha)) {
        discard;
    }
    return float4(applyFog(lightSurface(input, surface), length(input.position)), alpha);
}
