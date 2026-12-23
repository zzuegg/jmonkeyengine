#import "Common/ShaderLib/GLSLCompat.glsllib"

// Writes where the scene is at some pixels, relative to the camera and with the axes of the
// world. Alpha is 0 where there is nothing.

uniform sampler2D m_Depth;
uniform mat4 m_ClipToView;
uniform mat3 m_ViewToWorld;
uniform vec2 m_Offset;

varying vec2 texCoord;

void main() {
    vec2 size = vec2(textureSize(m_Depth, 0));
    vec2 place = texCoord + (m_Offset - 0.5) * vec2(dFdx(texCoord.x), dFdy(texCoord.y));
    ivec2 texel = clamp(ivec2(place * size), ivec2(0), ivec2(size) - 1);
    float depth = texelFetch(m_Depth, texel, 0).r;
    if (depth >= 1.0) {
        gl_FragColor = vec4(0.0);
        return;
    }
    vec4 position = m_ClipToView * vec4(vec3((vec2(texel) + 0.5) / size, depth) * 2.0 - 1.0, 1.0);
    gl_FragColor = vec4(m_ViewToWorld * (position.xyz / position.w), 1.0);
}
