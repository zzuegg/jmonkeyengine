/**
 * The light that the light mode MultiPass sends to a pass.
 */
module PassLight;

import Common.ShaderLib.Lights;
import Common.ShaderLib.World;

// See MultiPassLightingLogic. The position is in the world, but the direction
// of a spotlight is relative to the camera.
uniform float4 g_LightColor;
uniform float4 g_LightPosition;
uniform float4 g_LightDirection;

/**
 * Returns the light of this pass, relative to the camera.
 */
public LightData getPassLight() {
    LightData light;
    light.colorAndType = g_LightColor;
    float w = g_LightColor.w > 0 ? 1 : 0;
    light.position = float4(mul(g_ViewMatrix, float4(g_LightPosition.xyz, w)).xyz,
            g_LightPosition.w);
    light.spot = g_LightDirection;
    return light;
}
