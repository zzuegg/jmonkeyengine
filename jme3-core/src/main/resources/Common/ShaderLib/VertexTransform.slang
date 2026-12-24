/**
 * Moves vertices from the mesh to the screen, with morph targets, skinning and
 * instancing if the material uses them.
 *
 * A vertex shader takes a VertexTransform parameter beside its own inputs:
 *
 *     Varyings vertexMain(VertexInput input, VertexTransform transform) {
 *         float3 position = input.inPosition;
 *         transform.deform(position);
 *         output.position = transform.toClip(position);
 *
 * Defines: NUM_BONES, NUM_MORPH_TARGETS, NUM_TARGETS_BUFFERS, INSTANCING, and
 * JOINT_PALETTE or JOINT_PALETTE_MAP for the skinned instances of a CrowdNode,
 * with BAKED_JOINTS or BAKED_JOINTS_MAP if some of them play baked clips.
 * STREAMING_TERRAIN takes the vertices from the heights of a StreamingTerrain.
 */
module VertexTransform;

import Common.ShaderLib.World;
#ifdef STREAMING_TERRAIN
// Only the terrain library has this file, and materials that use it.
import Common.MatDefs.Terrain.StreamingTerrain;
#endif

#if defined(JOINT_PALETTE) || defined(JOINT_PALETTE_MAP)
// The joint matrices of all characters, in a buffer or a texture. A matrix is
// stored as its three upper rows, since the last one is always 0, 0, 0, 1.
#define SKINNED_INSTANCING
#ifdef JOINT_PALETTE
StructuredBuffer<float4> m_JointPalette;
#else
Sampler2D m_JointPaletteMap;
// Keep in sync with JointPalette.TEXTURE_WIDTH.
static const int JOINT_PALETTE_WIDTH = 1536;
#endif
#ifdef BAKED_JOINTS
StructuredBuffer<float4> m_BakedJoints;
#elif defined(BAKED_JOINTS_MAP)
Sampler2D m_BakedJointsMap;
#endif
#elif defined(NUM_BONES)
// In a block of its own, because 255 bones nearly fill the smallest maximum size.
cbuffer Bones {
    float4x4 m_BoneMatrices[NUM_BONES];
}
#endif

#if defined(NUM_MORPH_TARGETS) && defined(NUM_TARGETS_BUFFERS)
#define NUM_MORPH_BUFFERS (NUM_MORPH_TARGETS * NUM_TARGETS_BUFFERS)
// There are at most 16 vertex attributes, so 14 beside position and normal.
#if NUM_MORPH_BUFFERS > 14
#define NUM_USED_TARGETS (14 / NUM_TARGETS_BUFFERS)
#else
#define NUM_USED_TARGETS NUM_MORPH_TARGETS
#endif
uniform float m_MorphWeights[NUM_MORPH_TARGETS];
#else
#define NUM_MORPH_BUFFERS 0
#endif

public struct VertexTransform {
#if defined(NUM_BONES) || defined(SKINNED_INSTANCING)
    float4 inHWBoneWeight;
    float4 inHWBoneIndex;
#endif
#ifdef SKINNED_INSTANCING
    // x = first joint of the current pose, y = first joint of the previous pose,
    // z = 0 if these are poses, 1 for lists of samples of baked clips, 2 for
    // lists of poses to blend
    float4 inInstanceSkin;
#endif
#ifdef INSTANCING
    // Each element holds a column of the world matrix, and one component of the
    // rotation quaternion of the normals.
    float4 inInstanceData[4];
#endif
#if NUM_MORPH_BUFFERS > 0
    float3 inMorphTarget0;
#endif
#if NUM_MORPH_BUFFERS > 1
    float3 inMorphTarget1;
#endif
#if NUM_MORPH_BUFFERS > 2
    float3 inMorphTarget2;
#endif
#if NUM_MORPH_BUFFERS > 3
    float3 inMorphTarget3;
#endif
#if NUM_MORPH_BUFFERS > 4
    float3 inMorphTarget4;
#endif
#if NUM_MORPH_BUFFERS > 5
    float3 inMorphTarget5;
#endif
#if NUM_MORPH_BUFFERS > 6
    float3 inMorphTarget6;
#endif
#if NUM_MORPH_BUFFERS > 7
    float3 inMorphTarget7;
#endif
#if NUM_MORPH_BUFFERS > 8
    float3 inMorphTarget8;
#endif
#if NUM_MORPH_BUFFERS > 9
    float3 inMorphTarget9;
#endif
#if NUM_MORPH_BUFFERS > 10
    float3 inMorphTarget10;
#endif
#if NUM_MORPH_BUFFERS > 11
    float3 inMorphTarget11;
#endif
#if NUM_MORPH_BUFFERS > 12
    float3 inMorphTarget12;
#endif
#if NUM_MORPH_BUFFERS > 13
    float3 inMorphTarget13;
#endif

