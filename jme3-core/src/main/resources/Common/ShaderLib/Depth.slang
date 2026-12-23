/**
 * Reads the depth buffer of the scene, which can be reversed: 1 at the near plane and 0
 * at the far plane, see FrameGraph.setReversedDepth().
 *
 * This is Depth.glsllib in Slang. Change both together.
 */
module Depth;

import Common.ShaderLib.World;

/**
 * Returns whether the depth is 1 at the near plane and 0 at the far plane.
 */
public bool isDepthReversed() {
    return g_DepthToDistance.y < g_DepthToDistance.w;
}

/**
 * Returns whether nothing was drawn.
 */
public bool isDepthBackground(float depth) {
    return isDepthReversed() ? depth <= 0 : depth >= 1;
}

/**
 * Returns whether the first depth is closer to the camera.
 */
public bool isDepthNearer(float depth, float other) {
    return isDepthReversed() ? depth > other : depth < other;
}

/**
 * Returns the distance to the camera, measured along its direction. If the near plane can
 * be tilted, use depthToViewPosition().
 */
public float depthToDistance(float depth) {
    return (g_DepthToDistance.x + g_DepthToDistance.y * depth)
            / (g_DepthToDistance.z + g_DepthToDistance.w * depth);
}

/**
 * Returns the z of clip coordinates as it is without reversed depth, for vertex shaders
 * that use it as a measure of the distance. Only for passes that draw the scene.
 */
public float toOrdinaryClipZ(float4 clip) {
    return isDepthReversed() ? clip.w - 2 * clip.z : clip.z;
}

/**
 * Returns the position in view space, in passes that cover the whole screen.
 *
 * @param uv goes from 0 to 1 over the texture
 */
public float3 depthToViewPosition(float depth, float2 uv) {
    float4x4 p = g_ProjectionMatrix;
    // x and y are linear in z: scale * z + offset
    float2 ndc = uv * 2 - 1;
    float2 size = float2(p[0][0], p[1][1]);
    float2 scale = (ndc * p[3][2] - float2(p[0][2], p[1][2])) / size;
    float2 offset = (ndc * p[3][3] - float2(p[0][3], p[1][3])) / size;
    float z;
    if (p[2][0] != 0 || p[2][1] != 0) {
        // The near plane is tilted, as after Camera.setClipPlane().
        float ndcZ = isDepthReversed() ? 1 - 2 * depth : 2 * depth - 1;
        z = (ndcZ * p[3][3] - p[2][3] - dot(p[2].xy, offset))
                / (dot(p[2].xy, scale) + p[2][2] - ndcZ * p[3][2]);
    } else {
        z = -depthToDistance(depth);
    }
    return float3(scale * z + offset, z);
}

/**
 * Returns the position in the world, in passes that cover the whole screen.
 *
 * @param uv goes from 0 to 1 over the texture
 */
public float3 depthToWorldPosition(float depth, float2 uv) {
    return mul(depthToViewPosition(depth, uv), (float3x3) g_ViewMatrix) + g_CameraPosition;
}
