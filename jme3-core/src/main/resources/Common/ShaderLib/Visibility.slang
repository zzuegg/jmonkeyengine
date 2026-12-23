/**
 * The data that VisibilityScene keeps on the GPU, and how to read it.
 *
 * Keep the layouts in sync with VisibilityScene.java and GeometryPool.java.
 */
module Visibility;

/**
 * One object, or a group of PLANTS. The rows of the matrices go from mesh to
 * world space. Read it with loadInstance().
 */
public struct Instance {
    public float4 world[3];
    public float4 previousWorld[3];
    /** Where the vertices of the mesh start in m_VisibilityGeometry. */
    public uint positions;
    public uint attributes;
    public uint material;
    public uint flags;
    /** Where the matrices of the bones start in m_VisibilityPoses, for SKINNED. See POSE_LIST. */
    public uint pose;
    public uint previousPose;
    /** Where the bones and weights of the vertices start in m_VisibilityGeometry. */
    public uint skin;
    /** Where the joints start that a POSE_LIST counts from. */
    public uint joints;
    // PLANTS use some of them for something else:
    // previousPose: where the PlantGroup is in m_VisibilityPoses
    // skin: where the data of the blades of grass is in m_VisibilityGeometry, or 0
    // joints: where the matrices of the plants are there, and after loadInstance() that of the plant
};

/** Drop the triangles that face away from the camera. */
public static const uint CULL_BACK_FACES = 1;
/** The transform mirrors the object, which reverses the order of the corners. */
public static const uint MIRRORED = 2;
/** The material has holes where its opacity is low. */
public static const uint MASKED = 4;
/** Bones move the vertices. */
public static const uint SKINNED = 8;
/**
 * The pose is a mixture of up to four others. instance.pose is where they are
 * listed: two rows with two of them each, xy = first joints, zw = weights.
 */
public static const uint POSE_LIST = 16;
/** The joints of the POSE_LIST are in m_VisibilityGeometry, because they never change. */
public static const uint BAKED = 32;
/** Many plants of the vegetation of jme3-terrain, which move in the wind. */
public static const uint PLANTS = 64;

/** What decides where a material has holes. */
public struct Mask {
    /** The number of the texture with the opacity, or NO_TEXTURE. */
    public uint texture;
    /** Pixels with less opacity are holes. */
    public float threshold;
    /** The opacity of the material, which is multiplied with that of the texture. */
    public float opacity;
    /** MASK_VERTEX_COLOR and MASK_SHARPEN. */
    public uint flags;
};

/** Multiply the opacity of the vertices too. */
public static const uint MASK_VERTEX_COLOR = 1;
/** Leaves would become thinner in the distance, because the smaller mipmaps are blurred. */
public static const uint MASK_SHARPEN = 2;

public static const uint NO_TEXTURE = 0xffffffff;

/** A meshlet of one object that will be drawn. */
public struct VisibleMeshlet {
    public uint instance;
    /** Where the meshlet starts in m_VisibilityGeometry. */
    public uint meshlet;
    /** Which of the PLANTS. */
    public uint plant;
};

/** Meshlets have up to 64 vertices, so an index holds the visible meshlet above 6 bits. */
public static const uint VERTEX_BITS = 6;

/**
 * Mesh shaders draw no list of triangles. Then the number of a triangle holds
 * the visible meshlet above these bits, and the list contains only NO_LIST.
 */
public static const uint TRIANGLE_BITS = 7;
public static const uint NO_LIST = 0xffffffff;

/** Everything about all meshes, in units of 4 bytes. */
public StructuredBuffer<uint> m_VisibilityGeometry;

/** The matrices of the bones of all objects, with three rows for each. */
public StructuredBuffer<float4> m_VisibilityPoses;

public float3 loadFloat3(uint address) {
    return asfloat(uint3(m_VisibilityGeometry[address], m_VisibilityGeometry[address + 1], m_VisibilityGeometry[address + 2]));
}

public float4 loadFloat4(uint address) {
    return float4(loadFloat3(address), asfloat(m_VisibilityGeometry[address + 3]));
}

/** See MeshletData.java for the meaning. */
public struct Meshlet {
    public uint address;

