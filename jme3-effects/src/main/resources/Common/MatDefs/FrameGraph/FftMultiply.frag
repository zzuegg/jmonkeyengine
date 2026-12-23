#import "Common/ShaderLib/GLSLCompat.glsllib"

// Multiplies the transformed image with the transformed glow shape, which equals a
// convolution of the originals. Two channels share a complex number and are separated
// first, using that the transform of real numbers is symmetric.

uniform sampler2D m_Texture;
uniform sampler2D m_Kernel;

vec2 multiply(vec2 a, vec2 b) {
    return vec2(a.x * b.x - a.y * b.y, a.x * b.y + a.y * b.x);
}

void separate(vec2 value, vec2 opposite, out vec2 first, out vec2 second) {
    opposite.y = -opposite.y;
    first = (value + opposite) * 0.5;
    vec2 difference = (value - opposite) * 0.5;
    second = vec2(difference.y, -difference.x);
}

vec2 convolve(vec2 image, vec2 imageOpposite, vec2 kernel, vec2 kernelOpposite, vec2 total) {
    vec2 image1;
    vec2 image2;
    vec2 kernel1;
    vec2 kernel2;
    separate(image, imageOpposite, image1, image2);
    separate(kernel, kernelOpposite, kernel1, kernel2);
    vec2 result1 = multiply(image1, kernel1) / total.x;
    vec2 result2 = multiply(image2, kernel2) / total.y;
    return vec2(result1.x - result2.y, result1.y + result2.x);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(m_Texture, 0);
    ivec2 mirrored = (size - pixel) % size;

    vec4 image = texelFetch(m_Texture, pixel, 0);
    vec4 imageOpposite = texelFetch(m_Texture, mirrored, 0);
    vec4 kernel = texelFetch(m_Kernel, pixel, 0);
    vec4 kernelOpposite = texelFetch(m_Kernel, mirrored, 0);
    // The first value is the sum of the shape. Dividing by it keeps the amount of light.
    vec4 total = texelFetch(m_Kernel, ivec2(0), 0);

    gl_FragColor = vec4(
        convolve(image.xy, imageOpposite.xy, kernel.xy, kernelOpposite.xy, total.xy),
        convolve(image.zw, imageOpposite.zw, kernel.zw, kernelOpposite.zw, total.zw));
}
