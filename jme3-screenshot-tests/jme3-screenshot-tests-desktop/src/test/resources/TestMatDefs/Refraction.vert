#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldViewMatrix;
uniform mat3 g_NormalMatrix;

attribute vec3 inPosition;
attribute vec3 inNormal;

varying vec4 clipPosition;
varying vec3 viewNormal;
varying float viewDistance;

void main() {
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    clipPosition = gl_Position;
    viewNormal = g_NormalMatrix * inNormal;
    viewDistance = -(g_WorldViewMatrix * vec4(inPosition, 1.0)).z;
}
