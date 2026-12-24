#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Blurs each pixel along its own movement, in a single pass. What moves does not smear over
// what is next to it.

uniform sampler2D m_Texture;
uniform sampler2D m_Velocity;
uniform sampler2D m_Depth;
uniform vec2 m_Scale;
uniform float m_MaxRadius;

varying vec2 texCoord;

float getDistance(vec2 uv) {
    float depth = textureLod(m_Depth, uv, 0.0).r;
    return Depth_isBackground(depth) ? 60000.0 : clamp(Depth_toDistance(depth), -60000.0, 60000.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(m_Texture, pixel, 0);
    color.rgb = cleanColor(color.rgb);
    gl_FragColor = color;

    vec2 velocity = textureLod(m_Velocity, texCoord, 0.0).rg;
    vec2 streak = velocity * m_Scale;
    float radius = length(streak);
    // Shorter streaks are not visible, and larger motion vectors belong to what was not
    // visible before.
    if (radius < 0.5 || max(abs(velocity.x), abs(velocity.y)) > 1.0) {
        return;
    }
    streak *= min(1.0, m_MaxRadius / radius);
    radius = min(radius, m_MaxRadius);

    // More than one sample for each pixel would be wasted.
    int pairs = clamp(int(ceil(radius)), 2, SAMPLES / 2);
    // Hides the gaps between the samples, if there are any. A fixed pattern does not flicker.
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float offset = mix(0.5, noise, smoothstep(1.0, 1.5, radius / float(pairs)));
    float distance = getDistance(texCoord);
    float softness = 0.02 * abs(distance) + 1e-3;
    vec2 size = vec2(textureSize(m_Texture, 0));
    vec4 sum = vec4(color.rgb, 1.0) * 0.01;
    for (int i = 0; i < 2 * pairs; i++) {
        vec2 position = streak * ((float(i) + offset) / float(pairs) - 1.0);
        ivec2 p = clamp(pixel + ivec2(floor(position + 0.5)), ivec2(0), ivec2(size) - 1);
        // Not from what is in front of this pixel.
        float weight = 1.0 - smoothstep(softness, 2.0 * softness, distance - getDistance((vec2(p) + 0.5) / size));
        sum += vec4(cleanColor(texelFetch(m_Texture, p, 0).rgb), 1.0) * weight;
    }
    gl_FragColor.rgb = sum.rgb / sum.a;
}
