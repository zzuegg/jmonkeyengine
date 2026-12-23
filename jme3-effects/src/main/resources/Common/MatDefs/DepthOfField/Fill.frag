#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/DepthOfField/Lens.glsllib"

// Fills the gaps between the samples, which are visible in the disks of bright points.

layout(location = 0) out vec4 outBack;
layout(location = 1) out vec4 outNear;

// The distance to the neighbors, and how much they count. Without gaps, they would only
// make the disks larger.
vec2 getStep(float radius) {
    float spacing = Lens_spacing(radius);
    return vec2(max(spacing / 2.5, 1.0), smoothstep(1.3, 2.0, spacing));
}

float getWeight(int x, int y, float gaps) {
    float weight = (abs(x) == 2 ? 0.5 : 1.0) * (abs(y) == 2 ? 0.5 : 1.0);
    return x == 0 && y == 0 ? 1.0 : weight * gaps;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(m_Back, 0) - 1;
    outBack = texelFetch(m_Back, pixel, 0);
    outNear = texelFetch(m_Near, pixel, 0);
    if (outBack.a > 1.0) {
        vec2 step = getStep(outBack.a);
        vec4 sum = vec4(0.0);
        for (int y = -2; y <= 2; y++) {
            for (int x = -2; x <= 2; x++) {
                ivec2 p = pixel + ivec2(floor(vec2(x, y) * step.x + 0.5));
                vec4 texel = texelFetch(m_Back, clamp(p, ivec2(0), last), 0);
                // Not from what is sharper.
                float weight = clamp(texel.a / outBack.a * 2.0 - 1.0, 0.0, 1.0);
                sum += vec4(texel.rgb, 1.0) * weight * getWeight(x, y, step.y);
            }
        }
        outBack.rgb = sum.rgb / sum.a;
    }
    float nearRadius = Lens_nearRadius(pixel, 0.0);
    if (nearRadius > 1.0) {
        vec2 step = getStep(nearRadius);
        vec4 sum = vec4(0.0);
        float weights = 0.0;
        for (int y = -2; y <= 2; y++) {
            for (int x = -2; x <= 2; x++) {
                ivec2 p = pixel + ivec2(floor(vec2(x, y) * step.x + 0.5));
                float weight = getWeight(x, y, step.y);
                sum += texelFetch(m_Near, clamp(p, ivec2(0), last), 0) * weight;
                weights += weight;
            }
        }
        outNear = sum / weights;
    }
}
