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
};

/** Drop the triangles that face away from the camera. */
public static const uint CULL_BACK_FACES = 1;
/** The transform mirrors the object, which reverses the order of the corners. */
public static const uint MIRRORED = 2;
/** The material has holes where its opacity is low. */
public static const uint MASKED = 4;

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

/** Everything about all meshes, in units of 4 bytes. */
public StructuredBuffer<uint> m_VisibilityGeometry;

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

    /** Returns the vertex of the mesh that a vertex of the meshlet refers to. */
    public uint vertex(uint index) { return m_VisibilityGeometry[m_VisibilityGeometry[address] + index]; }

    /** Returns the three vertices of the meshlet that form a triangle. */
    public uint3 triangle(uint index) {
        uint corners = m_VisibilityGeometry[m_VisibilityGeometry[address + 1] + index];
        return uint3(corners & 0xff, corners >> 8 & 0xff, corners >> 16 & 0xff);
    }
};

public float3 loadPosition(Instance instance, uint vertex) {
    return loadFloat3(instance.positions + vertex * 3);
}

public float3 transformPoint(float4 rows[3], float3 position) {
    float4 p = float4(position, 1);
    return float3(dot(rows[0], p), dot(rows[1], p), dot(rows[2], p));
}

public float3 transformVector(float4 rows[3], float3 vector) {
    return float3(dot(rows[0].xyz, vector), dot(rows[1].xyz, vector), dot(rows[2].xyz, vector));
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

/** The size in pixels of the squares that materials are drawn in. */
public static const int MATERIAL_TILE_SIZE = 16;

/** Groups are laid out in rows, because no dimension can have more than 65535. */
public static const uint GROUPS_PER_ROW = 1024;

public uint3 groupRows(uint groups) {
    return uint3(min(groups, GROUPS_PER_ROW), (groups + GROUPS_PER_ROW - 1) / GROUPS_PER_ROW, 1);
}
