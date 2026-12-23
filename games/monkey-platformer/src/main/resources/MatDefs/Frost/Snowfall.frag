#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Tint;
varying vec2 at;
varying float much;

void main(){
    float soft = smoothstep(1.0, 0.25, length(at));
    gl_FragColor = vec4(m_Tint.rgb, m_Tint.a * soft * much);
}
