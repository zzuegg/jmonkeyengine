#import "Common/ShaderLib/GLSLCompat.glsllib"

// Adds up copies of the picture that are mirrored at the center or made smaller or larger, as
// pairs of glass surfaces inside a lens reflect them. The idea for the halo is from Chapman,
// "Pseudo Lens Flare".

uniform sampler2D m_Texture;
// The color, and one divided by the magnification
uniform vec4 m_Ghosts[GHOSTS];
uniform vec4 m_Halo;

varying vec2 texCoord;

// How much larger the red copies are than the green ones, and the green than the blue ones.
const float DISPERSION = 0.025;

/** Fades to 0 at the borders. Without this, disks that touch them would go on as bars. */
float getWindow(vec2 fromCenter) {
    vec2 border = smoothstep(vec2(0.0), vec2(0.04), 0.5 - abs(fromCenter));
    return border.x * border.y;
}

vec3 getColor(vec2 red, vec2 green, vec2 blue) {
    return vec3(textureLod(m_Texture, red + 0.5, 0.0).r, textureLod(m_Texture, green + 0.5, 0.0).g,
            textureLod(m_Texture, blue + 0.5, 0.0).b) * vec3(getWindow(red), getWindow(green), getWindow(blue));
}

void main() {
    vec2 fromCenter = texCoord - 0.5;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < GHOSTS; i++) {
        vec2 source = fromCenter * m_Ghosts[i].a;
        sum += m_Ghosts[i].rgb * getColor(source * (1.0 - DISPERSION), source, source * (1.0 + DISPERSION));
    }
    // Lights near the center get a ring around it.
    vec2 size = vec2(textureSize(m_Texture, 0));
    vec2 aspect = vec2(size.x / size.y, 1.0);
    float distance = length(fromCenter * aspect);
    vec2 direction = fromCenter / max(distance, 1e-4);
    sum += m_Halo.rgb * smoothstep(0.1, 0.3, distance)
            * getColor(direction * (distance - m_Halo.a * (1.0 + 2.0 * DISPERSION)),
                    direction * (distance - m_Halo.a), direction * (distance - m_Halo.a * (1.0 - 2.0 * DISPERSION)));
    gl_FragColor = vec4(min(sum, 60000.0), 1.0);
}
