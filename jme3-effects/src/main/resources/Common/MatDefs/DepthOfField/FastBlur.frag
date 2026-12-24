#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"

// Blurs in one direction. Two such passes turn each point into a soft round spot, as wide as
// the disk of a lens. The ideas for close objects are from Bukowski, Hennessy, Osman, McGuire,
// "The Skylanders SWAP Force Depth-of-Field Shader".

uniform sampler2D m_Back;
uniform sampler2D m_Near;
uniform sampler2D m_Tiles;
#ifdef VERTICAL
    // How large the disks are whose light is here: of close objects, and of the rest
    uniform sampler2D m_Sizes;
#endif
uniform float m_TileSize;
// The largest radius in pixels
uniform float m_MaxRadius;

in vec2 texCoord;

layout(location = 0) out vec4 outBack;
layout(location = 1) out vec4 outNear;
#ifndef VERTICAL
    layout(location = 2) out vec4 outSizes;
#endif

const float SMALLEST = 0.25;
// The spot is wider than the disk, but most of its light is in the middle.
const float WIDTH = 1.25;

/** A bell curve that spreads light as far as a disk does. */
float getSpot(float distance, float radius) {
    float x = distance / radius;
    return exp(-2.0 * x * x);
}

void main() {
    ivec2 size = textureSize(m_Back, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 back = texelFetch(m_Back, pixel, 0);
    vec4 near = texelFetch(m_Near, pixel, 0);
    vec2 tile = gl_FragCoord.xy / (m_TileSize * vec2(textureSize(m_Tiles, 0)));
    float nearRadius = textureLod(m_Tiles, tile, 0.0).r * m_MaxRadius;
    float backRadius = back.a * m_MaxRadius;
    #ifdef VERTICAL
        vec2 direction = vec2(0.0, 1.0);
    #else
        vec2 direction = vec2(1.0, 0.0);
    #endif

    // What is behind a blurred close object is not in the picture, so guess it from around.
    bool hidden = backRadius < SMALLEST && nearRadius >= SMALLEST;
    float radius = hidden ? nearRadius : backRadius;
    outBack = back;
    #ifndef VERTICAL
        outSizes = vec4(0.0, back.a, 0.0, 1.0);
    #endif
    if (radius >= SMALLEST) {
        float count = min(ceil(radius * WIDTH), float(SAMPLES));
        float spacing = max(radius * WIDTH / count, 1.0);
        vec4 sum = vec4(0.0);
        float weights = 0.0;
        vec2 sizes = vec2(0.0);
        for (float i = -count; i <= count; i += 1.0) {
            vec2 uv = (gl_FragCoord.xy + direction * i * spacing) / vec2(size);
            vec4 texel = textureLod(m_Back, uv, 0.0);
            float texelSize = texel.a;
            #ifdef VERTICAL
                texelSize = textureLod(m_Sizes, uv, 0.0).g;
            #endif
            // What is farther away can't shine around the surface of this pixel, so its spot
            // counts only up to the size of the spot here.
            float own = max(hidden ? radius : min(texelSize * m_MaxRadius, radius), 0.5);
            float weight = getSpot(i * spacing, own) / own;
            sum += texel * weight;
            weights += texel.a * weight;
            #ifndef VERTICAL
                // Of what is bright, because that is what can be seen.
                float brightness = dot(texel.rgb, vec3(0.2126, 0.7152, 0.0722)) * weight + 1e-6;
                sizes += vec2(texelSize, 1.0) * brightness;
            #endif
        }
        #ifndef VERTICAL
            outSizes.g = sizes.x / sizes.y;
        #endif
        if (hidden) {
            // Without much around to guess from, it fades to the close object itself.
            vec4 instead = vec4(near.rgb, near.a) * 0.05;
            #ifdef VERTICAL
                instead = vec4(0.0);
            #endif
            sum += instead;
            weights += instead.a;
        }
        if (weights > 0.0) {
            // Keeps the size of the disk of this pixel.
            float alpha = hidden ? radius / m_MaxRadius : back.a;
            outBack = vec4(sum.rgb / weights * alpha, alpha);
        }
    }

    outNear = vec4(0.0);
    if (nearRadius >= SMALLEST) {
        float count = min(ceil(nearRadius * WIDTH), float(SAMPLES));
        float spacing = max(nearRadius * WIDTH / count, 1.0);
        float nearSizes = 0.0;
        for (float i = -count; i <= count; i += 1.0) {
            vec2 uv = (gl_FragCoord.xy + direction * i * spacing) / vec2(size);
            vec4 texel = textureLod(m_Near, uv, 0.0);
            #ifdef VERTICAL
                float own = textureLod(m_Sizes, uv, 0.0).r / max(texel.a, 1e-4) * m_MaxRadius;
            #else
                // From now on, alpha is how much is covered.
                float own = texel.a * m_MaxRadius;
                texel = vec4(texel.rgb / max(texel.a, 1e-4), 1.0) * smoothstep(SMALLEST, 1.0, own);
            #endif
            // Each point spreads its light over its own spot, which has the area below the bell
            // curve. So something almost in focus stays where it is.
            own = max(own, 0.8);
            float weight = getSpot(i * spacing, own) * spacing / (own * 1.2533);
            outNear += texel * weight;
            nearSizes += texel.a * own * weight;
        }
        #ifndef VERTICAL
            outSizes.r = nearSizes / m_MaxRadius;
        #endif
        #ifdef VERTICAL
            // The bell curve never ends, but a disk does. So make the inside of objects opaque.
            float opaque = clamp(outNear.a + 0.15 * max(outNear.a - 0.5, 0.0), 0.0, 1.0);
            outNear *= opaque / max(outNear.a, 1e-4);
        #endif
    }
}
