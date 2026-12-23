#import "Common/ShaderLib/GLSLCompat.glsllib"

// Halves an image with 13 bilinear samples, which avoids flicker from small lights.
// See Jimenez, "Next Generation Post Processing in Call of Duty: Advanced Warfare".

uniform sampler2D m_Texture;
varying vec2 texCoord;

vec3 fetch(vec2 offset, vec2 texel) {
    vec3 color = texture2D(m_Texture, texCoord + offset * texel).rgb;
    #ifdef FIRST
        // One broken pixel would otherwise spread over the whole screen.
        color = mix(color, vec3(0.0), vec3(isnan(color.r) || isnan(color.g) || isnan(color.b)));
        color = clamp(color, 0.0, 60000.0);
    #endif
    return color;
}

float weight(vec3 color) {
    #ifdef STABILIZE
        return 1.0 / (1.0 + max(color.r, max(color.g, color.b)));
    #else
        return 1.0;
    #endif
}

void main() {
    vec2 texel = 1.0 / vec2(textureSize(m_Texture, 0));

    vec3 a = fetch(vec2(-2.0,  2.0), texel);
    vec3 b = fetch(vec2( 0.0,  2.0), texel);
    vec3 c = fetch(vec2( 2.0,  2.0), texel);
    vec3 d = fetch(vec2(-2.0,  0.0), texel);
    vec3 e = fetch(vec2( 0.0,  0.0), texel);
    vec3 f = fetch(vec2( 2.0,  0.0), texel);
    vec3 g = fetch(vec2(-2.0, -2.0), texel);
    vec3 h = fetch(vec2( 0.0, -2.0), texel);
    vec3 i = fetch(vec2( 2.0, -2.0), texel);
    vec3 j = fetch(vec2(-1.0,  1.0), texel);
    vec3 k = fetch(vec2( 1.0,  1.0), texel);
    vec3 l = fetch(vec2(-1.0, -1.0), texel);
    vec3 m = fetch(vec2( 1.0, -1.0), texel);

    // Five overlapping boxes. The center one counts as much as the others together.
    vec3 center = (j + k + l + m) * 0.25;
    vec3 topLeft = (a + b + d + e) * 0.25;
    vec3 topRight = (b + c + e + f) * 0.25;
    vec3 bottomLeft = (d + e + g + h) * 0.25;
    vec3 bottomRight = (e + f + h + i) * 0.25;

    float w0 = 0.5 * weight(center);
    float w1 = 0.125 * weight(topLeft);
    float w2 = 0.125 * weight(topRight);
    float w3 = 0.125 * weight(bottomLeft);
    float w4 = 0.125 * weight(bottomRight);
    vec3 sum = center * w0 + topLeft * w1 + topRight * w2 + bottomLeft * w3 + bottomRight * w4;
    gl_FragColor = vec4(sum / (w0 + w1 + w2 + w3 + w4), 1.0);
}
