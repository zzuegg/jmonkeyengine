/**
 * Draws the normals of an object, relative to the camera, as colors.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Cutout;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
};

struct Varyings {
    float3 normal;
    Cutout cutout;
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform, CutoutVertex cutout) {
    VertexOutput output;
    float3 position = input.inPosition;
    float3 normal = input.inNormal;
    transform.deform(position, normal);
    output.position = transform.toClip(position);
    output.varyings.normal = normalize(transform.normalToView(normal));
    output.varyings.cutout = cutout.interpolate();
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    input.cutout.discardBelow();
    return float4(input.normal.xy * 0.5 + 0.5, -input.normal.z * 0.5 + 0.5, 1);
}
