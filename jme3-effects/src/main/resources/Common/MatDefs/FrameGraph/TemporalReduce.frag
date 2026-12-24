#import "Common/ShaderLib/GLSLCompat.glsllib"

// Averages the finer picture that TemporalAntiAliasing.frag keeps for the next frame.

uniform sampler2D m_Texture; // compressed colors
uniform sampler2D m_Lengths; // alpha in the green channel
uniform vec2 m_Resolution;

varying vec2 texCoord;

void main() {
    // Together with the filter of the texture, these cover the pixel.
    vec2 side = 0.25 / m_Resolution;
    vec4 sum = vec4(0.0);
    float alpha = 0.0;
    for (int i = 0; i < 4; i++) {
        vec2 place = texCoord + side * vec2((i & 1) * 2 - 1, (i >> 1) * 2 - 1);
        sum += texture2DLod(m_Texture, place, 0.0);
        alpha += texture2DLod(m_Lengths, place, 0.0).g;
    }
    gl_FragColor = vec4(min(sum.rgb / max(sum.a, 1e-6), vec3(60000.0)), 0.25 * alpha);
}
