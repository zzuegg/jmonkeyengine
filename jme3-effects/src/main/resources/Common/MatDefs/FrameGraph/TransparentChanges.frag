#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CompressedBrightness.glsllib"

// Finds out where transparent objects have suddenly changed the picture, such as sparks and
// rain. What earlier frames have shown there is of no use for temporal anti-aliasing.
// Edges and thin lines that stand still come and go too, because each frame sees the scene
// from another point inside the pixels. So this remembers the range of the last frames.
//
// Red and green: the smallest and largest brightness that transparent objects have added.
// Blue: what they add now. Alpha: 1 for a sudden change.

uniform sampler2D m_Texture;
uniform sampler2D m_Before;
#ifdef HISTORY_VALID
    uniform sampler2D m_Velocity;
    uniform sampler2D m_History;
#endif

varying vec2 texCoord;

/** Compares a change with the whole effect of the transparent objects. */
float getImportance(float change, float effect) {
    return smoothstep(0.4, 0.8, change / max(effect, 1e-4)) * smoothstep(0.01, 0.04, change);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float now = getCompressedBrightness(texelFetch(m_Texture, pixel, 0).rgb) - texelFetch(m_Before, pixel, 0).r;
    vec2 range = vec2(now);
    float change = 0.0;
    #ifdef HISTORY_VALID
        vec2 uv = texCoord - texelFetch(m_Velocity, pixel, 0).rg;
        if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0)))) {
            vec4 history = texture2D(m_History, uv);
            float outside = max(max(history.r - now, now - history.g), 0.0);
            change = getImportance(outside, max(abs(now), max(abs(history.r), abs(history.g))));
            // What came suddenly and is gone must not stay either.
            float difference = abs(now - history.b);
            change = max(change, history.a * getImportance(difference, max(abs(now), abs(history.b))));
            // Forgets slowly.
            range = vec2(min(now, mix(history.r, now, 0.05)), max(now, mix(history.g, now, 0.05)));
        }
    #endif
    gl_FragColor = vec4(range, now, change);
}
