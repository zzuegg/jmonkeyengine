/**
 * Darkens the parts of an object that are in shadow. The result is multiplied
 * with the color that is already on the screen.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Cutout;
import Common.ShaderLib.Shadows;
import Common.ShaderLib.World;

struct VertexInput {
    float3 inPosition;
#ifndef BACKFACE_SHADOWS
    float3 inNormal;
#endif
};

struct Varyings {
    float3 worldPosition;
    float depth;
#ifndef BACKFACE_SHADOWS
    float facing; // positive if the surface faces away from the light
#endif
    Cutout cutout;
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform, CutoutVertex cutout) {
    VertexOutput output;
    float3 position = input.inPosition;
#ifndef BACKFACE_SHADOWS
    float3 normal = input.inNormal;
    transform.deform(position, normal);
#else
    transform.deform(position);
#endif
    output.position = transform.toClip(position);
    output.varyings.worldPosition = transform.toWorld(position);
    // The ordinary depth, which the borders of the shadow maps are given in
    output.varyings.depth = isDepthReversed() ? output.position.w - 2 * output.position.z : output.position.z;
#ifndef BACKFACE_SHADOWS
    output.varyings.facing = dot(transform.normalToWorld(normal),
            getShadowLightDirection(output.varyings.worldPosition));
#endif
    output.varyings.cutout = cutout.interpolate();
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input, float4 pixel : SV_Position) : SV_Target {
    input.cutout.discardNotAbove();
#ifndef BACKFACE_SHADOWS
    if (input.facing > 0) {
        discard;
    }
#endif
    float shadow = getShadow(input.worldPosition, input.depth, pixel.xy);
    return float4(shadow.xxx, 1);
}
