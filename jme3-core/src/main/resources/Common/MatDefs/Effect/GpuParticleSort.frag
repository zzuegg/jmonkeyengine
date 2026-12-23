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
//
// The first step that merges two sorted runs compares the first entry with the
// last one, the second with the second to last, and so on. This way all steps
// move large keys to the end, so whatever is missing to a power of two can be
// treated as entries with the largest key. They never move, and cost nothing.
const int GROUP = 1 << LEVELS;

uniform sampler2D m_Order;
uniform int m_Count;
uniform int m_SortBlock; // log2 of the size of the merged run
uniform int m_SortStep;  // highest index bit that this pass compares

bool isAfter(vec2 a, vec2 b) {
    // ties are broken by slot, so equal distances cannot flicker
    return a.x > b.x || (a.x == b.x && a.y > b.y);
}

vec2 entryAt(int index, int width) {
    return index < m_Count ? texelFetch(m_Order, particleTexel(index, width), 0).xy : vec2(3e30, 0.0);
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    int width = textureSize(m_Order, 0).x;
    int index = texel.y * width + texel.x;
    int low = m_SortStep - LEVELS + 1;
    int self = (index >> low) & (GROUP - 1);
    int halfGroup = GROUP >> 1;
    int restMask = (1 << low) - 1;
    int rest = index & restMask;
    int base = index - (self << low) - rest;
    bool mirrored = m_SortStep == m_SortBlock - 1;
    if (mirrored && self >= halfGroup) {
        rest = restMask - rest;
    }

    vec2 e[GROUP];
    for (int i = 0; i < GROUP; i++) {
        e[i] = entryAt(base + (i << low) + (mirrored && i >= halfGroup ? restMask - rest : rest), width);
    }
    for (int level = LEVELS - 1; level >= 0; level--) {
        int bit = 1 << level;
        for (int i = 0; i < GROUP; i++) {
            int other = mirrored && bit == halfGroup ? GROUP - 1 - i : i + bit;
            if ((i & bit) == 0 && isAfter(e[i], e[other])) {
                vec2 swap = e[i];
                e[i] = e[other];
                e[other] = swap;
            }
        }
    }
    outOrder = vec4(e[self], 0.0, 0.0);
}

#endif
