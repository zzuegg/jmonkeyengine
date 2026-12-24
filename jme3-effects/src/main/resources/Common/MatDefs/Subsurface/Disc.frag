#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Subsurface/Disc.glsllib"

/*
 * Reads places in a disc around each pixel.
 *
 * The places are more frequent where the profile of Christensen and Burley has more light. So each
 * stands for the same part of the light of the color that gets the farthest, and is weighted for
 * the others. See Golubev, "Efficient Screen-Space Subsurface Scattering Using Burley's Normalized
 * Diffusion in Real-Time". The 16 pixels in each square of 4x4 take different places, and
 * DiscMix.frag takes the average of them. Smaller copies of the light fill the gaps that are left. So
 * there is no noise.
 *
 * The result is the light from outside of the pixel, with the distance to the camera in alpha.
 */

uniform int m_Samples;

/** Returns the radius that a part of the light gets beyond, for a range of 1. */
float getRadius(float outside) {
    float g = 1.0 + 4.0 * outside * (2.0 * outside + sqrt(1.0 + 4.0 * outside * outside));
    float root = pow(g, 1.0 / 3.0);
    return 3.0 * log((1.0 + 1.0 / root + root) / (4.0 * outside));
}

/** Returns the light for each unit of area, times 8 * PI. */
vec3 getProfile(float radius, vec3 range) {
    vec3 e = exp(-radius / (3.0 * range));
    return (e * e * e + e) / (range * radius);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 center = texelFetch(m_Light, pixel, 0);
    if (center.a == 0.0) {
        gl_FragColor = vec4(0.0);
        return;
    }
    float distance = getDistance(pixel);
    vec2 pixelSize = getPixelSize(distance);
    float inner = getInnerRadius(pixelSize);
    vec3 range = max(getRange(pixel), vec3(0.01 * inner));
    float widest = max(max(range.r, range.g), range.b);
    float outside = 1.0 - getInside(inner, vec3(widest)).x;
    gl_FragColor = vec4(center.rgb, distance);
    if (outside < 0.02) {
        return;
    }
    // In an order that spreads the 16 variants
    int square = (pixel.x & 3) + 4 * (pixel.y & 3);
    float turn = 2.0 * PI * float(square) / 16.0;
    float shift = (0.5 + float((square * 7) & 15)) / 16.0;

    vec3 sum = vec3(0.0);
    vec3 weight = vec3(0.0);
    float part = outside / float(m_Samples);
    vec2 size = vec2(textureSize(m_Depth, 0));
    vec2 middle = vec2(pixel) + 0.5;
    for (int i = 0; i < m_Samples; i++) {
        float radius = getRadius(outside - (float(i) + shift) * part) * widest;
        float angle = float(i) * 2.39996323 + turn;
        vec2 position = middle + radius * vec2(cos(angle), sin(angle)) / pixelSize;
        if (any(lessThan(position, vec2(0.0))) || any(greaterThanEqual(position, size))) {
            continue;
        }
        // The area that this place stands for. The other pixels in the square read what is between.
        float area = part * 8.0 * PI / getProfile(radius, vec3(widest)).x;
        float width = min(0.5 * sqrt(area), 0.5 * radius) / sqrt(pixelSize.x * pixelSize.y);
        vec4 light = textureLod(m_Light, position / size, log2(max(width, 1.0)));
        if (light.a == 0.0) {
            continue;
        }
        // Light does not get across gaps, so the depth counts too.
        float away = length(vec2(radius, getDistance(ivec2(position)) - distance));
        vec3 amount = getProfile(away, range) * area;
        sum += light.rgb * amount;
        weight += light.a * amount;
    }
    // Colors that get less far than a pixel have no weight.
    gl_FragColor.rgb = mix(center.rgb, sum / max(weight, vec3(1e-20)), greaterThan(weight, vec3(1e-20)));
}
