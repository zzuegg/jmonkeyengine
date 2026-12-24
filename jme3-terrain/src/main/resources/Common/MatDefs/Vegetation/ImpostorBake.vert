#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldViewMatrix;
uniform mat3 g_NormalMatrix;
uniform vec4 m_BaseColor;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec4 inTangent;
attribute vec2 inTexCoord;
#ifdef VERTEX_COLOR
    attribute vec4 inColor;
#endif

varying vec3 normal;
varying vec4 tangent;
varying vec2 texCoord;
varying vec4 color;

void main() {
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    normal = g_NormalMatrix * inNormal;
    tangent = vec4((g_WorldViewMatrix * vec4(inTangent.xyz, 0.0)).xyz, inTangent.w);
    texCoord = inTexCoord;
    color = m_BaseColor;
    #ifdef VERTEX_COLOR
        color *= inColor;
    #endif
}
