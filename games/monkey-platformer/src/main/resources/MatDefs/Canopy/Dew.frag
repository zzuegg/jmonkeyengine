#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Tint;
uniform vec3 m_Sun;
uniform vec4 m_SunColor;
uniform vec3 g_CameraPosition;

varying vec3 wPosition;
varying vec3 wNormal;

void main(){
    vec3 n = normalize(wNormal);
    vec3 v = normalize(g_CameraPosition - wPosition);
    vec3 l = -normalize(m_Sun);
    float edge = pow(1.0 - clamp(dot(n, v), 0.0, 1.0), 2.5);
    float glint = pow(max(dot(n, normalize(l + v)), 0.0), 220.0);
    // light that the drop gathers shines on the side away from the sun
    float gathered = pow(max(dot(-n, l) * 0.5 + 0.5, 0.0), 6.0) * 0.55;
    vec3 sky = mix(vec3(0.50, 0.42, 0.36), vec3(0.55, 0.75, 1.0), n.y * 0.5 + 0.5);
    vec3 color = sky * edge * 0.9 + m_SunColor.rgb * (glint * 1.4 + gathered * m_Tint.rgb * 0.25) + m_Tint.rgb * 0.05;
    float cover = 0.16 + 0.55 * edge;
    gl_FragColor = vec4(color + m_Tint.rgb * 0.10 * cover, clamp(cover + glint, 0.0, 1.0));
}
