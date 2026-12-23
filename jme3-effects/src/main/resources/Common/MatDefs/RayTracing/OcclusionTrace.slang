/**
 * Traces one ray from each pixel into a random direction, and finds out how close the next
 * surface is. Also stores what the denoiser needs to know about the surface.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.RayTracing;
import Common.MatDefs.RayTracing.Surface;

uniform RaytracingAccelerationStructure m_Scene;
Sampler2D m_BlueNoise;
uniform int m_Frame;
uniform float m_Radius;

struct Output {
    float4 visibility : SV_Target0;
    float4 surface : SV_Target1;
}

[shader("fragment")]
Output traceFragment(FullscreenVaryings input) {
    int2 pixel = int2(input.position.xy);
    Surface surface = getSurface(pixel);
    Output output;
    output.visibility = 1;
    output.surface = surface.packed;
    if (surface.exists) {
        float3 direction = sampleHemisphere(surface.normal, blueNoise(m_BlueNoise, pixel, m_Frame, 0));
        RayHit hit = traceNearest(m_Scene, VISIBLE, surface.position + surface.normal * surface.bias,
                direction, m_Radius, surface.pixelSize);
        if (hit.found) {
            // Fades out, so that nothing appears suddenly when it gets into the radius. The same
            // curve as in the technique without rays.
            output.visibility = 1.0 - saturate((1.0 - hit.distance / m_Radius) / 0.615);
        }
    }
    return output;
}
