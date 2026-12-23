#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Halves the depth buffer and converts it to distances, or halves such distances again.

uniform sampler2D m_Texture;

void main() {
    ivec2 size = textureSize(m_Texture, 0);
    ivec2 texel = Occlusion_source(ivec2(gl_FragCoord.xy), size);
    float value = texelFetch(m_Texture, texel, 0).r;
    #ifdef FROM_DEPTH
        value = Occlusion_distance(value, (vec2(texel) + 0.5) / vec2(size));
        #ifdef HALF_PRECISION
            value = min(value, 65000.0);
        #endif
    #endif
    gl_FragColor = vec4(value, 0.0, 0.0, 1.0);
}
