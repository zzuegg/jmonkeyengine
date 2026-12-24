#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/ScreenLight.glsllib"

// Adds bounced light to a finished image, for lighting that can't do it itself.

uniform sampler2D m_Texture;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(m_Texture, pixel, 0);
    gl_FragColor = vec4(color.rgb + ScreenLight_getReflected(pixel), color.a);
}
