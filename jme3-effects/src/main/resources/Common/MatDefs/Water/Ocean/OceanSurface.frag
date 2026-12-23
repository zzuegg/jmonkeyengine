#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp sampler2DArray;
#endif

// Writes what the shading pass needs to know about the surface.

uniform sampler2DArray m_Derivatives;
uniform sampler2DArray m_Moments;
uniform sampler2D m_FoamMap;
uniform int m_CascadeCount;
uniform vec4 m_CascadeScales;
uniform vec4 m_CascadeOffsetsX;
uniform vec4 m_CascadeOffsetsZ;
uniform vec3 m_EyePosition;
uniform float m_FoamScale;
uniform vec4 m_FoamOffsets;
uniform float m_RippleVariance;

in vec2 restPosition;
in vec3 worldPosition;

// Slopes in X and Z, variance of the slope within the pixel (negative on the
// underside), foam coverage
layout(location = 0) out vec4 outSurface;
// Distance from the eye
layout(location = 1) out vec4 outDistance;

// Must match OceanRenderer
const float FOAM_DETAIL = 3.17;

void main() {
    vec4 derivatives = vec4(0.0);
    float variance = m_RippleVariance;
    float foam = 0.0;
    // Patches of foam not much larger than a pixel would look like dots, so
    // blur them from far away.
    vec2 footprint = max(abs(dFdx(restPosition)), abs(dFdy(restPosition)));
    float blur = 2.0 * smoothstep(0.5, 4.0, max(footprint.x, footprint.y));
    for (int i = 0; i < m_CascadeCount; i++) {
        vec3 uv = vec3(restPosition * m_CascadeScales[i]
                + vec2(m_CascadeOffsetsX[i], m_CascadeOffsetsZ[i]), float(i));
        vec4 d = texture(m_Derivatives, uv);
        vec4 m = texture(m_Moments, uv);
        derivatives += d;
        // Waves that are filtered out turn into roughness.
        variance += max(m.y - d.x * d.x, 0.0) + max(m.z - d.y * d.y, 0.0);
        foam += texture(m_Moments, uv, blur).x;
    }
    vec2 slope = derivatives.xy / max(vec2(1.0) + derivatives.zw, vec2(0.3));
    // Waves about the size of a pixel would make the glitter flicker.
    vec2 acrossX = dFdx(slope);
    vec2 acrossY = dFdy(slope);
    variance += min(0.5 * (dot(acrossX, acrossX) + dot(acrossY, acrossY)), 0.1);

    // Foam opens into a lace as it fades. Where the pattern is too small to
    // see, its average remains.
    foam = clamp(foam, 0.0, 1.0);
    vec2 foamCoord = restPosition * m_FoamScale;
    vec2 texels = fwidth(foamCoord) * vec2(textureSize(m_FoamMap, 0));
    float pattern = texture(m_FoamMap, foamCoord + m_FoamOffsets.xy).r * 0.7
            + texture(m_FoamMap, foamCoord.yx * FOAM_DETAIL + m_FoamOffsets.zw).r * 0.3;
    float lace = smoothstep(0.75 - 0.6 * foam, 1.0 - 0.45 * foam, pattern) * (0.6 + 0.4 * pattern);
    float average = foam * (0.25 + 0.5 * foam);
    float unseen = smoothstep(2.0, 6.0, log2(max(max(texels.x, texels.y), 1.0)));
    foam = mix(max(lace, 0.2 * foam) * smoothstep(0.0, 0.05, foam), average, unseen);

    outSurface = vec4(slope, gl_FrontFacing ? variance : -variance, foam);
    outDistance = vec4(distance(worldPosition, m_EyePosition), 0.0, 0.0, 1.0);
}
