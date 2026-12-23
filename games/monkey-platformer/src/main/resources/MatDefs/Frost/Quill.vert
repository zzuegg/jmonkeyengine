#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
attribute vec3 inPosition;
attribute vec4 inColor;
varying vec2 tip;

#ifdef SCENE_SURFACE
    uniform vec3 g_CameraPosition;
    uniform mat4 g_WorldMatrix;
    varying vec3 toCamera;
#endif

void main(){
    tip = inColor.gb;
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    #ifdef SCENE_SURFACE
        toCamera = g_CameraPosition - (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    #endif
}
