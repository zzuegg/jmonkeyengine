import Common.ShaderLib.Visibility;
import Common.ShaderLib.World;
#ifdef HOLES
import Common.ShaderLib.Bindless;
#endif

// Draws the number of the triangle that covers each pixel. With HOLES, for
// materials that are cut out by the opacity of their texture.

StructuredBuffer<Instance> m_Instances;
StructuredBuffer<VisibleMeshlet> m_VisibleMeshlets;
StructuredBuffer<uint> m_Arguments;

#ifdef HOLES
StructuredBuffer<Mask> m_Masks;
static const uint FIRST_DRAW = ARGS_DRAW_MASKED;
#else
static const uint FIRST_DRAW = ARGS_DRAW;
#endif

#ifdef RETEST
static const uint DRAW = FIRST_DRAW + DRAW_SIZE;
#else
static const uint DRAW = FIRST_DRAW;
#endif

struct Varyings {
    float4 position : SV_Position;
#ifdef HOLES
    /** The opacity of the vertex and the material is in z. */
    float3 texCoordAndOpacity : TEXCOORD0;
    nointerpolation uint mask : TEXCOORD1;
#endif
};

[shader("vertex")]
Varyings vertexMain(uint index : SV_VulkanVertexID) {
    VisibleMeshlet visible = m_VisibleMeshlets[index >> VERTEX_BITS];
    Instance instance = m_Instances[visible.instance];
    uint vertex = Meshlet(visible.meshlet).vertex(index & ((1u << VERTEX_BITS) - 1));
    float3 position = transformPoint(instance.world, loadPosition(instance, vertex));
    Varyings output;
    output.position = mul(g_ViewProjectionMatrix, float4(position, 1));
#ifdef HOLES
    Mask mask = m_Masks[instance.material - 1];
    uint attributes = instance.attributes + vertex * 5;
    output.texCoordAndOpacity = float3(asfloat(m_VisibilityGeometry[attributes + 2]),
            asfloat(m_VisibilityGeometry[attributes + 3]), mask.opacity);
    if (mask.usesVertexColor != 0) {
        output.texCoordAndOpacity.z *= (m_VisibilityGeometry[attributes + 4] >> 24) / 255.0;
    }
    output.mask = instance.material - 1;
#endif
    return output;
}

[shader("fragment")]
uint fragmentMain(Varyings input, uint triangle : SV_PrimitiveID) : SV_Target {
#ifdef HOLES
    Mask mask = m_Masks[input.mask];
    float opacity = input.texCoordAndOpacity.z;
    if (mask.texture != NO_TEXTURE) {
        opacity *= sampleTexture(mask.texture, input.texCoordAndOpacity.xy).a;
    }
    if (opacity < mask.threshold) {
        discard;
    }
#endif
    return m_Arguments[DRAW + DRAW_FIRST_INDEX] / 3 + triangle;
}
