/**
 * The directions of a normal map on a surface.
 */
module TangentFrame;

public struct TangentFrame {
    public float3 tangent;
    public float3 bitangent;
    public float3 normal;
    /** False if the mesh has no usable tangents. */
    public bool isValid;

    /**
     * @param normal the normal of the surface, with a length of 1
     * @param meshTangent the interpolated tangent, in the same space as the
     *     normal, and in w the sign of the bitangent
     */
    public __init(float3 normal, float4 meshTangent) {
        this.normal = normal;
        float3 direction = meshTangent.xyz - normal * dot(meshTangent.xyz, normal);
        float lengthSquared = dot(direction, direction);
        isValid = lengthSquared > 1e-8;
        tangent = isValid ? direction * rsqrt(lengthSquared) : 0.0;
        bitangent = cross(normal, tangent) * meshTangent.w;
    }

    /**
     * Turns a direction from tangent space to the space of the normal.
     */
    public float3 fromTangent(float3 v) {
        return tangent * v.x + bitangent * v.y + normal * v.z;
    }

    /**
     * Turns a direction from the space of the normal to tangent space.
     */
    public float3 toTangent(float3 v) {
        return float3(dot(tangent, v), dot(bitangent, v), dot(normal, v));
    }
}
