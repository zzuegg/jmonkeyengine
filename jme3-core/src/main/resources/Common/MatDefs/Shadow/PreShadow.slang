/**
 * Draws an object into a shadow map.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Cutout;

struct VertexInput {
    float3 inPosition;
};

struct VertexOutput {
    float4 position : SV_Position;
    Cutout cutout;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform, CutoutVertex cutout) {
    VertexOutput output;
    float3 position = input.inPosition;
    transform.deform(position);
    output.position = transform.toClip(position);
    output.cutout = cutout.interpolate();
    return output;
}

[shader("fragment")]
float4 fragmentMain(Cutout cutout) : SV_Target {
    cutout.discardNotAbove();
    return 1;
}
