#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

// Computes how large the disk is into which a lens turns each point. This is the radius
// relative to the height of the picture, negative for what is closer than the focus.

uniform sampler2D m_Depth;
uniform float m_Strength;
uniform float m_MaxRadius;
#ifdef FOCUS_TEXTURE
    uniform sampler2D m_FocusTexture;
#else
    uniform float m_Focus;
#endif
#ifdef HISTORY_VALID
    uniform sampler2D m_History;
    uniform sampler2D m_Velocity;
#endif

varying vec2 texCoord;

float circle(vec2 uv, float focus) {
    float depth = textureLod(m_Depth, uv, 0.0).r;
    float inverseDistance = Depth_isBackground(depth) ? 0.0 : 1.0 / Depth_toDistance(depth);
    return clamp((focus - inverseDistance) * m_Strength, -m_MaxRadius, m_MaxRadius);
}

void main() {
    #ifdef FOCUS_TEXTURE
        float focus = texelFetch(m_FocusTexture, ivec2(0), 0).r;
    #else
        float focus = m_Focus;
    #endif
    float radius = circle(texCoord, focus);
    #ifdef HISTORY_VALID
        // Anti-aliasing moves the depth inside the pixels in each frame, but the picture
        // stands still. Without this, the edges of blurred objects would tremble.
        vec2 size = vec2(textureSize(m_Depth, 0));
        float smallest = radius;
        float largest = radius;
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                float other = circle(texCoord + vec2(x, y) / size, focus);
                smallest = min(smallest, other);
                largest = max(largest, other);
            }
        }
        vec2 uv = texCoord - textureLod(m_Velocity, texCoord, 0.0).rg;
        if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0)))) {
            float previous = clamp(textureLod(m_History, uv, 0.0).r, smallest, largest);
            radius = mix(previous, radius, 0.1);
        }
    #endif
    gl_FragColor = vec4(radius, 0.0, 0.0, 1.0);
}
