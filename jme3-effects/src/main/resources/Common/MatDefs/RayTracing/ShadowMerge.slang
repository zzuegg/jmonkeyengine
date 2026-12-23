/**
 * Puts the lights of a shadow mask into the free channels of another one.
 */
import Common.ShaderLib.Fullscreen;

Sampler2D m_First;
Sampler2D m_Second;
/** How many channels of the first mask are used. */
uniform int m_FirstCount;

[shader("fragment")]
float4 mergeFragment(FullscreenVaryings input) : SV_Target {
    int3 pixel = int3(int2(input.position.xy), 0);
    float4 result = m_First.Load(pixel);
    float4 second = m_Second.Load(pixel);
    [ForceUnroll]
    for (int i = 0; i < 4; i++) {
        if (i >= m_FirstCount) {
            result[i] = second[i - m_FirstCount];
        }
    }
    return result;
}
