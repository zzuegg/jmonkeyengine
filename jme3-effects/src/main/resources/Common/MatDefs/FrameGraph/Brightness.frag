#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CompressedBrightness.glsllib"

uniform sampler2D m_Texture;

varying vec2 texCoord;

void main() {
    gl_FragColor = vec4(getCompressedBrightness(texelFetch(m_Texture, ivec2(gl_FragCoord.xy), 0).rgb), 0.0, 0.0, 1.0);
}
