#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

uniform sampler2D m_Texture;
uniform sampler2D m_Bloom;
uniform vec2 m_Area;
uniform float m_Intensity;
varying vec2 texCoord;

// Smooth cubic filter made of four bilinear samples, so that the low resolution does
// not show as blocks.
vec4 sampleSmooth(vec2 uv) {
    vec2 size = vec2(textureSize(m_Bloom, 0));
    vec2 position = uv * size - 0.5;
    vec2 cell = floor(position);
    vec2 f = position - cell;
    vec2 f2 = f * f;
    vec2 f3 = f2 * f;
    vec2 w0 = (1.0 - 3.0 * f + 3.0 * f2 - f3) / 6.0;
    vec2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;
    vec2 w3 = f3 / 6.0;
    vec2 g0 = w0 + w1;
    vec2 g1 = 1.0 - g0;
    // Stays inside the area that covers the screen.
    vec2 low = 0.5 / size;
    vec2 high = m_Area - low;
    vec2 p0 = clamp((cell - 0.5 + w1 / g0) / size, low, high);
    vec2 p1 = clamp((cell + 1.5 + w3 / g1) / size, low, high);
    return g0.y * (g0.x * texture2D(m_Bloom, p0) + g1.x * texture2D(m_Bloom, vec2(p1.x, p0.y)))
         + g1.y * (g0.x * texture2D(m_Bloom, vec2(p0.x, p1.y)) + g1.x * texture2D(m_Bloom, p1));
}

void main() {
    vec4 scene = texture2D(m_Texture, texCoord);
    // Alpha is the part of the glow that comes from inside the screen. Dividing by it
    // keeps the borders from getting darker.
    vec4 bloom = sampleSmooth(texCoord * m_Area);
    vec3 color = max(bloom.rgb, 0.0) / max(bloom.a, 0.01);
    #ifdef ADDED
        gl_FragColor = vec4(cleanColor(scene.rgb) + color * m_Intensity, scene.a);
    #else
        gl_FragColor = vec4(mix(cleanColor(scene.rgb), color, m_Intensity), scene.a);
    #endif
}
