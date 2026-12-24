#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/AntiAliasing/DisplayColor.glsllib"

// Prepares the search for edges: the color as seen on the display, and its brightness in alpha.

uniform sampler2D m_Texture;

varying vec2 texCoord;

void main() {
    vec3 color = cleanColor(texelFetch(m_Texture, ivec2(gl_FragCoord.xy), 0).rgb);
    color = min(DisplayColor_encode(color, DisplayColor_getExposure()), vec3(1.0));
    gl_FragColor = vec4(color, dot(color, vec3(0.2126, 0.7152, 0.0722)));
}