    /**
     * Applies morph targets and skinning, or the heights of streaming terrain.
     */
    public void deform(inout float3 position) {
        float3 normal = 0;
        float3 tangent = 0;
        deform(position, normal, tangent);
    }

    /**
     * Returns the texture coordinates of the vertex.
     *
     * @param position the position after {@link deform}
     * @param texCoord the coordinates in the mesh
     */
    public float2 getTexCoord(float3 position, float2 texCoord) {
#ifdef STREAMING_TERRAIN
        return getTerrainTexCoord(position);
#else
        return texCoord;
#endif
    }

    /**
     * Returns the position relative to the whole object, which differs from the
     * position in the mesh for streamed terrain.
     *
     * @param position the position after {@link deform}
     */
    public float3 toObject(float3 position) {
#ifdef STREAMING_TERRAIN
        return getTerrainLocalPosition(position);
#else
        return position;
#endif
    }

    public void deform(inout float3 position, inout float3 normal) {
        float3 tangent = 0;
        deform(position, normal, tangent);
    }

    public void deform(inout float3 position, inout float3 normal, inout float3 tangent) {
#ifdef STREAMING_TERRAIN
        // The mesh is a flat grid with a distance of 1 between its vertices.
        float2 gridVertex = position.xz;
        position = getTerrainPosition(gridVertex);
        normal = getTerrainNormal(gridVertex);
        tangent = normalize(float3(normal.y, -normal.x, 0));
#endif
        morph(position, normal, tangent);
#ifdef SKINNED_INSTANCING
        if (inHWBoneWeight.x != 0.0) {
            float3x4 joint = blendJoints(int(inInstanceSkin.x));
            position = mul(joint, float4(position, 1));
            normal = mul((float3x3) joint, normal);
            tangent = mul((float3x3) joint, tangent);
        }
#elif defined(NUM_BONES)
        if (inHWBoneWeight.x != 0.0) {
            float4x4 bone = m_BoneMatrices[int(inHWBoneIndex.x)] * inHWBoneWeight.x
                    + m_BoneMatrices[int(inHWBoneIndex.y)] * inHWBoneWeight.y
                    + m_BoneMatrices[int(inHWBoneIndex.z)] * inHWBoneWeight.z
                    + m_BoneMatrices[int(inHWBoneIndex.w)] * inHWBoneWeight.w;
            float4 skinned = mul(bone, float4(position, 1));
            position = skinned.xyz / skinned.w; // w is the sum of the weights
            normal = mul((float3x3) bone, normal);
            tangent = mul((float3x3) bone, tangent);
        }
#endif
    }

    /**
     * Returns the position in the world.
     */
    public float3 toWorld(float3 position) {
#ifdef INSTANCING
        return position.x * inInstanceData[0].xyz + position.y * inInstanceData[1].xyz
                + position.z * inInstanceData[2].xyz + inInstanceData[3].xyz;
#else
        return mul(g_WorldMatrix, float4(position, 1)).xyz;
#endif
    }

    /**
     * Tells whether the scale mirrors the object. That swaps the front and
     * back of its triangles.
     */
    public bool isMirrored() {
#ifdef INSTANCING
        return dot(cross(inInstanceData[0].xyz, inInstanceData[1].xyz), inInstanceData[2].xyz) < 0;
#else
        return determinant((float3x3) g_WorldMatrix) < 0;
#endif
    }

    /**
     * Returns the position relative to the camera.
     */
    public float3 toView(float3 position) {
#ifdef INSTANCING
        return mul(g_ViewMatrix, float4(toWorld(position), 1)).xyz;
#else
        return mul(g_WorldViewMatrix, float4(position, 1)).xyz;
#endif
    }

