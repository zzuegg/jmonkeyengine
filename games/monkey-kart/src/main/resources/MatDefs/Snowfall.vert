#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldMatrix;
uniform mat4 g_ViewMatrix;
uniform mat4 g_ProjectionMatrix;
uniform vec3 g_CameraPosition;
uniform float g_Time;
uniform float m_Size;

attribute vec3 inPosition;
attribute vec2 inTexCoord;

varying vec2 corner;
varying float cover;

void main() {
    vec4 world = g_WorldMatrix * vec4(inPosition, 1.0);
    // Each flake swings in its own way.
    float own = dot(inPosition, vec3(12.9, 7.3, 9.1));
    world.x += 0.22 * sin(g_Time * 1.3 + own);
    world.z += 0.22 * cos(g_Time * 1.1 + own * 1.7);
    float far = distance(world.xz, g_CameraPosition.xz);
    // The blocks around the camera end at 14 m, and flakes on the lens would be as large as snowballs.
    cover = smoothstep(1.0, 3.0, far) * (1.0 - smoothstep(10.0, 14.0, far));
    vec4 view = g_ViewMatrix * world;
    view.xy += inTexCoord * m_Size * (0.6 + 0.8 * fract(own * 0.37));
    corner = inTexCoord;
    gl_Position = g_ProjectionMatrix * view;
}
