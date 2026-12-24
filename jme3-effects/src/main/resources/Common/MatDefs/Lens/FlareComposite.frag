#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

uniform sampler2D m_Texture;
uniform sampler2D m_Flares;
uniform float m_Intensity;

varying vec2 texCoord;

void main() {
    vec4 color = texelFetch(m_Texture, ivec2(gl_FragCoord.xy), 0);
    vec3 flares = textureLod(m_Flares, texCoord, 0.0).rgb;
    gl_FragColor = vec4(cleanColor(cleanColor(color.rgb) + flares * m_Intensity), color.a);
}
