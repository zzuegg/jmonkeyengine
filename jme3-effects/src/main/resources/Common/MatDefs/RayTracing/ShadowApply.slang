/**
 * Darkens the lit scene where lights are blocked, for materials that don't know about
 * shadows.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.RayTracing;

Sampler2D m_Color;
Sampler2D m_Visibility;
Sampler2D m_Surface;
Sampler2D m_Depth;
uniform float4x4 m_InverseViewProjection;
uniform int m_LightCount;
uniform float4 m_LightPositions[4];
uniform float m_Intensity;

[shader("fragment")]
float4 applyFragment(FullscreenVaryings input) : SV_Target {
    int3 pixel = int3(int2(input.position.xy), 0);
    float4 color = m_Color.Load(pixel);
    float4 surface = m_Surface.Load(pixel);
    if (surface.x <= 0.0) {
        return color;
    }
    float3 normal = unpackNormal(surface.yz);
    float4 world = mul(m_InverseViewProjection,
            float4(input.texCoord * 2.0 - 1.0, m_Depth.Load(pixel).r * 2.0 - 1.0, 1.0));
    float4 visibility = m_Visibility.Load(pixel);
    for (int i = 0; i < m_LightCount; i++) {
        float3 toLight = m_LightPositions[i].xyz;
        if (m_LightPositions[i].w > 0.5) {
            toLight = normalize(toLight - world.xyz / world.w);
        }
        // Surfaces that face away get no light that could be missing.
        float facing = smoothstep(0.0, 0.15, dot(normal, toLight));
        color.rgb *= 1.0 - m_Intensity * facing * (1.0 - visibility[i]);
    }
    return color;
}
