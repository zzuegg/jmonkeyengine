#import "Common/ShaderLib/GLSLCompat.glsllib"

// One step of a Stockham fast Fourier transform. Each pixel holds two complex numbers,
// which are transformed independently.

uniform sampler2D m_Texture;
uniform int m_Size;
uniform int m_Stride;

vec4 fetch(ivec2 pixel, int index) {
    #ifdef HORIZONTAL
        return texelFetch(m_Texture, ivec2(index, pixel.y), 0);
    #else
        return texelFetch(m_Texture, ivec2(pixel.x, index), 0);
    #endif
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    #ifdef HORIZONTAL
        int index = pixel.x;
    #else
        int index = pixel.y;
    #endif
    int block = m_Stride * RADIX;
    int first = index / block * m_Stride + index % m_Stride;
    float angle = -6.28318530717959 * float(index % block) / float(block);
    #ifdef INVERSE
        angle = -angle;
    #endif

    vec4 sum = fetch(pixel, first);
    for (int i = 1; i < RADIX; i++) {
        vec4 value = fetch(pixel, first + i * (m_Size / RADIX));
        float a = angle * float(i);
        sum += value * cos(a) + value.yxwz * vec4(-1.0, 1.0, -1.0, 1.0) * sin(a);
    }
    #ifdef INVERSE
        sum /= float(RADIX);
    #endif
    gl_FragColor = sum;
}
