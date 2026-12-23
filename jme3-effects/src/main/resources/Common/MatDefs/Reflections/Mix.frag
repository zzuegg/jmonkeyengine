/*
 * Replaces the light that surfaces reflect from light probes with better reflections.
 */

#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/PBR.glsllib"

layout(location = 0) out vec4 outColor;
/** What has changed, for reflections in the reflections of the next frame. */
layout(location = 1) out vec4 outChange;

in vec2 texCoord;

uniform sampler2D m_Color;
uniform sampler2D m_Reflection;
uniform sampler2D m_Surface;
uniform sampler2D m_AmbientSpecular;
uniform sampler2D m_GBufferColor;
uniform sampler2D m_GBufferMaterial;
uniform mat4 m_InverseViewProjection;
uniform float m_MaxRoughness;
uniform float m_Intensity;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(m_Color, pixel, 0);
    outColor = color;
    outChange = vec4(0.0);
    vec4 surface = texelFetch(m_Surface, pixel, 0);
    if (surface.x <= 0.0) {
        return;
    }
    vec4 near = m_InverseViewProjection * vec4(texCoord * 2.0 - 1.0, -1.0, 1.0);
    vec4 far = m_InverseViewProjection * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 view = normalize(near.xyz / near.w - far.xyz / far.w);
    vec3 normal = GBuffer_unpackNormal(surface.yz);

    vec3 baseColor = texelFetch(m_GBufferColor, pixel, 0).rgb;
    vec4 material = texelFetch(m_GBufferMaterial, pixel, 0);
    vec3 specularColor = mix(vec3(GBuffer_getReflectance(material)), baseColor * baseColor,
            GBuffer_getMetallic(material));

    vec3 light = texelFetch(m_Reflection, pixel, 0).rgb;
    light /= max(1.0 - max(max(light.r, light.g), light.b), 1e-3); // see compress() in Temporal.frag
    vec3 reflection = light * integrateBRDFApprox(specularColor, surface.w,
            clamp(abs(dot(normal, view)), 0.001, 1.0));
    float amount = m_Intensity * (1.0 - smoothstep(0.75 * m_MaxRoughness, m_MaxRoughness, surface.w));
    outChange.rgb = amount * (reflection - texelFetch(m_AmbientSpecular, pixel, 0).rgb);
    if (!all(lessThan(abs(outChange.rgb), vec3(65000.0)))) {
        outChange.rgb = vec3(0.0); // broken lighting must not get into the next frame
    }
    outColor.rgb = max(color.rgb + outChange.rgb, 0.0);
}
