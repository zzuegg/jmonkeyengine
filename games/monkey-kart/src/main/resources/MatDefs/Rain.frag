#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;

varying float cover;

void main() {
    gl_FragColor = vec4(m_Color.rgb, m_Color.a * cover);
}
