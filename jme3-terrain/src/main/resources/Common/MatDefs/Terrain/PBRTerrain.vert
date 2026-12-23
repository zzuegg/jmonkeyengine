#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Terrain/StreamingTerrain.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec2 texCoord;
varying vec3 wPosition;
varying vec3 wNormal;
varying vec3 lPosition;

uniform vec4 g_AmbientLightColor;

#ifdef USE_FOG
    varying float fogDistance;
    uniform vec3 g_CameraPosition;
#endif

void main(){
    vec3 position = inPosition;
    vec3 normal = inNormal;
    vec4 tangent = vec4(0.0);
    vec2 meshTexCoord = inTexCoord;
    StreamingTerrain_Compute(position, normal, tangent, meshTexCoord);

    vec4 modelSpacePos = vec4(position, 1.0);

    gl_Position = TransformWorldViewProjection(modelSpacePos);

    texCoord = meshTexCoord;

    wPosition = (g_WorldMatrix * vec4(position, 1.0)).xyz;    
    
    wNormal  = normalize(TransformWorldNormal(normal));
    
    lPosition = StreamingTerrain_LocalPosition(modelSpacePos.xyz);     
    
    #ifdef USE_FOG
        fogDistance = distance(g_CameraPosition, (g_WorldMatrix * modelSpacePos).xyz);
    #endif
    
}
