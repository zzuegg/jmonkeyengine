/**
 * Textures that are projected along the three axes, for steep ground where
 * texture coordinates from above would stretch them.
 */
module TriPlanar;

import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.HideTiling;

public struct TriPlanarCoord {
    public float3 position;
#ifdef EXPLICIT_GRADIENTS
    /** The change to the next pixel on the right. */
    public float3 dx;
    /** The change to the next pixel above. */
    public float3 dy;
#endif
    /** The strength of the projections along x, y and z, with a sum of 1. */
    public float3 weights;

    /**
     * @param position a point relative to the mesh
     * @param normal the normal of the mesh at that point
     */
#ifdef EXPLICIT_GRADIENTS
    public __init(float3 position, float3 dx, float3 dy, float3 normal) {
        this.dx = dx;
        this.dy = dy;
#else
    public __init(float3 position, float3 normal) {
#endif
        this.position = position;
        weights = max((abs(normal) - 0.2) * 0.7, 0.00001);
        weights /= weights.x + weights.y + weights.z;
    }

    /**
     * Returns coordinates that repeat a texture more often.
     */
    public TriPlanarCoord scale(float factor) {
        TriPlanarCoord result = this;
        result.position *= factor;
#ifdef EXPLICIT_GRADIENTS
        result.dx *= factor;
        result.dy *= factor;
#endif
        return result;
    }

    /**
     * Returns the coordinates of the projection along x, y or z.
     */
    TextureCoord getPlane(constexpr int axis) {
        // The first and the second coordinate: yz, xz or xy
        let u = axis == 0 ? 1 : 0;
        let v = axis == 2 ? 1 : 2;
#ifdef EXPLICIT_GRADIENTS
        return TextureCoord(float2(position[u], position[v]), float2(dx[u], dx[v]),
                float2(dy[u], dy[v]));
#else
        return TextureCoord(float2(position[u], position[v]));
#endif
    }

    /**
     * @param visibility see {@link sampleGround}
     */
    public float4 sample(Sampler2D map, float visibility) {
        return sampleGround(map, getPlane(0), weights.x * visibility) * weights.x
                + sampleGround(map, getPlane(1), weights.y * visibility) * weights.y
                + sampleGround(map, getPlane(2), weights.z * visibility) * weights.z;
    }

    public float4 sample(Sampler2DArray maps, int layer, float visibility) {
        return sampleGround(maps, layer, getPlane(0), weights.x * visibility) * weights.x
                + sampleGround(maps, layer, getPlane(1), weights.y * visibility) * weights.y
                + sampleGround(maps, layer, getPlane(2), weights.z * visibility) * weights.z;
    }
}
