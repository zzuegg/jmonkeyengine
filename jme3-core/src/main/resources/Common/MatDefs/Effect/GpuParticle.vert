#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif
#import "Common/ShaderLib/GpuParticles.glsllib"
#ifdef LIT
#import "Common/ShaderLib/Lighting.glsllib"
#endif

const int QUADS_PER_INSTANCE = 64; // same as in GpuParticleMesh

#if defined(SHADOW_BOUNDS) || defined(SHADOW_MAP)
// seen from the light
uniform mat4 m_ShadowView;
#define PARTICLE_VIEW m_ShadowView
#else
uniform mat4 g_WorldViewMatrix;
uniform mat4 g_ProjectionMatrix;
uniform vec2 g_Resolution;
#define PARTICLE_VIEW g_WorldViewMatrix
#endif
#if defined(SHADOW) || defined(SHADOW_MAP)
// One texel each: the lower and the upper end (negative) of the visible particles
uniform sampler2D m_ShadowMin;
uniform sampler2D m_ShadowMax;
#endif
#ifdef SHADOW_BOUNDS
flat out vec3 vShadowMin;
flat out vec3 vShadowMax;
#endif
#ifdef SHADOW_MAP
uniform float m_ShadowMapSize;
flat out vec2 vShadowDepth; // from 0 to 1, and how far the particle reaches
#endif

uniform sampler2D m_StateA;
uniform sampler2D m_StateB;
uniform sampler2D m_Curves;
uniform int m_Capacity;
uniform int m_First;
uniform int m_Count;
uniform float m_SizeVariation;
uniform bool m_RandomAngle;
uniform float m_RotateSpeed;
uniform float m_MinPixelRadius;
uniform float m_NearFade;

in vec3 inPosition; // corner of the quad, and index of the quad in the mesh

out vec4 vColor;      // straight alpha
out vec3 vCorner;     // corner of the quad, additive part
out float vViewZ;

#ifdef SORTED
uniform sampler2D m_Order;
#endif
#ifdef STRETCH
uniform float m_Stretch;
#endif
#ifdef TRAIL
uniform sampler2D m_TrailPoints;
uniform int m_TrailNewest;
uniform vec2 m_TrailLength;
uniform float m_TrailTimes[TRAIL + 1];
uniform vec2 m_TrailEnd;
#ifndef TEXTURE
out float vTip; // 0 where the trail starts, 1 at the front of its round tip
#endif
#endif
#ifdef FACE_NORMAL
uniform vec3 m_FaceNormal;
#endif
#ifdef FLIPBOOK
uniform vec4 m_Flipbook;
out vec4 vTexCoord;
flat out float vFrameBlend;
#endif

#ifdef LIT
uniform vec4 m_Ambient[4];
uniform float m_Translucency;
uniform float m_DirectLight;
#ifdef SHADOW
uniform mat4 m_ShadowView; // from view space
uniform sampler2D m_ShadowMap;
uniform sampler2D m_ShadowMap2;
uniform int m_ShadowLight;

// The part of the light that reaches a place, from "Fourier Opacity Mapping",
// Jansen and Bavoil 2010
float shadowTransmittance(vec3 position) {
    vec3 seen = (m_ShadowView * vec4(position, 1.0)).xyz;
    vec3 low = texelFetch(m_ShadowMin, ivec2(0), 0).xyz;
    vec3 high = -texelFetch(m_ShadowMax, ivec2(0), 0).xyz;
    if (shadowDivisor(seen) <= 0.0 || low.x > high.x) {
        return 1.0;
    }
    vec3 place = shadowPlace(seen);
    vec3 at = clamp((place - low) / max(high - low, vec3(1e-4)), 0.0, 1.0);
    vec4 one = textureLod(m_ShadowMap, at.xy, 0.0);
    vec4 two = textureLod(m_ShadowMap2, at.xy, 0.0);
    vec3 angle = PARTICLE_TAU * at.z * vec3(1.0, 2.0, 3.0);
    vec3 cosines = vec3(one.y, one.w, two.y);
    vec3 sines = vec3(one.z, two.x, two.z);
    float depth = 0.5 * one.x * at.z + dot((cosines * sin(angle) + sines * (1.0 - cos(angle)))
            / (PARTICLE_TAU * vec3(1.0, 2.0, 3.0)), vec3(1.0));
    depth = clamp(depth, 0.0, 0.5 * one.x) * m_ShadowShape.w;
    if (m_ShadowShape.z < 0.5) {
        // the map ends at a wide angle around a light close by
        vec2 tangent = abs(place.xy);
        depth *= 1.0 - smoothstep(0.8, 1.0, max(tangent.x, tangent.y) / SHADOW_LARGEST_TANGENT);
    }
    // Light that is scattered several times gets deeper than light that is scattered once
    return mix(exp(-0.2 * depth), exp(-depth), 0.7);
}
#endif
#ifdef SUN_SHADOWS
#import "Common/ShaderLib/SunShadows.glsllib"
uniform mat4 g_ViewMatrix;

