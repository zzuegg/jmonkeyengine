#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

uniform COLORTEXTURE m_Texture;
varying vec2 texCoord;

uniform float m_InvGamma;

void main() {
    vec4 color = getColor(m_Texture, texCoord);
    gl_FragColor = vec4(pow(max(color.rgb, vec3(0.0)), vec3(m_InvGamma)), color.a);
}
