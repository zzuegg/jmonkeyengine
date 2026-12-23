#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/DepthOfField/Lens.glsllib"

// Collects the light of all disks that reach over a pixel.

// Directions of the samples, two in each vector. Ring i has 8 * i of them, and their
// lengths follow the shape of the aperture.
uniform vec4 m_Kernel[2 * RINGS * (RINGS + 1)];

// What is in focus or behind it, and the radius of its disk.
layout(location = 0) out vec4 outBack;
// What is in front of the focus, multiplied by how much it covers in alpha.
layout(location = 1) out vec4 outNear;

vec2 getDirection(int index) {
    vec4 pair = m_Kernel[index >> 1];
    return (index & 1) == 0 ? pair.xy : pair.zw;
}

/** Tells whether something closer than the focus is in front of something else there. */
float isInFront(float radius, float other) {
    return clamp((radius / max(other, 0.5) - 1.2) / 0.6, 0.0, 1.0);
}

vec4 gatherBack(ivec2 pixel, ivec2 last, vec4 center) {
    float radius = center.a;
    if (radius < SMALLEST) {
        return center;
    }
    int rings = Lens_rings(radius);
    float spacing = Lens_spacing(radius);
    float softness = max(spacing, 1.0);
    float smallest = max(0.5 * spacing, 0.5);
    vec4 sum = vec4(center.rgb, 1.0) / max(radius * radius, smallest * smallest);
    int index = 0;
    for (int ring = 1; ring <= rings; ring++) {
        float distance = float(ring) * spacing;
        for (int i = 0; i < ring * 8; i++) {
            ivec2 p = pixel + ivec2(floor(getDirection(index++) * distance + 0.5));
            vec4 texel = texelFetch(m_Back, clamp(p, ivec2(0), last), 0);
            // What is farther away can't shine around the surface of this pixel, so its disk
            // counts only up to the size of the disk here.
            float size = min(texel.a, radius);
            float weight = texel.a < 0.0 ? 0.0 : clamp((size - distance) / softness + 0.5, 0.0, 1.0)
                    / max(size * size, smallest * smallest);
            sum += vec4(texel.rgb, 1.0) * weight;
        }
    }
    return vec4(sum.rgb / sum.a, center.a);
}

/** What is behind a blurred close object is not in the picture, so guess it from around. */
vec4 guessHidden(ivec2 pixel, ivec2 last, vec4 near, float radius) {
    if (radius < SMALLEST) {
        return vec4(near.rgb, -1.0);
    }
    int rings = Lens_rings(radius);
    float spacing = Lens_spacing(radius);
    vec4 sum = vec4(0.0);
    int index = 0;
    for (int ring = 1; ring <= rings; ring++) {
        float distance = float(ring) * spacing;
        for (int i = 0; i < ring * 8; i++) {
            ivec2 p = pixel + ivec2(floor(getDirection(index++) * distance + 0.5));
            p = clamp(p, ivec2(0), last);
            vec4 texel = texelFetch(m_Back, p, 0);
            float weight = 1.0;
            if (texel.a < 0.0) {
                texel = texelFetch(m_Near, p, 0);
                weight = isInFront(near.a, texel.a);
            }
            sum += vec4(texel.rgb, 1.0) * weight / (distance * distance);
        }
    }
    return vec4(sum.a > 0.0 ? sum.rgb / sum.a : near.rgb, -1.0);
}

vec4 gatherNear(ivec2 pixel, ivec2 last, vec4 center, float radius) {
    if (radius < SMALLEST) {
        return vec4(0.0);
    }
    int rings = Lens_rings(radius);
    float spacing = Lens_spacing(radius);
    float softness = max(spacing, 1.0);
    float smallest = max(0.5 * spacing, 0.5);
    // The surface of this pixel and similar ones, and what is in front of them.
    vec4 surface = vec4(0.0);
    vec4 front = vec4(0.0);
    int index = 0;
    for (int ring = 0; ring <= rings; ring++) {
        float distance = float(ring) * spacing;
        for (int i = 0; i < max(ring * 8, 1); i++) {
            ivec2 p = pixel;
            if (ring > 0) {
                p += ivec2(floor(getDirection(index++) * distance + 0.5));
            }
            vec4 texel = texelFetch(m_Near, clamp(p, ivec2(0), last), 0);
            float covered = clamp((texel.a - distance) / softness + 0.5, 0.0, 1.0)
                    * smoothstep(SMALLEST, 1.0, texel.a);
            // The larger the disk, the less of its light arrives at each pixel.
            vec4 light = vec4(texel.rgb, 1.0) * covered / max(texel.a * texel.a, smallest * smallest);
            float inFront = isInFront(texel.a, center.a);
            front += light * inFront;
            surface += light * (1.0 - inFront);
        }
    }
    // Each sample stands for the same part of the disk.
    float samples = 1.0 + 4.0 * float(rings * (rings + 1));
    float scale = radius * radius / samples;
    front *= scale;
    front /= max(front.a, 1.0);
    surface *= scale;
    surface /= max(surface.a, 1.0);
    return front + surface * (1.0 - front.a);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(m_Back, 0) - 1;
    vec4 back = texelFetch(m_Back, pixel, 0);
    vec4 near = texelFetch(m_Near, pixel, 0);
    float nearRadius = Lens_nearRadius(pixel, near.a);
    outBack = back.a >= 0.0 ? gatherBack(pixel, last, back) : guessHidden(pixel, last, near, nearRadius);
    outNear = gatherNear(pixel, last, near, nearRadius);
}
