import Common.ShaderLib.Visibility;
import Common.ShaderLib.World;

// Chooses the meshlets to draw. The first round takes what was visible in the
// previous frame. The second round, RETEST, tests the rest against the depth
// that the first round has drawn, so nothing appears a frame late.

struct Batch {
    uint instance;
    uint firstMeshlet;
    uint count;
    uint unused;
};

StructuredBuffer<Instance> m_Instances;
StructuredBuffer<Batch> m_Batches;
RWStructuredBuffer<VisibleMeshlet> m_VisibleMeshlets;
RWStructuredBuffer<VisibleMeshlet> m_HiddenMeshlets;
RWStructuredBuffer<uint> m_Arguments;
Sampler2D<float> m_DepthPyramid;

uniform int m_BatchCount;
uniform float4 m_FrustumPlanes[6];
/** The camera that drew the depth pyramid. */
uniform float4x4 m_PyramidViewProjection;
uniform int m_PyramidLevels;
/** The size in pixels of something as large as its distance. Negative without perspective. */
uniform float m_PixelsPerUnit;
/** The largest error of the chosen detail, in pixels. */
uniform float m_MaxPixelError;

static const uint MESHLET_SIZE = 24;

bool isInFrustum(float3 center, float radius) {
    for (int i = 0; i < 6; i++) {
        if (dot(m_FrustumPlanes[i].xyz, center) - m_FrustumPlanes[i].w < -radius) {
            return false;
        }
    }
    return true;
}

/** Returns the size of an error on the screen, in pixels. */
float projectError(Instance instance, float scale, float4 sphere, float error) {
    if (m_PixelsPerUnit < 0) {
        return error * scale * -m_PixelsPerUnit;
    }
    float3 center = transformPoint(instance.world, sphere.xyz);
    float distance = length(center - g_CameraPosition) - sphere.w * scale;
    return distance <= 0 ? 1e30 : error * scale * m_PixelsPerUnit / distance;
}

bool hasRightDetail(Instance instance, Meshlet meshlet, float scale) {
    float error = meshlet.lodError();
    if (error > 0 && projectError(instance, scale, meshlet.lodSphere(), error) > m_MaxPixelError) {
        return false;
    }
    float parentError = meshlet.parentLodError();
    return parentError > 1e30
            || projectError(instance, scale, meshlet.parentLodSphere(), parentError) > m_MaxPixelError;
}

/** Tests whether all triangles face away from the camera. */
bool facesAway(Instance instance, Meshlet meshlet) {
    if ((instance.flags & CULL_BACK_FACES) == 0 || m_PixelsPerUnit < 0) {
        return false;
    }
    float4 cone = meshlet.cone();
    if (cone.w >= 1) {
        return false;
    }
    float4 sphere = meshlet.boundingSphere();
    // Mirroring reverses the order of the corners and the test, so the faces of the mesh count.
    float3 view = sphere.xyz - inverseTransformPoint(instance.world, g_CameraPosition);
    return dot(view, cone.xyz) >= cone.w * length(view) + sphere.w;
}

/** Tests whether something in front hides all of a sphere, which must be in the space of the matrix. */
bool isHidden(float3 center, float radius) {
    if (m_PyramidLevels == 0) {
        return false;
    }
    float2 low = 1;
    float2 high = 0;
    float nearest = 1;
    for (int i = 0; i < 8; i++) {
        float3 corner = center + radius * float3((i & 1) != 0 ? 1 : -1, (i & 2) != 0 ? 1 : -1,
                (i & 4) != 0 ? 1 : -1);
        float4 clip = mul(m_PyramidViewProjection, float4(corner, 1));
        if (clip.w <= 0 || clip.z < -clip.w) {
            return false; // reaches the camera
        }
        float3 window = clip.xyz / clip.w * 0.5 + 0.5;
        low = min(low, window.xy);
        high = max(high, window.xy);
        nearest = min(nearest, window.z);
    }
    low = saturate(low);
    high = saturate(high);

    // At this level, the box covers at most two texels in each direction.
    int width, height, levels;
    m_DepthPyramid.GetDimensions(0, width, height, levels);
    float2 size = (high - low) * float2(width, height);
    int level = clamp(int(ceil(log2(max(max(size.x, size.y), 1)))), 0, m_PyramidLevels - 1);
    int2 levelSize = max(int2(width, height) >> level, 1);
    int2 first = clamp(int2(low * levelSize), 0, levelSize - 1);
    int2 last = clamp(int2(high * levelSize), 0, levelSize - 1);
    float farthest = 0;
    for (int y = first.y; y <= last.y; y++) {
        for (int x = first.x; x <= last.x; x++) {
            farthest = max(farthest, m_DepthPyramid.Load(int3(x, y, level)));
        }
    }
    return nearest > farthest;
}

void addVisible(VisibleMeshlet visible) {
    uint slot;
    InterlockedAdd(m_Arguments[COUNT_VISIBLE], 1, slot);
    m_VisibleMeshlets[slot] = visible;
}

[shader("compute")]
[numthreads(64, 1, 1)]
void main(uint3 group : SV_GroupID, uint thread : SV_GroupIndex) {
    uint groupIndex = group.x + group.y * GROUPS_PER_ROW;
    VisibleMeshlet candidate;
#ifdef RETEST
    uint hidden = groupIndex * 64 + thread;
    if (hidden >= m_Arguments[COUNT_HIDDEN]) {
        return;
    }
    candidate = m_HiddenMeshlets[hidden];
    Instance instance = m_Instances[candidate.instance];
    float4 sphere = Meshlet(candidate.meshlet).boundingSphere();
    if (!isHidden(transformPoint(instance.world, sphere.xyz), sphere.w * largestScale(instance.world))) {
        addVisible(candidate);
    }
#else
    if (groupIndex >= m_BatchCount) {
        return;
    }
    Batch batch = m_Batches[groupIndex];
    if (thread >= batch.count) {
        return;
    }
    candidate.instance = batch.instance;
    candidate.meshlet = batch.firstMeshlet + thread * MESHLET_SIZE;
    Instance instance = m_Instances[candidate.instance];
    Meshlet meshlet = Meshlet(candidate.meshlet);
    float scale = largestScale(instance.world);
    if (!hasRightDetail(instance, meshlet, scale) || facesAway(instance, meshlet)) {
        return;
    }
    float4 sphere = meshlet.boundingSphere();
    if (!isInFrustum(transformPoint(instance.world, sphere.xyz), sphere.w * scale)) {
        return;
    }
    if (isHidden(transformPoint(instance.previousWorld, sphere.xyz),
            sphere.w * largestScale(instance.previousWorld))) {
        uint slot;
        InterlockedAdd(m_Arguments[COUNT_HIDDEN], 1, slot);
        m_HiddenMeshlets[slot] = candidate;
        return;
    }
    addVisible(candidate);
#endif
}
