/**
 * Draws which layers of decals an object does not receive, see DecalLayers. It
 * leaves out the same pixels as the shader that draws the object.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Cutout;

#ifdef BASE_COLOR
uniform float4 m_BaseColor;
#endif
#ifdef EXCLUDED_DECAL_LAYERS
uniform int m_ExcludedDecalLayers;
#endif

struct VertexInput {
    float3 inPosition;
#ifdef VERTEX_COLOR
    float4 inColor;
#endif
};

struct Varyings {
    float opacity;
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
    transform.deform(position);
    output.position = transform.toClip(position);
    output.varyings.opacity = 1;
#ifdef BASE_COLOR
    output.varyings.opacity *= m_BaseColor.a;
#endif
#ifdef VERTEX_COLOR
    output.varyings.opacity *= input.inColor.a;
#endif
    output.varyings.cutout = cutout.interpolate();
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    input.cutout.discardBelow(input.opacity);
#ifdef EXCLUDED_DECAL_LAYERS
    return m_ExcludedDecalLayers / 255.0;
#else
    return 0;
#endif
}
