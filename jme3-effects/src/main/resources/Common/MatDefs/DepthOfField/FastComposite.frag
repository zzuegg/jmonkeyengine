#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Puts the blurred parts over the sharp picture.

uniform sampler2D m_Texture;
uniform sampler2D m_Circles;
uniform sampler2D m_Back;
uniform sampler2D m_Near;

varying vec2 texCoord;

void main() {
    // Not filtered, because even a tiny part of a very bright neighbor would be visible.
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(m_Texture, pixel, 0);
    color.rgb = cleanColor(color.rgb);
    float radius = abs(texelFetch(m_Circles, pixel, 0).r) * float(textureSize(m_Back, 0).y);
    float blurred = smoothstep(0.25, 1.0, radius);
    vec4 back = textureLod(m_Back, texCoord, 0.0);
    if (blurred > 0.0 && back.a > 0.0) {
        color.rgb = mix(color.rgb, back.rgb / back.a, blurred);
    }
    vec4 near = textureLod(m_Near, texCoord, 0.0);
    color.rgb = color.rgb * (1.0 - near.a) + near.rgb;
    gl_FragColor = color;
}
