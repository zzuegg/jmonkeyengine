#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform float m_Stops;

void main() {
    gl_FragColor = vec4(exp2(m_Stops), m_Stops, 1.0, 1.0);
}
