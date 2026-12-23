/**
 * The directions in which the texture coordinates of a mesh grow.
 */
module TangentFrame;

public struct TangentFrame {
    public float3 tangent;
    public float3 bitangent;
    public float3 normal;
    /** False if the mesh has no usable tangents. */
    public bool isValid;

    /**
     * @param normal the normal of the mesh, with a length of 1
     * @param meshTangent the tangent of the mesh, with the side of the
     *     bitangent in w, in the same space
     */
    public __init(float3 normal, float4 meshTangent) {
        this.normal = normal;
        float3 direction = meshTangent.xyz - normal * dot(meshTangent.xyz, normal);
        float lengthSquared = dot(direction, direction);
        // The normal matrix of large objects makes tangents short.
        isValid = lengthSquared > 1e-8 * dot(meshTangent.xyz, meshTangent.xyz);
        tangent = isValid ? direction * rsqrt(lengthSquared) : 0.0;
        bitangent = cross(normal, tangent) * meshTangent.w;
    }

    /**
     * Converts a direction from the space of the texture.
     */
    public float3 fromTangent(float3 v) {
        return tangent * v.x + bitangent * v.y + normal * v.z;
    }

    /**
     * Converts a direction to the space of the texture.
     */
    public float3 toTangent(float3 v) {
        return float3(dot(tangent, v), dot(bitangent, v), dot(normal, v));
    }
}
