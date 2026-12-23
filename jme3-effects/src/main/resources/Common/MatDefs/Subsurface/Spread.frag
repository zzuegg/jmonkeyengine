#ifndef SECOND_PASS
    #define CUSTOM_FRAGMENT_OUTPUTS
#endif
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/Subsurface.glsllib"

/*
 * Spreads light along x, then along y.
 *
 * The profile of Christensen and Burley cannot be split into two such passes, but a sum of
 * Gaussians can. Three of them, each in a texture of its own between the passes, match it
 * closely and leave neither noise nor streaks. Smaller copies of the textures fill the gaps
 * between places that are more than a pixel apart. The distance between two places is measured in the
 * world and not on the screen, so light does not get across gaps, and the result looks the same
 * from all sides and distances.
 */

uniform sampler2D m_Depth;
uniform sampler2D m_GBufferMaterial;
uniform vec4 m_DepthToDistance;
uniform vec4 m_PixelSize;
uniform int m_Samples;

#ifdef SECOND_PASS
    uniform sampler2D m_Light1;
    uniform sampler2D m_Light2;
    uniform sampler2D m_Light3;
    uniform sampler2D m_SceneColor;
    uniform sampler2D m_GBufferColor;
    const ivec2 AXIS = ivec2(0, 1);
#else
    uniform sampler2D m_Light;
    layout(location = 0) out vec4 outLight1;
    layout(location = 1) out vec4 outLight2;
    layout(location = 2) out vec4 outLight3;
    const ivec2 AXIS = ivec2(1, 0);
#endif

// Fitted to 1 - exp(-r) / 4 - exp(-r / 3) * 3 / 4, the part of the light within a radius.
const vec3 WEIGHTS = vec3(0.2136, 0.4253, 0.3611);
const vec3 VARIANCES = vec3(0.0557, 1.3374, 14.7959);
/** How far samples reach at least, with 96 percent of the light of the widest Gaussian. */
const float REACH = 2.6 * 3.8465;

struct Lights {
    vec4 a;
    vec4 b;
    vec4 c;
};

float getDistance(ivec2 pixel) {
    float depth = texelFetch(m_Depth, pixel, 0).r;
    return (m_DepthToDistance.x * depth + m_DepthToDistance.y)
            / (m_DepthToDistance.z * depth + m_DepthToDistance.w);
}

/** Reads the average light of a square around a position. */
Lights readLights(vec2 position, vec2 size, float width) {
    vec2 coord = position / size;
    // A little more than the gap, because the average is not smooth.
    float level = log2(max(1.5 * width - 0.5, 1.0));
    Lights lights;
    #ifdef SECOND_PASS
        lights.a = textureLod(m_Light1, coord, level);
        lights.b = textureLod(m_Light2, coord, level);
        lights.c = textureLod(m_Light3, coord, level);
    #else
        lights.a = textureLod(m_Light, coord, level);
        lights.b = lights.a;
        lights.c = lights.a;
    #endif
    return lights;
}

/** Reads a single pixel. A filter could mix in a trace of what is next to it. */
Lights readLights(ivec2 pixel) {
    Lights lights;
    #ifdef SECOND_PASS
        lights.a = texelFetch(m_Light1, pixel, 0);
        lights.b = texelFetch(m_Light2, pixel, 0);
        lights.c = texelFetch(m_Light3, pixel, 0);
    #else
        lights.a = texelFetch(m_Light, pixel, 0);
        lights.b = lights.a;
        lights.c = lights.a;
    #endif
    return lights;
}

/** Returns false if there is nothing to spread. */
bool spread(ivec2 pixel, out Lights result) {
    vec2 size = vec2(textureSize(m_Depth, 0));
    vec2 center = vec2(pixel) + 0.5;
    result = readLights(pixel);
    if (result.a.a == 0.0) {
        return false;
    }
    vec4 material = texelFetch(m_GBufferMaterial, pixel, 0);
    int profile = int(GBuffer_getShadingModel(material) - GBUFFER_MODEL_SUBSURFACE + 0.5);
    vec3 range = m_SubsurfaceData[profile].rgb * material.z;
    float distance = getDistance(pixel);
    vec2 axis = vec2(AXIS);
    float pixelSize = dot(m_PixelSize.xy, axis) * distance + dot(m_PixelSize.zw, axis);
    float reach = max(max(range.r, range.g), range.b) * REACH / pixelSize;
    if (reach < 0.5) {
        return true;
    }
    vec3 factor = -0.5 / max(range * range, vec3(1e-14));
    vec3 factorA = factor / VARIANCES.x;
    vec3 factorB = factor / VARIANCES.y;
    vec3 factorC = factor / VARIANCES.z;
    // One pixel apart, or further apart towards the end if that does not get far enough.
    float samples = float(m_Samples);
    float growth = max(reach / samples - 1.0, 0.0) / samples;

    vec3 weightA = vec3(1.0);
    vec3 weightB = vec3(1.0);
    vec3 weightC = vec3(1.0);
    for (int i = 1; i <= m_Samples; i++) {
        float step = float(i);
        float offset = step + growth * step * step;
        if (offset > reach * 1.35) {
            // Nothing visible is left, because the widest Gaussian is down to 0.002.
            break;
        }
        // How much of the line this place stands for
        float width = 1.0 + 2.0 * growth * step;
        for (int side = -1; side <= 1; side += 2) {
            vec2 position = center + axis * (offset * float(side));
            if (any(lessThan(position, vec2(0.0))) || any(greaterThanEqual(position, size))) {
                continue;
            }
            Lights lights = readLights(position, size, width);
            if (lights.a.a == 0.0) {
                continue;
            }
            vec2 away = vec2(offset * pixelSize, getDistance(ivec2(position)) - distance);
            float squared = dot(away, away);
            vec3 a = exp(squared * factorA) * width;
            vec3 b = exp(squared * factorB) * width;
            vec3 c = exp(squared * factorC) * width;
            result.a.rgb += lights.a.rgb * a;
            result.b.rgb += lights.b.rgb * b;
            result.c.rgb += lights.c.rgb * c;
            weightA += a * lights.a.a;
            weightB += b * lights.b.a;
            weightC += c * lights.c.a;
        }
    }
    result.a.rgb /= weightA;
    result.b.rgb /= weightB;
    result.c.rgb /= weightC;
    return true;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    Lights lights;
    // Without samples, no visible object scatters light, and the textures have old contents.
    bool found = m_Samples > 0 && spread(pixel, lights);
    #ifdef SECOND_PASS
        vec4 color = texelFetch(m_SceneColor, pixel, 0);
        if (found) {
            vec3 light = lights.a.rgb * WEIGHTS.x + lights.b.rgb * WEIGHTS.y + lights.c.rgb * WEIGHTS.z;
            vec3 surface = texelFetch(m_GBufferColor, pixel, 0).rgb;
            color.rgb += light * surface * surface;
        }
        gl_FragColor = color;
    #else
        outLight1 = found ? vec4(lights.a.rgb, 1.0) : vec4(0.0);
        outLight2 = found ? vec4(lights.b.rgb, 1.0) : vec4(0.0);
        outLight3 = found ? vec4(lights.c.rgb, 1.0) : vec4(0.0);
    #endif
}
