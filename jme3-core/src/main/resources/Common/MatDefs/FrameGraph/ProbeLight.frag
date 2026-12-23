#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/GlobalIllumination.glsllib"

// Lights the surfaces that a probe sees, which is the light that arrives at the probe.

uniform sampler2D m_SurfaceColor;
uniform sampler2D m_SurfaceNormal;
uniform sampler2D m_SurfaceEmission;
uniform sampler2D m_SurfaceDistance;

// 0 = color, 1 = map, 2 = spherical harmonics
uniform int m_SkyMode;
uniform vec3 m_SkyColor;
uniform sampler2D m_SkyMap;
uniform vec3 m_SkyCoefficients[9];

uniform vec3 m_SunDirection;
uniform vec3 m_SunColor;
uniform sampler2D m_SunShadowMap;
// For each level, the rows of the matrix from positions relative to the camera to the map.
uniform vec4 m_SunShadowAxes[18];
// Columns, rows, levels.
uniform vec3 m_SunShadowTiles;

uniform sampler2D m_LampTexture;
uniform int m_LampCount;

in vec2 texel;
// The position of the probe relative to the camera.
flat in vec4 tileValue;

const float TILE_SIZE = 16.0;
const float NOTHING = 59000.0;
const float SUN_MAP_SIZE = 512.0;

vec3 getSky(vec3 direction) {
    if (m_SkyMode == 1) {
        return textureLod(m_SkyMap, Octahedron_encode(direction), 0.0).rgb * m_SkyColor;
    }
    if (m_SkyMode == 2) {
        vec3 d = direction;
        // Light probes store what a surface receives from all sides. Their second band has 2/3 and
        // the third one 1/4 of the light that comes from a single direction.
        vec3 light = m_SkyCoefficients[0] + 1.5 * (m_SkyCoefficients[1] * d.y + m_SkyCoefficients[2] * d.z
                + m_SkyCoefficients[3] * d.x) + 4.0 * (m_SkyCoefficients[4] * d.y * d.x + m_SkyCoefficients[5] * d.y * d.z
                + m_SkyCoefficients[6] * (3.0 * d.z * d.z - 1.0) + m_SkyCoefficients[7] * d.z * d.x
                + m_SkyCoefficients[8] * (d.x * d.x - d.y * d.y));
        return max(light, 0.0) * m_SkyColor;
    }
    return m_SkyColor;
}

float getSunShadow(vec3 position, vec3 normal) {
    int levels = int(m_SunShadowTiles.z);
    for (int level = 0; level < levels; level++) {
        vec4 right = m_SunShadowAxes[level * 3];
        vec4 up = m_SunShadowAxes[level * 3 + 1];
        vec4 forward = m_SunShadowAxes[level * 3 + 2];
        float texelSize = 2.0 / (SUN_MAP_SIZE * length(right.xyz));
        vec4 p = vec4(position + normal * texelSize * 2.0, 1.0);
        vec2 place = vec2(dot(right, p), dot(up, p));
        if (max(abs(place.x), abs(place.y)) > 0.98) {
            continue;
        }
        float depth = dot(forward, p);
        vec2 pixel = (place * 0.5 + 0.5) * SUN_MAP_SIZE - 0.5;
        vec2 part = fract(pixel);
        ivec2 corner = ivec2(pixel) + ivec2(SUN_MAP_SIZE) * ivec2(level & 1, level >> 1);
        vec4 lit = step(vec4(depth), vec4(
                texelFetch(m_SunShadowMap, corner, 0).r,
                texelFetch(m_SunShadowMap, corner + ivec2(1, 0), 0).r,
                texelFetch(m_SunShadowMap, corner + ivec2(0, 1), 0).r,
                texelFetch(m_SunShadowMap, corner + ivec2(1, 1), 0).r));
        return mix(mix(lit.x, lit.y, part.x), mix(lit.z, lit.w, part.x), part.y);
    }
    return 1.0;
}

/** How much of a lamp arrives at a position. */
float getLampShadow(int index, vec3 position) {
    // The tile, and the position of the lamp when it was filled.
    vec4 info = texelFetch(m_LampTexture, ivec2(3, index), 0);
    if (info.x < 0.0) {
        return 1.0;
    }
    float columns = floor(1.0 / m_IlluminationData[2].x + 0.5);
    vec2 tile = vec2(mod(info.x, columns), floor((info.x + 0.5) / columns));
    vec3 fromLamp = position - info.yzw;
    float distance = max(length(fromLamp), 1e-5);
    vec2 seen = textureLod(m_IlluminationDistance, GlobalIllumination_place(tile, fromLamp / distance,
            GI_DISTANCE_TILE, GI_DISTANCE_INNER), 0.0).rg;
    // A tile has few directions, so it is not exact far away. Nothing is known if the lamp is
    // inside of something, such as a light bulb.
    // The tile ends at the range that the lamp had. Farther away, nothing is known to be in the way.
    float excess = min(distance, texelFetch(m_LampTexture, ivec2(4, index), 0).y) * 0.95 - seen.x;
    if (seen.x <= 0.0 || excess <= 0.0) {
        return 1.0;
    }
    float variance = abs(seen.y - seen.x * seen.x);
    float chance = variance / (variance + excess * excess);
    return chance * chance * chance;
}

