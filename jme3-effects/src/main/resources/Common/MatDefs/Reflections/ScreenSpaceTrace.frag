/*
 * Follows one ray from each pixel through the depth buffer, into a direction that its surface
 * reflects light from. Large steps skip areas where the ray is in front of everything or behind
 * everything.
 */

#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/PBR.glsllib"

/** The reflected light, and the distance that it comes from. */
layout(location = 0) out vec4 outReflection;
/** Distance from the camera plane, or 0 for no reflection, packed normal, roughness. */
layout(location = 1) out vec4 outSurface;

uniform sampler2D m_Depth;
/** The nearest and the farthest distance in squares of 4, 16 and 64 pixels. */
uniform sampler2D m_DepthRange1;
uniform sampler2D m_DepthRange2;
uniform sampler2D m_DepthRange3;
uniform sampler2D m_Normals;
uniform sampler2D m_GBufferColor;
uniform sampler2D m_GBufferMaterial;
uniform sampler2D m_AmbientSpecular;
uniform sampler2D m_SceneColor;
uniform sampler2D m_BlueNoise;
uniform mat4 m_ViewProjection;
uniform mat4 g_ProjectionMatrix;
uniform mat4 g_ViewMatrix;
uniform vec3 g_CameraPosition;
/** For parallel cameras, a point in front of the near plane, so that all distances are positive. */
uniform vec3 m_CameraLocation;
uniform vec3 m_CameraForward;
/** From the distances of the lighting and the depth buffer to those from m_CameraLocation. */
uniform float m_DistanceShift;
uniform int m_Frame;
uniform int m_MaxSteps;
uniform float m_MaxRoughness;
uniform float m_MaxDistance;
uniform float m_Thickness;

const int TOP_LEVEL = 3;
/** The distance of the sky. The textures can't hold much larger numbers. */
const float FAR = 1e4;
/** As in DepthRange.frag. */
const float FARTHEST = 65000.0;
/** The part of the picture at its borders where reflections fade out. */
const float BORDER = 0.1;

float getDistance(float depth) {
    return Depth_toDistance(depth) + m_DistanceShift;
}

/** The opposite, also for places in front of the near plane or behind the far plane. */
float getDepth(float distance) {
    vec4 m = g_DepthToDistance;
    distance -= m_DistanceShift;
    return (m.x - m.z * distance) / (m.w * distance - m.y);
}

/** Keeps broken colors, for example from normals without a length, out of the history. */
vec3 makeFinite(vec3 color) {
    return all(greaterThanEqual(color, vec3(0.0))) && all(lessThan(color, vec3(65000.0))) ? color : vec3(0.0);
}

vec3 getPosition(vec2 place, float depth) {
    return Depth_toViewPosition(depth, place, g_ProjectionMatrix) * mat3(g_ViewMatrix) + g_CameraPosition;
}

/** The same as in RayTracing.slang. */
vec2 blueNoise(ivec2 pixel) {
    vec2 value = texelFetch(m_BlueNoise, pixel & 127, 0).rg * (255.0 / 256.0) + 0.5 / 256.0;
    // Steps of the plastic number spread the values of one pixel evenly over time.
    return fract(value + vec2(0.7548776662, 0.5698402910) * float(m_Frame & 1023));
}

/** See ReflectionTrace.slang. */
vec3 sampleVisibleNormal(vec3 view, float alpha, vec2 random) {
    vec3 stretched = normalize(vec3(view.xy * alpha, view.z));
    float angle = 6.28318530718 * random.x;
    float z = (1.0 - random.y) * (1.0 + stretched.z) - stretched.z;
    float radius = sqrt(clamp(1.0 - z * z, 0.0, 1.0));
    vec3 halfVector = vec3(radius * cos(angle), radius * sin(angle), z) + stretched;
    return normalize(vec3(halfVector.xy * alpha, max(halfVector.z, 1e-6)));
}

/** See Surface.slang. */
float getDeviation(ivec2 pixel, ivec2 step, ivec2 size, float depth) {
    ivec2 far = pixel + 2 * step;
    if (any(lessThan(far, ivec2(0))) || any(greaterThanEqual(far, size))) {
        return 10.0;
    }
    return abs(2.0 * texelFetch(m_Depth, pixel + step, 0).r - texelFetch(m_Depth, far, 0).r - depth);
}

