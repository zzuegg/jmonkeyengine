#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

uniform sampler2D m_DecalColor;
uniform sampler2D m_DecalNormal;
uniform sampler2D m_DecalMaterial;
uniform sampler2D m_GBufferColor;
uniform sampler2D m_Normals;
uniform sampler2D m_GBufferMaterial;

layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outNormal;
layout(location = 2) out vec4 outMaterial;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(m_GBufferColor, pixel, 0);
    vec4 normal = texelFetch(m_Normals, pixel, 0);
    vec4 material = texelFetch(m_GBufferMaterial, pixel, 0);

    vec4 decalColor = texelFetch(m_DecalColor, pixel, 0);
    if (decalColor.a > 0.0) {
        // Blends the light, not the packed values.
        color.rgb = sqrt(clamp(color.rgb * color.rgb * (1.0 - decalColor.a) + decalColor.rgb, 0.0, 1.0));
    }
    vec4 decalNormal = texelFetch(m_DecalNormal, pixel, 0);
    if (decalNormal.a > 0.0) {
        vec3 blended = GBuffer_unpackNormal(normal.rg) * (1.0 - decalNormal.a) + decalNormal.rgb;
        normal.rg = GBuffer_packNormal(normalize(blended));
    }
    vec4 decalMaterial = texelFetch(m_DecalMaterial, pixel, 0);
    // The older light model has no metal, and its highlights get brighter when they get wider.
    if (decalMaterial.a > 0.0 && GBuffer_getShadingModel(material) != GBUFFER_MODEL_PHONG) {
        material.xy = material.xy * (1.0 - decalMaterial.a) + decalMaterial.yx;
        // The square root of 0.04, which is the reflectance of most materials
        material.z = mix(material.z, 0.2, decalMaterial.a);
    }
    outColor = color;
    outNormal = normal;
    outMaterial = material;
}
