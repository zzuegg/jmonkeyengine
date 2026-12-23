#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

// Takes the light of AirShadow.frag away from the scene.

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
// rgb: light that air in the shadow does not scatter, a: 1 / view depth of the surface
uniform sampler2D m_AirShadow;
// View depth = (x + y * depth) / (z + w * depth)
uniform vec4 m_DepthToView;
varying vec2 texCoord;

vec3 takeAway(vec3 color, float depth) {
    float viewDepth = (m_DepthToView.x + m_DepthToView.y * depth) / (m_DepthToView.z + m_DepthToView.w * depth);
    // Average an area of 4x4 pixels, which completes the dither pattern. It moves smoothly,
    // so it covers the outer ones of 5x5 pixels in part. Use those at a similar distance.
    ivec2 size = textureSize(m_AirShadow, 0);
    vec2 corner = texCoord * vec2(size) - 2.0;
    ivec2 first = ivec2(floor(corner));
    vec2 covered = 1.0 - fract(corner);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int y = 0; y < 5; y++) {
        float wy = y == 0 ? covered.y : (y == 4 ? 1.0 - covered.y : 1.0);
        for (int x = 0; x < 5; x++) {
            float wx = x == 0 ? covered.x : (x == 4 ? 1.0 - covered.x : 1.0);
            vec4 s = texelFetch(m_AirShadow, clamp(first + ivec2(x, y), ivec2(0), size - 1), 0);
            float weight = wx * wy * (1.0e-4 + max(0.0, 1.0 - 8.0 * abs(s.a * viewDepth - 1.0)));
            sum += weight * s.rgb;
            weights += weight;
        }
    }
    return max(color - sum / weights, vec3(0.0));
}

void main() {
#ifdef RESOLVE_DEPTH_MS
    vec4 sum = vec4(0.0);
    for (int i = 0; i < m_NumSamplesDepth; i++) {
        vec4 color = fetchTextureSample(m_Texture, texCoord, i);
        sum += vec4(takeAway(color.rgb, fetchTextureSample(m_DepthTexture, texCoord, i).r), color.a);
    }
    gl_FragColor = sum / float(m_NumSamplesDepth);
#else
    vec4 color = getColor(m_Texture, texCoord);
    gl_FragColor = vec4(takeAway(color.rgb, getDepth(m_DepthTexture, texCoord).r), color.a);
#endif
}
