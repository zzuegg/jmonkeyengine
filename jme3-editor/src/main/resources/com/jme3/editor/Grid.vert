#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;

attribute vec3 inPosition;
varying vec3 worldPosition;

#ifdef SCENE_DEPTH
    uniform mat4 g_WorldViewMatrix;
    varying float viewDistance;
#endif

void main() {
    worldPosition = (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    #ifdef SCENE_DEPTH
        viewDistance = -(g_WorldViewMatrix * vec4(inPosition, 1.0)).z;
    #endif
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
}
