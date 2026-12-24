#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewProjectionMatrix;
uniform mat4 g_WorldMatrix;
uniform vec2 m_Wind;
uniform float m_Flutter;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
attribute vec4 inColor;

varying vec3 position;
varying vec3 normal;
varying vec3 cloth;
varying float along;

void main() {
    float t = inNormal.x;
    float angle = inNormal.y;
    float own = inNormal.z;
    float force = clamp(length(m_Wind), 0.0, 1.0);
    // Without wind it hangs down.
    float lift = force * (0.92 + 0.08 * sin(own * 5.0 + m_Flutter * 0.31));
    vec2 flat2 = force > 0.001 ? m_Wind / force : vec2(1.0, 0.0);
    vec3 way = normalize(vec3(flat2.x * lift, -0.10 - 1.1 * (1.0 - lift), flat2.y * lift));
    vec3 side = normalize(vec3(-flat2.y, 0.0, flat2.x));
    vec3 up = cross(side, way);
    // Waves run along it and grow towards its end.
    float phase = m_Flutter - t * 5.5 + own * 6.0;
    float size = inTexCoord.x * t * (0.03 + 0.09 * force);
    vec3 middle = way * inTexCoord.x * t + side * sin(phase) * size + up * sin(phase * 0.73 + 1.0) * size * 0.8;
    float radius = inTexCoord.y * (1.0 - 0.55 * t) * mix(0.45, 1.0, force);
    normal = side * cos(angle) + up * sin(angle);
    vec4 world = g_WorldMatrix * vec4(inPosition + middle + normal * radius, 1.0);
    position = world.xyz;
    cloth = inColor.rgb;
    along = t;
    gl_Position = g_ViewProjectionMatrix * world;
}
