#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec3 position;
varying vec3 normal;
varying float along;

void main() {
    position = (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    normal = (g_WorldMatrix * vec4(inNormal, 0.0)).xyz;
    along = inTexCoord.y;
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
}
