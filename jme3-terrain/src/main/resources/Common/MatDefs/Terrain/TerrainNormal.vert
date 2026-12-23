#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/MatDefs/Terrain/StreamingTerrain.glsllib"

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec4 inTexCoord;

varying vec3 normal;
varying vec2 texCoord;

void main(void)
{
   texCoord=inTexCoord.xy;
   vec3 position = inPosition;
   vec3 modelSpaceNormals = inNormal;
   StreamingTerrain_Compute(position, modelSpaceNormals);
   vec4 modelSpacePos = vec4(position, 1.0);
   normal = normalize(TransformNormal(modelSpaceNormals));
   gl_Position = TransformWorldViewProjection(modelSpacePos);
}
