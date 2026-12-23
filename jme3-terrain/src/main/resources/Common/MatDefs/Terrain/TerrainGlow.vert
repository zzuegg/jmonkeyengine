#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Terrain/StreamingTerrain.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;

attribute vec3 inPosition;
attribute vec2 inTexCoord;

varying vec2 texCoord;

void main(){
    vec3 position = inPosition;
    vec3 normal = vec3(0.0);
    vec4 tangent = vec4(0.0);
    vec2 meshTexCoord = inTexCoord;
    StreamingTerrain_Compute(position, normal, tangent, meshTexCoord);

    texCoord = meshTexCoord;
    gl_Position = g_WorldViewProjectionMatrix * vec4(position, 1.0);
}
