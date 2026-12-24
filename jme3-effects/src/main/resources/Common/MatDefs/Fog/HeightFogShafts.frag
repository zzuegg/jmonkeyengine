#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/MatDefs/Fog/HeightFog.glsllib"
#ifdef SUN_SHADOWS
    #import "Common/ShaderLib/SunShadows.glsllib"
#endif

/*
 * Finds out how much of the fog in front of each pixel the sun reaches, weighted by how much of
 * its light gets to the camera.
 *
 * With shadow maps, it looks at some points on the way to the pixel.
 *
 * Without them, it looks for objects between the points on that way and the sun. In the picture,
 * all of these ways lie on one line towards the sun. An object on this line shadows a piece of the
 * way to the pixel. Each piece sets some of 32 bits, so that pieces that overlap only count once.
 */

uniform sampler2D m_Depth;
uniform mat4 g_ProjectionMatrix;
uniform vec2 m_Range;
uniform int m_Samples;
varying vec2 texCoord;
#ifndef SUN_SHADOWS
    // The direction to the sun in view space
    uniform vec3 m_SunInView;
    uniform float m_Thickness;
#endif

/** Returns one of 16 values that are different in each square of 4x4 pixels. */
float getNoise(ivec2 pixel) {
    ivec2 p = pixel & 3;
    ivec2 q = p ^ p.yx;
    int value = ((q.x & 1) << 3) | ((p.y & 1) << 2) | (q.x & 2) | ((p.y & 2) >> 1);
    return (float(value) + 0.5) / 16.0;
}

vec3 getPosition(vec2 place) {
    float depth = texture2D(m_Depth, place).r;
    if (!Depth_isBackground(depth)) {
        return Depth_toViewPosition(depth, place, g_ProjectionMatrix);
    }
    // Nothing is there that could stop the light.
    vec3 position = Depth_toViewPosition(0.5, place, g_ProjectionMatrix);
    #ifdef ORTHOGRAPHIC
        position.z = -1e9;
    #else
        position *= 1e9 / -position.z;
    #endif
    return position;
}

#ifdef SUN_SHADOWS
float getLit(FogRay ray, float noise) {
    // Steps with about the same share of the light, as if the fog was the same everywhere
    float density = HeightFog_getDepth(ray, ray.reach) / max(ray.reach, 1e-6);
    float loss = HeightFog_getLoss(density * ray.reach);
    vec2 sum = vec2(0.0);
    for (int i = 0; i < m_Samples; i++) {
        float part = (float(i) + noise) / float(m_Samples);
        float way = density * ray.reach < 1e-2 ? part * ray.reach : -log(1.0 - part * loss) / density;
        // Corrects the share, because the fog is not the same everywhere.
        float weight = HeightFog_getDensity(ray, way) * exp(density * way - HeightFog_getDepth(ray, way));
        sum += vec2(SunShadows_getLightInAir(ray.start + ray.direction * way), 1.0) * weight;
    }
    return sum.y > 0.0 ? sum.x / sum.y : 1.0;
}
#else
/** Returns the part of the light that comes from before a distance along the view direction. */
float getShare(FogRay ray, float distance, float loss) {
    #ifdef ORTHOGRAPHIC
        distance -= m_Range.x;
    #endif
    float way = clamp(distance * ray.scale, 0.0, ray.reach);
    return HeightFog_getLoss(HeightFog_getDepth(ray, way)) / loss;
}

int countBits(uint bits) {
    bits = bits - ((bits >> 1) & 0x55555555u);
    bits = (bits & 0x33333333u) + ((bits >> 2) & 0x33333333u);
    bits = (bits + (bits >> 4)) & 0x0F0F0F0Fu;
    return int((bits * 0x01010101u) >> 24);
}

float getLit(FogRay ray, vec3 position, float noise) {
    float loss = HeightFog_getLoss(HeightFog_getDepth(ray, ray.reach));
    if (loss <= 0.0) {
        return 1.0;
    }
    // Where the ways to the sun go in the picture. After the step s, the way from a point at the
    // distance d is at the distance d / (1 - s * tilt).
    #ifdef ORTHOGRAPHIC
        vec2 start = position.xy;
        vec2 change = m_SunInView.xy;
        float tilt = 0.0;
        // How much further away the way is after the step
        float shift = -m_SunInView.z;
    #else
        vec2 start = position.xy / -position.z;
        float tilt = -m_SunInView.z;
        vec2 change = m_SunInView.xy - start * tilt;
        float shift = 0.0;
    #endif
    // From view space positions at a distance of 1 to texture coordinates
    #ifdef ORTHOGRAPHIC
        vec2 toPlace = 0.5 * vec2(g_ProjectionMatrix[0][0], g_ProjectionMatrix[1][1]);
        vec2 place = start * toPlace + 0.5 + 0.5 * g_ProjectionMatrix[3].xy;
    #else
        vec2 toPlace = 0.5 * vec2(g_ProjectionMatrix[0][0], g_ProjectionMatrix[1][1]);
        vec2 place = start * toPlace + 0.5 - 0.5 * g_ProjectionMatrix[2].xy;
    #endif
    vec2 way = change * toPlace;
    // It ends at the border of the picture, or at the sun.
    way = mix(way, vec2(1e-6), lessThan(abs(way), vec2(1e-6)));
    vec2 ends = (step(0.0, way) - place) / way;
    float end = min(ends.x, ends.y);
    if (tilt > 0.0) {
        end = min(end, 1.0 / tilt);
    }
    uint shadow = 0u;
    float before = 0.0;
    for (int i = 0; i < m_Samples; i++) {
        // Finer at the start, where shadows from things close to the pixel begin.
        float a = float(i) / float(m_Samples);
        float b = float(i + 1) / float(m_Samples);
        float next = end * b * b;
        float s = end * (a + noise * (b - a)) * (a + noise * (b - a));
        float distance = -getPosition(place + way * s).z;
        if (distance < 1e8) {
            // The object is as wide as the step.
            float first = distance * (1.0 - next * max(tilt, 0.0) + before * min(tilt, 0.0) * -1.0);
            float last = (distance + m_Thickness) * (1.0 - before * max(tilt, 0.0) - next * min(tilt, 0.0));
            first -= max(next * shift, before * shift);
            last -= min(next * shift, before * shift);
            float from = getShare(ray, first, loss) * 32.0;
            float to = getShare(ray, last, loss) * 32.0;
            // Rounded differently in each pixel, so that the average is right.
            int firstBit = int(floor(from + noise));
            int count = int(floor(to + noise)) - firstBit;
            if (count > 0) {
                uint bits = count >= 32 ? 0xFFFFFFFFu : (1u << uint(count)) - 1u;
                shadow |= firstBit < 32 ? bits << uint(firstBit) : 0u;
            }
        }
        before = next;
    }
    return 1.0 - float(countBits(shadow)) / 32.0;
}
#endif

void main() {
    // One pixel of the scene, because the average of two objects is not on any of them.
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(m_Depth, 0);
    vec2 place = (floor(texCoord * vec2(size)) + 0.5) / vec2(size);
    vec3 position = getPosition(place);
    FogRay ray = HeightFog_getRay(position, m_Range);
    float noise = getNoise(pixel);
    #ifdef SUN_SHADOWS
        float lit = getLit(ray, noise);
    #else
        float lit = getLit(ray, position, noise);
    #endif
    gl_FragColor = vec4(lit, max(min(-position.z, m_Range.y) - m_Range.x, 1e-3), 0.0, 1.0);
}
