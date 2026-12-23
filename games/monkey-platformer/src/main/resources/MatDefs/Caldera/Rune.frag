#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;
uniform float m_Strength;
varying vec2 at;

float hexagon(vec2 p){
    p = abs(p);
    return max(p.x, dot(p, vec2(0.5, 0.8660254)));
}

void main(){
    float d = hexagon(at);
    float w = max(fwidth(d), 0.004);
    float line = smoothstep(0.045 + w, 0.045 - w, abs(d - 0.74)) + 0.7 * smoothstep(0.02 + w, 0.02 - w, abs(d - 0.56));
    float fill = 0.16 * smoothstep(0.74, 0.1, d) + 0.10 * smoothstep(0.98, 0.74, d) * step(0.74, d);
    gl_FragColor = vec4(m_Color.rgb * m_Strength * 1.8, clamp(line + fill, 0.0, 1.0));
}
