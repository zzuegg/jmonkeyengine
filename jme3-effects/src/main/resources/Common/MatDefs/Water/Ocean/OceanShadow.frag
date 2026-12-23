#import "Common/ShaderLib/GLSLCompat.glsllib"

// Finds out which parts of the calm sea are in the sun. In contrast to the
// shadow maps, the result can be blurred.

const int SHADOW_CASCADES = 3;

uniform sampler2DShadow m_ShadowMap;
uniform vec3 m_ShadowUp;
uniform vec2 m_ShadowDepth;
uniform vec4 m_ShadowCascades[SHADOW_CASCADES];
uniform vec3 m_SunDirection;

varying vec2 texCoord;

void main() {
    int i = min(int(texCoord.x * float(SHADOW_CASCADES)), SHADOW_CASCADES - 1);
    float up = (texCoord.y - m_ShadowCascades[i].w) / m_ShadowCascades[i].y;
    // How far to go toward the sun to get to the sea
    float toward = -up * m_ShadowUp.y / max(m_SunDirection.y, 0.02);
    float depth = clamp(toward * m_ShadowDepth.x + m_ShadowDepth.y, 0.0, 0.9999);
    gl_FragColor = vec4(textureLod(m_ShadowMap, vec3(texCoord, depth), 0.0));
}
