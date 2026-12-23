#import "Common/ShaderLib/GLSLCompat.glsllib"

// Darkens a finished image, for lighting that cannot use occlusion itself.

uniform sampler2D m_Texture;
uniform sampler2D m_Occlusion;
varying vec2 texCoord;

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    gl_FragColor = vec4(color.rgb * texture2D(m_Occlusion, texCoord).r, color.a);
}
