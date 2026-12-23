#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewProjectionMatrix;
uniform mat4 g_ViewMatrix;
uniform mat4 g_ProjectionMatrix;
uniform vec3 g_CameraPosition;
uniform vec2 g_Resolution;
uniform float g_Time;
uniform float m_Box;
#ifdef SHELTER
    uniform vec3 m_ShelterMin;
    uniform vec3 m_ShelterMax;
#endif
attribute vec3 inPosition;
attribute vec3 inTexCoord;
varying vec2 at;
varying float much;

void main(){
    float kind = inTexCoord.z;
    vec3 p = inPosition;
    p.y -= g_Time * (1.1 + 0.9 * kind);
    p.x += g_Time * 0.55 + 0.35 * sin(g_Time * (0.7 + kind) + kind * 40.0);
    p.z += g_Time * 0.25 + 0.35 * cos(g_Time * (0.6 + kind) + kind * 70.0);
    p = mod(p - g_CameraPosition + 0.5 * m_Box, m_Box) - 0.5 * m_Box;
    vec3 a = abs(p) / (0.5 * m_Box);
    much = 1.0 - smoothstep(0.75, 1.0, max(a.x, max(a.y, a.z)));
    vec3 world = p + g_CameraPosition;
    #ifdef SHELTER
        vec3 inside = step(m_ShelterMin, world) * step(world, m_ShelterMax);
        much *= 1.0 - inside.x * inside.y * inside.z;
    #endif
    float distance = max(length(p), 0.01);
    much *= smoothstep(0.7, 1.8, distance);
    // A flake is never smaller than a pixel and a half; it becomes fainter instead, so that it does not flicker
    float size = 0.016 + 0.018 * kind;
    float pixel = distance * 2.0 / (g_ProjectionMatrix[1][1] * g_Resolution.y);
    float drawn = max(size, 1.5 * pixel);
    much *= size * size / (drawn * drawn);
    vec3 right = vec3(g_ViewMatrix[0][0], g_ViewMatrix[1][0], g_ViewMatrix[2][0]);
    vec3 up = vec3(g_ViewMatrix[0][1], g_ViewMatrix[1][1], g_ViewMatrix[2][1]);
    at = inTexCoord.xy;
    gl_Position = g_ViewProjectionMatrix * vec4(world + (right * at.x + up * at.y) * drawn, 1.0);
}
