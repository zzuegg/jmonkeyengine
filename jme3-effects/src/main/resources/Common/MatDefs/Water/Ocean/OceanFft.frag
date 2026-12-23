#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif

// One step of a Stockham FFT along the rows or columns of square tiles that lie
// side by side. Each texel holds two independent complex numbers per target.

uniform sampler2D m_SourceA;
uniform sampler2D m_SourceB;
uniform int m_Size;
uniform int m_Done;
uniform int m_Radix;

layout(location = 0) out vec4 outA;
layout(location = 1) out vec4 outB;

const float TWO_PI = 6.28318530718;

vec4 rotate(vec4 pair, vec2 r) {
    return vec4(pair.x * r.x - pair.y * r.y, pair.x * r.y + pair.y * r.x,
                pair.z * r.x - pair.w * r.y, pair.z * r.y + pair.w * r.x);
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    #ifdef VERTICAL
        int target = texel.y;
        ivec2 origin = ivec2(texel.x, 0);
        ivec2 axis = ivec2(0, 1);
    #else
        int target = texel.x % m_Size;
        ivec2 origin = ivec2(texel.x - target, texel.y);
        ivec2 axis = ivec2(1, 0);
    #endif

    int joined = m_Done * m_Radix;
    int source = (target / joined) * m_Done + target % m_Done;
    float turn = float(target % joined) / float(joined);

    outA = vec4(0.0);
    outB = vec4(0.0);
    for (int q = 0; q < m_Radix; q++) {
        ivec2 from = origin + axis * (source + q * (m_Size / m_Radix));
        float angle = TWO_PI * fract(turn * float(q));
        vec2 rotation = vec2(cos(angle), sin(angle));
        outA += rotate(texelFetch(m_SourceA, from, 0), rotation);
        outB += rotate(texelFetch(m_SourceB, from, 0), rotation);
    }
}