    /**
     * Returns the position on the screen, for SV_Position.
     */
    public float4 toClip(float3 position) {
#ifdef INSTANCING
        return mul(g_ViewProjectionMatrix, float4(toWorld(position), 1));
#else
        return mul(g_WorldViewProjectionMatrix, float4(position, 1));
#endif
    }

    /**
     * Rotates a normal to the world.
     */
    public float3 normalToWorld(float3 normal) {
#ifdef INSTANCING
        // The quaternion in inInstanceData can't hold a mirrored or uneven
        // scale, so this uses the cofactors of the world matrix. Their sign
        // turns around if the scale mirrors the object.
        float3 axisX = inInstanceData[0].xyz;
        float3 axisY = inInstanceData[1].xyz;
        float3 axisZ = inInstanceData[2].xyz;
        float3 cofactorX = cross(axisY, axisZ);
        float3 result = normal.x * cofactorX + normal.y * cross(axisZ, axisX)
                + normal.z * cross(axisX, axisY);
        float side = dot(axisX, cofactorX) < 0 ? -1 : 1;
        // Without a size along an axis, some normals have no direction. Meshes
        // without tangents have vectors of length 0.
        float size = length(result);
        return size > 0 ? result * (side / size) : normal;
#else
        return normalize(mul(g_WorldNormalMatrix, normal));
#endif
    }

    /**
     * Turns a tangent to the world. It lies in the surface, so it stretches with
     * it, unlike a normal. Meshes without tangents have vectors of length 0.
     */
    public float3 tangentToWorld(float3 tangent) {
#ifdef INSTANCING
        float3 result = tangent.x * inInstanceData[0].xyz + tangent.y * inInstanceData[1].xyz
                + tangent.z * inInstanceData[2].xyz;
#else
        float3 result = mul((float3x3) g_WorldMatrix, tangent);
#endif
        float size = length(result);
        return size > 0 ? result / size : result;
    }

    /**
     * Turns a tangent to the space of the camera.
     */
    public float3 tangentToView(float3 tangent) {
        return mul((float3x3) g_ViewMatrix, tangentToWorld(tangent));
    }

    /**
     * Rotates a normal to the space of the camera.
     */
    public float3 normalToView(float3 normal) {
#ifdef INSTANCING
        return mul((float3x3) g_ViewMatrix, normalToWorld(normal));
#else
        return mul(g_NormalMatrix, normal);
#endif
    }

#ifdef SKINNED_INSTANCING
    float3x4 blendJoints(int firstJoint) {
        if (inInstanceSkin.z == 0.0) {
            return blendPose(firstJoint, 1.0);
        }
        // A list of poses. Each row has two: xy = first joints, zw = weights
        float3x4 list = readJoint(firstJoint);
        if (inInstanceSkin.z == 2.0) {
            return blendPose(list[0].x, list[0].z) + blendPose(list[0].y, list[0].w);
        }
#if defined(BAKED_JOINTS) || defined(BAKED_JOINTS_MAP)
        // Two samples of the running clip, then two of the one that fades out.
        return blendBakedPose(list[0].x, list[0].z) + blendBakedPose(list[0].y, list[0].w)
                + blendBakedPose(list[1].x, list[1].z) + blendBakedPose(list[1].y, list[1].w);
#else
        return float3x4(0.0);
#endif
    }

    float3x4 blendPose(float firstJoint, float poseWeight) {
        float3x4 result = float3x4(0.0);
        if (poseWeight != 0.0) {
            int4 joints = int4(inHWBoneIndex) + int(firstJoint);
            result = readJoint(joints.x) * inHWBoneWeight.x;
            // Many vertices follow one or two joints only.
            if (inHWBoneWeight.y != 0.0) {
                result += readJoint(joints.y) * inHWBoneWeight.y;
            }
            if (inHWBoneWeight.z != 0.0) {
                result += readJoint(joints.z) * inHWBoneWeight.z;
            }
            if (inHWBoneWeight.w != 0.0) {
                result += readJoint(joints.w) * inHWBoneWeight.w;
            }
        }
        return result * poseWeight;
    }

