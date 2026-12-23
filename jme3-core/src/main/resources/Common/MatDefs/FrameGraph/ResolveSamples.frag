#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

#extension GL_ARB_shader_texture_image_samples : enable
#if defined(GL_ARB_shader_texture_image_samples) && !defined(VULKAN)
    // Drivers can make more samples than they were asked for.
    #define COUNT(map) textureSamples(map)
#else
    #define COUNT(map) m_Samples
#endif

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
        int count = COUNT(m_ColorSamples);
        for (int i = 0; i < count; i++) {
            vec4 color = texelFetch(m_ColorSamples, pixel, i);
            if (any(isnan(color))) {
                continue;
            }
            // The highest values of half floats are infinite.
            color = clamp(color, -60000.0, 60000.0);
            float weight = 1.0;
            #ifdef TONE_MAPPED
                // Without this, one very bright sample would make the whole pixel white, and
                // edges in front of the sky would have steps again.
                weight /= 1.0 + max(max(color.r, color.g), max(color.b, 0.0));
            #endif
            sum += color * weight;
            weights += weight;
        }
        gl_FragColor = weights > 0.0 ? sum / weights : vec4(0.0);
    #else
        // The closest one. An average would lie between the objects, where nothing is.
        ivec2 pixel = ivec2(texCoord * vec2(textureSize(m_DepthSamples)));
        float depth = texelFetch(m_DepthSamples, pixel, 0).r;
        int count = COUNT(m_DepthSamples);
        for (int i = 1; i < count; i++) {
            float other = texelFetch(m_DepthSamples, pixel, i).r;
            depth = Depth_isNearer(other, depth) ? other : depth;
        }
        gl_FragDepth = depth;
    #endif
}
