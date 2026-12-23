#import "Common/ShaderLib/GLSLCompat.glsllib"

// Renders one layer of the tiling noise that clouds are made of.
uniform float m_Layer;
varying vec2 texCoord;

uvec3 hash(ivec3 cell, int period) {
    // Wrapping the cell makes the noise tile. pcg3d by M. Jarzynski and M. Olano (2020).
    uvec3 v = uvec3((cell % period + period) % period) + uvec3(uint(period) * 131u);
    v = v * 1664525u + 1013904223u;
    v.x += v.y * v.z;
    v.y += v.z * v.x;
    v.z += v.x * v.y;
    v ^= v >> 16u;
    v.x += v.y * v.z;
    v.y += v.z * v.x;
    v.z += v.x * v.y;
    return v;
}

vec3 random(ivec3 cell, int period) {
    return vec3(hash(cell, period) & 0xffffu) / 65535.0;
}

float corner(ivec3 cell, ivec3 offset, vec3 f, int period) {
    vec3 gradient = random(cell + offset, period) * 2.0 - 1.0;
    return dot(gradient, f - vec3(offset));
}

// Perlin noise, about -0.7 to 0.7
float perlin(vec3 p, int period) {
    vec3 scaled = p * float(period);
    ivec3 cell = ivec3(floor(scaled));
    vec3 f = fract(scaled);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(
        mix(mix(corner(cell, ivec3(0, 0, 0), f, period), corner(cell, ivec3(1, 0, 0), f, period), u.x),
            mix(corner(cell, ivec3(0, 1, 0), f, period), corner(cell, ivec3(1, 1, 0), f, period), u.x), u.y),
        mix(mix(corner(cell, ivec3(0, 0, 1), f, period), corner(cell, ivec3(1, 0, 1), f, period), u.x),
            mix(corner(cell, ivec3(0, 1, 1), f, period), corner(cell, ivec3(1, 1, 1), f, period), u.x), u.y), u.z);
}

// Inverted cellular noise: 1 at the cell centers, 0 far from them
float worley(vec3 p, int period) {
    vec3 scaled = p * float(period);
    ivec3 cell = ivec3(floor(scaled));
    vec3 f = fract(scaled);
    float nearest = 1.0;
    for (int z = -1; z <= 1; z++) {
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                ivec3 offset = ivec3(x, y, z);
                vec3 d = vec3(offset) + random(cell + offset, period) - f;
                nearest = min(nearest, dot(d, d));
            }
        }
    }
    return 1.0 - sqrt(nearest);
}

float perlinOctaves(vec3 p, int period, int octaves) {
    float sum = 0.0;
    float weight = 0.5;
    for (int i = 0; i < octaves; i++) {
        sum += weight * perlin(p, period);
        weight *= 0.5;
        period *= 2;
    }
    return sum;
}

float worleyOctaves(vec3 p, int period) {
    return 0.625 * worley(p, period) + 0.25 * worley(p, period * 2) + 0.125 * worley(p, period * 4);
}

float remap(float value, float low, float high) {
    return clamp((value - low) / (high - low), 0.0, 1.0);
}

void main() {
    vec3 p = vec3(texCoord, m_Layer);
#if defined(WEATHER)
    // x: how early a place becomes cloudy, y: how tall its clouds are
    float cover = perlinOctaves(p, 6, 4);
    float cells = worleyOctaves(p, 10) - 0.5;
    float height = perlinOctaves(p + vec3(0.37, 0.71, 0.5), 5, 3);
    gl_FragColor = vec4(clamp(0.5 + cover * 1.1 + cells * 0.45, 0.0, 1.0), clamp(0.5 + height * 1.4, 0.0, 1.0), 0.0, 1.0);
#elif defined(DETAIL)
    gl_FragColor = vec4(worleyOctaves(p, 4));
#else
    // Billowing shapes from cells, joined into larger masses by Perlin noise
    float masses = clamp(0.5 + perlinOctaves(p, 4, 5) * 1.3, 0.0, 1.0);
    float billows = worleyOctaves(p, 5);
    float joined = remap(masses, billows - 1.0, 1.0);
    gl_FragColor = vec4(remap(joined, 1.0 - 0.8 * worleyOctaves(p, 12) - 0.25, 1.0) * 0.5 + joined * 0.5);
#endif
}
