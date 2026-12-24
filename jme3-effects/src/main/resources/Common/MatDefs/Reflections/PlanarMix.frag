/*
 * Replaces the light that mirrors reflect from light probes with what they really show.
 */

#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/PBR.glsllib"

layout(location = 0) out vec4 outColor;
/** The light that surfaces reflect from light probes, without the mirrors. */
layout(location = 1) out vec4 outAmbientSpecular;

in vec2 texCoord;

uniform sampler2D m_Color;
/** The light from the mirrored scene, and in alpha 1 + 16 * mirror + how much to filter. 0 for none. */
uniform sampler2D m_Reflection;
uniform sampler2D m_Depth;
uniform sampler2D m_Normals;
uniform sampler2D m_AmbientSpecular;
uniform sampler2D m_GBufferColor;
uniform sampler2D m_GBufferMaterial;
uniform mat4 g_ProjectionMatrix;
uniform mat4 g_ViewMatrix;
uniform float m_MaxRoughness;
uniform float m_Intensity;

/** Takes the average of a square of pixels, because each has a part of the rays. */
vec3 filterLight(ivec2 pixel, vec4 center, vec3 normal, float roughness) {
    float amount = mod(center.a - 1.0, 16.0) / 15.0;
    if (amount == 0.0) {
        return center.rgb;
    }
    float mirror = floor((center.a - 1.0) / 16.0);
    ivec2 last = textureSize(m_Reflection, 0) - 1;
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 16; i++) {
        ivec2 place = clamp(pixel + ivec2(i & 3, i >> 2) - 2, ivec2(0), last);
        vec4 light = texelFetch(m_Reflection, place, 0);
        if (light.a == 0.0 || floor((light.a - 1.0) / 16.0) != mirror) {
            continue;
        }
        float weight = pow(clamp(dot(normal, GBuffer_unpackNormal(texelFetch(m_Normals, place, 0).rg)), 0.0, 1.0),
                512.0) * max(1.0 - 20.0 * abs(texelFetch(m_GBufferMaterial, place, 0).g - roughness), 0.0);
        sum += vec4(light.rgb, 1.0) * weight;
    }
    return sum.a > 0.0 ? mix(center.rgb, sum.rgb / sum.a, amount) : center.rgb;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    outColor = texelFetch(m_Color, pixel, 0);
    outAmbientSpecular = texelFetch(m_AmbientSpecular, pixel, 0);
    vec4 light = texelFetch(m_Reflection, pixel, 0);
    if (light.a == 0.0) {
        return;
    }
    vec3 near = Depth_toViewPosition(Depth_isReversed() ? 1.0 : 0.0, texCoord, g_ProjectionMatrix);
    vec3 far = Depth_toViewPosition(0.5, texCoord, g_ProjectionMatrix);
    vec3 view = normalize(near - far) * mat3(g_ViewMatrix);
    vec3 normal = GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg);

    vec3 baseColor = texelFetch(m_GBufferColor, pixel, 0).rgb;
    vec4 material = texelFetch(m_GBufferMaterial, pixel, 0);
    vec3 specularColor = mix(vec3(GBuffer_getReflectance(material)), baseColor * baseColor,
            GBuffer_getMetallic(material));
    vec3 reflection = filterLight(pixel, light, normal, material.g) * integrateBRDFApprox(specularColor, material.g,
            clamp(abs(dot(normal, view)), 0.001, 1.0));
    float amount = m_Intensity * (1.0 - smoothstep(0.75 * m_MaxRoughness, m_MaxRoughness, material.g));
    outColor.rgb = max(outColor.rgb + amount * (reflection - outAmbientSpecular.rgb), 0.0);
    // Other techniques leave out pixels without a distance.
    outAmbientSpecular = vec4(0.0);
}
