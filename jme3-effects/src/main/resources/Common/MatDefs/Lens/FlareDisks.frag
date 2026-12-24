#import "Common/ShaderLib/GLSLCompat.glsllib"

// Turns each point of the picture into a disk, which is the shape that the aperture gives to
// reflections inside a lens.

uniform sampler2D m_Texture;
// Relative to the height
uniform float m_Radius;

varying vec2 texCoord;

/** Fades to the borders, so that nothing jumps when a light leaves the picture. */
vec3 getLight(vec2 uv) {
    vec2 border = smoothstep(vec2(0.0), vec2(0.12), 0.5 - abs(uv - 0.5));
    return textureLod(m_Texture, uv, 0.0).rgb * border.x * border.y;
}

void main() {
    vec2 size = vec2(textureSize(m_Texture, 0));
    vec2 radius = m_Radius * vec2(size.y / size.x, 1.0);
    vec3 sum = vec3(0.0);
    for (int i = 0; i < SAMPLES; i++) {
        // Points that cover a disk evenly.
        float angle = float(i) * 2.3999632;
        float distance = sqrt((float(i) + 0.5) / float(SAMPLES));
        sum += getLight(texCoord + vec2(cos(angle), sin(angle)) * distance * radius);
    }
    gl_FragColor = vec4(sum / float(SAMPLES), 1.0);
}