/** Returns the step to the neighbor that is most likely on the same surface. */
vec3 getSlope(ivec2 pixel, ivec2 step, ivec2 size, vec3 center, float depth) {
    bool useA = getDeviation(pixel, -step, size, depth) < getDeviation(pixel, step, size, depth);
    ivec2 q = useA ? pixel - step : pixel + step;
    vec3 other = getPosition((vec2(q) + 0.5) / vec2(size), texelFetch(m_Depth, q, 0).r);
    return useA ? center - other : other - center;
}

/** Returns the normal without the details of normal maps. */
vec3 getFlatNormal(ivec2 pixel, vec3 position, float depth, vec3 view) {
    ivec2 size = textureSize(m_Depth, 0);
    vec3 normal = normalize(cross(getSlope(pixel, ivec2(1, 0), size, position, depth),
            getSlope(pixel, ivec2(0, 1), size, position, depth)));
    normal = dot(normal, view) < 0.0 ? -normal : normal;
    return dot(normal, normal) > 0.5 ? normal : view;
}

/** Returns a direction that a surface reflects light from, into the direction of the view. */
vec3 sampleReflection(vec3 view, vec3 normal, vec3 flatNormal, float roughness, vec2 random) {
    float s = normal.z >= 0.0 ? 1.0 : -1.0;
    float a = -1.0 / (s + normal.z);
    float b = normal.x * normal.y * a;
    vec3 tangent = vec3(1.0 + s * normal.x * normal.x * a, s * b, -s * normal.x);
    vec3 bitangent = vec3(b, s + normal.y * normal.y * a, -normal.y);
    vec3 local = vec3(dot(view, tangent), dot(view, bitangent), max(dot(view, normal), 1e-3));
    vec3 microNormal = sampleVisibleNormal(normalize(local), roughness * roughness, random);
    vec3 direction = reflect(-view, tangent * microNormal.x + bitangent * microNormal.y + normal * microNormal.z);
    // Normal maps and rough surfaces can reflect into the surface.
    direction -= flatNormal * min(0.0, 2.0 * dot(direction, flatNormal));
    return normalize(direction);
}

/**
 * Returns the roughness of a pixel. Anti-aliasing makes outlines of smooth objects very rough,
 * and without reflections they would get a dotted border. They take the roughness next to them.
 */
float getRoughness(ivec2 pixel, float viewDistance, vec3 normal, float roughness) {
    if (roughness <= 0.75 * m_MaxRoughness) {
        return roughness;
    }
    ivec2 last = textureSize(m_Depth, 0) - 1;
    for (int i = 0; i < 4; i++) {
        ivec2 offset = i < 2 ? ivec2(i * 2 - 1, 0) : ivec2(0, i * 2 - 5);
        ivec2 q = clamp(pixel + offset, ivec2(0), last);
        float distance = texelFetch(m_AmbientSpecular, q, 0).a;
        distance = distance == 0.0 ? 0.0 : distance + m_DistanceShift;
        if (distance > 0.0 && abs(distance - viewDistance) < 0.03 * viewDistance
                && dot(GBuffer_unpackNormal(texelFetch(m_Normals, q, 0).rg), normal) > 0.7) {
            roughness = min(roughness, texelFetch(m_GBufferMaterial, q, 0).g);
        }
    }
    return roughness;
}

/** Returns the nearest and the farthest distance in a square of pixels. */
vec2 readRange(int level, ivec2 cell) {
    if (level == 0) {
        float depth = texelFetch(m_Depth, cell, 0).r;
        return vec2(Depth_isBackground(depth) ? FARTHEST : getDistance(depth));
    } else if (level == 1) {
        return texelFetch(m_DepthRange1, cell, 0).rg;
    } else if (level == 2) {
        return texelFetch(m_DepthRange2, cell, 0).rg;
    }
    return texelFetch(m_DepthRange3, cell, 0).rg;
}

/**
 * Tests if a ray can hit the front of a visible surface.
 *
 * @param plane the flat surface that the ray starts from
 */
bool canHit(ivec2 pixel, float distance, vec3 direction, vec4 plane) {
    // A flat surface can't reflect itself. Its bumps are only painted on.
    vec2 pixelSize = 1.0 / vec2(textureSize(m_Depth, 0));
    vec2 place = (vec2(pixel) + 0.5) * pixelSize;
    float depth = texelFetch(m_Depth, pixel, 0).r;
    vec3 position = getPosition(place, depth);
    float tolerance = 0.5 * length(getPosition(place + vec2(pixelSize.x, 0.0), depth) - position);
    if (abs(dot(vec4(position, 1.0), plane)) < tolerance) {
        return false;
    }
    float lit = texelFetch(m_AmbientSpecular, pixel, 0).a;
    if (lit == 0.0 || abs(lit + m_DistanceShift - distance) > 0.01 * distance) {
        return true; // not in the G-buffer, so its normal is unknown
    }
    // Normals without a length are not finite, and don't stop the ray from hitting.
    return !(dot(GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg), direction) >= 0.0);
}

