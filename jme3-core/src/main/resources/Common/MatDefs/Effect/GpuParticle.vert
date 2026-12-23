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
flat out vec3 vLight;
flat out vec3 vLightX;
flat out vec3 vLightY;
flat out vec3 vLightZ;
flat out vec3 vRight;
flat out vec3 vUp;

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

void hide() {
    // all corners at one point outside of the view: nothing is rasterized
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
}

void main() {
    vColor = vec4(0.0);
    vCorner = vec3(0.0);
    vViewZ = 0.0;
#ifdef FLIPBOOK
    vTexCoord = vec4(0.0);
    vFrameBlend = 0.0;
#endif
#ifdef LIT
    vLight = vLightX = vLightY = vLightZ = vRight = vUp = vec3(0.0);
#endif

    int width = textureSize(m_StateA, 0).x;
    int index = gl_InstanceID * QUADS_PER_INSTANCE + int(inPosition.z);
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

    vec3 center = (g_WorldViewMatrix * vec4(a.xyz, 1.0)).xyz;
    float radius = shape.x * (1.0 + (traits.x * 2.0 - 1.0) * m_SizeVariation)
            * length(g_WorldViewMatrix[0].xyz);
    float viewDistance = -center.z;
    bool parallel = g_ProjectionMatrix[3][3] == 1.0;
    if (radius <= 0.0 || vColor.a <= 0.0 || (!parallel && viewDistance <= 0.0)) {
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
    radius /= max(shrink, 1e-6);

    vec3 right = vec3(1.0, 0.0, 0.0);
    vec3 up = vec3(0.0, 1.0, 0.0);
#ifdef FACE_NORMAL
    vec3 normal = normalize((g_WorldViewMatrix * vec4(m_FaceNormal, 0.0)).xyz);
    right = normalize(cross(abs(normal.y) < 0.99 ? up : right, normal));
    up = cross(normal, right);
#endif
    float angle = (m_RandomAngle ? traits.y * PARTICLE_TAU : 0.0)
            + m_RotateSpeed * (0.2 + (traits.z * 2.0 - 1.0) * 0.8) * a.w;
    float halfLength = radius;
#ifdef STRETCH
    // the long side follows the velocity
    vec3 velocity = (g_WorldViewMatrix * vec4(b.xyz, 0.0)).xyz;
    vec3 side = cross(velocity, parallel ? vec3(0.0, 0.0, -1.0) : center);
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
    gl_Position = g_ProjectionMatrix * vec4(position, 1.0);
    vViewZ = position.z;
    vCorner = vec3(inPosition.xy, clamp(shape.y, 0.0, 1.0));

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
    vec2 uv = inPosition.xy * 0.5 + 0.5;
    vTexCoord.xy = (vec2(mod(current, m_Flipbook.x), m_Flipbook.y - 1.0 - floor(current / m_Flipbook.x)) + uv) / m_Flipbook.xy;
    vTexCoord.zw = (vec2(mod(following, m_Flipbook.x), m_Flipbook.y - 1.0 - floor(following / m_Flipbook.x)) + uv) / m_Flipbook.xy;
#endif
}
