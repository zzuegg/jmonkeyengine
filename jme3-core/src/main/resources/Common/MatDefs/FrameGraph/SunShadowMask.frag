#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/SunShadows.glsllib"
#import "Common/ShaderLib/DepthSurface.glsllib"
#ifdef SUN_SHADOW_TILES
    #import "Common/ShaderLib/SunShadowTiles.glsllib"
#endif

// Computes how much of the sun reaches the surfaces in the G-buffer.

uniform sampler2D m_Normals;
#ifdef PREVIOUS_MASK
    uniform sampler2D m_PreviousMask;
#endif
#ifdef SUBSURFACE
    #import "Common/ShaderLib/Subsurface.glsllib"
    uniform sampler2D m_GBufferMaterial;
#endif
uniform int m_Channel;
uniform mat4 m_ViewToWorld;
uniform float m_ContactShadowLength;

const int CONTACT_STEPS = 16;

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
    ivec2 size = textureSize(m_Depth, 0);
    float light = 1.0;
    for (int i = 1; i <= CONTACT_STEPS; i++) {
        float part = float(i) / float(CONTACT_STEPS);
        vec3 point = start + toSun * len * part;
        vec4 clip = g_ProjectionMatrix * vec4(point, 1.0);
        vec2 coord = clip.xy / clip.w * 0.5 + 0.5;
        if (clip.w <= 0.0 || any(lessThan(coord, vec2(0.0))) || any(greaterThanEqual(coord, vec2(1.0)))) {
            break;
        }
        ivec2 pixel = ivec2(coord * vec2(size));
        float depth = DepthSurface_getDepth(pixel);
        if (DepthSurface_isBackground(depth)) {
            continue;
        }
        float behind = DepthSurface_getViewPosition(coord, depth).z - point.z;
        // What is far in front of the ray does not touch it.
        float blocked = smoothstep(0.0, pixelSize, behind) * (1.0 - smoothstep(len, 2.0 * len, behind));
        light = min(light, 1.0 - blocked * (1.0 - part * part));
    }
    return light;
}

float getSunLight() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = DepthSurface_getDepth(pixel);
    if (DepthSurface_isBackground(depth)) {
        return 1.0;
    }
    vec3 view = DepthSurface_getViewPosition(pixel);
    float distance = length(view);
    float pixelSize = distance * m_SunShadowData[8].y + m_SunShadowData[8].z;
    float error;
    mat3 toWorld = mat3(m_ViewToWorld);
    vec3 normal = DepthSurface_getNormal(pixel, depth, view, pixelSize, toWorld,
            GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg), error);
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
    // This also holds for surfaces that look away from the sun, which leaves need: they are thin,
    // so the sun behind them shines through.
    #ifdef SUN_SHADOW_TILES
        float light = SunShadowTiles_getLight(fromCamera, normal, error);
    #else
        float light = SunShadows_getLightPastObjects(fromCamera, normal, error);
    #endif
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
