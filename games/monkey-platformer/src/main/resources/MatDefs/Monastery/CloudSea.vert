#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Monastery/CloudSea.glsllib"

uniform mat4 g_WorldMatrix;
uniform mat4 g_ViewProjectionMatrix;
uniform vec3 g_CameraPosition;
uniform vec2 m_Fade;

attribute vec3 inPosition;
varying vec3 wPosition;

void main(){
    vec4 world = g_WorldMatrix * vec4(inPosition, 1.0);
    float flat_ = 1.0 - smoothstep(m_Fade.x, m_Fade.y, length(world.xz));
    world.y += (CloudSea_height(world.xz, 1.0) - 0.45) * m_Height * flat_;
    wPosition = world.xyz;
    gl_Position = g_ViewProjectionMatrix * world;
}
