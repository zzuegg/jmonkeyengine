#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewMatrix;
uniform mat4 g_ProjectionMatrix;
attribute vec3 inPosition;
varying vec3 direction;

void main() {
    direction = inPosition;
    vec3 position = (g_ViewMatrix * vec4(inPosition, 0.0)).xyz;
    gl_Position = g_ProjectionMatrix * vec4(position, 1.0);
    // Stay just inside the far plane, whatever the frustum is.
    gl_Position.z = gl_Position.w * 0.999999;
}