    public __init(uint address) {
        this.address = address;
    }

    public uint vertexCount() { return m_VisibilityGeometry[address + 2] & 0xffff; }
    public uint triangleCount() { return m_VisibilityGeometry[address + 2] >> 16; }
    public float4 boundingSphere() { return loadFloat4(address + 4); }
    public float4 cone() { return loadFloat4(address + 8); }
    public float4 lodSphere() { return loadFloat4(address + 12); }
    public float4 parentLodSphere() { return loadFloat4(address + 16); }
    public float lodError() { return asfloat(m_VisibilityGeometry[address + 20]); }
    public float parentLodError() { return asfloat(m_VisibilityGeometry[address + 21]); }

    /** Returns where the list of the bones that move the meshlet is, starting with their number. */
    public uint bones() { return m_VisibilityGeometry[address + 22]; }

    /** Returns the vertex of the mesh that a vertex of the meshlet refers to. */
    public uint vertex(uint index) { return m_VisibilityGeometry[m_VisibilityGeometry[address] + index]; }

    /** Returns the three vertices of the meshlet that form a triangle. */
    public uint3 triangle(uint index) {
        uint corners = m_VisibilityGeometry[m_VisibilityGeometry[address + 1] + index];
        return uint3(corners & 0xff, corners >> 8 & 0xff, corners >> 16 & 0xff);
    }
};

public float3 transformPoint(float4 rows[3], float3 position) {
    float4 p = float4(position, 1);
    return float3(dot(rows[0], p), dot(rows[1], p), dot(rows[2], p));
}

public float3 transformVector(float4 rows[3], float3 vector) {
    return float3(dot(rows[0].xyz, vector), dot(rows[1].xyz, vector), dot(rows[2].xyz, vector));
}

/** The rows of a matrix that doesn't project. */
public struct Rows {
    public float4 values[3];
};

/**
 * Returns the matrix of a bone.
 *
 * @param pose instance.pose or instance.previousPose
 */
public Rows loadBone(Instance instance, uint pose, uint bone) {
    Rows result;
    if ((instance.flags & POSE_LIST) == 0) {
        uint row = pose + bone * 3;
        result.values[0] = m_VisibilityPoses[row];
        result.values[1] = m_VisibilityPoses[row + 1];
        result.values[2] = m_VisibilityPoses[row + 2];
        return result;
    }
    result.values[0] = 0;
    result.values[1] = 0;
    result.values[2] = 0;
    for (uint i = 0; i < 4; i++) {
        float4 list = m_VisibilityPoses[pose + (i >> 1)];
        float weight = list[2 + (i & 1)];
        if (weight == 0) {
            continue;
        }
        uint row = (uint(list[i & 1]) + bone) * 3;
        if ((instance.flags & BAKED) != 0) {
            uint address = instance.joints + row * 4;
            result.values[0] += loadFloat4(address) * weight;
            result.values[1] += loadFloat4(address + 4) * weight;
            result.values[2] += loadFloat4(address + 8) * weight;
        } else {
            row += instance.joints;
            result.values[0] += m_VisibilityPoses[row] * weight;
            result.values[1] += m_VisibilityPoses[row + 1] * weight;
            result.values[2] += m_VisibilityPoses[row + 2] * weight;
        }
    }
    return result;
}

/** Where the bones have moved a vertex. */
public struct VertexPose {
    float4 rows[3];
    /** Vertices can have no bones. */
    bool isMoved;

    /**
     * @param pose the first matrix, instance.pose or instance.previousPose
     */
    public __init(Instance instance, uint pose, uint vertex) {
        isMoved = false;
        rows[0] = 0;
        rows[1] = 0;
        rows[2] = 0;
        if ((instance.flags & SKINNED) == 0) {
            return;
        }
        // Four numbers with 16 bits each for the bones, then the same for their weights.
        uint address = instance.skin + vertex * 4;
        float sum = 0;
        [ForceUnroll]
        for (int i = 0; i < 4; i++) {
            uint shift = (i & 1) * 16;
            float weight = m_VisibilityGeometry[address + 2 + (i >> 1)] >> shift & 0xffff;
            if (weight == 0) {
                if (i == 0) {
                    return;
                }
                continue;
            }
            Rows bone = loadBone(instance, pose, m_VisibilityGeometry[address + (i >> 1)] >> shift & 0xffff);
            rows[0] += bone.values[0] * weight;
            rows[1] += bone.values[1] * weight;
            rows[2] += bone.values[2] * weight;
            sum += weight;
        }
        rows[0] /= sum;
        rows[1] /= sum;
        rows[2] /= sum;
        isMoved = true;
    }

