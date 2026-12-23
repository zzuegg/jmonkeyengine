#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Terrain/StreamingTerrain.glsllib"
uniform mat4 g_WorldViewProjectionMatrix;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec2 texCoord;

#ifdef TRI_PLANAR_MAPPING
  varying vec4 vVertex;
  varying vec3 vNormal;
#endif

void main(){
    vec3 position = inPosition;
    vec3 normal = inNormal;
    vec4 tangent = vec4(0.0);
    vec2 meshTexCoord = inTexCoord;
    StreamingTerrain_Compute(position, normal, tangent, meshTexCoord);

    gl_Position = g_WorldViewProjectionMatrix * vec4(position, 1.0);
    texCoord = meshTexCoord;

#ifdef TRI_PLANAR_MAPPING
    vVertex = vec4(StreamingTerrain_LocalPosition(position),0.0);
    vNormal = normal;
#endif

}