/*
 * Finds the light that a flat mirror reflects, in a picture of the scene from behind the mirror.
 *
 * The picture shows exactly what a smooth mirror does. For rough ones and those with bumps, several
 * rays go to other places of it. Each ray reads a smaller copy of the picture, so that together
 * they cover all of the light without noise. How small depends on how far away the reflected object
 * is, so objects are sharp where they touch the mirror. The 16 pixels of a square take different
 * rays, and PlanarMix.frag takes the average of them.
 */

#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

uniform sampler2D m_Depth;
uniform sampler2D m_Normals;
uniform sampler2D m_GBufferMaterial;
uniform sampler2D m_AmbientSpecular;
uniform sampler2D m_MirrorColor;
uniform sampler2D m_MirrorDepth;
uniform mat4 g_ProjectionMatrix;
uniform mat4 g_ViewMatrix;
// The normal of the mirror, and the distance of the camera
uniform vec4 m_Plane;
uniform float m_Tolerance;
// From positions relative to the camera to those relative to the camera behind the mirror
uniform vec3 m_ToMirrorView;
uniform mat4 m_MirrorViewProjection;
uniform mat4 m_MirrorInverse;
uniform float m_PixelsPerUnit;
uniform float m_MaxRoughness;
uniform int m_Samples;
uniform int m_Steps;
// Tells mirrors apart in the filter
uniform int m_Index;

/** The distance of the sky */
const float FAR = 1e5;
const float PI = 3.14159265359;

/** Returns a position relative to the camera. */
vec3 getPosition(vec2 place, float depth) {
    return Depth_toViewPosition(depth, place, g_ProjectionMatrix) * mat3(g_ViewMatrix);
}

/** See ReflectionTrace.slang. */
vec3 sampleVisibleNormal(vec3 view, float alpha, vec2 random) {
    vec3 stretched = normalize(vec3(view.xy * alpha, view.z));
    float angle = 2.0 * PI * random.x;
    float z = (1.0 - random.y) * (1.0 + stretched.z) - stretched.z;
    float radius = sqrt(clamp(1.0 - z * z, 0.0, 1.0));
    vec3 halfVector = vec3(radius * cos(angle), radius * sin(angle), z) + stretched;
    return normalize(vec3(halfVector.xy * alpha, max(halfVector.z, 1e-6)));
}

/** Returns the density of directions that sampleVisibleNormal() and a reflection lead to. */
float getDirectionDensity(vec3 view, vec3 microNormal, float alpha) {
    float a = alpha * alpha;
    float d = microNormal.z * microNormal.z * (a - 1.0) + 1.0;
    float distribution = a / (PI * d * d);
    float masking = 2.0 / (view.z + sqrt(a + (1.0 - a) * view.z * view.z));
    return distribution * masking * 0.25;
}

/** Returns how much of the light in a direction gets past the small bumps, if the view does. */
float getMasking(float light, float view, float alpha) {
    float a = alpha * alpha;
    float lightPart = sqrt(1.0 + a * (1.0 / (light * light) - 1.0)) - 1.0;
    float viewPart = sqrt(1.0 + a * (1.0 / (view * view) - 1.0)) + 1.0;
    return viewPart / (viewPart + lightPart);
}

/** Returns by how much the normals of two pixels next to each other differ, for bumps far away. */
float getSpread(ivec2 pixel, vec3 normal) {
    ivec2 last = textureSize(m_Normals, 0) - 1;
    float spread = 0.0;
    for (int i = 0; i < 2; i++) {
        ivec2 place = min(pixel + ivec2(1 - i, i), last);
        vec3 other = GBuffer_unpackNormal(texelFetch(m_Normals, place, 0).rg);
        // Not if it is another object
        spread = max(spread, dot(other, normal) > 0.5 ? length(other - normal) : 0.0);
    }
    return spread;
}

/** Returns the place in the mirror's picture of a point on a ray, and its distance there in z. */
vec3 project(vec3 position) {
    vec4 clip = m_MirrorViewProjection * vec4(position, 1.0);
    return vec3(clip.xy / clip.w * 0.5 + 0.5, clip.w);
}

/** Returns how far away what a place in the picture shows is from the mirror. */
float getReach(vec2 place, vec3 position) {
    place = clamp(place, vec2(0.0), vec2(1.0));
    float depth = texture2D(m_MirrorDepth, place).r;
    if (depth >= 1.0) {
        return FAR;
    }
    vec4 hit = m_MirrorInverse * vec4(vec3(place, depth) * 2.0 - 1.0, 1.0);
    // Far away, the depth can say that something is behind the camera.
    return hit.w <= 0.0 ? FAR : min(length(hit.xyz / hit.w - position), FAR);
}

/**
 * Returns how far a ray goes until it meets what the picture shows.
 *
 * @param reach how far away what a smooth mirror shows is
 */
