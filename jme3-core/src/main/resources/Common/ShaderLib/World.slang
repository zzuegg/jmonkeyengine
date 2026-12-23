/**
 * The world parameters that the engine provides. A shader only pays for the
 * ones it uses, and does not need to list them in the material definition.
 */
module World;

public uniform float4x4 g_WorldMatrix;
public uniform float4x4 g_WorldMatrixInverse;
public uniform float4x4 g_ViewMatrix;
public uniform float4x4 g_ProjectionMatrix;
public uniform float4x4 g_WorldViewMatrix;
public uniform float4x4 g_WorldViewProjectionMatrix;
public uniform float4x4 g_ViewProjectionMatrix;
public uniform float3x3 g_NormalMatrix;
public uniform float3x3 g_WorldNormalMatrix;
public uniform float3 g_CameraPosition;
public uniform float3 g_CameraDirection;
/** The left and lower edge, the width and the height, in pixels. */
public uniform float4 g_ViewPort;
public uniform float2 g_Resolution;
public uniform float2 g_FrustumNearFar;
/** Use it through Common.ShaderLib.Depth. */
public uniform float4 g_DepthToDistance;
public uniform float g_Time;

/** Returns whether the camera has a parallel projection. */
public bool isParallelProjection() {
    return all(g_ViewProjectionMatrix[3] == float4(0.0, 0.0, 0.0, 1.0));
}

/**
 * Returns the direction from a position in world space to the camera, with a
 * length of 1. With a parallel projection it is the same everywhere.
 */
public float3 getDirectionToCamera(float3 position) {
    return normalize(isParallelProjection() ? g_ViewMatrix[2].xyz : g_CameraPosition - position);
}

/** Like getDirectionToCamera(), but in the space of the view. */
public float3 getViewDirectionToCamera(float3 viewPosition) {
    return isParallelProjection() ? float3(0.0, 0.0, 1.0) : normalize(-viewPosition);
}
