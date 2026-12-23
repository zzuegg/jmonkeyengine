/**
 * Darkens the parts of an object that are in shadow. The result is multiplied
 * with the color that is already on the screen.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Cutout;
import Common.ShaderLib.Shadows;
import Common.ShaderLib.Depth;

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
    nointerpolation int mirrored;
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
    output.varyings.depth = toOrdinaryClipZ(output.position);
#ifndef BACKFACE_SHADOWS
    output.varyings.facing = dot(transform.normalToWorld(normal),
            getShadowLightDirection(output.varyings.worldPosition));
    // A mirrored scale swaps the front and back of triangles.
    output.varyings.mirrored = transform.isMirrored() ? 1 : 0;
#endif
    output.varyings.cutout = cutout.interpolate();
    return output;
}

float4 getShadowColor(Varyings input, float4 pixel, bool isBack) {
    input.cutout.discardNotAbove();
    // Light shines through thin surfaces, so shadows are visible on both sides.
#if !defined(BACKFACE_SHADOWS) && !defined(DIFFUSE_TRANSMISSION)
    if ((isBack ? -input.facing : input.facing) > 0) {
        discard;
    }
#endif
    float shadow = getShadow(input.worldPosition, input.depth, pixel.xy);
    return float4(shadow.xxx, 1);
}

/** For materials that light the back of a surface with the normal of its front. */
[shader("fragment")]
float4 fragmentMain(Varyings input, float4 pixel : SV_Position) : SV_Target {
    return getShadowColor(input, pixel, false);
}

/** For Lighting, which lights the back of a surface like that of one that faces the other way. */
[shader("fragment")]
float4 twoSidedFragmentMain(Varyings input, float4 pixel : SV_Position,
        bool isFrontFace : SV_IsFrontFace) : SV_Target {
#if !defined(BACKFACE_SHADOWS) && !defined(VERTEX_LIGHTING)
    return getShadowColor(input, pixel, isFrontFace == (input.mirrored != 0));
#else
    return getShadowColor(input, pixel, false);
#endif
}

/** For PBRLighting, whose parameters decide. */
[shader("fragment")]
float4 pbrFragmentMain(Varyings input, float4 pixel : SV_Position,
        bool isFrontFace : SV_IsFrontFace) : SV_Target {
#if !defined(BACKFACE_SHADOWS) && (defined(TWO_SIDED) || defined(TRANSMISSION))
    return getShadowColor(input, pixel, isFrontFace == (input.mirrored != 0));
#else
    return getShadowColor(input, pixel, false);
#endif
}