    public float3 movePoint(float3 position) {
        return isMoved ? transformPoint(rows, position) : position;
    }

    public float3 moveVector(float3 vector) {
        return isMoved ? transformVector(rows, vector) : vector;
    }
};

/** Returns the position of a vertex in mesh space, after its bones have moved it. */
public float3 loadPosition(Instance instance, uint vertex) {
    return VertexPose(instance, instance.pose, vertex).movePoint(loadFloat3(instance.positions + vertex * 3));
}

public float3 unpackDirection(uint packed) {
    int2 bits = int2(int(packed << 16) >> 16, int(packed) >> 16);
    float2 p = max(float2(bits) / 32767, -1);
    float3 n = float3(p, 1 - abs(p.x) - abs(p.y));
    if (n.z < 0) {
        n.xy = (1 - abs(n.yx)) * float2(n.x >= 0 ? 1 : -1, n.y >= 0 ? 1 : -1);
    }
    return normalize(n);
}

// Plants. This has to place them where Vegetation.vert and Vegetation.glsllib in jme3-terrain do
// it, which draw them in all other passes.

/** What all plants of an instance with the flag PLANTS share. */
struct PlantGroup {
    /** The camera that the levels of detail are centered on. */
    float3 center;
    /** The height of the model. */
    float height;
    /** Where this level of detail fades in and out: start and inverse range of both. */
    float4 lod;
    /** Where plants begin to disappear, and the inverse range. */
    float2 thinning;
    /** The width of a pixel at a distance of 1, or 0 with a parallel projection. */
    float pixelSize;
    /** The direction, the strength and the time. */
    float4 wind;
    /** The offset and the inverse size. */
    float3 gusts;
    /** How far the wind bends the plant, sways its branches and flutters its leaves. */
    float3 response;
    float3 eye;

    __init(uint row) {
        float4 values = m_VisibilityPoses[row];
        center = values.xyz;
        height = values.w;
        lod = m_VisibilityPoses[row + 1];
        values = m_VisibilityPoses[row + 2];
        thinning = values.xy;
        pixelSize = values.z;
        wind = m_VisibilityPoses[row + 3];
        values = m_VisibilityPoses[row + 4];
        gusts = values.xyz;
        response.x = values.w;
        values = m_VisibilityPoses[row + 5];
        eye = values.xyz;
        response.y = values.w;
        response.z = m_VisibilityPoses[row + 6].x;
    }
};

float hashCell(int2 cell) {
    uint2 q = uint2(cell) * uint2(1597334677u, 3812015801u);
    uint n = (q.x ^ q.y) * 1597334677u;
    return float(n >> 8) * (1.0 / 16777215.0);
}

float getGustNoise(float2 position) {
    int2 cell = int2(floor(position));
    float2 f = frac(position);
    f = f * f * (3 - 2 * f);
    return lerp(lerp(hashCell(cell), hashCell(cell + int2(1, 0)), f.x),
            lerp(hashCell(cell + int2(0, 1)), hashCell(cell + int2(1, 1)), f.x), f.y);
}

public struct PlantVertex {
    public float3 position;
    public float3 normal;
};

/**
 * For each vertex of grass: how far it is from the middle of the blade, half the width of the blade, and
 * the color. Before the first is the largest half width.
 */
public static const uint BLADE_SIZE = 5;
/** Blades never get wider than this. */
static const float LARGEST_WIDTH = 5;

/** One plant at this moment. */
public struct PlantState {
    PlantGroup group;
    public float3 origin;
    public float scale;
    /** Plants with a high rank disappear first in the distance. It also serves as a random number. */
    public float rank;
    /** From 0, where the plant has disappeared, to 1. */
    public float size;
    /** How much of the level of detail has faded in and out. */
    public float2 fade;
    /** The part of the plants that is left at this distance. */
    float density;
    float gust;
    float bend;
    float3 groundNormal;

