#import "Common/ShaderLib/GLSLCompat.glsllib"

// Turns reversed depth into ordinary depth, for what does not know about it.

uniform highp sampler2D m_Depth;
varying vec2 texCoord;

void main() {
    gl_FragDepth = 1.0 - texture2D(m_Depth, texCoord).r;
}
