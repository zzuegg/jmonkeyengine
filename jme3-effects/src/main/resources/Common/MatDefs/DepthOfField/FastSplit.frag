#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Makes the picture smaller, and separates what is closer than the focus from the rest.
// Colors are multiplied by the size of their disks, from 0 to 1 for the largest one. So the
// filter of the graphics card can be used without mixing in anything sharp.

uniform sampler2D m_Texture;
uniform sampler2D m_Circles;
uniform float m_MaxRadius;

in vec2 texCoord;

layout(location = 0) out vec4 outBack;
layout(location = 1) out vec4 outNear;

void main() {
    ivec2 size = textureSize(m_Texture, 0);
    ivec2 corner = ivec2(floor(texCoord * vec2(size) - float(DIVISOR) * 0.5 + 0.5));
    outBack = vec4(0.0);
    outNear = vec4(0.0);
    for (int y = 0; y < DIVISOR; y++) {
        for (int x = 0; x < DIVISOR; x++) {
            ivec2 texel = clamp(corner + ivec2(x, y), ivec2(0), size - 1);
            float radius = texelFetch(m_Circles, texel, 0).r / m_MaxRadius;
            vec4 color = vec4(cleanColor(texelFetch(m_Texture, texel, 0).rgb), 1.0) * abs(radius);
            if (radius > 0.0) {
                outBack += color;
            } else {
                outNear += color;
            }
        }
    }
    outBack /= float(DIVISOR * DIVISOR);
    outNear /= float(DIVISOR * DIVISOR);
}
