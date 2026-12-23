/**
 * Reflects a cube map like a perfect mirror.
 */
import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;

SamplerCube m_CubeMap;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
};

struct VertexOutput {
    float4 position : SV_Position;
    float3 reflection;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    float3 fromCamera = normalize(transform.toWorld(input.inPosition) - g_CameraPosition);
    float3 normal = transform.normalToWorld(input.inNormal);
    return { transform.toClip(input.inPosition), reflect(fromCamera, normal) };
}

[shader("fragment")]
float4 fragmentMain(float3 reflection) : SV_Target {
    return m_CubeMap.SampleLevel(reflection, 0);
}
