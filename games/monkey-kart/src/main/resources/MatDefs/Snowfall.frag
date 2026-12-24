#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;

varying vec2 corner;
varying float cover;

void main() {
    #ifdef PETAL
        float round = 1.0 - smoothstep(0.80, 1.0, length(corner));
    #else
        float round = 1.0 - smoothstep(0.35, 1.0, length(corner));
    #endif
    gl_FragColor = vec4(m_Color.rgb, m_Color.a * cover * round);
}
