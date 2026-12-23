#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
attribute vec3 inPosition;
attribute vec4 inColor;
varying vec2 tip;

void main(){
    tip = inColor.gb;
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
}
