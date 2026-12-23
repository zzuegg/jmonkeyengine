#import "Common/ShaderLib/GLSLCompat.glsllib"

// Draws which layers of decals an object does not receive. See DecalLayers.

varying vec2 texCoord;

#ifdef EXCLUDED_DECAL_LAYERS
    uniform int m_ExcludedDecalLayers;
#endif

#if defined(DISCARD_ALPHA) && (defined(COLOR_MAP) || defined(DIFFUSEMAP) || defined(BASECOLORMAP))
    uniform float m_AlphaDiscardThreshold;
    #if defined(COLOR_MAP)
        uniform sampler2D m_ColorMap;
        #define ALPHA_TEXTURE m_ColorMap
    #elif defined(DIFFUSEMAP)
        uniform sampler2D m_DiffuseMap;
        #define ALPHA_TEXTURE m_DiffuseMap
    #else
        uniform sampler2D m_BaseColorMap;
        #define ALPHA_TEXTURE m_BaseColorMap
    #endif
#endif

void main() {
    #ifdef ALPHA_TEXTURE
        if (texture2D(ALPHA_TEXTURE, texCoord).a <= m_AlphaDiscardThreshold) {
            discard;
        }
    #endif
    #ifdef EXCLUDED_DECAL_LAYERS
        gl_FragColor = vec4(float(m_ExcludedDecalLayers) / 255.0);
    #else
        gl_FragColor = vec4(0.0);
    #endif
}
