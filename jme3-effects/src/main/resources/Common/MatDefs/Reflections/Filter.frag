/*
 * Smooths the noise that is left in reflections, over an area that rough surfaces blur anyway.
 * Runs several times with growing steps.
 */

#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

varying vec2 texCoord;

uniform sampler2D m_Signal;
uniform sampler2D m_Length;
uniform sampler2D m_Surface;
uniform int m_Step;
/** The size of a pixel at the distance 1. */
uniform float m_PixelSize;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(m_Surface, 0);
    vec4 center = texelFetch(m_Signal, pixel, 0);
    vec4 surface = texelFetch(m_Surface, pixel, 0);
    gl_FragColor = center;
    float alpha = surface.w * surface.w;
    if (surface.x <= 0.0 || alpha < 0.002) {
        return;
    }
    vec3 normal = GBuffer_unpackNormal(surface.yz);
    // How far apart two pixels can be and still show mostly the same. What is close to the
    // surface stays sharp.
    float blur = 0.7 * alpha * center.a * surface.x / (center.a + surface.x) / (m_PixelSize * surface.x);
    blur = min(blur, 24.0);

    vec3 mean = vec3(0.0);
    vec3 squares = vec3(0.0);
    for (int i = 0; i < 9; i++) {
        ivec2 q = clamp(pixel + ivec2(i % 3 - 1, i / 3 - 1), ivec2(0), size - 1);
        vec3 color = texelFetch(m_Signal, q, 0).rgb;
        mean += color / 9.0;
        squares += color * color / 9.0;
    }
    float samples = max(texelFetch(m_Length, pixel, 0).r, 1.0);
    // In the first frames, the pixels nearby can't tell yet how much noise there is.
    vec3 deviation = sqrt(max(squares - mean * mean, 0.0)) + 0.3 / samples;
    vec3 scale = 1.0 / (deviation * 3.0 + 0.01);

    vec4 sum = center * 0.25;
    float total = 0.25;
    for (int i = 0; i < 9; i++) {
        ivec2 offset = ivec2(i % 3 - 1, i / 3 - 1);
        ivec2 q = pixel + offset * m_Step;
        if (i == 4 || any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, size))) {
            continue;
        }
        vec4 other = texelFetch(m_Surface, q, 0);
        if (other.x <= 0.0) {
            continue;
        }
        vec4 value = texelFetch(m_Signal, q, 0);
        float way = length(vec2(offset)) * float(m_Step);
        float weight = offset.x == 0 || offset.y == 0 ? 0.125 : 0.0625;
        weight *= exp(-0.5 * way * way / (blur * blur + 1e-4));
        weight *= exp(-abs(other.x - surface.x) / (4.0 * way * m_PixelSize * surface.x + 0.002 * surface.x));
        weight *= pow(clamp(dot(GBuffer_unpackNormal(other.yz), normal), 0.0, 1.0), min(8.0 / alpha, 512.0));
        weight *= exp(-abs(other.w - surface.w) * 20.0);
        vec3 difference = abs(value.rgb - center.rgb) * scale;
        weight *= exp(-max(max(difference.r, difference.g), difference.b));
        sum += value * weight;
        total += weight;
    }
    gl_FragColor = sum / total;
}
