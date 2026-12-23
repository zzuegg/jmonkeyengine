#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/SunShadows.glsllib"

// Computes how much of the sun reaches the surfaces in the G-buffer.

uniform sampler2D m_Depth;
uniform sampler2D m_Normals;
#ifdef PREVIOUS_MASK
    uniform sampler2D m_PreviousMask;
#endif
#ifdef SUBSURFACE
    #import "Common/ShaderLib/Subsurface.glsllib"
    uniform sampler2D m_GBufferMaterial;
#endif
uniform int m_Channel;
uniform mat4 m_ClipToView;
uniform mat4 m_ViewToWorld;
uniform mat4 m_ViewToClip;
uniform float m_ContactShadowLength;

const int CONTACT_STEPS = 16;
// Of a depth buffer with 24 bits.
const float DEPTH_STEP = 1.0 / 16777216.0;

ivec2 size;

float getDepth(ivec2 pixel) {
    return texelFetch(m_Depth, clamp(pixel, ivec2(0), size - 1), 0).r;
}

bool isBackground(float depth) {
    return depth == 1.0;
}

vec3 getViewPosition(vec2 pixel, float depth) {
    vec4 view = m_ClipToView * vec4(vec3(pixel / vec2(size), depth) * 2.0 - 1.0, 1.0);
    return view.xyz / view.w;
}

vec3 getViewPosition(ivec2 pixel) {
    return getViewPosition(vec2(pixel) + 0.5, getDepth(pixel));
}

/**
 * Returns how far the depth of two pixels is from continuing the depth of this one, which
 * is 0 if all are on the same flat surface.
 */
float getBend(float depth, ivec2 pixel, ivec2 offset) {
    ivec2 last = pixel + 2 * offset;
    if (any(lessThan(last, ivec2(0))) || any(greaterThanEqual(last, size))) {
        return 1e10;
    }
    return abs(depth - 2.0 * getDepth(pixel + offset) + getDepth(last));
}

/**
 * Returns how the position changes to the next pixel, from the side that is on the same
 * surface.
 */
vec3 getChange(vec3 position, float depth, ivec2 pixel, ivec2 offset) {
    return getBend(depth, pixel, offset) < getBend(depth, pixel, -offset)
            ? getViewPosition(pixel + offset) - position : position - getViewPosition(pixel - offset);
}

/**
 * Follows a short ray to the sun through the depth of the scene.
 *
 * @param view the position of the surface
 * @param normal the normal in the space of the view
 * @param pixelSize the size of a pixel at the surface
 * @param error how far positions can be wrong
 */
float getContactLight(vec3 view, vec3 normal, float pixelSize, float error) {
    vec3 toSun = -(m_SunShadowData[2].xyz * mat3(m_ViewToWorld));
    if (dot(normal, toSun) <= 0.0) {
        // The surface looks away from the sun.
        return 1.0;
    }
    // About one pixel per step, so that the ray does not jump over anything.
    float len = min(m_ContactShadowLength, pixelSize * float(CONTACT_STEPS));
    vec3 start = view + normal * (pixelSize * 0.75 + error);
    float light = 1.0;
    for (int i = 1; i <= CONTACT_STEPS; i++) {
        float part = float(i) / float(CONTACT_STEPS);
        vec3 point = start + toSun * len * part;
        vec4 clip = m_ViewToClip * vec4(point, 1.0);
        vec2 coord = clip.xy / clip.w * 0.5 + 0.5;
        if (clip.w <= 0.0 || any(lessThan(coord, vec2(0.0))) || any(greaterThanEqual(coord, vec2(1.0)))) {
            break;
        }
        ivec2 pixel = ivec2(coord * vec2(size));
        float depth = getDepth(pixel);
        if (isBackground(depth)) {
            continue;
        }
        float behind = getViewPosition(coord * vec2(size), depth).z - point.z;
        // What is far in front of the ray does not touch it.
        float blocked = smoothstep(0.0, pixelSize, behind) * (1.0 - smoothstep(len, 2.0 * len, behind));
        light = min(light, 1.0 - blocked * (1.0 - part * part));
    }
    return light;
}

float getSunLight() {
    size = textureSize(m_Depth, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = getDepth(pixel);
    if (isBackground(depth)) {
        return 1.0;
    }
    vec3 view = getViewPosition(pixel);
    vec3 normal = cross(getChange(view, depth, pixel, ivec2(1, 0)),
            getChange(view, depth, pixel, ivec2(0, 1)));
    // Not normalize(), because the values can be very small.
    normal /= max(max(abs(normal.x), abs(normal.y)), max(abs(normal.z), 1e-30));
    mat3 toWorld = mat3(m_ViewToWorld);
    normal = toWorld * normalize(normal);
    // Far away, steps in the depth buffer are too large to find the normal. Normal maps have
    // little detail there, so the normal of the G-buffer is as good.
    float distance = length(view);
    float pixelSize = distance * m_SunShadowData[8].y + m_SunShadowData[8].z;
    float error = abs(getViewPosition(vec2(pixel) + 0.5, depth + DEPTH_STEP).z - view.z);
    normal = normalize(mix(normal, GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg),
            smoothstep(0.01, 0.03, error / pixelSize)));
    vec3 fromCamera = toWorld * view;
    #ifdef SUBSURFACE
        vec4 material = texelFetch(m_GBufferMaterial, pixel, 0);
        vec3 toSun = -m_SunShadowData[2].xyz;
        if (GBuffer_isSubsurface(material) && material.x > 0.0 && dot(normal, toSun) < 0.0) {
            // The sun shines on the other side, so look for shadows there.
            int profile = int(GBuffer_getShadingModel(material) - GBUFFER_MODEL_SUBSURFACE + 0.5);
            vec3 otherSide = fromCamera + toSun * (Subsurface_getThickness(profile, material.x) * 1.5 + pixelSize);
            return SunShadows_getLight(otherSide, toSun, error);
        }
    #endif
    float light = SunShadows_getLightPastObjects(fromCamera, normal, error);
    if (light > 0.0 && m_ContactShadowLength > 0.0 && m_SunShadowData[3].x > 0.0) {
        light = min(light, SunShadows_fade(getContactLight(view, normal * toWorld, pixelSize, error), distance));
    }
    #ifdef SUN_LIGHT_MAP
        light *= SunShadows_getLightThroughClouds(fromCamera, normal);
    #endif
    return light;
}

void main() {
    vec4 mask = vec4(1.0);
    #ifdef PREVIOUS_MASK
        mask = texelFetch(m_PreviousMask, ivec2(gl_FragCoord.xy), 0);
    #endif
    mask[m_Channel] = getSunLight();
    gl_FragColor = mask;
}
