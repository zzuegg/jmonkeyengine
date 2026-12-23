#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewMatrix;
uniform mat4 g_ProjectionMatrix;
attribute vec3 inPosition;
varying vec3 direction;

// Covers the view with a triangle, for any kind of projection.
void main() {
    vec2 position = inPosition.xy * 2.0 - 1.0;
    vec3 ray = vec3(0.0, 0.0, -1.0);
    // All rays of a parallel projection have the same direction.
    if (g_ProjectionMatrix[2][3] != 0.0) {
        ray.x = (position.x + g_ProjectionMatrix[2][0]) / g_ProjectionMatrix[0][0];
        ray.y = (position.y + g_ProjectionMatrix[2][1]) / g_ProjectionMatrix[1][1];
    }
    direction = ray * mat3_sub(g_ViewMatrix);
    // Stay just inside the far plane.
    gl_Position = vec4(position, 0.999999, 1.0);
}
