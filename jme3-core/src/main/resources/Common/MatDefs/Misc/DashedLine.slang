/**
 * Draws lines with gaps that have the same length on the screen everywhere.
 * The normals of the mesh hold the point where each line starts.
 */
import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;

/** The length in pixels of a dash, and of a gap. */
static const float DASH_LENGTH = 4;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float4 inColor;
};

struct Varyings {
    float4 color;
    float4 position;
    float4 start;
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    output.position = transform.toClip(input.inPosition);
    output.varyings.color = input.inColor;
    output.varyings.position = output.position;
    output.varyings.start = transform.toClip(input.inNormal);
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    float2 fromStart = input.position.xy / input.position.w - input.start.xy / input.start.w;
    float pixels = length(fromStart * 0.5 * g_Resolution);
    if (int(pixels / DASH_LENGTH) % 2 != 0) {
        discard;
    }
    return input.color;
}
