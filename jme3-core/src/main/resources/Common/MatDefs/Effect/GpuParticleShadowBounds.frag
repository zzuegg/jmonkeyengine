#ifdef GL_ES
precision highp float;
precision highp int;
#endif

// Every particle covers the same texel, and the blending keeps the smallest value
layout(location = 0) out vec4 outMin;
layout(location = 1) out vec4 outMax;

flat in vec3 vShadowMin;
flat in vec3 vShadowMax;

void main() {
    outMin = vec4(vShadowMin, 0.0);
    outMax = vec4(vShadowMax, 0.0);
}
