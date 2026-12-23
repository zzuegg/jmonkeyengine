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

uniform mat4 g_WorldViewMatrix;
uniform mat4 g_ProjectionMatrix;
uniform vec2 g_Resolution;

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

void gatherLight(vec3 position) {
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
        vec3 color = m_LightColors[i].rgb * lightDir.w;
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

    vec3 center = (g_WorldViewMatrix * vec4(simCenter, 1.0)).xyz;
    float radius = shape.x * (1.0 + (traits.x * 2.0 - 1.0) * m_SizeVariation)
            * length(g_WorldViewMatrix[0].xyz);
#ifdef TRAIL
    // also thin right after the birth and before the death
    radius *= mix(1.0, m_TrailEnd.x, along) * min(trailLength / (0.1 * m_TrailLength.x), 1.0);
    vColor.a *= mix(1.0, m_TrailEnd.y, along);
#endif
    float viewDistance = -center.z;
    bool parallel = g_ProjectionMatrix[3][3] == 1.0;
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
    if (m_NearFade > 0.0 && !parallel) {
        vColor.a *= clamp(viewDistance / m_NearFade, 0.0, 1.0);
    }

    // A particle smaller than a pixel would blink as it moves between pixels.
    // Draw it larger and fainter instead, with the same total brightness.
    float pixels = radius * g_ProjectionMatrix[1][1] * 0.5 * g_Resolution.y / (parallel ? 1.0 : viewDistance);
    float shrink = min(pixels / max(m_MinPixelRadius, 1e-6), 1.0);
#ifdef TRAIL
    // also where the trail has no width left
    radius = max(radius, radius > 0.0 ? radius / max(shrink, 1e-6)
            : m_MinPixelRadius * (parallel ? 1.0 : viewDistance) * 2.0
            / (g_ProjectionMatrix[1][1] * g_Resolution.y));
#else
    radius /= max(shrink, 1e-6);
#endif

    vec3 right = vec3(1.0, 0.0, 0.0);
    vec3 up = vec3(0.0, 1.0, 0.0);
#ifdef FACE_NORMAL
    vec3 normal = normalize((g_WorldViewMatrix * vec4(m_FaceNormal, 0.0)).xyz);
    right = normalize(cross(abs(normal.y) < 0.99 ? up : right, normal));
    up = cross(normal, right);
#endif
#ifdef TRAIL
    vec3 forward = (g_WorldViewMatrix * vec4(tangent, 0.0)).xyz;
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
        float segmentLength = length((g_WorldViewMatrix * vec4(start - end, 0.0)).xyz);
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
    vec3 velocity = (g_WorldViewMatrix * vec4(b.xyz, 0.0)).xyz;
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
    gl_Position = g_ProjectionMatrix * vec4(position, 1.0);
    vViewZ = position.z;
    vCorner = vec3(corner, clamp(shape.y, 0.0, 1.0));

#ifdef LIT
    gatherLight(center);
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
}
