#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif

// Calculates the Fourier coefficients of the surface at the current time.
// Two real quantities A and B share one complex transform as A + i * B:
//   outA = (displacement.x + i * height,       displacement.z + i * d(displacement.x)/dz)
//   outB = (d(height)/dx + i * d(height)/dz,   d(displacement.x)/dx + i * d(displacement.z)/dz)

uniform sampler2D m_Amplitudes;
uniform sampler2D m_Cycles;
uniform int m_Size;
uniform vec4 m_CascadeLengths;
uniform float m_Turns;
uniform float m_Choppiness;

layout(location = 0) out vec4 outA;
layout(location = 1) out vec4 outB;

const float TWO_PI = 6.28318530718;

vec2 timesI(vec2 c) {
    return vec2(-c.y, c.x);
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    float cycles = texelFetch(m_Cycles, texel, 0).r;
    if (cycles == 0.0) {
        outA = vec4(0.0);
        outB = vec4(0.0);
        return;
    }

    ivec2 index = ivec2(texel.x % m_Size, texel.y);
    ivec2 n = ivec2(index.x < m_Size / 2 ? index.x : index.x - m_Size,
                    index.y < m_Size / 2 ? index.y : index.y - m_Size);
    vec2 k = vec2(n) * TWO_PI / m_CascadeLengths[texel.x / m_Size];
    float invK = 1.0 / length(k);

    float phase = TWO_PI * fract(cycles * m_Turns);
    float c = cos(phase);
    float s = sin(phase);
    vec4 a = texelFetch(m_Amplitudes, texel, 0);
    vec2 height = vec2((a.x + a.z) * c + (a.y - a.w) * s,
                       (a.y + a.w) * c + (a.z - a.x) * s);
    vec2 iHeight = timesI(height);

    vec2 dx = iHeight * k.x * invK * m_Choppiness;
    vec2 dz = iHeight * k.y * invK * m_Choppiness;
    vec2 dxx = -height * k.x * k.x * invK * m_Choppiness;
    vec2 dzz = -height * k.y * k.y * invK * m_Choppiness;
    vec2 dxz = -height * k.x * k.y * invK * m_Choppiness;
    vec2 slopeX = iHeight * k.x;
    vec2 slopeZ = iHeight * k.y;

    outA = vec4(dx + iHeight, dz + timesI(dxz));
    outB = vec4(slopeX + timesI(slopeZ), dxx + timesI(dzz));
}
