#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif
#import "Common/ShaderLib/GpuParticles.glsllib"

layout(location = 0) out vec4 outStateA;
layout(location = 1) out vec4 outStateB;

uniform sampler2D m_StateA;
uniform sampler2D m_StateB;
uniform sampler2D m_ShapePoints;
uniform sampler2D m_ShapeNormals;

uniform int m_Capacity;
uniform float m_TimeStep;
uniform int m_Seed;
uniform int m_SpawnStart;
uniform int m_SpawnCount;
uniform int m_SpawnStream;
uniform float m_SpawnFirstAge;
uniform float m_SpawnInterval;
uniform mat4 m_EmitterFrom;
uniform mat4 m_EmitterTo;
uniform vec2 m_Lifetime;
uniform vec3 m_Velocity;
uniform float m_VelocityVariation;
uniform float m_NormalVelocity;
uniform vec3 m_InheritedVelocity;
uniform vec3 m_Gravity;
uniform vec3 m_Wind;
uniform float m_Drag;

#ifdef TURBULENCE
uniform vec4 m_Turbulence;

vec3 latticeGradient(ivec3 cell, uint salt) {
    return particleRandom(uvec4(uvec3(cell), salt)).xyz * 2.0 - 1.0;
}

// Gradient of a 3D gradient noise
vec3 noiseGradient(vec3 p, uint salt) {
    vec3 base = floor(p);
    ivec3 cell = ivec3(base);
    vec3 f = p - base;
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    vec3 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);

    vec3 g[8];
    float v[8];
    for (int i = 0; i < 8; i++) {
        ivec3 corner = ivec3(i & 1, (i >> 1) & 1, (i >> 2) & 1);
        g[i] = latticeGradient(cell + corner, salt);
        v[i] = dot(g[i], f - vec3(corner));
    }
    vec3 gx0 = mix(mix(g[0], g[1], u.x), mix(g[2], g[3], u.x), u.y);
    vec3 gx1 = mix(mix(g[4], g[5], u.x), mix(g[6], g[7], u.x), u.y);
    vec3 slope = vec3(
        mix(mix(v[1] - v[0], v[3] - v[2], u.y), mix(v[5] - v[4], v[7] - v[6], u.y), u.z),
        mix(mix(v[2] - v[0], v[3] - v[1], u.x), mix(v[6] - v[4], v[7] - v[5], u.x), u.z),
        mix(mix(v[4] - v[0], v[5] - v[1], u.x), mix(v[6] - v[2], v[7] - v[3], u.x), u.y));
    return mix(gx0, gx1, u.z) + du * slope;
}

// The cross product of two gradients has no divergence, so particles swirl
// without collecting in clumps.
vec3 turbulence(vec3 position) {
    vec3 p = position * m_Turbulence.y + vec3(0.0, m_Turbulence.w * m_Turbulence.z, 0.0);
    return m_Turbulence.x * cross(noiseGradient(p, 17u), noiseGradient(p + 31.7, 53u));
}
#endif

#ifdef FORCES
uniform vec4 m_Forces[FORCES * 2];

vec3 forceFields(vec3 position) {
    vec3 sum = vec3(0.0);
    for (int i = 0; i < FORCES; i++) {
        vec4 a = m_Forces[i * 2];
        vec4 b = m_Forces[i * 2 + 1];
        vec3 toCenter = a.xyz - position;
        float dist = length(toCenter);
        if (dist < b.w && dist > 1e-4) {
            float x = 1.0 - dist / b.w;
            float falloff = x * x * (3.0 - 2.0 * x);
            // attraction when the axis is zero, otherwise a swirl around the axis
            vec3 direction = dot(b.xyz, b.xyz) > 0.0
                    ? cross(toCenter, b.xyz) / dist : toCenter / dist;
            sum += direction * a.w * falloff;
        }
    }
    return sum;
}
#endif

#ifdef COLLISION
#ifdef DEPTH_SAMPLES
  #ifdef GL_ES
    precision highp sampler2DMS;
  #endif
uniform sampler2DMS m_DepthTexture;
#define DEPTH_SIZE textureSize(m_DepthTexture)
#else
uniform sampler2D m_DepthTexture;
#define DEPTH_SIZE textureSize(m_DepthTexture, 0)
#endif
uniform mat4 m_SimToClip;
uniform mat4 m_ViewToSim;
uniform mat4 m_DepthProjection;
uniform vec4 m_DepthToDistance;
#define DEPTH_TO_DISTANCE m_DepthToDistance
#import "Common/ShaderLib/Depth.glsllib"
uniform vec3 m_SimCamera;
uniform vec4 m_Collision;
uniform float m_CollisionLifeLoss;

vec3 surfacePoint(ivec2 pixel, ivec2 size) {
    pixel = clamp(pixel, ivec2(0), size - 1);
    float depth = texelFetch(m_DepthTexture, pixel, 0).r;
    vec3 view = Depth_toViewPosition(depth, (vec2(pixel) + 0.5) / vec2(size), m_DepthProjection);
    return (m_ViewToSim * vec4(view, 1.0)).xyz;
}

// The neighbor closest to the center belongs to the same surface
vec3 nearestSlope(vec3 center, vec3 before, vec3 after) {
    vec3 a = center - before;
    vec3 b = after - center;
    return dot(a, a) < dot(b, b) ? a : b;
}

