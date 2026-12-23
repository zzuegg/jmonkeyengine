#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/Skinning.glsllib"
#import "Common/ShaderLib/MorphAnim.glsllib"

attribute vec3 inPosition;
attribute vec2 inTexCoord;
#ifdef VERTEX_COLOR
    attribute vec4 inColor;
#endif

// The color of the material, under the name that it has there
#if defined(HAS_COLOR)
    uniform vec4 m_Color;
    #define MATERIAL_COLOR m_Color
#elif defined(MATERIAL_COLORS)
    uniform vec4 m_Diffuse;
    #define MATERIAL_COLOR m_Diffuse
#elif defined(BASE_COLOR)
    uniform vec4 m_BaseColor;
    #define MATERIAL_COLOR m_BaseColor
#endif

varying vec2 texCoord;
varying float opacity;

void main() {
    vec4 modelSpacePos = vec4(inPosition, 1.0);
    #ifdef NUM_MORPH_TARGETS
        Morph_Compute(modelSpacePos);
    #endif
    #ifdef NUM_BONES
        Skinning_Compute(modelSpacePos);
    #endif
    gl_Position = TransformWorldViewProjection(modelSpacePos);
    texCoord = inTexCoord;

    opacity = 1.0;
    #ifdef MATERIAL_COLOR
        opacity *= MATERIAL_COLOR.a;
    #endif
    #ifdef VERTEX_COLOR
        opacity *= inColor.a;
    #endif
}
