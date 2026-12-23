#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

// Turns the samples of each pixel into one value.

#ifdef COLOR
    uniform sampler2DMS m_ColorSamples;
#else
    uniform sampler2DMS m_DepthSamples;
#endif
uniform int m_Samples;

varying vec2 texCoord;

void main() {
    #ifdef COLOR
        ivec2 pixel = ivec2(texCoord * vec2(textureSize(m_ColorSamples)));
        vec4 sum = vec4(0.0);
        float weights = 0.0;
        for (int i = 0; i < m_Samples; i++) {
            vec4 color = texelFetch(m_ColorSamples, pixel, i);
            float weight = 1.0;
            #ifdef TONE_MAPPED
                // Without this, one very bright sample would make the whole pixel white, and
                // edges in front of the sky would have steps again.
                weight /= 1.0 + max(max(color.r, color.g), max(color.b, 0.0));
            #endif
            sum += color * weight;
            weights += weight;
        }
        gl_FragColor = sum / weights;
    #else
        // The closest one. An average would lie between the objects, where nothing is.
        ivec2 pixel = ivec2(texCoord * vec2(textureSize(m_DepthSamples)));
        float depth = texelFetch(m_DepthSamples, pixel, 0).r;
        for (int i = 1; i < m_Samples; i++) {
            float other = texelFetch(m_DepthSamples, pixel, i).r;
            depth = Depth_isNearer(other, depth) ? other : depth;
        }
        gl_FragDepth = depth;
    #endif
}
