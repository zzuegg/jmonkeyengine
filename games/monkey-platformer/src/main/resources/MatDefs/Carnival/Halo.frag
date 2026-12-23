#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;
uniform float m_Strength;

varying vec2 corner;
varying float light;

void main(){
    float glow = max(1.0 - length(corner), 0.0);
    // the alpha of the picture belongs to the shadow filter
    gl_FragColor = vec4(m_Color.rgb * m_Strength * light * glow * glow * glow, 0.0);
}
