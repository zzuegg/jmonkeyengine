#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
uniform mat4 m_ClipToView;

layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outDistance;

void main() {
    // The target is a little larger than the scene. The last pixels are repeated there.
    ivec2 size = textureSize(m_Depth, 0);
    ivec2 pixel = min(ivec2(gl_FragCoord.xy), size - 1);
    outColor = texelFetch(m_Texture, pixel, 0);
    float depth = texelFetch(m_Depth, pixel, 0).r;
    vec2 screenCoord = (vec2(pixel) + 0.5) / vec2(size);
    vec4 view = m_ClipToView * vec4(vec3(screenCoord, depth) * 2.0 - 1.0, 1.0);
    // Small enough for half floats.
    outDistance = vec4(min(-view.z / view.w, 60000.0), 0.0, 0.0, 1.0);
}
