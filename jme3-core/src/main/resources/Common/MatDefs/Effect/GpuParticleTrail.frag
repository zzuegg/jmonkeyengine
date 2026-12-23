#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif

// Keeps the current positions as one tile of the trail texture

uniform sampler2D m_StateA;
uniform sampler2D m_StateB;
uniform vec2 m_TileOffset;

layout(location = 0) out vec4 outPoint;

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy) - ivec2(m_TileOffset);
    // the lifetime tells whose position this is after the slot is reused
    outPoint = vec4(texelFetch(m_StateA, texel, 0).xyz, texelFetch(m_StateB, texel, 0).w);
}
