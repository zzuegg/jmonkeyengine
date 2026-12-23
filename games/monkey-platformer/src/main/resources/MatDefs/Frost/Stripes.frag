#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform float m_Length;
uniform float g_Time;
varying vec2 at;

void main(){
    // Arrows downhill, like the stripes on Dash's back
    float d = at.y * 0.9 + abs(at.x - 0.5) * 1.3;
    float w = max(fwidth(d), 0.01);
    float s = abs(fract(d) - 0.5);
    float stripe = smoothstep(0.24 + w, 0.24 - w, s);
    stripe = mix(stripe, 0.5, smoothstep(0.3, 0.8, w));
    float run = 0.5 + 0.5 * sin(at.y * 1.2 - g_Time * 7.0);
    vec3 color = mix(vec3(0.95, 0.62, 0.14) * (1.0 + 0.8 * run), vec3(0.025, 0.030, 0.06), stripe);
    float edge = smoothstep(0.0, 0.05, at.x) * smoothstep(1.0, 0.95, at.x) * smoothstep(0.0, 0.5, at.y) * smoothstep(0.0, 0.5, m_Length - at.y);
    gl_FragColor = vec4(color, 0.86 * edge);
}
