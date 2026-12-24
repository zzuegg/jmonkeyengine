#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;
uniform vec3 g_CameraPosition;
uniform float m_Height;
uniform vec2 m_Lean;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec2 at;
varying vec2 facing;

void main() {
    at = inTexCoord;
    vec4 p = vec4(inPosition.x, inPosition.y * m_Height, inPosition.z, 1.0);
    p.xz += m_Lean * at.y * at.y;
    // Only the direction around the axis counts, so that the column does not vanish when seen from above.
    vec2 n = normalize((g_WorldMatrix * vec4(inNormal, 0.0)).xz);
    vec2 v = g_CameraPosition.xz - (g_WorldMatrix * p).xz;
    facing = vec2(dot(n, v), length(v));
    gl_Position = g_WorldViewProjectionMatrix * p;
}
