#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewProjectionMatrix;
uniform vec3 g_CameraPosition;
uniform vec2 g_Resolution;
uniform float g_Time;
uniform vec3 m_Breeze;
uniform float m_Box;
uniform float m_Amount;

attribute vec3 inPosition;
attribute vec2 inTexCoord;
attribute vec2 inTexCoord2;

varying vec2 corner;
varying float light;
varying float alpha;

void main(){
    float phase = inTexCoord2.x * 6.2832;
    float t = g_Time;
    vec3 at = inPosition * m_Box + m_Breeze * t * (0.8 + 0.4 * inTexCoord2.y);
    // it rocks from side to side while it sinks
    at += vec3(sin(t * 1.1 + phase), 0.5 * sin(t * 1.9 + phase * 2.0), cos(t * 0.9 + phase * 3.0)) * 0.45;
    vec3 fromCamera = mod(at - g_CameraPosition, m_Box) - 0.5 * m_Box;

    vec3 a = normalize(vec3(cos(t * 1.7 + phase), 0.7 * sin(t * 1.3 + phase * 5.0), sin(t * 1.7 + phase)));
    vec3 b = normalize(cross(a, normalize(vec3(sin(t * 0.8 + phase * 2.0), 1.0, cos(t * 1.1 + phase * 4.0)))));
    float size = 0.055 + 0.035 * inTexCoord2.y;
    vec3 place = g_CameraPosition + fromCamera + (a * inTexCoord.x * 0.72 + b * inTexCoord.y) * size;
    gl_Position = g_ViewProjectionMatrix * vec4(place, 1.0);

    corner = inTexCoord;
    light = 0.5 + 0.5 * abs(cross(a, b).y);
    float far = length(fromCamera);
    // none pops up at the end of the box, blocks the view, or gets thinner than a pixel can show
    float pixels = size * g_Resolution.y / max(far, 0.1);
    alpha = m_Amount * smoothstep(0.5 * m_Box, 0.36 * m_Box, far) * smoothstep(0.8, 2.0, far) * smoothstep(1.6, 4.0, pixels);
}