/**
 * Follows a line. Its points are in pixels, with the depth that the depth buffer would have.
 * This stays a straight line in a perspective view too.
 *
 * @param way from the start to the end
 * @param direction the same in the world
 * @param plane the flat surface at the start, in the world
 * @param hit where the line meets a surface
 * @param isFree true if nothing was hit, and everything on the way could be seen
 */
bool findHit(vec3 start, vec3 way, vec3 direction, vec4 plane, out vec3 hit, out bool isFree) {
    hit = vec3(0.0);
    isFree = false;
    way.xy = mix(way.xy, vec2(1e-5), lessThan(abs(way.xy), vec2(1e-5)));
    ivec2 side = ivec2(step(0.0, way.xy));
    // Ends where the picture ends.
    vec2 ends = (vec2(side * textureSize(m_Depth, 0)) - start.xy) / way.xy;
    way *= min(min(ends.x, ends.y), 1.0);
    vec2 inverseWay = 1.0 / way.xy;
    // Moves a bit over the border between two squares.
    float skip = 0.01 / max(abs(way.x), abs(way.y));
    float end = 1.0 - skip;
    bool wasBehind = false;
    int level = 0;
    float t = 0.0;
    for (int i = 0; i < m_MaxSteps && t < end; i++) {
        // Rays along the outline of an object need many steps, so the last ones get larger.
        int finest = i * 2 < m_MaxSteps ? 0 : i * 4 < m_MaxSteps * 3 ? 1 : 2;
        int shift = 2 * level;
        ivec2 cell = ivec2(start.xy + way.xy * (t + skip)) >> shift;
        vec2 exits = (vec2((cell + side) << shift) - start.xy) * inverseWay;
        float exit = min(max(min(exits.x, exits.y), t + skip), 1.0);
        float here = getDistance(start.z + way.z * t);
        float there = getDistance(start.z + way.z * exit);
        vec2 range = readRange(level, cell);
        bool isBehind = min(here, there) > range.y * 1.005 + m_Thickness;
        if (isBehind || max(here, there) < range.x) {
            wasBehind = wasBehind || isBehind;
            t = exit;
            // Larger squares only help at their beginning.
            ivec2 next = ivec2(start.xy + way.xy * (t + skip)) >> shift;
            if (level < TOP_LEVEL && any(notEqual(next >> 2, cell >> 2))) {
                level++;
            }
        } else if (level > finest) {
            if (here < range.x) {
                t = clamp((getDepth(range.x) - start.z) / way.z, t, exit);
            }
            level--;
        } else {
            // In the smallest squares, one pixel is enough.
            ivec2 pixel = level == 0 ? cell : ivec2(start.xy + way.xy * mix(t, exit, 0.5));
            float surface = level == 0 ? range.x : readRange(0, pixel).x;
            isBehind = min(here, there) > surface * 1.005 + m_Thickness;
            if (isBehind || max(here, there) < surface || !canHit(pixel, surface, direction, plane)) {
                wasBehind = wasBehind || isBehind;
                t = exit;
                continue;
            }
            if (here < surface) {
                hit = start + way * clamp((getDepth(surface) - start.z) / way.z, t, exit);
            } else {
                // Came from behind the surface next to it, whose color must not be mixed in.
                hit = vec3(vec2(pixel) + 0.5, start.z + way.z * t);
            }
            return true;
        }
    }
    isFree = !wasBehind && t >= end;
    return false;
}

/** Returns 0 at the borders of the picture, and 1 further inside. */
float getBorderFade(vec2 place) {
    vec2 inside = min(place, 1.0 - place) / BORDER;
    return smoothstep(0.0, 1.0, inside.x) * smoothstep(0.0, 1.0, inside.y);
}

vec3 readColor(vec2 place) {
    return makeFinite(textureLod(m_SceneColor, place, 0.0).rgb);
}

