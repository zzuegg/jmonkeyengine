#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldMatrix;
uniform mat4 g_ViewProjectionMatrix;
uniform vec3 g_CameraPosition;

attribute vec3 inPosition;
attribute vec4 inColor;

varying float cover;

void main() {
    vec4 world = g_WorldMatrix * vec4(inPosition, 1.0);
    float far = distance(world.xz, g_CameraPosition.xz);
    // The blocks around the camera end at 14 m, so the drops have to fade before.
    cover = inColor.a * smoothstep(1.0, 3.5, far) * (1.0 - smoothstep(10.5, 14.0, far));
    gl_Position = g_ViewProjectionMatrix * world;
}
