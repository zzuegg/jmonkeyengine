import Common.ShaderLib.Depth;
import Common.ShaderLib.Visibility;

// Writes the number of the material of each pixel as depth, so that the depth
// test can select the pixels of one material.

StructuredBuffer<Instance> m_Instances;
StructuredBuffer<VisibleMeshlet> m_VisibleMeshlets;
StructuredBuffer<uint> m_TriangleIndices;
Sampler2D<uint> m_Visibility;
Sampler2D m_Depth;

[shader("vertex")]
float4 vertexMain(uint index : SV_VulkanVertexID) : SV_Position {
    return float4((index & 1) != 0 ? 3 : -1, (index & 2) != 0 ? 3 : -1, 0, 1);
}

[shader("fragment")]
float fragmentMain(float4 position : SV_Position) : SV_Depth {
    int3 pixel = int3(int2(position.xy), 0);
    if (isDepthBackground(m_Depth.Load(pixel).r)) {
        return 1;
    }
    uint visible = DrawnTriangle(m_Visibility.Load(pixel), m_TriangleIndices).visible;
    return m_Instances[m_VisibleMeshlets[visible].instance].material / 65536.0;
}