/** Returns what can be seen in a direction from a flat surface, and how sure that is in alpha. */
vec4 trace(vec3 position, vec3 direction, vec4 plane, out float distance) {
    distance = FAR;
    vec2 size = vec2(textureSize(m_Depth, 0));
    vec4 start = m_ViewProjection * vec4(position, 1.0);
    vec4 change = m_ViewProjection * vec4(direction, 0.0);
    // Ends before the near plane, where z = -w.
    float reach = m_MaxDistance;
    float approach = -(change.z + change.w);
    if (approach > 0.0) {
        reach = min(reach, 0.99 * (start.z + start.w) / approach);
    }
    if (reach <= 0.0) {
        return vec4(0.0);
    }
    vec4 end = start + change * reach;
    vec3 from = (start.xyz / start.w * 0.5 + 0.5) * vec3(size, 1.0);
    // The first square must be in the picture.
    from.xy = clamp(from.xy, vec2(0.01), size - 0.01);
    vec3 to = (end.xyz / end.w * 0.5 + 0.5) * vec3(size, 1.0);
    if (Depth_isReversed()) {
        // From the distances, because the clip coordinates are not precise enough far away.
        float distanceBefore = dot(position - m_CameraLocation, m_CameraForward);
        from.z = getDepth(distanceBefore);
        to.z = getDepth(distanceBefore + dot(direction, m_CameraForward) * reach);
    }
    vec3 hit;
    bool isFree;
    if (findHit(from, to - from, direction, plane, hit, isFree)) {
        vec2 place = hit.xy / size;
        distance = min(length(getPosition(place, hit.z) - position), FAR);
        return vec4(readColor(place), getBorderFade(place));
    }
    if (isFree && change.w > 0.0) {
        // Where the ray would end after an endless way
        vec2 place = change.xy / change.w * 0.5 + 0.5;
        if (all(greaterThan(place, vec2(0.0))) && all(lessThan(place, vec2(1.0)))
                && Depth_isBackground(texelFetch(m_Depth, ivec2(place * size), 0).r)) {
            return vec4(readColor(place), getBorderFade(place));
        }
    }
    return vec4(0.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    outReflection = vec4(0.0);
    outSurface = vec4(0.0);
    float depth = texelFetch(m_Depth, pixel, 0).r;
    vec4 ambient = texelFetch(m_AmbientSpecular, pixel, 0);
    if (Depth_isBackground(depth) || ambient.a == 0.0) {
        return;
    }
    vec2 place = gl_FragCoord.xy / vec2(textureSize(m_Depth, 0));
    vec3 position = getPosition(place, depth);
    float viewDistance = dot(position - m_CameraLocation, m_CameraForward);
    vec4 material = texelFetch(m_GBufferMaterial, pixel, 0);
    vec3 view = normalize(getPosition(place, Depth_isReversed() ? 1.0 : 0.0) - getPosition(place, 0.5));
    vec3 flatNormal = getFlatNormal(pixel, position, depth, view);
    vec3 normal = GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg);
    // Meshes can have normals without a length, which would spread through the history.
    normal = dot(normal, normal) > 0.5 ? normal : flatNormal;
    // The depth can't tell where a surface is only one pixel wide.
    flatNormal = dot(flatNormal, normal) < 0.2 ? normal : flatNormal;
    float roughness = getRoughness(pixel, viewDistance, normal, material.g);
    // Objects that are not in the G-buffer can cover others that are.
    if (abs(ambient.a + m_DistanceShift - viewDistance) > 0.01 * viewDistance || roughness >= m_MaxRoughness) {
        return;
    }
    outSurface = vec4(viewDistance, GBuffer_packNormal(normal), roughness);
    vec3 direction = sampleReflection(view, normal, flatNormal, roughness, blueNoise(pixel));

    // What the light probes gave stays where the picture doesn't show what is reflected.
    vec3 baseColor = texelFetch(m_GBufferColor, pixel, 0).rgb;
    vec3 specularColor = mix(vec3(GBuffer_getReflectance(material)), baseColor * baseColor,
            GBuffer_getMetallic(material));
    vec3 light = ambient.rgb / max(integrateBRDFApprox(specularColor, roughness,
            clamp(abs(dot(normal, view)), 0.001, 1.0)), 1e-3);

    float distance;
    vec2 pixelSize = 1.0 / vec2(textureSize(m_Depth, 0));
    float bias = 0.5 * length(getPosition(place + vec2(pixelSize.x, 0.0), depth) - position);
    vec4 found = trace(position + flatNormal * bias, direction,
            vec4(flatNormal, -dot(flatNormal, position)), distance);
    outReflection.rgb = mix(makeFinite(light), found.rgb, found.a);
    outReflection.a = found.a > 0.5 ? distance : FAR;
}
