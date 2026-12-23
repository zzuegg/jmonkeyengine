/**
 * Reflections from a texture that shows the environment as a mirroring ball.
 */
module SphereMap;

/**
 * Returns the place on a sphere map that shows a direction.
 *
 * @param direction a direction with a length of 1
 */
public float2 getSphereMapCoord(float3 direction) {
    return direction.xy / (2 * sqrt(2 * (direction.z + 1))) + 0.5;
}
