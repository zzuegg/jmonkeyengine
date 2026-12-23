#import "Common/ShaderLib/GLSLCompat.glsllib"

// Multiplies the transformed image with the transformed glow shape, which equals a
// convolution of the originals. Red and green share a complex number and are separated
// first, using that the transform of real numbers is symmetric.

uniform sampler2D m_Texture;
uniform sampler2D m_Kernel;

vec2 multiply(vec2 a, vec2 b) {
    return vec2(a.x * b.x - a.y * b.y, a.x * b.y + a.y * b.x);
}

void separate(vec2 value, vec2 opposite, out vec2 red, out vec2 green) {
    opposite.y = -opposite.y;
    red = (value + opposite) * 0.5;
    vec2 difference = (value - opposite) * 0.5;
    green = vec2(difference.y, -difference.x);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(m_Texture, 0);
    ivec2 mirrored = (size - pixel) % size;

    vec4 image = texelFetch(m_Texture, pixel, 0);
    vec4 kernel = texelFetch(m_Kernel, pixel, 0);
    // The first value is the sum of the shape. Dividing by it keeps the amount of light.
    vec3 total = texelFetch(m_Kernel, ivec2(0), 0).xyz;

    vec2 imageRed;
    vec2 imageGreen;
    vec2 kernelRed;
    vec2 kernelGreen;
    separate(image.xy, texelFetch(m_Texture, mirrored, 0).xy, imageRed, imageGreen);
    separate(kernel.xy, texelFetch(m_Kernel, mirrored, 0).xy, kernelRed, kernelGreen);

    vec2 red = multiply(imageRed, kernelRed) / total.r;
    vec2 green = multiply(imageGreen, kernelGreen) / total.g;
    vec2 blue = multiply(image.zw, kernel.zw) / total.b;
    gl_FragColor = vec4(red.x - green.y, red.y + green.x, blue);
}
