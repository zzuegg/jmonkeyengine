#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/AntiAliasing/DisplayColor.glsllib"

// Mixes each pixel with the ones across its edges. Adapted from SMAA, see SmaaWeights.frag for
// its license.

uniform sampler2D m_Texture;
uniform sampler2D m_Weights;

varying vec2 texCoord;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(m_Texture, 0) - 1;
    vec4 center = texelFetch(m_Texture, pixel, 0);
    // Right, bottom, left, top
    vec4 a;
    a.x = pixel.x < last.x ? texelFetch(m_Weights, pixel + ivec2(1, 0), 0).a : 0.0;
    a.y = pixel.y < last.y ? texelFetch(m_Weights, pixel + ivec2(0, 1), 0).g : 0.0;
    a.wz = texelFetch(m_Weights, pixel, 0).xz;
    if (dot(a, vec4(1.0)) < 1e-5) {
        gl_FragColor = center;
        return;
    }
    bool isHorizontal = max(a.x, a.z) > max(a.y, a.w);
    vec2 part = isHorizontal ? a.xz : a.yw;
    ivec2 side = isHorizontal ? ivec2(1, 0) : ivec2(0, 1);
    // Each side counts by its own weight.
    vec2 share = part / (part.x + part.y);
    vec3 mixture = vec3(share.x * (1.0 - part.x) + share.y * (1.0 - part.y), share * part);

    float exposure = DisplayColor_getExposure();
    center = DisplayColor_clean(center);
    vec4 after = DisplayColor_clean(texelFetch(m_Texture, min(pixel + side, last), 0));
    vec4 before = DisplayColor_clean(texelFetch(m_Texture, max(pixel - side, ivec2(0)), 0));
    mixture *= vec3(DisplayColor_getWeight(center.rgb, exposure), DisplayColor_getWeight(after.rgb, exposure),
            DisplayColor_getWeight(before.rgb, exposure));
    gl_FragColor = (center * mixture.x + after * mixture.y + before * mixture.z)
            / (mixture.x + mixture.y + mixture.z);
}
