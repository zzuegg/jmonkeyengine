/**
 * Finds the point of a mesh that is visible in a pixel, for materials that are
 * evaluated after all objects have been drawn.
 *
 * A technique for this has the name "VisibilityGBuffer". It draws the
 * squares of the screen that show the material, and the depth test selects its
 * pixels in them.
 * The material definition needs the parameters VisibilityGeometry, VisibilityPoses,
 * VisibilityInstances, VisibilityMeshlets, VisibilityTriangles, VisibilityTiles
 * (all ShaderStorageBufferObject), VisibilityTexture (Texture2D) and
 * VisibilityMaterial (Int). The technique defines EXPLICIT_GRADIENTS by
 * VisibilityTexture. It names defines RASTER_ONLY_... for parameters that it
 * doesn't support, and objects that use one are drawn as usual.
 *
 * Holes are already cut out where the technique runs. They are where the alpha
 * of the parameters BaseColor and BaseColorMap, or Diffuse (with
 * UseMaterialColors) and DiffuseMap, and of the vertices with UseVertexColor,
 * is less than AlphaDiscardThreshold. If a material calculates
 * its opacity in another way, it needs the define RASTER_ONLY_ALPHA for
 * AlphaDiscardThreshold.
 */
module VisibilitySurface;

import Common.ShaderLib.World;
import Common.ShaderLib.Visibility;

StructuredBuffer<Instance> m_VisibilityInstances;
StructuredBuffer<VisibleMeshlet> m_VisibilityMeshlets;
StructuredBuffer<uint> m_VisibilityTriangles;
StructuredBuffer<uint> m_VisibilityTiles;
Sampler2D<uint> m_VisibilityTexture;
uniform int m_VisibilityMaterial;

/** Returns the position of a vertex of the squares that show the material. */
public float4 getMaterialVertex(uint index) {
    uint tile = m_VisibilityTiles[index / 6];
    // The corners 0, 1, 2 and 2, 1, 3.
    uint corner = index % 6;
    corner = corner < 3 ? corner : corner == 3 ? 2 : corner == 4 ? 1 : 3;
    int width, height;
    m_VisibilityTexture.GetDimensions(width, height);
    float2 pixel = (uint2(tile & 0xffff, tile >> 16) + uint2(corner & 1, corner >> 1)) * MATERIAL_TILE_SIZE;
    return float4(pixel / float2(width, height) * 2 - 1, m_VisibilityMaterial / 65536.0 * 2 - 1, 1);
}

struct Barycentrics {
    float3 value;
    float3 dx;
    float3 dy;
    /** Whether the corners are in counterclockwise order on the screen. */
    bool isFront;

    float3 mix(float3 values[3]) {
        return values[0] * value.x + values[1] * value.y + values[2] * value.z;
    }

    float3 mixDx(float3 values[3]) {
        return values[0] * dx.x + values[1] * dx.y + values[2] * dx.z;
    }

    float3 mixDy(float3 values[3]) {
        return values[0] * dy.x + values[1] * dy.y + values[2] * dy.z;
    }
};

/**
 * Finds where a pixel is in a triangle. This works for vertices behind the
 * camera too.
 */
Barycentrics findBarycentrics(float4 clip[3], float2 position, float2 pixelSize) {
    // The corners relative to the pixel, times w. Small numbers keep this exact.
    float3 x = float3(clip[0].x, clip[1].x, clip[2].x);
    float3 y = float3(clip[0].y, clip[1].y, clip[2].y);
    float3 w = float3(clip[0].w, clip[1].w, clip[2].w);
    x -= position.x * w;
    y -= position.y * w;
    // Each is the barycentric coordinate divided by w, times the same factor.
    float3 edge = x.yzx * y.zxy - x.zxy * y.yzx;
    float3 edgeDx = (w.zxy * y.yzx - w.yzx * y.zxy) * pixelSize.x;
    float3 edgeDy = (w.yzx * x.zxy - w.zxy * x.yzx) * pixelSize.y;
    float sum = edge.x + edge.y + edge.z;
    float scale = sum == 0 ? 0 : 1 / sum;

    Barycentrics result;
    result.isFront = sum >= 0;
    result.value = sum == 0 ? 1.0 / 3 : edge * scale;
    result.dx = (edgeDx - result.value * (edgeDx.x + edgeDx.y + edgeDx.z)) * scale;
    result.dy = (edgeDy - result.value * (edgeDy.x + edgeDy.y + edgeDy.z)) * scale;
    return result;
}

float4 unpackColor(uint packed) {
    return float4(packed & 0xff, packed >> 8 & 0xff, packed >> 16 & 0xff, packed >> 24) / 255;
}

