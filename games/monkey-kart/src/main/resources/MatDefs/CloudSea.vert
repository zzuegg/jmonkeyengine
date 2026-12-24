#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/CloudSea.glsllib"

uniform mat4 g_ViewProjectionMatrix;
uniform mat4 g_WorldMatrix;
uniform float m_Height;
uniform float m_Drop;

attribute vec3 inPosition;
attribute vec4 inColor;

varying vec3 position;
varying float depth;

void main() {
    vec4 world = g_WorldMatrix * vec4(inPosition, 1.0);
    float lift = (CloudSea_height(world.xz, 1.0) - 0.45) * m_Height * inColor.g;
    world.y += lift;
    position = world.xyz;
    depth = (inColor.r - m_Drop) * 8.0 + lift;
    gl_Position = g_ViewProjectionMatrix * world;
}
