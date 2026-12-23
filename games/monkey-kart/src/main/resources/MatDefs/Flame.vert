#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldMatrix;
uniform mat4 g_ViewProjectionMatrix;
uniform vec3 g_CameraPosition;

attribute vec3 inPosition;
attribute vec2 inTexCoord;
attribute vec3 inNormal;

varying vec2 place;
varying float seed;

void main() {
    vec4 position = g_WorldMatrix * vec4(inPosition, 1.0);
    vec2 toCamera = g_CameraPosition.xz - position.xz;
    toCamera /= max(length(toCamera), 0.01);
    position.xz += vec2(toCamera.y, -toCamera.x) * inTexCoord.x * inNormal.x;
    place = inTexCoord;
    seed = inNormal.y;
    gl_Position = g_ViewProjectionMatrix * position;
}
