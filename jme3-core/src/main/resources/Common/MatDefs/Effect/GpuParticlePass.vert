in vec3 inPosition;

void main() {
    // FullscreenTriangle spans 0 to 2
    gl_Position = vec4(inPosition.xy * 2.0 - 1.0, 0.0, 1.0);
}