    /**
     * @param instance from loadInstance()
     */
    public __init(Instance instance) {
        group = PlantGroup(instance.previousPose);
        origin = float3(instance.world[0].w, instance.world[1].w, instance.world[2].w);
        rank = asfloat(m_VisibilityGeometry[instance.joints + 3]);
        scale = asfloat(m_VisibilityGeometry[instance.joints + 15]);

        float distance = length(group.center - origin);
        fade = saturate((float2(distance) - group.lod.xz) * group.lod.yw);
        float far = saturate((distance - group.thinning.x) * group.thinning.y);
        density = (1 - far) * (1 - far);
        size = fade.x <= 0 || fade.y >= 1 ? 0 : saturate((1.1 * density - rank) * 10);

        float2 slope = float2(asfloat(m_VisibilityGeometry[instance.joints + 7]),
                asfloat(m_VisibilityGeometry[instance.joints + 11]));
        groundNormal = float3(slope.x, sqrt(max(1 - dot(slope, slope), 0)), slope.y);

        gust = 0;
        bend = 0;
        if (any(group.response != 0)) {
            float2 gustPosition = (origin.xz - group.gusts.xy) * group.gusts.z;
            gust = 0.7 * getGustNoise(gustPosition) + 0.3 * getGustNoise(3.1 * gustPosition + 17);
            bend = 0.25 + 1.5 * gust * gust + 0.3 * gust * sin(1.7 * group.wind.w + getPhase());
        }
    }

    float getPhase() {
        return 6.2832 * frac(rank * 37);
    }

    /** Returns whether some pixels belong to another level of detail. */
    bool isFading() {
        return fade.x < 1 || fade.y > 0;
    }

    /**
     * Moves a vertex in the wind.
     *
     * @param position relative to the root of the plant, in world space
     */
    float3 applyWind(float3 position, float3 normal) {
        float strength = group.wind.z;
        float time = group.wind.w;
        float phase = getPhase();
        float height = group.height * scale;
        float up = max(position.y, 0) / height;
        float2 lean = group.wind.xy * (bend * strength * group.response.x * height * up * up);
        float reach = length(position.xz);
        float side = dot(position.xz, float2(1.3, 1.7)) / max(reach, 0.01);
        float sway = strength * group.response.y * (0.3 + gust) * 0.04 * reach * sin(2.3 * time + phase + side);
        float flutter = strength * group.response.z * (0.3 + gust) * 0.03
                * sin(8.9 * time + phase + dot(position, float3(5.1, 3.7, 4.3)));
        float3 bent = position + float3(lean.x, sway, lean.y);
        return bent * (length(position) / max(length(bent), 1e-4)) + normal * flutter;
    }

    /**
     * Returns how far the wind moves any vertex in a sphere at most.
     *
     * @param center relative to the root of the plant, in world space
     */
    public float getLargestMotion(float3 center, float radius) {
        float strength = abs(group.wind.z);
        float height = group.height * scale;
        float up = max(center.y + radius, 0) / height;
        float lean = length(group.wind.xy) * abs(bend * group.response.x) * strength * height * up * up;
        float sway = strength * abs(group.response.y) * (0.3 + gust) * 0.04 * (length(center.xz) + radius);
        float flutter = strength * abs(group.response.z) * (0.3 + gust) * 0.03;
        // Bringing the vertex back to its distance from the root moves it as far again at most,
        // and it can't get to more than the other side of the root.
        return 2 * min(lean + sway, length(center) + radius) + flutter;
    }

    /** Returns how far a blade of grass can grow to the side, in mesh space. */
    public float getLargestWidening(Instance instance) {
        return instance.skin == 0 ? 0
                : (LARGEST_WIDTH - 1) * asfloat(m_VisibilityGeometry[instance.skin - 1]);
    }