    static float3x4 readJoint(int joint) {
#ifdef JOINT_PALETTE
        return readJoint(m_JointPalette, joint);
#else
        return readJoint(m_JointPaletteMap, joint);
#endif
    }

#if defined(BAKED_JOINTS) || defined(BAKED_JOINTS_MAP)
    float3x4 blendBakedPose(float firstJoint, float poseWeight) {
        float3x4 result = float3x4(0.0);
        if (poseWeight != 0.0) {
            int4 joints = int4(inHWBoneIndex) + int(firstJoint);
            result = readBakedJoint(joints.x) * inHWBoneWeight.x;
            if (inHWBoneWeight.y != 0.0) {
                result += readBakedJoint(joints.y) * inHWBoneWeight.y;
            }
            if (inHWBoneWeight.z != 0.0) {
                result += readBakedJoint(joints.z) * inHWBoneWeight.z;
            }
            if (inHWBoneWeight.w != 0.0) {
                result += readBakedJoint(joints.w) * inHWBoneWeight.w;
            }
        }
        return result * poseWeight;
    }

    static float3x4 readBakedJoint(int joint) {
#ifdef BAKED_JOINTS
        return readJoint(m_BakedJoints, joint);
#else
        return readJoint(m_BakedJointsMap, joint);
#endif
    }
#endif

#ifdef JOINT_PALETTE
    static float3x4 readJoint(StructuredBuffer<float4> rows, int joint) {
        int row = joint * 3;
        return float3x4(rows[row], rows[row + 1], rows[row + 2]);
    }
#else
    static float3x4 readJoint(Sampler2D rows, int joint) {
        int row = joint * 3;
        // The width is a multiple of 3, so the rows of a joint are side by side.
        int3 texel = int3(row % JOINT_PALETTE_WIDTH, row / JOINT_PALETTE_WIDTH, 0);
        return float3x4(rows.Load(texel), rows.Load(texel + int3(1, 0, 0)), rows.Load(texel + int3(2, 0, 0)));
    }
#endif
#endif

    void morph(inout float3 position, inout float3 normal, inout float3 tangent) {
#if NUM_MORPH_BUFFERS > 0
        float3 targets[14] = {};
        targets[0] = inMorphTarget0;
#if NUM_MORPH_BUFFERS > 1
        targets[1] = inMorphTarget1;
#endif
#if NUM_MORPH_BUFFERS > 2
        targets[2] = inMorphTarget2;
#endif
#if NUM_MORPH_BUFFERS > 3
        targets[3] = inMorphTarget3;
#endif
#if NUM_MORPH_BUFFERS > 4
        targets[4] = inMorphTarget4;
#endif
#if NUM_MORPH_BUFFERS > 5
        targets[5] = inMorphTarget5;
#endif
#if NUM_MORPH_BUFFERS > 6
        targets[6] = inMorphTarget6;
#endif
#if NUM_MORPH_BUFFERS > 7
        targets[7] = inMorphTarget7;
#endif
#if NUM_MORPH_BUFFERS > 8
        targets[8] = inMorphTarget8;
#endif
#if NUM_MORPH_BUFFERS > 9
        targets[9] = inMorphTarget9;
#endif
#if NUM_MORPH_BUFFERS > 10
        targets[10] = inMorphTarget10;
#endif
#if NUM_MORPH_BUFFERS > 11
        targets[11] = inMorphTarget11;
#endif
#if NUM_MORPH_BUFFERS > 12
        targets[12] = inMorphTarget12;
#endif
#if NUM_MORPH_BUFFERS > 13
        targets[13] = inMorphTarget13;
#endif

        // The sum of the weights may be more than 1. That is valid for
        // positions, but the weights of normals must be normalized.
        float sum = 0;
        [ForceUnroll]
        for (int i = 0; i < NUM_MORPH_TARGETS; i++) {
            sum += m_MorphWeights[i];
        }
        float directionScale = 1.0 / max(1.0, sum);

        [ForceUnroll]
        for (int i = 0; i < NUM_USED_TARGETS; i++) {
            float weight = m_MorphWeights[i];
            position += weight * targets[i * NUM_TARGETS_BUFFERS];
#if NUM_TARGETS_BUFFERS > 1
            normal += weight * directionScale * targets[i * NUM_TARGETS_BUFFERS + 1];
#endif
#if NUM_TARGETS_BUFFERS > 2
            tangent += weight * directionScale * targets[i * NUM_TARGETS_BUFFERS + 2];
#endif
        }
#if NUM_TARGETS_BUFFERS == 2
        // The targets have no tangents, so keep the tangent at a right angle.
        float3 projected = tangent - dot(tangent, normal) * normal;
        tangent = any(projected != 0) ? normalize(projected) : tangent;
#endif
#endif
    }
}