// The part of the light of the sun that gets past objects and clouds, for a whole particle.
// Several samples let it fade when it moves into a shadow. They are moved towards the sun by
// the radius, because half of a particle on the ground is below the ground, where it is dark.
float sunTransmittance(vec3 center, float radius) {
    vec3 toSun = -m_SunShadowData[2].xyz;
    // Vectors times the matrix turn from the view back to the world.
    vec3 place = center * mat3(g_ViewMatrix) + toSun * radius;
    float light = 0.0;
    for (int i = 0; i < 8; i++) {
        float angle = float(i) * 2.39996323;
        vec2 offset = vec2(cos(angle), sin(angle)) * sqrt((float(i) + 0.5) / 8.0) * 0.5 * radius;
        light += SunShadows_getLightInAir(place + offset.x * m_SunShadowData[0].xyz
                + offset.y * m_SunShadowData[1].xyz);
    }
    return light / 8.0;
}
#endif
#ifdef NUM_LIGHTS
uniform vec4 m_LightColors[NUM_LIGHTS];
uniform vec4 m_LightPositions[NUM_LIGHTS];
uniform vec4 m_LightSpots[NUM_LIGHTS];
#endif
// light = base + x * n.x + y * n.y + z * n.z, for a view space normal n
PARTICLE_LIGHT out vec3 vLight;
PARTICLE_LIGHT out vec3 vLightX;
PARTICLE_LIGHT out vec3 vLightY;
PARTICLE_LIGHT out vec3 vLightZ;
PARTICLE_LIGHT out vec3 vRight;
PARTICLE_LIGHT out vec3 vUp;

// position: the center, where the light is computed; corner: where the shadow of the particles is
void gatherLight(vec3 position, vec3 corner, float radius) {
    vLight = m_Ambient[0].rgb;
    vLightX = m_Ambient[1].rgb;
    vLightY = m_Ambient[2].rgb;
    vLightZ = m_Ambient[3].rgb;
#ifdef NUM_LIGHTS
    vec3 viewRay = normalize(position);
    for (int i = 0; i < NUM_LIGHTS; i++) {
        vec4 lightDir;
        vec3 lightVec;
        lightComputeDir(position, m_LightColors[i].w, m_LightPositions[i], lightDir, lightVec);
        vec3 color = m_LightColors[i].rgb * (lightDir.w * m_DirectLight);
#ifdef SHADOW
        if (i == m_ShadowLight) {
            color *= shadowTransmittance(corner);
        }
#endif
#ifdef SUN_SHADOWS
        if (m_LightColors[i].w < 0.5 && SunShadows_isSun(m_LightPositions[i].xyz * mat3(g_ViewMatrix))) {
            color *= sunTransmittance(position, radius);
        }
#endif
        if (m_LightColors[i].w > 1.5) {
            color *= computeSpotFalloff(m_LightSpots[i], lightVec);
        }
        // light wraps around the soft particle: (1 + n.l) / 2
        vLight += 0.5 * color;
        vLightX += 0.5 * color * lightDir.x;
        vLightY += 0.5 * color * lightDir.y;
        vLightZ += 0.5 * color * lightDir.z;
        // and shines through when it is behind the particle
        float through = max(dot(viewRay, lightDir.xyz), 0.0);
        through *= through;
        vLight += color * m_Translucency * through * through;
    }
#endif
}
#endif

