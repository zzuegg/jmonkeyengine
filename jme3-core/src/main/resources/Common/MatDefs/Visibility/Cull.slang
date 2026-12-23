import Common.ShaderLib.Depth;
import Common.ShaderLib.Visibility;
import Common.ShaderLib.World;

// Chooses the meshlets to draw. The first round takes what was visible in the
// previous frame. The second round, RETEST, tests the rest against the depth
// that the first round has drawn, so nothing appears a frame late.

struct Batch {
    uint instance;
    uint firstMeshlet;
    /** The number of meshlets, or for PLANTS the number of plants. */
    uint count;
    uint firstPlant;
};

StructuredBuffer<Instance> m_Instances;
StructuredBuffer<Batch> m_Batches;
RWStructuredBuffer<VisibleMeshlet> m_VisibleMeshlets;
RWStructuredBuffer<VisibleMeshlet> m_HiddenMeshlets;
RWStructuredBuffer<uint> m_Arguments;
Sampler2D<float> m_DepthPyramid;

uniform int m_BatchCount;
uniform float4 m_FrustumPlanes[6];
/** The camera that drew the depth pyramid, for reversed depth if the pyramid has it. */
uniform float4x4 m_PyramidViewProjection;
uniform int m_PyramidLevels;
/** The size in pixels of something as large as its distance. Negative without perspective. */
uniform float m_PixelsPerUnit;
/** The largest error of the chosen detail, in pixels. */
uniform float m_MaxPixelError;

static const uint MESHLET_SIZE = 24;
/** In the list of bones, for vertices that none of them moves. */
static const uint NO_BONE = 0xffff;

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

/** Returns the largest factor by which the matrix of a bone scales any direction, or a bit more. */
float largestBoneScale(float4 rows[3]) {
    // Several bones after each other can skew, unlike the transform of an object.
    float3 x = float3(rows[0].x, rows[1].x, rows[2].x);
    float3 y = float3(rows[0].y, rows[1].y, rows[2].y);
    float3 z = float3(rows[0].z, rows[1].z, rows[2].z);
    float xy = abs(dot(x, y));
    float yz = abs(dot(y, z));
    float zx = abs(dot(z, x));
    return sqrt(max(dot(x, x) + xy + zx, max(dot(y, y) + xy + yz, dot(z, z) + yz + zx)));
}

/** Returns a sphere around two others. */
float4 mergeSpheres(float4 a, float4 b) {
    float distance = length(b.xyz - a.xyz);
    if (distance + b.w <= a.w) {
        return a;
    }
    if (distance + a.w <= b.w) {
        return b;
    }
    float radius = 0.5 * (distance + a.w + b.w);
    return float4(a.xyz + (b.xyz - a.xyz) * ((radius - a.w) / distance), radius);
}

/**
 * Returns a sphere in world space around all vertices of a meshlet.
 *
 * @param rows the transform of the object, now or in the previous frame
 * @param pose the pose at the same time
 */
float4 getWorldSphere(Instance instance, float4 rows[3], uint pose, Meshlet meshlet) {
    float4 sphere = meshlet.boundingSphere();
    if ((instance.flags & SKINNED) != 0) {
        // A vertex is between the places where its bones alone would move it to.
        float4 bindSphere = sphere;
        uint list = meshlet.bones();
        uint count = m_VisibilityGeometry[list];
        for (uint i = 0; i < count; i++) {
            uint bone = m_VisibilityGeometry[list + 1 + i];
            float4 moved = bindSphere;
            if (bone != NO_BONE) {
                Rows boneRows = loadBone(instance, pose, bone);
                moved = float4(transformPoint(boneRows.values, bindSphere.xyz),
                        bindSphere.w * largestBoneScale(boneRows.values));
            }
            sphere = i == 0 ? moved : mergeSpheres(sphere, moved);
        }
    }
    return float4(transformPoint(rows, sphere.xyz), sphere.w * largestScale(rows));
}

/** Returns a sphere in world space around all vertices of a meshlet of a plant, however the wind moves them. */
float4 getPlantSphere(Instance instance, PlantState state, Meshlet meshlet) {
    float4 sphere = meshlet.boundingSphere();
    float scale = state.scale * state.size;
    float3 center = transformVector(instance.world, sphere.xyz) * state.size;
    float radius = (sphere.w + state.getLargestWidening(instance)) * scale;
    radius += state.getLargestMotion(center, radius);
    return float4(state.origin + center, radius * 1.001);
}

