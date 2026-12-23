#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Collects what moves over each pixel while the shutter is open. Adapted from the ideas in
// Guertin, McGuire, Nowrouzezahrai, "A Fast and Stable Feature-Aware Motion Blur Filter".

uniform sampler2D m_Texture;
uniform sampler2D m_Streaks;
uniform sampler2D m_Tiles;
uniform float m_TileSize;

// Shorter streaks are not visible.
const float SHORTEST = 0.5;

/** How many samples each side needs. More than one for each pixel would be wasted. */
int getPairs(float radius) {
    return clamp(int(ceil(radius)), 2, SAMPLES / 2);
}

/** Hides the gaps between the samples, if there are any. */
float getOffset(float radius, int pairs, float noise) {
    return mix(0.5, noise, smoothstep(1.0, 1.5, radius / float(pairs)));
}

/** Where a sample is on the streak, from -1 to 1. */
float getPosition(int i, int pairs, float offset) {
    return (float(i) + offset) / float(pairs) - 1.0;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(m_Texture, 0) - 1;
    vec4 color = texelFetch(m_Texture, pixel, 0);
    color.rgb = cleanColor(color.rgb);

    // A fixed pattern, so that it does not flicker.
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    // Moves the borders of the tiles a little for each pixel, which hides them.
    vec2 shift = (vec2(noise, fract(noise * 7.31 + 0.37)) - 0.5) * 0.5;
    ivec2 tile = ivec2(floor(gl_FragCoord.xy / m_TileSize + shift));
    vec2 longest = texelFetch(m_Tiles, clamp(tile, ivec2(0), textureSize(m_Tiles, 0) - 1), 0).rg;
    float longestLength = length(longest);
    if (longestLength < SHORTEST) {
        gl_FragColor = color;
        return;
    }

    vec4 center = texelFetch(m_Streaks, pixel, 0);
    float softness = 0.02 * abs(center.z) + 1e-3;

    // What moves over this pixel. It must be closer, and its own streak must reach here.
    vec2 direction = longest / longestLength;
    int pairs = getPairs(longestLength);
    float offset = getOffset(longestLength, pairs, noise);
    vec4 front = vec4(0.0);
    for (int i = 0; i < 2 * pairs; i++) {
        float position = getPosition(i, pairs, offset);
        ivec2 p = clamp(pixel + ivec2(floor(longest * position + 0.5)), ivec2(0), last);
        vec4 other = texelFetch(m_Streaks, p, 0);
        float weight = smoothstep(softness, 2.0 * softness, center.z - other.z)
                * clamp(abs(dot(other.xy, direction)) - abs(position) * longestLength + 0.5, 0.0, 1.0);
        front += vec4(cleanColor(texelFetch(m_Texture, p, 0).rgb), 1.0) * weight;
    }
    front /= float(2 * pairs);

    // The rest of the time, this pixel shows its own surface, which moves too, and what
    // appears behind it.
    float ownLength = length(center.xy);
    if (ownLength >= SHORTEST) {
        pairs = getPairs(ownLength);
        offset = getOffset(ownLength, pairs, noise);
        vec4 sum = vec4(color.rgb, 1.0) * 0.01;
        for (int i = 0; i < 2 * pairs; i++) {
            float position = getPosition(i, pairs, offset);
            ivec2 p = clamp(pixel + ivec2(floor(center.xy * position + 0.5)), ivec2(0), last);
            float weight = 1.0 - smoothstep(softness, 2.0 * softness, center.z - texelFetch(m_Streaks, p, 0).z);
            sum += vec4(cleanColor(texelFetch(m_Texture, p, 0).rgb), 1.0) * weight;
        }
        color.rgb = sum.rgb / sum.a;
    }
    color.rgb = color.rgb * (1.0 - front.a) + front.rgb;
    gl_FragColor = color;
}
