#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif
#import "Common/ShaderLib/GpuParticles.glsllib"

// x = sort key, ascending; y = particle slot. Dead particles have a huge key.
layout(location = 0) out vec4 outOrder;

#ifdef WRITE_KEYS

uniform sampler2D m_StateA;
uniform sampler2D m_StateB;
uniform int m_Capacity;
uniform int m_First;
uniform int m_Count;
uniform vec4 m_DepthPlane;

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    int width = textureSize(m_StateA, 0).x;
    int index = texel.y * width + texel.x;
    outOrder = vec4(2e30, 0.0, 0.0, 0.0);
    if (index < m_Count) {
        int slot = (m_First + index) % m_Capacity;
        vec4 a = texelFetch(m_StateA, particleTexel(slot, width), 0);
        if (a.w < texelFetch(m_StateB, particleTexel(slot, width), 0).w) {
            outOrder.x = -dot(m_DepthPlane, vec4(a.xyz, 1.0)); // far to near
        }
        outOrder.y = float(slot);
    }
}

#else

// Bitonic sort. One pass does up to three steps, on groups of 2, 4 or 8 entries
// whose indices differ in LEVELS neighboring bits.
const int GROUP = 1 << LEVELS;

uniform sampler2D m_Order;
uniform int m_SortBlock; // log2 of the size of the runs being merged
uniform int m_SortStep;  // highest index bit that this pass compares

bool isAfter(vec2 a, vec2 b) {
    // ties are broken by slot, so equal distances cannot flicker
    return a.x > b.x || (a.x == b.x && a.y > b.y);
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    int width = textureSize(m_Order, 0).x;
    int index = texel.y * width + texel.x;
    int low = m_SortStep - LEVELS + 1;
    int self = (index >> low) & (GROUP - 1);
    int base = index - (self << low);
    bool ascending = ((index >> m_SortBlock) & 1) == 0;

    vec2 e[GROUP];
    for (int i = 0; i < GROUP; i++) {
        e[i] = texelFetch(m_Order, particleTexel(base + (i << low), width), 0).xy;
    }
    for (int level = LEVELS - 1; level >= 0; level--) {
        int bit = 1 << level;
        for (int i = 0; i < GROUP; i++) {
            if ((i & bit) == 0 && isAfter(e[i], e[i + bit]) == ascending) {
                vec2 swap = e[i];
                e[i] = e[i + bit];
                e[i + bit] = swap;
            }
        }
    }
    outOrder = vec4(e[self], 0.0, 0.0);
}

#endif
