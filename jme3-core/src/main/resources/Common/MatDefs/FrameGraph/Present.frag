#import "Common/ShaderLib/GLSLCompat.glsllib"

// Copies the finished image, and optionally its depth, to the output.

uniform sampler2D m_Texture;
#ifdef WRITE_DEPTH
    uniform sampler2D m_DepthTexture;
#endif

varying vec2 texCoord;

void main() {
    gl_FragColor = texture2D(m_Texture, texCoord);
    #ifdef WRITE_DEPTH
        gl_FragDepth = texture2D(m_DepthTexture, texCoord).r;
        #ifdef REVERSED_DEPTH
            // What follows expects ordinary depth. It can draw the same objects again, for
            // example for shadows. Two steps of a buffer with 24 bits further away, because
            // the depth of the objects would otherwise be behind this after rounding.
            gl_FragDepth = 1.0 - gl_FragDepth + 2.0 / 16777216.0;
        #endif
    #endif
}
