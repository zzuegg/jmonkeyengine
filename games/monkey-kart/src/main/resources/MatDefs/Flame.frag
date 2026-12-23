#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec3 m_Core;
uniform vec3 m_Tip;
uniform float m_Flare;
uniform float g_Time;

varying vec2 place;
varying float seed;

float hash(vec2 p) {
    p = fract(p * vec2(0.1031, 0.1137));
    p += dot(p, p.yx + 19.19);
    return fract((p.x + p.y) * p.x * 37.0);
}

float noise(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = p - cell;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(cell), hash(cell + vec2(1.0, 0.0)), f.x),
            mix(hash(cell + vec2(0.0, 1.0)), hash(cell + vec2(1.0, 1.0)), f.x), f.y);
}

void main() {
    // Starts again after some hours, before the numbers lose their fine steps.
    float time = mod(g_Time, 4096.0);
    float up = place.y;
    // The fire fills the middle, and its glow in the air the rest.
    float across = place.x * 2.4;
    vec2 p = vec2(across * 1.4 + seed * 31.0, up * 2.2 - time * 1.9 + seed * 17.0);
    float wide = noise(p);
    float fine = noise(p * vec2(2.3, 2.1) - vec2(0.0, time * 1.3));
    // The higher, the more it leans and tears.
    float x = across + (wide - 0.5) * 0.9 * up;
    float height = 0.70 + 0.28 * m_Flare;
    float h = up / height;
    float body = 0.80 * sqrt(clamp(h * 5.0 + 0.25, 0.0, 1.0)) * (1.0 - h * h * 0.75) - h * 0.32;
    float inside = body - abs(x) - (fine - 0.35) * 0.75 * h;
    float shape = smoothstep(0.0, 0.16, inside) * (1.0 - smoothstep(0.85, 1.0, up)) * smoothstep(0.0, 0.05, up);
    float heat = clamp(inside * 1.7 - h * 0.35 + (wide - 0.5) * 0.3, 0.0, 1.0);
    vec3 color = mix(m_Tip, m_Core, heat);
    vec2 away = vec2(place.x, (up - 0.4) * 1.65);
    float glow = clamp(1.0 - length(away), 0.0, 1.0);
    vec3 air = m_Tip * glow * glow * (0.35 + 0.35 * m_Flare);
    // Mostly light, but thick enough to be seen in front of a bright sky.
    gl_FragColor = vec4(color * shape + air * (1.0 - shape), shape * 0.75);
}
