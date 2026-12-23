import Common.ShaderLib.Visibility;
import Common.ShaderLib.World;
#ifdef HOLES
import Common.ShaderLib.Bindless;
#endif

// Draws the number of the triangle that covers each pixel. With HOLES, for
// materials that are cut out by the opacity of their texture. With MESH_SHADER,
// a work group for each meshlet takes the place of the list of triangles.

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
    /** See PlantState. */
    nointerpolation float2 fade : TEXCOORD2;
#endif
};

/**
 * @param index the vertex of the meshlet
 */
Varyings loadVertex(Instance instance, Meshlet meshlet, uint index) {
    uint vertex = meshlet.vertex(index);
    float3 position = loadWorldPosition(instance, vertex);
    Varyings output;
    output.position = mul(g_ViewProjectionMatrix, float4(position, 1));
#ifdef HOLES
    Mask mask = m_Masks[instance.material - 1];
    uint attributes = instance.attributes + vertex * 5;
    output.texCoordAndOpacity = float3(asfloat(m_VisibilityGeometry[attributes + 2]),
            asfloat(m_VisibilityGeometry[attributes + 3]), mask.opacity);
    if ((mask.flags & MASK_VERTEX_COLOR) != 0) {
        output.texCoordAndOpacity.z *= (m_VisibilityGeometry[attributes + 4] >> 24) / 255.0;
    }
    output.mask = instance.material - 1;
    output.fade = (instance.flags & PLANTS) != 0 ? PlantState(instance).fade : float2(1, 0);
#endif
    return output;
}

#ifdef MESH_SHADER

uniform float2 m_ViewportSize;

struct Primitive {
    /** The number that the fragment shader writes. */
    uint number : SV_PrimitiveID;
};

groupshared float4 positions[64];

[shader("mesh")]
[numthreads(64, 1, 1)]
[outputtopology("triangle")]
void meshMain(uint3 group : SV_GroupID, uint thread : SV_GroupIndex, OutputVertices<Varyings, 64> vertices,
        OutputIndices<uint3, 124> triangles, OutputPrimitives<Primitive, 124> primitives) {
#ifdef HOLES
    uint start = m_Arguments[FIRST_MASKED_MESHLET];
    uint firstRound = m_Arguments[COUNT_FIRST_ROUND_MASKED];
    uint count = m_Arguments[COUNT_VISIBLE_MASKED];
#else
    uint start = 0;
    uint firstRound = m_Arguments[COUNT_FIRST_ROUND];
    uint count = m_Arguments[COUNT_VISIBLE];
#endif
    uint index = group.x + group.y * GROUPS_PER_ROW;
#ifdef RETEST
    index += firstRound;
#else
    count = firstRound;
#endif
    if (index >= count) {
        // The last row has more groups than needed.
        SetMeshOutputCounts(0, 0);
        return;
    }
    uint visible = start + index;
    VisibleMeshlet entry = m_VisibleMeshlets[visible];
    Instance instance = loadInstance(m_Instances, entry);
    Meshlet meshlet = Meshlet(entry.meshlet);
    uint vertexCount = meshlet.vertexCount();
    uint triangleCount = meshlet.triangleCount();
    SetMeshOutputCounts(vertexCount, triangleCount);

    if (thread < vertexCount) {
        Varyings vertex = loadVertex(instance, meshlet, thread);
        positions[thread] = vertex.position;
        vertices[thread] = vertex;
    }
    GroupMemoryBarrierWithGroupSync();

    [ForceUnroll]
    for (uint i = 0; i < 2; i++) {
        uint triangle = thread * 2 + i;
        if (triangle < triangleCount) {
            uint3 corners = meshlet.triangle(triangle);
            // Not SV_CullPrimitive, which crashes the shader compiler of Mesa's software renderer.
            // Triangles without area cost the rasterizer nothing either.
            bool keep = isTriangleVisible(positions[corners.x], positions[corners.y],
                    positions[corners.z], instance.flags, m_ViewportSize);
            triangles[triangle] = keep ? corners : 0;
            Primitive primitive;
            primitive.number = visible << TRIANGLE_BITS | triangle;
            primitives[triangle] = primitive;
        }
    }
}

#else

[shader("vertex")]
Varyings vertexMain(uint index : SV_VulkanVertexID) {
    VisibleMeshlet visible = m_VisibleMeshlets[index >> VERTEX_BITS];
    return loadVertex(loadInstance(m_Instances, visible), Meshlet(visible.meshlet),
            index & ((1u << VERTEX_BITS) - 1));
}

#endif

[shader("fragment")]
uint fragmentMain(Varyings input, uint triangle : SV_PrimitiveID) : SV_Target {
#ifdef HOLES
    Mask mask = m_Masks[input.mask];
    float opacity = input.texCoordAndOpacity.z;
    if (mask.texture != NO_TEXTURE) {
        float2 texCoord = input.texCoordAndOpacity.xy;
        opacity *= sampleTexture(mask.texture, texCoord).a;
        if ((mask.flags & MASK_SHARPEN) != 0) {
            float2 size = getTextureSize(mask.texture);
            float2 dx = ddx(texCoord) * size;
            float2 dy = ddy(texCoord) * size;
            opacity *= 1 + 0.25 * max(0, 0.5 * log2(max(dot(dx, dx), dot(dy, dy))));
        }
    }
    // Two levels of detail of a plant share the pixels while one fades into the other. The noise
    // is that of VegetationCoverage.glsllib.
    float noise = frac(52.9829189 * frac(dot(floor(input.position.xy), float2(0.06711056, 0.00583715))));
    if (opacity < mask.threshold || noise >= input.fade.x || noise < input.fade.y) {
        discard;
    }
#endif
#ifdef MESH_SHADER
    return triangle;
#else
    return m_Arguments[DRAW + DRAW_FIRST_INDEX] / 3 + triangle;
#endif
}
