#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
uniform mat4 m_ClipToView;
uniform float m_MaxDistance;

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

    float depth = texelFetch(m_Depth, pixel, 0).r;
    vec2 screenCoord = (vec2(pixel) + 0.5) / vec2(size);
    vec4 view = m_ClipToView * vec4(vec3(screenCoord, depth) * 2.0 - 1.0, 1.0);
    // Rounding can make w zero or less if the far plane is very far away.
    float distance = view.w > 0.0 ? -view.z / view.w : m_MaxDistance;
    outDistance = vec4(min(distance, m_MaxDistance), 0.0, 0.0, 1.0);
}
