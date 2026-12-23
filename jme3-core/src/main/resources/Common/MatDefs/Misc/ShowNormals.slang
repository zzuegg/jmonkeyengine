/**
 * Shows the normals of a mesh as colors.
 */
import Common.ShaderLib.VertexTransform;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
};

struct VertexOutput {
    float4 position : SV_Position;
    float3 normal;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    return { transform.toClip(input.inPosition), input.inNormal };
}

[shader("fragment")]
float4 fragmentMain(float3 normal) : SV_Target {
    return float4(normal * 0.5 + 0.5, 1);
}
