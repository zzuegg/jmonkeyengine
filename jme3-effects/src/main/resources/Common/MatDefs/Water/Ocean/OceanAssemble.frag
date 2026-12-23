#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp sampler2DArray;
#endif

// Unpacks one cascade into the textures that the surface is drawn with, and
// lets foam form where waves break and fade over time.

uniform sampler2D m_SourceA;
uniform sampler2D m_SourceB;
uniform sampler2DArray m_History;
uniform int m_Size;
uniform int m_Cascade;
uniform float m_FoamRemaining;
uniform float m_FoamThreshold;
uniform float m_FoamGain;

// displacement.xyz, d(displacement.x)/dz
layout(location = 0) out vec4 outDisplacement;
// d(height)/dx, d(height)/dz, d(displacement.x)/dx, d(displacement.z)/dz
layout(location = 1) out vec4 outDerivatives;
// foam, and the squares and product of the slopes. The mipmaps of the squares
// tell how rough the surface is within a pixel.
layout(location = 2) out vec4 outMoments;

void main() {
    ivec2 local = ivec2(gl_FragCoord.xy);
    ivec2 texel = local + ivec2(m_Cascade * m_Size, 0);
    vec4 a = texelFetch(m_SourceA, texel, 0);
    vec4 b = texelFetch(m_SourceB, texel, 0);

    outDisplacement = a;
    outDerivatives = b;

    // The area that a unit of surface at rest covers now
    float area = (1.0 + b.z) * (1.0 + b.w) - a.w * a.w;
    float fresh = clamp((m_FoamThreshold - area) * m_FoamGain, 0.0, 1.0);
    // The history is undefined at first, and may not even be a number.
    float old = m_FoamRemaining > 0.0
            ? texelFetch(m_History, ivec3(local, m_Cascade), 0).r * m_FoamRemaining : 0.0;
    outMoments = vec4(max(fresh, old), b.x * b.x, b.y * b.y, b.x * b.y);
}