void collide(inout vec3 position, inout vec3 velocity, inout float age, float lifetime) {
    vec4 clip = m_SimToClip * vec4(position, 1.0);
    if (clip.w <= 0.0 || any(greaterThanEqual(abs(clip.xyz), vec3(clip.w)))) {
        return;
    }
    ivec2 size = DEPTH_SIZE;
    ivec2 pixel = ivec2((clip.xy / clip.w * 0.5 + 0.5) * vec2(size));
    if (Depth_isBackground(texelFetch(m_DepthTexture, clamp(pixel, ivec2(0), size - 1), 0).r)) {
        return; // nothing was drawn here
    }
    vec3 surface = surfacePoint(pixel, size);
    vec3 dx = nearestSlope(surface, surfacePoint(pixel - ivec2(1, 0), size), surfacePoint(pixel + ivec2(1, 0), size));
    vec3 dy = nearestSlope(surface, surfacePoint(pixel - ivec2(0, 1), size), surfacePoint(pixel + ivec2(0, 1), size));
    vec3 normal = cross(dx, dy);
    float area = length(normal);
    if (area <= 0.0) {
        return;
    }
    normal /= area;
    if (dot(normal, m_SimCamera - surface) < 0.0) {
        normal = -normal;
    }

    float height = dot(position - surface, normal);
    if (height >= m_Collision.x || height < -m_Collision.w) {
        return; // above the surface, or behind something thin
    }
    // Moving only along the normal keeps resting particles still while the
    // camera moves and the sampled pixel changes.
    position += normal * (m_Collision.x - height);
    float into = dot(velocity, normal);
    if (into < 0.0) {
        vec3 along = velocity - normal * into;
        velocity = along * (1.0 - m_Collision.z) - normal * into * m_Collision.y;
        // a bounce that the next step would only cancel is a resting contact
        if (-into * m_Collision.y < 2.0 * length(m_Gravity) * m_TimeStep) {
            velocity -= normal * dot(velocity, normal);
        }
        age += m_CollisionLifeLoss * lifetime;
    }
}
#endif

mat3 rotationOf(mat4 m) {
    return mat3(normalize(m[0].xyz), normalize(m[1].xyz), normalize(m[2].xyz));
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    int slot = texel.y * textureSize(m_StateA, 0).x + texel.x;

    vec3 position;
    vec3 velocity;
    float age;
    float lifetime;
    float dt = m_TimeStep;

    int order = slot - m_SpawnStart;
    if (order < 0) {
        order += m_Capacity;
    }
    if (slot < m_Capacity && order < m_SpawnCount) {
        // Streamed particles are born inside the step, so a moving emitter
        // leaves an even trail. The rest of a burst is born at its end.
        age = order < m_SpawnStream ? max(m_SpawnFirstAge - float(order) * m_SpawnInterval, 0.0) : 0.0;
        float moment = dt > 0.0 ? 1.0 - age / dt : 1.0;
        dt = age;
        age = 0.0;

        vec4 r0 = particleRandom(uvec4(uint(slot), uint(m_Seed), 1u, 7u));
        vec4 r1 = particleRandom(uvec4(uint(slot), uint(m_Seed), 2u, 11u));
        // the small jitter gives particles of equal lifetime different random traits
        lifetime = max(mix(m_Lifetime.x, m_Lifetime.y, r0.x), 1e-4) * (1.0 + r1.w / 4096.0);

        ivec2 shapeSize = textureSize(m_ShapePoints, 0);
        ivec2 point = min(ivec2(r0.yz * vec2(shapeSize)), shapeSize - 1);
        vec4 local = vec4(texelFetch(m_ShapePoints, point, 0).xyz, 1.0);
        vec3 normal = texelFetch(m_ShapeNormals, point, 0).xyz;
        position = mix((m_EmitterFrom * local).xyz, (m_EmitterTo * local).xyz, moment);

        velocity = m_Velocity + normal * m_NormalVelocity;
        // a random point in a ball: a cube would show as a boxy outline
        float z = r1.x * 2.0 - 1.0;
        float turn = r1.y * PARTICLE_TAU;
        vec3 any = vec3(sqrt(1.0 - z * z) * vec2(cos(turn), sin(turn)), z) * pow(r1.z, 1.0 / 3.0);
        velocity = mix(velocity, any * length(velocity), m_VelocityVariation);
        velocity = rotationOf(m_EmitterTo) * velocity + m_InheritedVelocity;
    } else {
        vec4 a = texelFetch(m_StateA, texel, 0);
        vec4 b = texelFetch(m_StateB, texel, 0);
        if (!(a.w < b.w)) {
            outStateA = a;
            outStateB = b;
            return;
        }
        position = a.xyz;
        age = a.w;
        velocity = b.xyz;
        lifetime = b.w;
    }

    vec3 acceleration = -m_Gravity;
#ifdef TURBULENCE
    acceleration += turbulence(position);
#endif
#ifdef FORCES
    acceleration += forceFields(position);
#endif

    // Exact for a constant acceleration, so the path does not depend on the frame rate
    float kt = m_Drag * dt;
    if (kt > 1e-3) {
        vec3 terminal = m_Wind + acceleration / m_Drag;
        float decay = exp(-kt);
        position += terminal * dt + (velocity - terminal) * (1.0 - decay) / m_Drag;
        velocity = terminal + (velocity - terminal) * decay;
    } else {
        acceleration += (m_Wind - velocity) * m_Drag;
        position += velocity * dt + 0.5 * acceleration * dt * dt;
        velocity += acceleration * dt;
    }
    age += dt;

#ifdef COLLISION
    collide(position, velocity, age, lifetime);
#endif

    outStateA = vec4(position, age);
    outStateB = vec4(velocity, lifetime);
}
