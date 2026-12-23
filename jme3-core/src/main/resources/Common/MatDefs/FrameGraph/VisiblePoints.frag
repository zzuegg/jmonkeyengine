#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

// Writes where the scene is at some pixels, relative to the camera and with the axes of the
// world. Alpha is 0 where there is nothing.

uniform sampler2D m_Depth;
uniform mat4 g_ProjectionMatrix;
uniform mat3 m_ViewToWorld;
uniform vec2 m_Offset;

varying vec2 texCoord;

void main() {
    vec2 size = vec2(textureSize(m_Depth, 0));
    vec2 place = texCoord + (m_Offset - 0.5) * vec2(dFdx(texCoord.x), dFdy(texCoord.y));
    ivec2 texel = clamp(ivec2(place * size), ivec2(0), ivec2(size) - 1);
    float depth = texelFetch(m_Depth, texel, 0).r;
    if (Depth_isBackground(depth)) {
        gl_FragColor = vec4(0.0);
        return;
    }
    vec3 position = Depth_toViewPosition(depth, (vec2(texel) + 0.5) / size, g_ProjectionMatrix);
    gl_FragColor = vec4(m_ViewToWorld * position, 1.0);
}
