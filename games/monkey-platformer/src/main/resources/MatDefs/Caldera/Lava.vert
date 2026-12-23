#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;
attribute vec3 inPosition;
varying vec3 wPosition;

void main(){
    vec4 p = vec4(inPosition, 1.0);
    wPosition = (g_WorldMatrix * p).xyz;
    gl_Position = g_WorldViewProjectionMatrix * p;
}
