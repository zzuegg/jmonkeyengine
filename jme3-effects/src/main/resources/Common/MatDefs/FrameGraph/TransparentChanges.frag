#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CompressedBrightness.glsllib"

// Finds out where transparent objects have suddenly changed the picture, such as sparks and
// rain. What earlier frames have shown there is of no use for temporal anti-aliasing.
// Edges and thin lines that stand still come and go too, because each frame sees the scene
// from another point inside the pixels. So this remembers the range of the last frames.
// Many sparks can hit the same pixel again and again too. They differ from such edges and lines
// by covering several pixels where nothing was close by in the last frame.
//
// Red and green: the smallest and largest brightness that transparent objects have added.
// Blue: what they add now. Alpha: 1 for a sudden change.

uniform sampler2D m_Texture;
uniform sampler2D m_Before;
uniform sampler2D m_Velocity;
#ifdef HISTORY_VALID
    uniform sampler2D m_History;
#endif


varying vec2 texCoord;

/** Compares a change with the whole effect of the transparent objects. */
float getImportance(float change, float effect) {
    return smoothstep(0.4, 0.8, change / max(effect, 1e-4)) * smoothstep(0.01, 0.04, change);
}

float getEffect(ivec2 pixel) {
    pixel = clamp(pixel, ivec2(0), textureSize(m_Texture, 0) - 1);
    return getCompressedBrightness(texelFetch(m_Texture, pixel, 0).rgb) - texelFetch(m_Before, pixel, 0).r;
}

/** Tests whether the pixel is part of something that is at least two pixels wide and high. */
bool isSolid(ivec2 pixel, float now) {
    for (int i = 0; i < 4; i++) {
        ivec2 side = ivec2((i & 1) * 2 - 1, (i & 2) - 1);
        float weakest = min(getEffect(pixel + side) / now,
                min(getEffect(pixel + ivec2(side.x, 0)) / now, getEffect(pixel + ivec2(0, side.y)) / now));
        if (weakest > 0.5) {
            return true;
        }
    }
    return false;
}

#ifdef HISTORY_VALID
    /** Returns the most similar effect around a place in the last frame. */
    float getClosest(vec2 uv, float now) {
        vec2 size = 1.0 / vec2(textureSize(m_History, 0));
        float closest = 0.0;
        for (int i = 0; i < 9; i++) {
            float before = texture2D(m_History, uv + vec2(i % 3 - 1, i / 3 - 1) * size).b;
            closest = abs(before - now) < abs(closest - now) ? before : closest;
        }
        return closest;
    }
#endif

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float now = getEffect(pixel);
    vec2 uv = texCoord - texelFetch(m_Velocity, pixel, 0).rg;
    bool isVisible = all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0)));
    #ifdef HISTORY_LOST
        // The number of pixels has changed.
        isVisible = false;
    #endif
    // Without a history, there were no transparent objects before.
    vec4 history = isVisible ? vec4(0.0) : vec4(now, now, now, 0.0);
    #ifdef HISTORY_VALID
        if (isVisible) {
            history = texture2D(m_History, uv);
        }
    #endif
    float outside = max(max(history.r - now, now - history.g), 0.0);
    float change = getImportance(outside, max(abs(now), max(abs(history.r), abs(history.g))));
    // What came suddenly and is gone must not stay either.
    float difference = abs(now - history.b);
    change = max(change, history.a * getImportance(difference, max(abs(now), abs(history.b))));
    #ifdef HISTORY_VALID
        if (isVisible && change < 1.0 && abs(now) > 0.01) {
            float added = getImportance(abs(now - getClosest(uv, now)), abs(now));
            if (added > change && isSolid(pixel, now)) {
                change = added;
            }
        }
    #endif
    // Forgets slowly.
    vec2 range = vec2(min(now, mix(history.r, now, 0.05)), max(now, mix(history.g, now, 0.05)));
    gl_FragColor = vec4(range, now, change);
}