/** How much of the front of an area light a direction towards it sees. */
float getAreaSide(float kind, vec3 axis, vec3 direction) {
    if (kind > 5.5) {
        float along = dot(axis, direction);
        return sqrt(max(1.0 - along * along, 0.0));
    }
    float side = -dot(axis, direction);
    return kind > 4.5 ? 1.0 : kind > 3.5 ? abs(side) : max(side, 0.0);
}

/** The light of a window, a screen, a ball or a tube, as if it came from its center. */
vec3 getAreaLight(int index, vec4 color, float inverseRange, vec3 position, vec3 direction, float distance,
        vec3 normal) {
    vec4 shape = texelFetch(m_LampTexture, ivec2(2, index), 0);
    float part = distance * inverseRange;
    float fade = clamp(1.0 - part * part * part * part, 0.0, 1.0);
    // Exact in front of a disk, also close to it. A surface can't receive more than that.
    float size = shape.w / 3.14159265;
    float squared = distance * distance;
    squared = color.w > 4.5 && color.w < 5.5 ? max(squared, size) : squared + size;
    float strength = fade * fade * max(dot(normal, direction), 0.0) * shape.w
            * getAreaSide(color.w, shape.xyz, direction) / squared;
    return strength > 0.0 ? color.rgb * strength * getLampShadow(index, position) : vec3(0.0);
}

/**
 * Removes the light of a mesh that shows where an area light is. The light itself already
 * lights everything.
 */
vec3 removeAreaLights(vec3 emission, vec3 position, vec3 direction, float distance) {
    for (int i = 0; i < m_LampCount; i++) {
        vec4 color = texelFetch(m_LampTexture, ivec2(0, i), 0);
        if (color.w < 2.5) {
            continue;
        }
        vec3 fromCenter = position - texelFetch(m_LampTexture, ivec2(1, i), 0).xyz;
        vec4 shape = texelFetch(m_LampTexture, ivec2(2, i), 0);
        // The position is as exact as a tile.
        float tolerance = 0.05 + distance * 0.1;
        bool isFlat = color.w < 4.5;
        if (length(fromCenter) < texelFetch(m_LampTexture, ivec2(4, i), 0).x + tolerance
                && (!isFlat || abs(dot(fromCenter, shape.xyz)) < tolerance)
                && getAreaSide(color.w, shape.xyz, direction) > 0.0) {
            emission = max(emission - color.rgb, 0.0);
        }
    }
    return emission;
}

/** The light of a lamp, like PBRLightingUtils computes it. */
vec3 getLamp(int index, vec3 position, vec3 normal) {
    vec4 color = texelFetch(m_LampTexture, ivec2(0, index), 0);
    vec4 place = texelFetch(m_LampTexture, ivec2(1, index), 0);
    if (color.w < 0.5) {
        return color.rgb * max(dot(normal, -place.xyz), 0.0);
    }
    vec3 toLight = place.xyz - position;
    float distance = max(length(toLight), 1e-5);
    vec3 direction = toLight / distance;
    if (color.w > 2.5) {
        return getAreaLight(index, color, place.w, position, direction, distance, normal);
    }
    float facing = dot(normal, direction);
    if (facing <= 0.0) {
        return vec3(0.0);
    }
    float part = distance * place.w;
    float strength = clamp(1.0 - part * part * part * part, 0.0, 1.0) / (distance * distance);
    if (color.w > 1.5) {
        vec4 spot = texelFetch(m_LampTexture, ivec2(2, index), 0);
        float inner = floor(spot.w) * 0.001;
        float outer = fract(spot.w);
        strength *= clamp((dot(-direction, spot.xyz) - outer) / max(inner - outer, 0.0001), 0.0, 1.0);
    }
    if (strength <= 0.0) {
        return vec3(0.0);
    }
    return color.rgb * strength * facing * getLampShadow(index, position);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 direction = Octahedron_decode((floor(texel) + 0.5) / TILE_SIZE);
    float distance = texelFetch(m_SurfaceDistance, pixel, 0).r;
    vec3 light = texelFetch(m_SurfaceEmission, pixel, 0).rgb;
    if (distance > NOTHING) {
        light += getSky(direction);
    } else if (distance > 0.0) {
        vec3 color = texelFetch(m_SurfaceColor, pixel, 0).rgb;
        // White surfaces that face each other would add light forever.
        color = min(color * color, 0.95);
        vec3 normal = GBuffer_unpackNormal(texelFetch(m_SurfaceNormal, pixel, 0).rg);
        vec3 position = tileValue.xyz + direction * distance;

        if (max(light.r, max(light.g, light.b)) > 0.0) {
            light = removeAreaLights(light, position, direction, distance);
        }

        vec3 direct = vec3(0.0);
        float facing = dot(normal, -m_SunDirection);
        if (facing > 0.0) {
            direct += m_SunColor * facing * getSunShadow(position, normal);
        }
        for (int i = 0; i < m_LampCount; i++) {
            direct += getLamp(i, position, normal);
        }
        // Light that has bounced before comes from the grid itself.
        vec4 bounced = GlobalIllumination_sampleRelative(position, normal, -direction);
        light += color * (direct / 3.14159265 + bounced.rgb * bounced.a / max(m_IlluminationData[1].w, 1e-3));
    }
    gl_FragColor = vec4(min(light, 60000.0), 1.0);
}
