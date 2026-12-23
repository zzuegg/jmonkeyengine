/**
 * The world parameters that the engine provides. A shader only pays for the
 * ones it uses, and does not need to list them in the material definition.
 */
module World;

public uniform float4x4 g_WorldMatrix;
public uniform float4x4 g_ViewMatrix;
public uniform float4x4 g_ProjectionMatrix;
public uniform float4x4 g_WorldViewMatrix;
public uniform float4x4 g_WorldViewProjectionMatrix;
public uniform float4x4 g_ViewProjectionMatrix;
public uniform float3x3 g_NormalMatrix;
public uniform float3x3 g_WorldNormalMatrix;
public uniform float3 g_CameraPosition;
public uniform float3 g_CameraDirection;
public uniform float2 g_Resolution;
public uniform float2 g_FrustumNearFar;
/** See Common/ShaderLib/Depth.glsllib. */
public uniform float4 g_DepthToDistance;
public uniform float g_Time;

/**
 * Returns whether the depth of the scene is 1 at the near plane and 0 at the far plane.
 */
public bool isDepthReversed() {
    return g_DepthToDistance.y < g_DepthToDistance.w;
}
