import Common.ShaderLib.Visibility;
import Common.ShaderLib.World;

// Draws the number of the triangle that covers each pixel.

StructuredBuffer<Instance> m_Instances;
StructuredBuffer<VisibleMeshlet> m_VisibleMeshlets;
StructuredBuffer<uint> m_Arguments;

#ifdef RETEST
static const uint DRAW = ARGS_DRAW + DRAW_SIZE;
#else
static const uint DRAW = ARGS_DRAW;
#endif

[shader("vertex")]
float4 vertexMain(uint index : SV_VulkanVertexID) : SV_Position {
    VisibleMeshlet visible = m_VisibleMeshlets[index >> VERTEX_BITS];
    Instance instance = m_Instances[visible.instance];
    uint vertex = Meshlet(visible.meshlet).vertex(index & ((1u << VERTEX_BITS) - 1));
    float3 position = transformPoint(instance.world, loadPosition(instance, vertex));
    return mul(g_ViewProjectionMatrix, float4(position, 1));
}

[shader("fragment")]
uint fragmentMain(uint triangle : SV_PrimitiveID) : SV_Target {
    return m_Arguments[DRAW + DRAW_FIRST_INDEX] / 3 + triangle;
}