    /** Returns where a vertex is in world space. */
    public PlantVertex place(Instance instance, uint vertex) {
        float3 position = loadFloat3(instance.positions + vertex * 3);
        uint attributes = instance.attributes + vertex * 5;
        float3 normal = unpackDirection(m_VisibilityGeometry[attributes]);
        bool isBlade = instance.skin != 0;
        if (isBlade) {
            // Fewer blades must cover the same area. Those thinner than a pixel would flicker.
            float2 side = asfloat(uint2(m_VisibilityGeometry[instance.skin + vertex * BLADE_SIZE],
                    m_VisibilityGeometry[instance.skin + vertex * BLADE_SIZE + 1]));
            float width = clamp(rsqrt(max(density, 0.01)), 1, 3.5);
            float pixel = group.pixelSize * length(group.eye - origin);
            width = max(width, min(0.6 * pixel / (side.y * scale), LARGEST_WIDTH));
            float3 tangent = unpackDirection(m_VisibilityGeometry[attributes + 1] & ~1u);
            position += tangent * (side.x * (width - 1));
        }
        position = transformVector(instance.world, position) * size;
        normal = transformVector(instance.world, normal) / scale;
        if (isBlade) {
            normal = dot(normal, group.eye - origin - position) < 0 ? -normal : normal;
            // In the distance, single blades are too small to be lit one by one.
            normal = lerp(normalize(normal), groundNormal, 0.65 + 0.3 * (1 - density));
        }
        PlantVertex result;
        result.normal = normalize(normal);
        if (any(group.response != 0)) {
            position = applyWind(position, result.normal);
        }
        result.position = origin + position;
        return result;
    }
};

/**
 * Returns the instance that a meshlet belongs to. For one of many plants, this has its own transform,
 * and the flag MASKED if it is fading.
 */
public Instance loadInstance(StructuredBuffer<Instance> instances, VisibleMeshlet visible) {
    Instance instance = instances[visible.instance];
    if ((instance.flags & PLANTS) == 0) {
        return instance;
    }
    instance.joints += visible.plant * 16;
    float3 x = loadFloat3(instance.joints);
    float3 y = loadFloat3(instance.joints + 4);
    float3 z = loadFloat3(instance.joints + 8);
    float3 origin = loadFloat3(instance.joints + 12);
    instance.world[0] = float4(x.x, y.x, z.x, origin.x);
    instance.world[1] = float4(x.y, y.y, z.y, origin.y);
    instance.world[2] = float4(x.z, y.z, z.z, origin.z);
    if ((instance.flags & MASKED) == 0 && PlantState(instance).isFading()) {
        instance.flags |= MASKED;
    }
    return instance;
}

/** Returns where a vertex is in world space. */
public float3 loadWorldPosition(Instance instance, uint vertex) {
    if ((instance.flags & PLANTS) != 0) {
        return PlantState(instance).place(instance, vertex).position;
    }
    return transformPoint(instance.world, loadPosition(instance, vertex));
}

/** A triangle that was drawn. */
public struct DrawnTriangle {
    /** The index in the list of visible meshlets. */
    public uint visible;
    /** The corners in the list of triangles, or if hasList is false, the triangle of the meshlet. */
    uint place;
    uint firstCorner;
    bool hasList;

    /**
     * @param number what the visibility buffer contains
     */
    public __init(uint number, StructuredBuffer<uint> list) {
        hasList = list[0] != NO_LIST;
        if (hasList) {
            place = number * 3;
            uint first = list[place];
            visible = first >> VERTEX_BITS;
            firstCorner = first & ((1u << VERTEX_BITS) - 1);
        } else {
            visible = number >> TRIANGLE_BITS;
            place = number & ((1u << TRIANGLE_BITS) - 1);
            firstCorner = 0;
        }
    }

    /** Returns the three vertices of the meshlet. */
    public uint3 corners(Meshlet meshlet, StructuredBuffer<uint> list) {
        if (!hasList) {
            return meshlet.triangle(place);
        }
        uint2 others = uint2(list[place + 1], list[place + 2]) & ((1u << VERTEX_BITS) - 1);
        return uint3(firstCorner, others);
    }
};

/**
 * Tests whether a triangle can cover the center of a pixel.
 *
 * @param flags those of the instance
 */
