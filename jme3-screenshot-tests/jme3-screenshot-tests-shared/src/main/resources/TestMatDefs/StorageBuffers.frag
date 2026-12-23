#ifdef GL_ES
precision highp float;
#endif

layout(std430, binding = 1) readonly buffer m_Upper {
    vec4 upperColor;
};
layout(std430, binding = 0) readonly buffer m_Lower {
    vec4 lowerColor;
};

in vec2 texCoord;
out vec4 outColor;

void main() {
    outColor = texCoord.y > 0.5 ? upperColor : lowerColor;
}