/** Tests whether all triangles face away from the camera. */
bool facesAway(Instance instance, Meshlet meshlet) {
    if ((instance.flags & CULL_BACK_FACES) == 0 || (instance.flags & (SKINNED | PLANTS)) != 0 || m_PixelsPerUnit < 0) {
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
    bool reversed = isDepthReversed();
    float nearest = reversed ? 0 : 1;
    for (int i = 0; i < 8; i++) {
        float3 corner = center + radius * float3((i & 1) != 0 ? 1 : -1, (i & 2) != 0 ? 1 : -1,
                (i & 4) != 0 ? 1 : -1);
        float4 clip = mul(m_PyramidViewProjection, float4(corner, 1));
        if (clip.w <= 0 || (reversed ? clip.z > clip.w : clip.z < -clip.w)) {
            return false; // reaches the camera
        }
        float3 ndc = clip.xyz / clip.w;
        float2 window = ndc.xy * 0.5 + 0.5;
        low = min(low, window);
        high = max(high, window);
        float depth = reversed ? ndc.z : ndc.z * 0.5 + 0.5;
        nearest = isDepthNearer(depth, nearest) ? depth : nearest;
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
    float farthest = reversed ? 1 : 0;
    for (int y = first.y; y <= last.y; y++) {
        for (int x = first.x; x <= last.x; x++) {
            float depth = m_DepthPyramid.Load(int3(x, y, level));
            farthest = isDepthNearer(farthest, depth) ? depth : farthest;
        }
    }
    return isDepthNearer(farthest, nearest);
}

void addVisible(VisibleMeshlet visible, uint flags) {
    uint slot;
#ifdef MESH_SHADERS
    if ((flags & MASKED) != 0) {
        InterlockedAdd(m_Arguments[COUNT_VISIBLE_MASKED], 1, slot);
        m_VisibleMeshlets[m_Arguments[FIRST_MASKED_MESHLET] + slot] = visible;
        return;
    }
#endif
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
    Instance instance = loadInstance(m_Instances, candidate);
    float4 sphere;
    if ((instance.flags & PLANTS) != 0) {
        sphere = getPlantSphere(instance, PlantState(instance), Meshlet(candidate.meshlet));
    } else {
        sphere = getWorldSphere(instance, instance.world, instance.pose, Meshlet(candidate.meshlet));
    }
    if (!isHidden(sphere.xyz, sphere.w)) {
        addVisible(candidate, instance.flags);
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
    bool isPlant = (m_Instances[batch.instance].flags & PLANTS) != 0;
    candidate.meshlet = batch.firstMeshlet + (isPlant ? 0 : thread * MESHLET_SIZE);
    candidate.plant = isPlant ? batch.firstPlant + thread : 0;
    Instance instance = loadInstance(m_Instances, candidate);
    Meshlet meshlet = Meshlet(candidate.meshlet);
    float scale = largestScale(instance.world);
    if (!hasRightDetail(instance, meshlet, scale) || facesAway(instance, meshlet)) {
        return;
    }
    float4 sphere;
    float4 previousSphere;
    if (isPlant) {
        PlantState state = PlantState(instance);
        if (state.size <= 0) {
            return;
        }
        sphere = getPlantSphere(instance, state, meshlet);
        // Where the wind has moved it since then is only a guess, but the second round finds the rest.
        previousSphere = sphere;
    } else {
        sphere = getWorldSphere(instance, instance.world, instance.pose, meshlet);
        previousSphere = getWorldSphere(instance, instance.previousWorld, instance.previousPose, meshlet);
    }
    if (!isInFrustum(sphere.xyz, sphere.w)) {
        return;
    }
    if (isHidden(previousSphere.xyz, previousSphere.w)) {
        uint slot;
        InterlockedAdd(m_Arguments[COUNT_HIDDEN], 1, slot);
        m_HiddenMeshlets[slot] = candidate;
        return;
    }
    addVisible(candidate, instance.flags);
#endif
}
