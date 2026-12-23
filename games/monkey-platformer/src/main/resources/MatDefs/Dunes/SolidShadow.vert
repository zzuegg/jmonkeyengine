#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
attribute vec3 inPosition;
attribute vec2 inTexCoord;

varying vec3 place;
varying vec2 uv;

#ifdef SCENE_SURFACE
    uniform vec3 g_CameraPosition;
    uniform mat4 g_WorldMatrix;
    varying vec3 toCamera;
#endif

void main(){
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    place = inPosition;
    uv = inTexCoord;
    #ifdef SCENE_SURFACE
        toCamera = g_CameraPosition - (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    #endif
}
