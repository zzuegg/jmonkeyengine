#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewMatrix;
uniform mat4 g_ProjectionMatrix;

attribute vec3 inPosition;

varying vec3 direction;

void main() {
    direction = inPosition;
    // The sky turns with the camera but does not move. The engine draws it behind everything.
    gl_Position = g_ProjectionMatrix * vec4((g_ViewMatrix * vec4(inPosition, 0.0)).xyz, 1.0);
}
