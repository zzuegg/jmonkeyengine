#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Halves the picture, and separates what is closer than the focus from the rest, so that
// their colors never mix.

uniform sampler2D m_Texture;
uniform sampler2D m_Circles;
uniform float m_Height;

in vec2 texCoord;

// The color, and the radius of its disk in pixels of the target. -1 if there is nothing.
layout(location = 0) out vec4 outBack;
// The same for what is closer than the focus, with 0 if there is nothing.
layout(location = 1) out vec4 outNear;

void main() {
    ivec2 size = textureSize(m_Texture, 0);
    ivec2 corner = ivec2(floor(texCoord * vec2(size) - 0.5));
    vec4 back = vec4(0.0);
    vec4 near = vec4(0.0);
    float backRadius = -1.0;
    float nearRadius = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 texel = clamp(corner + ivec2(i & 1, i >> 1), ivec2(0), size - 1);
        vec3 color = cleanColor(texelFetch(m_Texture, texel, 0).rgb);
        float radius = texelFetch(m_Circles, texel, 0).r * m_Height;
        // What is sharp stays in the full picture, so it counts little here.
        vec4 weighted = vec4(color, 1.0) * (abs(radius) + 1e-3);
        if (radius >= 0.0) {
            back += weighted;
            backRadius = max(backRadius, radius);
        } else {
            near += weighted;
            nearRadius = max(nearRadius, -radius);
        }
    }
    outBack = vec4(back.rgb / max(back.a, 1e-6), backRadius);
    outNear = vec4(near.rgb / max(near.a, 1e-6), nearRadius);
}
