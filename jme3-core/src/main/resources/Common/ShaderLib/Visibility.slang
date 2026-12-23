/**
 * The data that VisibilityScene keeps on the GPU, and how to read it.
 *
 * Keep the layouts in sync with VisibilityScene.java and GeometryPool.java.
 */
module Visibility;

/** One object. The rows of the matrices go from mesh to world space. */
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

/** What decides where a material has holes. */
public struct Mask {
    /** The number of the texture with the opacity, or NO_TEXTURE. */
    public uint texture;
    /** Pixels with less opacity are holes. */
    public float threshold;
    /** The opacity of the material, which is multiplied with that of the texture. */
    public float opacity;
    /** 1 to multiply the opacity of the vertices too. */
    public uint usesVertexColor;
};

public static const uint NO_TEXTURE = 0xffffffff;

/** A meshlet of one object that will be drawn. */
public struct VisibleMeshlet {
    public uint instance;
    /** Where the meshlet starts in m_VisibilityGeometry. */
    public uint meshlet;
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
