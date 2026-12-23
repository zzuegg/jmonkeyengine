import Common.ShaderLib.Depth;
import Common.ShaderLib.Visibility;

// Finds the tiles of the screen that show each material, and writes the draw
// commands for them. The steps are: COUNT the tiles of each material, make room
// for them in a list (no define), and WRITE them into it.

StructuredBuffer<Instance> m_Instances;
StructuredBuffer<VisibleMeshlet> m_VisibleMeshlets;
StructuredBuffer<uint> m_TriangleIndices;
Sampler2D<uint> m_Visibility;
Sampler2D m_Depth;
/** For each material: the arguments of its draw, and how many tiles were written. */
RWStructuredBuffer<uint> m_MaterialArguments;
RWStructuredBuffer<uint> m_Tiles;

uniform float2 m_ViewportSize;
uniform int m_MaterialCount;

static const uint ARGUMENTS_SIZE = 5;
static const uint VERTEX_COUNT = 0;
static const uint INSTANCE_COUNT = 1;
static const uint FIRST_VERTEX = 2;
static const uint WRITTEN = 4;

#if defined(COUNT) || defined(WRITE)

static const uint PIXELS = MATERIAL_TILE_SIZE * MATERIAL_TILE_SIZE;

/** A hash table of the materials in this tile, 0 for free places. */
groupshared uint found[PIXELS];

uint getMaterial(int2 pixel) {
    if (any(pixel >= int2(m_ViewportSize)) || isDepthBackground(m_Depth.Load(int3(pixel, 0)).r)) {
        return 0;
    }
    uint visible = DrawnTriangle(m_Visibility.Load(int3(pixel, 0)), m_TriangleIndices).visible;
    return m_Instances[m_VisibleMeshlets[visible].instance].material;
}

/** Returns true for one of the pixels that have the same material. */
bool isFirst(uint material) {
    uint place = material % PIXELS;
    for (uint i = 0; i < PIXELS; i++) {
        uint previous;
        InterlockedCompareExchange(found[place], 0, material, previous);
        if (previous == 0) {
            return true;
        }
        if (previous == material) {
            return false;
        }
        place = (place + 1) % PIXELS;
    }
    return false;
}

[shader("compute")]
[numthreads(MATERIAL_TILE_SIZE, MATERIAL_TILE_SIZE, 1)]
void main(uint3 tile : SV_GroupID, uint3 pixel : SV_DispatchThreadID, uint thread : SV_GroupIndex) {
    found[thread] = 0;
    GroupMemoryBarrierWithGroupSync();
    uint material = getMaterial(int2(pixel.xy));
    if (material == 0 || !isFirst(material)) {
        return;
    }
    uint arguments = (material - 1) * ARGUMENTS_SIZE;
#ifdef COUNT
    InterlockedAdd(m_MaterialArguments[arguments + VERTEX_COUNT], 6);
#else
    uint index;
    InterlockedAdd(m_MaterialArguments[arguments + WRITTEN], 1, index);
    m_Tiles[m_MaterialArguments[arguments + FIRST_VERTEX] / 6 + index] = tile.x | tile.y << 16;
#endif
}

#else

[shader("compute")]
[numthreads(1, 1, 1)]
void main() {
    uint next = 0;
    for (uint i = 0; i < m_MaterialCount; i++) {
        uint arguments = i * ARGUMENTS_SIZE;
        m_MaterialArguments[arguments + INSTANCE_COUNT] = 1;
        m_MaterialArguments[arguments + FIRST_VERTEX] = next;
        next += m_MaterialArguments[arguments + VERTEX_COUNT];
    }
}

#endif
