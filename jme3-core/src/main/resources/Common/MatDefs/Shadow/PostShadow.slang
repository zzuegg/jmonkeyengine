/**
 * Darkens the parts of an object that are in shadow. The result is multiplied
 * with the color that is already on the screen.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Cutout;
import Common.ShaderLib.Shadows;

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
    output.varyings.depth = output.position.z;
#ifndef BACKFACE_SHADOWS
    output.varyings.facing = dot(transform.normalToWorld(normal),
            getShadowLightDirection(output.varyings.worldPosition));
#ifdef TWO_SIDED
    // A mirrored scale swaps the front and back of triangles, see below.
    output.varyings.facing *= transform.isMirrored() ? -1 : 1;
#endif
#endif
    output.varyings.cutout = cutout.interpolate();
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input, float4 pixel : SV_Position
#ifdef TWO_SIDED
        , bool isFrontFace : SV_IsFrontFace
#endif
        ) : SV_Target {
    input.cutout.discardNotAbove();
#ifndef BACKFACE_SHADOWS
    float facing = input.facing;
#ifdef TWO_SIDED
    // The light on the back is that of a surface that faces the other way.
    facing *= isFrontFace ? 1 : -1;
#endif
    if (facing > 0) {
        discard;
    }
#endif
    float shadow = getShadow(input.worldPosition, input.depth, pixel.xy);
    return float4(shadow.xxx, 1);
}
