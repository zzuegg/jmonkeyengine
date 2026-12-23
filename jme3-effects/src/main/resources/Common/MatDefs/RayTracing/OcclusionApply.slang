/**
 * Applies the intensity to the ambient occlusion, and darkens the finished picture if there
 * is one.
 */
import Common.ShaderLib.Fullscreen;

#ifdef HAS_COLOR
Sampler2D m_Color;
#endif
Sampler2D m_Occlusion;
uniform float m_Intensity;

[shader("fragment")]
float4 applyFragment(FullscreenVaryings input) : SV_Target {
    int3 pixel = int3(int2(input.position.xy), 0);
    float visibility = pow(max(m_Occlusion.Load(pixel).r, 0.0001), m_Intensity);
#ifdef HAS_COLOR
    float4 color = m_Color.Load(pixel);
    return float4(color.rgb * visibility, color.a);
#else
    return visibility;
#endif
}
