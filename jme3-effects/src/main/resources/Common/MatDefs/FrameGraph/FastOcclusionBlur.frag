#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Blurs a line of 7 texels. The weights are those of two averages over 4 texels, one after
// the other. Together with a second pass in the other direction, this removes a pattern of
// 4x4 texels completely.

uniform sampler2D m_Texture;
uniform sampler2D m_Distance;
uniform bool m_Vertical;

const int REACH = 3;

ivec2 size;

/** Returns a value that changes linearly along a flat surface, or -1e10 without a surface. */
float fetchLinear(ivec2 texel) {
    float distance = texelFetch(m_Distance, texel, 0).r;
    #ifdef ORTHOGRAPHIC
        return distance == 0.0 ? -1e10 : distance;
    #else
        return distance == 0.0 ? -1e10 : 1.0 / distance;
    #endif
}

void main() {
    size = textureSize(m_Texture, 0);
    ivec2 texel = ivec2(gl_FragCoord.xy);
    ivec2 direction = m_Vertical ? ivec2(0, 1) : ivec2(1, 0);
    float occlusion = texelFetch(m_Texture, texel, 0).r;
    float center = fetchLinear(texel);
    if (center < -1e9) {
        gl_FragColor = vec4(1.0);
        return;
    }
    float distances[2 * REACH + 1];
    for (int i = 0; i <= 2 * REACH; i++) {
        distances[i] = fetchLinear(clamp(texel + direction * (i - REACH), ivec2(0), size - 1));
    }
    // The side that continues this surface tells how steep it is.
    float before = center - distances[REACH - 1];
    float after = distances[REACH + 1] - center;
    int place = m_Vertical ? texel.y : texel.x;
    int last = (m_Vertical ? size.y : size.x) - 1;
    float slope = place == 0 || (place < last && abs(after) < abs(before)) ? after : before;
    if (abs(slope) > 1e9) {
        slope = 0.0;
    }
    #ifdef ORTHOGRAPHIC
        float tolerance = Occlusion_tolerance(center);
    #else
        float tolerance = Occlusion_tolerance(1.0 / center) * center * center;
    #endif

    float weights = float(REACH + 1);
    float sum = occlusion * weights;
    for (int i = 0; i <= 2 * REACH; i++) {
        int offset = i - REACH;
        if (offset == 0 || distances[i] < -1e9 || place + offset < 0 || place + offset > last) {
            continue;
        }
        float weight = Occlusion_depthWeight(distances[i] - center - slope * float(offset), tolerance)
                * float(REACH + 1 - abs(offset));
        sum += texelFetch(m_Texture, texel + direction * offset, 0).r * weight;
        weights += weight;
    }
    gl_FragColor = vec4(sum / weights);
}