float march(vec3 position, vec3 direction, float reach, float viewDistance) {
    // From close to the mirror to far away. Each step is longer than the one before.
    float along = 0.02 * viewDistance;
    float growth = pow(2000.0, 1.0 / float(max(m_Steps, 1)));
    float beforeDepth = project(position).z;
    for (int i = 0; i < m_Steps; i++) {
        vec3 target = project(position + direction * along);
        if (target.z <= 0.0 || clamp(target.xy, 0.0, 1.0) != target.xy) {
            break;
        }
        float depth = texture2D(m_MirrorDepth, target.xy).r;
        if (depth < 1.0) {
            vec4 hit = m_MirrorInverse * vec4(vec3(target.xy, depth) * 2.0 - 1.0, 1.0);
            float hitDepth = project(hit.xyz / hit.w).z;
            // The surface is between this place and the last one, and not in front of both.
            if (hitDepth <= target.z && hitDepth >= min(beforeDepth, target.z)
                    - 0.25 * abs(target.z - beforeDepth)) {
                return length(hit.xyz / hit.w - position);
            }
        }
        beforeDepth = target.z;
        along *= growth;
    }
    return reach;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(m_Depth, pixel, 0).r;
    float litDistance = texelFetch(m_AmbientSpecular, pixel, 0).a;
    if (Depth_isBackground(depth) || litDistance == 0.0) {
        discard;
    }
    vec2 place = gl_FragCoord.xy / vec2(textureSize(m_Depth, 0));
    vec3 position = getPosition(place, depth);
    float viewDistance = dot(position, -vec3(g_ViewMatrix[0][2], g_ViewMatrix[1][2], g_ViewMatrix[2][2]));
    // How far the depth buffer can be wrong
    float error = length(getPosition(place, Depth_next(depth)) - position);
    // Objects that are not in the G-buffer can cover others that are. The distance has 11 bits.
    if (abs(litDistance - viewDistance) > 0.0012 * abs(viewDistance) + 2.0 * error) {
        discard;
    }
    if (abs(dot(position, m_Plane.xyz) + m_Plane.w) > m_Tolerance + 2.0 * error) {
        discard;
    }
    vec3 normal = GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg);
    float roughness = texelFetch(m_GBufferMaterial, pixel, 0).g;
    if (!(dot(normal, m_Plane.xyz) > 0.5) || roughness >= m_MaxRoughness) {
        discard;
    }
    vec3 view = normalize(getPosition(place, Depth_isReversed() ? 1.0 : 0.0) - getPosition(place, 0.5));

    position += m_ToMirrorView;
    float alpha = roughness * roughness;
    vec3 tangent = normalize(abs(normal.x) < 0.7 ? cross(normal, vec3(1.0, 0.0, 0.0))
            : cross(normal, vec3(0.0, 1.0, 0.0)));
    vec3 bitangent = cross(normal, tangent);
    vec3 local = normalize(vec3(dot(view, tangent), dot(view, bitangent), max(dot(view, normal), 1e-3)));

    // What a smooth mirror shows
    float firstReach = getReach(project(position).xy, position);
    int count = alpha < 0.002 ? 1 : m_Samples;
    // How many pixels wide the reflection of a point is. Sharp ones need no filter.
    float blur = 2.0 * alpha * firstReach * m_PixelsPerUnit
            / max(project(position + reflect(-view, normal) * firstReach).z, 1e-6);
    // Pixels that show very different directions would flicker without this.
    float spread = getSpread(pixel, normal);
    float filtered = count > 1 ? floor(15.0 * clamp(blur * 0.25 - 0.5, 0.0, 1.0) + 0.5) : 0.0;
    // Different ones for all pixels in a square, in an order that spreads them.
    int square = (pixel.x & 3) + 4 * (pixel.y & 3);
    vec2 shift = vec2(float(square), 0.5 + float((square * 7) & 15)) / 16.0 * filtered / 15.0;
    shift.y += 0.5 * (1.0 - filtered / 15.0);
    vec4 sum = vec4(0.0);
    for (int i = 0; i < count; i++) {
        vec3 microNormal = vec3(0.0, 0.0, 1.0);
        float angle = 0.0;
        if (count > 1) {
            // Even steps, which are different in both directions
            vec2 random = vec2(fract(float(i) * 0.6180339887 + shift.x),
                    (float(i) + shift.y) / float(count));
            microNormal = sampleVisibleNormal(local, alpha, random);
            // The radius of a cone with the share of this ray
            angle = sqrt(1.0 / (PI * float(count) * getDirectionDensity(local, microNormal, alpha)));
        }
        vec3 toLight = reflect(-local, microNormal);
        if (toLight.z <= 0.0) {
            continue;
        }
        float weight = count > 1 ? getMasking(toLight.z, local.z, alpha) : 1.0;
        vec3 direction = tangent * toLight.x + bitangent * toLight.y + normal * toLight.z;
        // Bumps and rough surfaces can reflect into the mirror.
        direction -= m_Plane.xyz * min(0.0, 2.0 * dot(direction, m_Plane.xyz));
        // The ray meets something about as far away as what the picture shows there.
        float reach = count > 1 ? march(position, direction, firstReach, abs(viewDistance)) : firstReach;
        vec3 target = project(position + direction * reach);
        for (int k = 0; k < 2; k++) {
            reach = getReach(target.xy, position);
            target = project(position + direction * reach);
        }
        // Half of the cone is enough, because the filter in PlanarMix.frag fills the gaps. With few
        // rays, single ones would show around bright spots.
        float width = ((count < 8 ? 2.0 : 1.0) * angle + 2.0 * spread) * reach * m_PixelsPerUnit / max(target.z, 1e-6);
        // Outside of the picture, its border is the best guess.
        vec3 light = textureLod(m_MirrorColor, target.xy, log2(max(width, 1.0))).rgb;
        if (target.z > 0.0 && all(lessThan(light, vec3(65000.0)))) {
            sum += vec4(max(light, 0.0), 1.0) * weight;
        }
    }
    gl_FragColor = sum.a > 0.0 ? vec4(sum.rgb / sum.a, 1.0 + 16.0 * float(m_Index) + filtered) : vec4(0.0);
}