public bool isTriangleVisible(float4 a, float4 b, float4 c, uint flags, float2 viewportSize) {
    if ((flags & CULL_BACK_FACES) != 0) {
        float facing = determinant(float3x3(a.xyw, b.xyw, c.xyw));
        if (((flags & MIRRORED) != 0 ? -facing : facing) <= 0) {
            return false;
        }
    }
    if (a.w <= 0 || b.w <= 0 || c.w <= 0) {
        return true; // crosses the plane of the camera
    }
    // Pixel centers are at integers here.
    float2 pa = (a.xy / a.w * 0.5 + 0.5) * viewportSize - 0.5;
    float2 pb = (b.xy / b.w * 0.5 + 0.5) * viewportSize - 0.5;
    float2 pc = (c.xy / c.w * 0.5 + 0.5) * viewportSize - 0.5;
    // Rasterizers move vertices by up to half of 1/256 of a pixel.
    float2 low = min(pa, min(pb, pc)) - 1.0 / 256;
    float2 high = max(pa, max(pb, pc)) + 1.0 / 256;
    return all(high >= 0) && all(low <= viewportSize - 1) && all(ceil(low) <= floor(high));
}

/** Returns a position in mesh space, for a matrix that has an inverse. */
public float3 inverseTransformPoint(float4 rows[3], float3 position) {
    float3 p = position - float3(rows[0].w, rows[1].w, rows[2].w);
    float3 x = cross(rows[1].xyz, rows[2].xyz);
    float3 y = cross(rows[2].xyz, rows[0].xyz);
    float3 z = cross(rows[0].xyz, rows[1].xyz);
    return (x * p.x + y * p.y + z * p.z) / dot(rows[0].xyz, x);
}

/** Returns the largest factor by which a matrix scales any direction. It must not skew, as in Transform. */
public float largestScale(float4 rows[3]) {
    float3 x = float3(rows[0].x, rows[1].x, rows[2].x);
    float3 y = float3(rows[0].y, rows[1].y, rows[2].y);
    float3 z = float3(rows[0].z, rows[1].z, rows[2].z);
    return sqrt(max(dot(x, x), max(dot(y, y), dot(z, z))));
}

// The arguments of the indirect commands, in one buffer.

/** Work groups for testing the meshlets that seemed hidden. */
public static const uint ARGS_RETEST = 0;
/** Work groups for the triangles of the first and second round. */
public static const uint ARGS_TRIANGLES = 3;
/** Indexed draws of the first and second round, for objects without holes. */
public static const uint ARGS_DRAW = 9;
public static const uint DRAW_INDEX_COUNT = 0;
public static const uint DRAW_FIRST_INDEX = 2;
public static const uint DRAW_SIZE = 5;
/** The number of visible meshlets, of both rounds together. */
public static const uint COUNT_VISIBLE = 19;
/** The number of those that were found in the first round. */
public static const uint COUNT_FIRST_ROUND = 20;
/** The number of meshlets that seemed hidden in the first round. */
public static const uint COUNT_HIDDEN = 21;
/** Like ARGS_DRAW, for objects with holes. */
public static const uint ARGS_DRAW_MASKED = 22;

// Mesh shaders draw the visible meshlets directly. Those with holes are in the
// second part of the list, and have numbers of their own.

/** Work groups for the first round, and then the second. Each has those without holes first. */
public static const uint ARGS_MESH = 32;
/** Like COUNT_VISIBLE and COUNT_FIRST_ROUND, for objects with holes. */
public static const uint COUNT_VISIBLE_MASKED = 44;
public static const uint COUNT_FIRST_ROUND_MASKED = 45;
/** Where the second part starts. */
public static const uint FIRST_MASKED_MESHLET = 46;

/** The size in pixels of the squares that materials are drawn in. */
public static const int MATERIAL_TILE_SIZE = 16;

/** Groups are laid out in rows, because no dimension can have more than 65535. */
public static const uint GROUPS_PER_ROW = 1024;

public uint3 groupRows(uint groups) {
    return uint3(min(groups, GROUPS_PER_ROW), (groups + GROUPS_PER_ROW - 1) / GROUPS_PER_ROW, 1);
}
