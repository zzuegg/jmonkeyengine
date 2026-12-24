#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Puts the blurred parts over the sharp picture.

uniform sampler2D m_Texture;
uniform sampler2D m_Circles;
uniform sampler2D m_Back;
uniform sampler2D m_Near;
// Relative to the height of the picture
uniform float m_MaxRadius;

varying vec2 texCoord;

void main() {
    // Not filtered, because even a tiny part of a very bright neighbor would be visible.
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(m_Texture, pixel, 0);
    color.rgb = cleanColor(color.rgb);
    ivec2 size = textureSize(m_Back, 0);
    float radius = texelFetch(m_Circles, pixel, 0).r * float(size.y);
    float blurred = smoothstep(0.25, 1.0, abs(radius));
    if (blurred > 0.0) {
        // Only from pixels with a similar disk, so that nothing leaks over edges.
        vec2 position = texCoord * vec2(size) - 0.5;
        vec2 corner = floor(position);
        vec2 between = position - corner;
        vec4 sum = vec4(0.0);
        // Below about a pixel, sizes say nothing, and small changes of the focus would show.
        float smallest = 1.0;
        for (int i = 0; i < 4; i++) {
            ivec2 offset = ivec2(i & 1, i >> 1);
            vec4 texel = texelFetch(m_Back, clamp(ivec2(corner) + offset, ivec2(0), size - 1), 0);
            if (texel.a > 0.0) {
                vec2 part = mix(1.0 - between, between, vec2(offset));
                float weight = part.x * part.y + 1e-3;
                if (radius > 0.0) {
                    float texelSize = texel.a * m_MaxRadius * float(size.y);
                    float difference = max(abs(log2(max(texelSize, smallest) / max(radius, smallest))) - 0.7, 0.0);
                    // What is in focus has the smallest sizes, and must not shine into the rest.
                    weight *= min(texelSize, 1.0) / (1e-3 + difference * difference);
                }
                sum += vec4(texel.rgb / texel.a, 1.0) * weight;
            }
        }
        if (sum.a > 0.0) {
            color.rgb = mix(color.rgb, sum.rgb / sum.a, blurred);
        }
    }
    vec4 near = textureLod(m_Near, texCoord, 0.0);
    color.rgb = color.rgb * (1.0 - near.a) + near.rgb;
    gl_FragColor = color;
}
