#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

uniform float g_Time;
uniform float m_Billow;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec4 inColor;

varying vec3 wPosition;
varying vec3 wNormal;
varying float open;

void main(){
    vec4 world = TransformWorld(vec4(inPosition, 1.0));
    wNormal = normalize(TransformWorldNormal(inNormal));
    vec3 q = inPosition * 2.3 + g_Time * vec3(0.55, 0.41, 0.33);
    world.xyz += wNormal * m_Billow * (sin(q.x + 1.7 * sin(q.y)) + sin(q.z * 1.3 + q.y));
    wPosition = world.xyz;
    open = inColor.r;
    gl_Position = g_ViewProjectionMatrix * vec4(world.xyz, 1.0);
}
