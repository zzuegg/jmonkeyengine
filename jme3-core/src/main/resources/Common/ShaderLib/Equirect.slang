/**
 * Environments from a texture that shows all directions like a map of the
 * world, with the poles at the top and the bottom.
 */
module Equirect;

/**
 * Returns the place on the texture that shows a direction.
 *
 * @param direction a direction with a length of 1
 */
public float2 getEquirectCoord(float3 direction) {
    static const float PI = 3.14159265;
    return float2(atan2(direction.z, direction.x) / (2 * PI) + 0.5, acos(direction.y) / PI);
}
