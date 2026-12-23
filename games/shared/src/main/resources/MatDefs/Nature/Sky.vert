#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewMatrix;
uniform mat4 g_ProjectionMatrix;

attribute vec3 inPosition;
varying vec3 direction;

void main(){
    direction = inPosition;
    // Only the rotation of the camera matters, and the depth is always the far plane.
    vec4 pos = g_ProjectionMatrix * vec4((g_ViewMatrix * vec4(inPosition, 0.0)).xyz, 1.0);
    gl_Position = pos.xyww;
}
