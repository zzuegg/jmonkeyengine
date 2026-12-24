#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Terrain/StreamingTerrain.glsllib"
#import "Common/ShaderLib/Lighting.glsllib"
#import "Common/ShaderLib/ViewDirection.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldViewMatrix;
uniform mat3 g_NormalMatrix;
uniform mat4 g_ViewMatrix;

uniform vec4 g_LightColor;
uniform vec4 g_LightPosition;
uniform vec4 g_AmbientLightColor;

uniform float m_Shininess;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
attribute vec4 inTangent;

varying vec3 vNormal;
varying vec2 texCoord;
varying vec3 vPosition;
varying vec3 vnPosition;
varying vec3 vViewDir;
varying vec3 vnViewDir;
varying vec4 vLightDir;
varying vec4 vnLightDir;

varying vec3 lightVec;

varying vec4 AmbientSum;
varying vec4 DiffuseSum;
varying vec4 SpecularSum;

#ifdef TRI_PLANAR_MAPPING
  varying vec4 wVertex;
  varying vec3 wNormal;
#endif


#ifdef SUN_SHADOWS
    uniform mat4 g_WorldMatrix;
    varying vec3 sunShadowPosition;
    varying vec3 sunShadowNormal;
#endif

void main(){
    vec3 position = inPosition;
    vec3 normal = inNormal;
    vec4 tangent = inTangent;
    vec2 meshTexCoord = inTexCoord;
    StreamingTerrain_Compute(position, normal, tangent, meshTexCoord);

    vec4 pos = vec4(position, 1.0);
    gl_Position = g_WorldViewProjectionMatrix * pos;
    #ifdef TERRAIN_GRID
    texCoord = meshTexCoord * 2.0;
    #else
    texCoord = meshTexCoord;
    #endif

    vec3 wvPosition = (g_WorldViewMatrix * pos).xyz;
    vec3 wvNormal  = normalize(g_NormalMatrix * normal);
    #ifdef SUN_SHADOWS
        sunShadowPosition = (g_WorldMatrix * pos).xyz;
        // The space of the view only differs by a rotation.
        sunShadowNormal = wvNormal * mat3(g_ViewMatrix);
    #endif
    vec3 viewDir = ViewDirection_isParallel(g_WorldViewProjectionMatrix)
            ? vec3(0.0, 0.0, 1.0) : normalize(-wvPosition);

    vec4 wvLightPos = (g_ViewMatrix * vec4(g_LightPosition.xyz,clamp(g_LightColor.w,0.0,1.0)));
    wvLightPos.w = g_LightPosition.w;
    vec4 lightColor = g_LightColor;

    //--------------------------
    // specific to normal maps:
    //--------------------------
    #if defined(NORMALMAP) || defined(NORMALMAP_1) || defined(NORMALMAP_2) || defined(NORMALMAP_3) || defined(NORMALMAP_4) || defined(NORMALMAP_5) || defined(NORMALMAP_6) || defined(NORMALMAP_7) || defined(NORMALMAP_8) || defined(NORMALMAP_9) || defined(NORMALMAP_10) || defined(NORMALMAP_11)
        vec3 tbnNormal = normalize(wvNormal);
        vec3 wvTangent = normalize((g_WorldViewMatrix * vec4(tangent.xyz, 0.0)).xyz);
        wvTangent = normalize(wvTangent - tbnNormal * dot(wvTangent, tbnNormal));
        vec3 wvBinormal = normalize(cross(tbnNormal, wvTangent)) * tangent.w;

        mat3 tbnMat = mat3(wvTangent, wvBinormal, tbnNormal);

        vPosition = wvPosition * tbnMat;
        vViewDir  = viewDir * tbnMat;

        lightComputeDir(wvPosition, lightColor.w, wvLightPos, vLightDir, lightVec);
        vLightDir.xyz = (vLightDir.xyz * tbnMat).xyz;
    #else
        //-------------------------
        // general to all lighting
        //-------------------------
        vNormal = wvNormal;

        vPosition = wvPosition;
        vViewDir = viewDir;

        lightComputeDir(wvPosition, lightColor.w, wvLightPos, vLightDir, lightVec);

    #endif
   
    AmbientSum  = g_AmbientLightColor; // Default: ambient color is dark gray
    DiffuseSum  = lightColor;
    SpecularSum = lightColor;


#ifdef TRI_PLANAR_MAPPING
    wVertex = vec4(StreamingTerrain_LocalPosition(position),0.0);
    wNormal = normal;
#endif

}