#ifdef TRAIL
// Finds where the particle was at one of the recorded times. Point 0 is now.
bool trailPoint(int slot, int width, int point, vec4 a, float lifetime, out vec3 position) {
    position = a.xyz;
    if (point == 0) {
        return true;
    }
    if (point > TRAIL || m_TrailTimes[point] < 0.0 || m_TrailTimes[point] > a.w) {
        return false;
    }
    int tile = (m_TrailNewest - point + 1 + TRAIL) % TRAIL;
    ivec2 size = textureSize(m_StateA, 0);
    int columns = textureSize(m_TrailPoints, 0).x / size.x;
    vec4 recorded = texelFetch(m_TrailPoints,
            ivec2(tile % columns, tile / columns) * size + particleTexel(slot, width), 0);
    position = recorded.xyz;
    return recorded.w == lifetime;
}
#endif

void hide() {
    // all corners at one point outside of the view: nothing is rasterized
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
#ifdef SHADOW_BOUNDS
    vShadowMin = vShadowMax = vec3(0.0);
#endif
#ifdef SHADOW_MAP
    vShadowDepth = vec2(0.0);
#endif
}

void main() {
    vColor = vec4(0.0);
    vCorner = vec3(0.0);
    vViewZ = 0.0;
#if defined(TRAIL) && !defined(TEXTURE)
    vTip = 0.0;
#endif
#ifdef FLIPBOOK
    vTexCoord = vec4(0.0);
    vFrameBlend = 0.0;
#endif
#ifdef LIT
    vLight = vLightX = vLightY = vLightZ = vRight = vUp = vec3(0.0);
#endif

    int width = textureSize(m_StateA, 0).x;
    int index = gl_InstanceID * QUADS_PER_INSTANCE + int(inPosition.z);
#ifdef TRAIL
    // each quad is one segment of a trail
    int segment = index % TRAIL;
    index /= TRAIL;
#endif
    if (index >= m_Count) {
        hide();
        return;
    }
#ifdef SORTED
    vec2 entry = texelFetch(m_Order, particleTexel(index, width), 0).xy;
    if (entry.x > 1e30) {
        hide();
        return;
    }
    int slot = int(entry.y);
#else
    int slot = (m_First + index) % m_Capacity;
#endif

    vec4 a = texelFetch(m_StateA, particleTexel(slot, width), 0);
    vec4 b = texelFetch(m_StateB, particleTexel(slot, width), 0);
    if (!(a.w < b.w)) {
        hide();
        return;
    }
    float life = a.w / b.w;
    vec4 traits = particleTraits(slot, b.w);

    // two rows: color, then size and additive part
    float curveX = (life * float(textureSize(m_Curves, 0).x - 1) + 0.5) / float(textureSize(m_Curves, 0).x);
    vColor = textureLod(m_Curves, vec2(curveX, 0.25), 0.0);
    vec4 shape = textureLod(m_Curves, vec2(curveX, 0.75), 0.0);

    vec3 simCenter = a.xyz;
#ifdef TRAIL
    // Trails start at the birth of the particle, and are gone when it dies.
    float trailLength = min(m_TrailLength.x, min(a.w, b.w - a.w));
    float startTime = m_TrailTimes[segment];
    vec3 start;
    if (startTime < 0.0 || startTime >= trailLength
            || !trailPoint(slot, width, segment, a, b.w, start)) {
        hide();
        return;
    }
    vec3 before;
    vec3 end;
    bool hasBefore = segment > 0 && trailPoint(slot, width, segment - 1, a, b.w, before);
    float endTime = m_TrailTimes[segment + 1];
    bool hasEnd = trailPoint(slot, width, segment + 1, a, b.w, end);
    vec3 startTangent = segment == 0 ? b.xyz : (hasBefore ? before : start) - (hasEnd ? end : start);
    vec3 endTangent;
    if (hasEnd && endTime <= trailLength) {
        vec3 after;
        bool hasAfter = trailPoint(slot, width, segment + 2, a, b.w, after);
        endTangent = start - (hasAfter ? after : end);
    } else {
        // the last segment is cut off, or reaches back to the birth between two points
        // (the direction of a very short rest would be noise)
        if (hasEnd) {
            endTangent = start - end;
            end = mix(start, end, (trailLength - startTime) / max(endTime - startTime, 1e-6));
        } else if (trailLength - startTime <= 2.0 * m_TrailLength.y) {
            vec3 velocity = hasBefore
                    ? (before - start) / max(startTime - m_TrailTimes[segment - 1], 1e-6) : b.xyz;
            endTangent = velocity;
            end = start - velocity * (trailLength - startTime);
        } else {
            hide();
            return;
        }
        endTime = trailLength;
    }
    bool atEnd = inPosition.y > 0.0;
    simCenter = atEnd ? end : start;
    vec3 tangent = atEnd ? endTangent : startTangent;
    if (dot(tangent, tangent) < 1e-12) {
        tangent = b.xyz;
    }
    float along = (atEnd ? endTime : startTime) / trailLength;
#endif

    vec3 center = (PARTICLE_VIEW * vec4(simCenter, 1.0)).xyz;
    float radius = shape.x * (1.0 + (traits.x * 2.0 - 1.0) * m_SizeVariation)
            * length(PARTICLE_VIEW[0].xyz);
#ifdef TRAIL
    // also thin right after the birth and before the death
    radius *= mix(1.0, m_TrailEnd.x, along) * min(trailLength / (0.1 * m_TrailLength.x), 1.0);
    vColor.a *= mix(1.0, m_TrailEnd.y, along);
#endif
    float viewDistance = -center.z;
#if defined(SHADOW_BOUNDS) || defined(SHADOW_MAP)
    bool parallel = m_ShadowShape.z > 0.5;
#else
    bool parallel = g_ProjectionMatrix[3][3] == 1.0;
#endif
#ifdef TRAIL
    // all corners have to agree, the triangles are clipped if only one end is behind the camera
    viewDistance = max(viewDistance, 1e-4);
    if (shape.x <= 0.0) {
#else
    if (radius <= 0.0 || vColor.a <= 0.0 || (!parallel && viewDistance <= 0.0)) {
#endif
        hide();
        return;
    }
#ifdef SHADOW_BOUNDS
    // The bounds must not jump when a particle appears or disappears, so faint
    // ones are moved to another particle, which is inside anyway.
    float weight = smoothstep(0.0, 0.05, vColor.a);
    int middle = (m_First + m_Count / 2) % m_Capacity;
    vec4 middleA = texelFetch(m_StateA, particleTexel(middle, width), 0);
    if (middleA.w < texelFetch(m_StateB, particleTexel(middle, width), 0).w) {
        center = mix((PARTICLE_VIEW * vec4(middleA.xyz, 1.0)).xyz, center, weight);
    }
    float extent = radius * weight;
    vec2 sideways = vec2(extent / max(shadowDivisor(center), 1e-6));
    vec3 place = shadowPlace(center);
    vec3 reach = vec3(sideways, 0.5 * extent * m_ShadowShape.x);
    vec3 limit = vec3(vec2(m_ShadowShape.z > 0.5 ? 1e4 : SHADOW_LARGEST_TANGENT), 1e4);
    vShadowMin = clamp(place - reach, -limit, limit);
    vShadowMax = -clamp(place + reach, -limit, limit);
    gl_Position = vec4(inPosition.xy, 0.0, 1.0);
    return;
#else
#ifdef SHADOW_MAP
    vec3 low = texelFetch(m_ShadowMin, ivec2(0), 0).xyz;
    vec3 high = -texelFetch(m_ShadowMax, ivec2(0), 0).xyz;
    vec3 range = max(high - low, vec3(1e-4));
    vShadowDepth.x = clamp((shadowPlace(center).z - low.z) / range.z, 0.0, 1.0);
    vShadowDepth.y = 0.5 * radius * m_ShadowShape.x / range.z;
    float pixelsPerSize = m_ShadowMapSize / (min(range.x, range.y) * max(shadowDivisor(center), 1e-6));
#else
    float pixelsPerSize = g_ProjectionMatrix[1][1] * 0.5 * g_Resolution.y / (parallel ? 1.0 : viewDistance);
    if (m_NearFade > 0.0 && !parallel) {
        vColor.a *= clamp(viewDistance / m_NearFade, 0.0, 1.0);
    }
#endif

    // A particle smaller than a pixel would blink as it moves between pixels.
    // Draw it larger and fainter instead, with the same total brightness.
    float pixels = radius * pixelsPerSize;
    float shrink = min(pixels / max(m_MinPixelRadius, 1e-6), 1.0);
#ifdef TRAIL
    // also where the trail has no width left
    radius = max(radius, radius > 0.0 ? radius / max(shrink, 1e-6)
            : m_MinPixelRadius / max(pixelsPerSize, 1e-6));
#else
    radius /= max(shrink, 1e-6);
#endif

    vec3 right = vec3(1.0, 0.0, 0.0);
    vec3 up = vec3(0.0, 1.0, 0.0);
#ifdef FACE_NORMAL
    vec3 normal = normalize((PARTICLE_VIEW * vec4(m_FaceNormal, 0.0)).xyz);
    right = normalize(cross(abs(normal.y) < 0.99 ? up : right, normal));
    up = cross(normal, right);
#endif
#ifdef TRAIL
    vec3 forward = (PARTICLE_VIEW * vec4(tangent, 0.0)).xyz;
  #ifdef FACE_NORMAL
    vec3 across = cross(forward, normal);
  #else
    vec3 across = cross(parallel ? vec3(0.0, 0.0, -1.0) : center, forward);
  #endif
    if (dot(across, across) > 1e-16) {
        up = normalize(forward);
        right = normalize(across);
    }
    vColor.a *= shrink;
    vec3 rotatedRight = right;
    vec3 rotatedUp = up;
    vec3 position = center + right * inPosition.x * radius;
  #ifndef TEXTURE
    if (segment == 0) {
        float segmentLength = length((PARTICLE_VIEW * vec4(start - end, 0.0)).xyz);
        if (atEnd) {
            vTip = -segmentLength / max(radius, 1e-6);
        } else {
            vTip = 1.0;
            position += up * radius;
        }
    }
  #endif
    vec2 corner = vec2(inPosition.x, along * 2.0 - 1.0);
#else
    float angle = (m_RandomAngle ? traits.y * PARTICLE_TAU : 0.0)
            + m_RotateSpeed * (0.2 + (traits.z * 2.0 - 1.0) * 0.8) * a.w;
    float halfLength = radius;
#ifdef STRETCH
    // the long side follows the velocity
    vec3 velocity = (PARTICLE_VIEW * vec4(b.xyz, 0.0)).xyz;
    vec3 side = cross(parallel ? vec3(0.0, 0.0, -1.0) : center, velocity);
    if (dot(side, side) > 1e-12) {
        up = normalize(velocity);
        right = normalize(side);
        halfLength += m_Stretch * length(velocity);
        angle = 0.0;
    }
    float stretched = halfLength - radius;
    vColor.a *= shrink * (radius * shrink + stretched) / halfLength;
#else
    vColor.a *= shrink * shrink;
#endif
    float s = sin(angle);
    float c = cos(angle);
    vec3 rotatedRight = right * c + up * s;
    vec3 rotatedUp = up * c - right * s;

    vec3 position = center + rotatedRight * inPosition.x * radius + rotatedUp * inPosition.y * halfLength;
    vec2 corner = inPosition.xy;
#endif
#ifdef SHADOW_MAP
    gl_Position = vec4((shadowPlace(position).xy - low.xy) / range.xy * 2.0 - 1.0, 0.0, 1.0);
#else
    gl_Position = g_ProjectionMatrix * vec4(position, 1.0);
#endif
    vViewZ = position.z;
    vCorner = vec3(corner, clamp(shape.y, 0.0, 1.0));

#ifdef LIT
    gatherLight(center, position, radius);
    vRight = rotatedRight;
    vUp = rotatedUp;
#endif

#ifdef FLIPBOOK
    float frames = m_Flipbook.x * m_Flipbook.y;
    float frame = life * m_Flipbook.z * frames + a.w * m_Flipbook.w;
    bool loops = m_Flipbook.z > 1.0 || m_Flipbook.w > 0.0;
  #ifdef FLIPBOOK_RANDOM
    frame += floor(traits.w * frames);
    loops = true;
  #endif
    float current = floor(frame);
    float following = current + 1.0;
    vFrameBlend = frame - current;
    if (loops) {
        current = mod(current, frames);
        following = mod(following, frames);
    } else {
        current = min(current, frames - 1.0);
        following = min(following, frames - 1.0);
    }
    // frames run from the top left of the picture
#ifdef TRAIL
    corner = corner.yx;
#endif
    vec2 uv = corner * 0.5 + 0.5;
    vTexCoord.xy = (vec2(mod(current, m_Flipbook.x), m_Flipbook.y - 1.0 - floor(current / m_Flipbook.x)) + uv) / m_Flipbook.xy;
    vTexCoord.zw = (vec2(mod(following, m_Flipbook.x), m_Flipbook.y - 1.0 - floor(following / m_Flipbook.x)) + uv) / m_Flipbook.xy;
#endif
#endif // SHADOW_BOUNDS
}