/** The visible point, with directions in world space whose length is not 1. */
public struct VisiblePoint {
    public float3 position;
    /** Where the point was in the previous frame. For plants, where it is now. */
    public float3 previousPosition;
    public float3 normal;
    public float3 normalDx;
    public float3 normalDy;
    /** The side of the bitangent is in w. */
    public float4 tangent;
    public float2 texCoord;
    public float2 texCoordDx;
    public float2 texCoordDy;
    public float4 color;
    /** False on the back of the mesh. */
    public bool isFrontFace;
    /** The random number of a plant, from 0 to 1, see Vegetation.glsllib. */
    public float plantRank;
};

/**
 * Finds the point that is visible in a pixel.
 *
 * @param pixel SV_Position.xy
 */
public VisiblePoint loadVisiblePoint(float2 pixel) {
    DrawnTriangle triangle = DrawnTriangle(m_VisibilityTexture.Load(int3(int2(pixel), 0)), m_VisibilityTriangles);
    int width, height;
    m_VisibilityTexture.GetDimensions(width, height);
    float2 pixelSize = 2.0 / float2(width, height);

    VisibleMeshlet visible = m_VisibilityMeshlets[triangle.visible];
    Instance instance = loadInstance(m_VisibilityInstances, visible);
    Meshlet meshlet = Meshlet(visible.meshlet);
    uint3 corners = triangle.corners(meshlet, m_VisibilityTriangles);

    // A normal is the cross product of two directions on the surface.
    float3 cofactors[3];
    cofactors[0] = cross(instance.world[1].xyz, instance.world[2].xyz);
    cofactors[1] = cross(instance.world[2].xyz, instance.world[0].xyz);
    cofactors[2] = cross(instance.world[0].xyz, instance.world[1].xyz);
    float side = dot(instance.world[0].xyz, cofactors[0]) < 0 ? -1 : 1;
    bool isPlant = (instance.flags & PLANTS) != 0;
    Optional<PlantState> plant = none;
    if (isPlant) {
        plant = PlantState(instance);
    }

    float4 clip[3];
    float3 positions[3];
    float3 previousPositions[3];
    float3 normals[3];
    float3 tangents[3];
    float3 texCoords[3];
    float4 colors[3];
    float bitangentSide = 1;
    [ForceUnroll]
    for (int i = 0; i < 3; i++) {
        uint vertex = meshlet.vertex(corners[i]);
        float3 position = loadFloat3(instance.positions + vertex * 3);
        VertexPose pose = VertexPose(instance, instance.pose, vertex);
        VertexPose previousPose = VertexPose(instance, instance.previousPose, vertex);
        positions[i] = transformPoint(instance.world, pose.movePoint(position));
        previousPositions[i] = transformPoint(instance.previousWorld, previousPose.movePoint(position));
        clip[i] = mul(g_ViewProjectionMatrix, float4(positions[i], 1));

        uint attributes = instance.attributes + vertex * 5;
        float3 normal = pose.moveVector(unpackDirection(m_VisibilityGeometry[attributes]));
        uint packedTangent = m_VisibilityGeometry[attributes + 1];
        float3 tangent = pose.moveVector(unpackDirection(packedTangent & ~1u));
        normals[i] = normalize(side * float3(dot(cofactors[0], normal), dot(cofactors[1], normal),
                dot(cofactors[2], normal)));
        tangents[i] = normalize(side * float3(dot(cofactors[0], tangent), dot(cofactors[1], tangent),
                dot(cofactors[2], tangent)));
        bitangentSide = (packedTangent & 1) != 0 ? -1 : 1;
        texCoords[i] = float3(asfloat(m_VisibilityGeometry[attributes + 2]),
                asfloat(m_VisibilityGeometry[attributes + 3]), 0);
        colors[i] = unpackColor(m_VisibilityGeometry[attributes + 4]);
        if (isPlant) {
            PlantVertex placed = plant.value.place(instance, vertex);
            positions[i] = placed.position;
            previousPositions[i] = placed.position;
            normals[i] = placed.normal;
            tangents[i] = normalize(transformVector(instance.world, tangent));
            clip[i] = mul(g_ViewProjectionMatrix, float4(placed.position, 1));
            if (instance.skin != 0) {
                colors[i].rgb = loadFloat3(instance.skin + vertex * BLADE_SIZE + 2);
            }
        }
    }

    Barycentrics at = findBarycentrics(clip, pixel * pixelSize - 1, pixelSize);
    VisiblePoint point;
    point.position = at.mix(positions);
    point.previousPosition = at.mix(previousPositions);
    point.normal = at.mix(normals);
    point.normalDx = at.mixDx(normals);
    point.normalDy = at.mixDy(normals);
    point.tangent = float4(at.mix(tangents), bitangentSide);
    point.texCoord = at.mix(texCoords).xy;
    point.texCoordDx = at.mixDx(texCoords).xy;
    point.texCoordDy = at.mixDy(texCoords).xy;
    // A negative scale swaps the front and back of triangles.
    point.isFrontFace = at.isFront == (side > 0);
    point.plantRank = isPlant ? plant.value.rank : 0;
    point.color = colors[0] * at.value.x + colors[1] * at.value.y + colors[2] * at.value.z;
    return point;
}
