#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/Skinning.glsllib"
#import "Common/ShaderLib/MorphAnim.glsllib"

uniform vec4 m_BaseColor;

uniform vec4 g_AmbientLightColor;
varying vec2 texCoord;

#ifdef SEPARATE_TEXCOORD
   varying vec2 texCoord2;
   attribute vec2 inTexCoord2;
#endif

varying vec4 Color;

attribute vec3 inPosition;
attribute vec2 inTexCoord;
attribute vec3 inNormal;

#if defined (VERTEX_COLOR) || defined(USE_VERTEX_COLORS_AS_SUN_INTENSITY)
    attribute vec4 inColor;
#endif

#if defined(USE_VERTEX_COLORS_AS_SUN_INTENSITY)
    varying vec4 vertColors;
#endif

varying vec3 wNormal;
varying vec3 wPosition;

varying vec3 lPosition;

attribute vec4 inTangent;
varying vec4 wTangent;

#ifdef TWO_SIDED
    // Negative if the scale mirrors the object, which swaps the front and back of its triangles.
    varying float vMirrored;
#endif

#ifdef USE_FOG
    varying float fogDistance;
    uniform vec3 g_CameraPosition;
#endif

void main(){    
    
    vec4 modelSpacePos = vec4(inPosition, 1.0);
    vec3 modelSpaceNorm = inNormal;
    vec3 modelSpaceTan  = inTangent.xyz;
    
    lPosition = modelSpacePos.xyz;
    
    
    #ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
        vertColors = inColor;
    #endif

    
    #ifdef NUM_MORPH_TARGETS
         #if defined(NORMALMAP) && !defined(VERTEX_LIGHTING)
            Morph_Compute(modelSpacePos, modelSpaceNorm, modelSpaceTan);
         #else
            Morph_Compute(modelSpacePos, modelSpaceNorm);
         #endif
    #endif

    #ifdef NUM_BONES
         #if defined(NORMALMAP) && !defined(VERTEX_LIGHTING)
         Skinning_Compute(modelSpacePos, modelSpaceNorm, modelSpaceTan);
         #else
         Skinning_Compute(modelSpacePos, modelSpaceNorm);
         #endif
    #endif

    gl_Position = TransformWorldViewProjection(modelSpacePos);
    texCoord = inTexCoord;
    #ifdef SEPARATE_TEXCOORD
       texCoord2 = inTexCoord2;
    #endif

    wPosition = TransformWorld(modelSpacePos).xyz;
    wNormal  = TransformWorldNormal(modelSpaceNorm);
    
    // Tangents lie in the surface, so they stretch with it, unlike normals.
    vec3 worldTangent = TransformWorld(vec4(modelSpaceTan, 0.0)).xyz;
    float tangentLength = length(worldTangent);
    // Meshes without tangents have vectors of length 0.
    wTangent = vec4(tangentLength > 0.0 ? worldTangent / tangentLength : worldTangent, inTangent.w);

    #ifdef TWO_SIDED
        vec3 worldAxisX = TransformWorld(vec4(1.0, 0.0, 0.0, 0.0)).xyz;
        vec3 worldAxisY = TransformWorld(vec4(0.0, 1.0, 0.0, 0.0)).xyz;
        vec3 worldAxisZ = TransformWorld(vec4(0.0, 0.0, 1.0, 0.0)).xyz;
        vMirrored = dot(cross(worldAxisX, worldAxisY), worldAxisZ) < 0.0 ? -1.0 : 1.0;
    #endif

    Color = m_BaseColor;
    
    #ifdef VERTEX_COLOR                
        Color *= inColor;
    #endif
    
    #ifdef USE_FOG
        fogDistance = distance(g_CameraPosition, (TransformWorld(modelSpacePos)).xyz);
    #endif

}
