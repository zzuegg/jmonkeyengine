#import "Common/ShaderLib/GLSLCompat.glsllib"

// Places the image in the lower left corner, and leaves the rest black.
// The four samples cover the pixel, because the source can be up to twice as large.

uniform sampler2D m_Texture;
uniform vec2 m_AreaSize;

void main() {
    if (any(greaterThan(gl_FragCoord.xy, m_AreaSize))) {
        gl_FragColor = vec4(0.0);
        return;
    }
    vec3 color = texture2D(m_Texture, (gl_FragCoord.xy + vec2(-0.25, -0.25)) / m_AreaSize).rgb;
    color += texture2D(m_Texture, (gl_FragCoord.xy + vec2( 0.25, -0.25)) / m_AreaSize).rgb;
    color += texture2D(m_Texture, (gl_FragCoord.xy + vec2(-0.25,  0.25)) / m_AreaSize).rgb;
    color += texture2D(m_Texture, (gl_FragCoord.xy + vec2( 0.25,  0.25)) / m_AreaSize).rgb;
    gl_FragColor = vec4(clamp(color * 0.25, 0.0, 60000.0), 0.0);
}
