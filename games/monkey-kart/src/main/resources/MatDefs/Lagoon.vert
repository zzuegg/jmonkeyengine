#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;

uniform float m_Drop;

attribute vec3 inPosition;
attribute vec4 inColor;

varying vec3 position;
varying float depth;

void main() {
    position = (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    depth = inColor.r - m_Drop;
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
}
