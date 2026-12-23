#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Terrain/StreamingTerrain.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
#ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
    attribute vec4 inColor;
    varying vec4 vertColors;
#endif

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
    #ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
        vertColors = inColor;
    #endif

    wPosition = (g_WorldMatrix * vec4(position, 1.0)).xyz;    
    
    wNormal  = normalize(TransformWorldNormal(normal));
    
    lPosition = StreamingTerrain_LocalPosition(modelSpacePos.xyz);     
    #if defined(HIDE_TILING) && !defined(STREAMING_TERRAIN)
        // The patches of a TerrainQuad each begin at 0, but the pattern must continue across them.
        lPosition.xz += g_WorldMatrix[3].xz / length(g_WorldMatrix[0].xyz);
    #endif
    
    #ifdef USE_FOG
        fogDistance = distance(g_CameraPosition, (g_WorldMatrix * modelSpacePos).xyz);
    #endif
    
}
