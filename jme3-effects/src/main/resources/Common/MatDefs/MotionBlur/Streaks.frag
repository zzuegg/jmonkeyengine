#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

// Computes how far each pixel moves while the shutter is open, to each side and in pixels,
// and how far away it is.

uniform sampler2D m_Velocity;
uniform sampler2D m_Depth;
uniform vec2 m_Scale;
uniform float m_MaxRadius;

varying vec2 texCoord;

void main() {
    vec2 velocity = textureLod(m_Velocity, texCoord, 0.0).rg;
    vec2 streak = vec2(0.0);
    // Larger values belong to what was not visible before.
    if (max(abs(velocity.x), abs(velocity.y)) <= 1.0) {
        streak = velocity * m_Scale;
        streak *= min(1.0, m_MaxRadius / max(length(streak), 1e-4));
    }
    float depth = textureLod(m_Depth, texCoord, 0.0).r;
    float distance = Depth_isBackground(depth) ? 60000.0 : clamp(Depth_toDistance(depth), -60000.0, 60000.0);
    gl_FragColor = vec4(streak, distance, 1.0);
}
