#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

attribute vec3 inPosition;

#ifdef SCENE_SURFACE
    uniform vec3 g_CameraPosition;
    varying vec3 toCamera;
#endif

void main(){
    gl_Position = TransformWorldViewProjection(vec4(inPosition, 1.0));
    #ifdef SCENE_SURFACE
        toCamera = g_CameraPosition - TransformWorld(vec4(inPosition, 1.0)).xyz;
    #endif
}
