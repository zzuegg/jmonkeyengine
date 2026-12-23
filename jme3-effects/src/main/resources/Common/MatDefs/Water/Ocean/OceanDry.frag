#ifdef GL_ES
precision highp float;
#endif

layout(location = 0) out vec4 outSurface;
layout(location = 1) out vec4 outDistance;

void main() {
    // No water
    outSurface = vec4(0.0);
    outDistance = vec4(0.0);
}
