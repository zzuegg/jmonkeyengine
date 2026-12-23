#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
uniform float m_MaxDistance;
uniform mat4 g_ProjectionMatrix;

layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outDistance;

void main() {
    // The target is a little larger than the scene. The rest is a mirror image, so that
    // the mip maps at the edge show the average of what is there.
    ivec2 size = textureSize(m_Depth, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    pixel = max(min(pixel, 2 * size - 1 - pixel), 0);

    // One infinite pixel would fill whole squares of the mip maps.
    vec4 color = texelFetch(m_Texture, pixel, 0);
    outColor = any(isnan(color)) ? vec4(0.0, 0.0, 0.0, 1.0) : clamp(color, 0.0, 60000.0);

    vec2 screenCoord = (vec2(pixel) + 0.5) / vec2(size);
    float distance = -Depth_toViewPosition(texelFetch(m_Depth, pixel, 0).r, screenCoord, g_ProjectionMatrix).z;
    // Rounding can make this negative or infinite if the far plane is very far away.
    if (!(distance > 0.0)) {
        distance = m_MaxDistance;
    }
    outDistance = vec4(min(distance, m_MaxDistance), 0.0, 0.0, 1.0);
}
