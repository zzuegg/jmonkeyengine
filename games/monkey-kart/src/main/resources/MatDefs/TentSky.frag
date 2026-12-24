#import "Common/ShaderLib/GLSLCompat.glsllib"

// The inside of a circus tent, a cone of striped cloth on a round wall. It is found by its place, not only by the direction,
// so that it moves by as somebody drives through it.

uniform vec4 m_SunColor;
uniform float m_Rain;
uniform vec4 m_Tent;
uniform float m_Top;
uniform vec4 m_Red;
uniform vec4 m_Cream;
uniform vec4 m_Gold;
uniform float m_Brightness;
uniform vec3 g_CameraPosition;
uniform float g_Time;

varying vec3 direction;

const float TURN = 6.2831853;
const float STRIPES = 48.0;

// How much of an edge a pixel covers.
float edge(float value, float width) {
    return clamp(value / max(width, 1e-5) + 0.5, 0.0, 1.0);
}

float star(vec2 p, float size) {
    float r = length(p);
    float turn = atan(p.x, -p.y) / TURN * 5.0;
    float a = abs(turn - floor(turn + 0.5)) * TURN / 5.0;
    float fifth = TURN / 10.0;
    return size * 0.42 * sin(fifth) / (sin(a) + 0.42 * sin(fifth - a)) - r;
}

void main() {
    vec3 dir = normalize(direction);
    vec3 eye = vec3(g_CameraPosition.x - m_Tent.x, g_CameraPosition.y, g_CameraPosition.z - m_Tent.y);
    float radius = m_Tent.z;
    float wall = m_Tent.w;

    // The wall.
    float a = max(dot(dir.xz, dir.xz), 1e-6);
    float b = dot(eye.xz, dir.xz);
    float c = dot(eye.xz, eye.xz) - radius * radius;
    float t = (-b + sqrt(max(b * b - a * c, 0.0))) / a;
    float height = eye.y + t * dir.y;
    bool isRoof = height > wall;
    if (isRoof) {
        float slope = radius / (m_Top - wall);
        float up = m_Top - eye.y;
        a -= slope * slope * dir.y * dir.y;
        b += slope * slope * up * dir.y;
        c = dot(eye.xz, eye.xz) - slope * slope * up * up;
        t = -c / (b + sqrt(max(b * b - a * c, 0.0)));
        height = eye.y + t * dir.y;
    }
    vec2 place = eye.xz + t * dir.xz;
    float r = length(place);
    // The gradient of an angle breaks where it starts again, that of the place doesn't.
    float pixel = length(fwidth(place)) * 0.6;
    float around = atan(place.y, place.x) / TURN * STRIPES;
    float wide = TURN * r / STRIPES;
    float within = fract(around);
    float number = floor(around);

    // Red and cream in turns, in metres from the seams.
    float seam = min(within, 1.0 - within) * wide;
    float isRed = mod(number, 2.0) < 0.5 ? edge(seam, pixel) : 1.0 - edge(seam, pixel);
    isRed = mix(isRed, 0.5, clamp(pixel / wide * 1.5 - 0.5, 0.0, 1.0));
    vec3 cloth = mix(m_Cream.rgb, m_Red.rgb, isRed);

    // It sags between the ropes.
    float sag = sin(within * 3.14159265);
    float light = 0.66 + 0.34 * sag;
    light *= 0.90 + 0.10 * sin(within * 19.0 + number * 2.4 + height * 0.11);

    if (isRoof) {
        float along = (radius - r) / 26.0;
        // Every second red stripe has a golden star here and there.
        float ring = floor(along);
        vec2 p = vec2((within - 0.5) * wide, (fract(along) - 0.5) * 26.0);
        float isStarred = step(0.5, isRed) * step(1.5, mod(number + 2.0 * ring, 4.0) + 1.5);
        float size = min(3.6, wide * 0.36);
        cloth = mix(cloth, m_Gold.rgb * 0.8, edge(star(p, size), pixel) * isStarred * step(1.0, size) * step(0.5, along));
        // Seams across, and a rope below every one along.
        light *= 1.0 - 0.28 * (1.0 - edge(abs(fract(along) - 0.02) * 26.0 - 0.16, pixel));
        light *= 1.0 - 0.45 * (1.0 - edge(seam - 0.12, pixel));
        // The lamps of the circus are low, and its top is far away from them.
        light *= mix(1.0, 0.30, smoothstep(0.0, 1.0, (height - wall) / (m_Top - wall)));
    } else {
        light *= mix(0.55, 1.05, clamp(height / wall, 0.0, 1.0));
        // Points of golden cloth hang from the edge of the roof.
        float down = wall - height;
        float points = 4.6 - 2.2 * abs(sin(around * 3.14159265 * 2.0));
        float hem = edge(points - down, pixel);
        vec3 fringe = mix(m_Red.rgb, m_Gold.rgb * 0.75, edge(1.1 - abs(points - down - 0.6), pixel));
        cloth = mix(cloth, fringe, hem);
        light = mix(light, 0.95, hem);
        light *= 1.0 - 0.35 * edge(down - points, pixel) * exp(-max(down - points, 0.0) * 0.5);
    }

    vec3 color = cloth * light * 1.15 * mix(vec3(1.0), m_SunColor.rgb, 0.4);

    // Bulbs along the edge.
    float step = TURN * radius / (STRIPES * 4.0);
    vec2 bulb = vec2((fract(around * 4.0) - 0.5) * step, height - wall - 0.4);
    float lit = 0.75 + 0.25 * sin(g_Time * 5.0 + floor(around * 4.0) * 2.1);
    float far = length(bulb);
    color += vec3(1.0, 0.62, 0.25) * lit * (1.6 * edge(0.75 - far, pixel) * min(1.0, 0.8 / pixel) + 0.10 * exp(-far * 0.55));

    // The hole at the tip shows the night.
    float hole = edge(5.0 - r, pixel) * (isRoof ? 1.0 : 0.0);
    color = mix(color, vec3(0.02, 0.03, 0.09), hole);

    color *= 1.0 - 0.45 * m_Rain;
    gl_FragColor = vec4(color * m_Brightness, 1.0);
}
