#import "Common/ShaderLib/GLSLCompat.glsllib"

// Starts one cascade of a shadow map. The view port selects which.

#ifdef BACKGROUND
    uniform sampler2D m_Background;
#endif

void main() {
    #ifdef BACKGROUND
        gl_FragDepth = texelFetch(m_Background, ivec2(gl_FragCoord.xy), 0).r;
    #else
        gl_FragDepth = 1.0;
    #endif
    gl_FragColor = vec4(1.0);
}
