#import "Common/ShaderLib/GLSLCompat.glsllib"

// Draws which layers of decals an object does not receive. See DecalLayers.
// It must leave out the same pixels as the shader that draws the object.

varying vec2 texCoord;
varying float opacity;

#ifdef EXCLUDED_DECAL_LAYERS
    uniform int m_ExcludedDecalLayers;
#endif

#ifdef DISCARD_ALPHA
    uniform float m_AlphaDiscardThreshold;
    #if defined(COLOR_MAP)
        uniform sampler2D m_ColorMap;
        #define ALPHA_TEXTURE m_ColorMap
    #elif defined(DIFFUSEMAP)
        uniform sampler2D m_DiffuseMap;
        #define ALPHA_TEXTURE m_DiffuseMap
    #elif defined(BASECOLORMAP)
        uniform sampler2D m_BaseColorMap;
        #define ALPHA_TEXTURE m_BaseColorMap
    #endif
    #ifdef ALPHAMAP
        uniform sampler2D m_AlphaMap;
    #endif
#endif

void main() {
    #ifdef DISCARD_ALPHA
        float alpha = opacity;
        #ifdef ALPHA_TEXTURE
            alpha *= texture2D(ALPHA_TEXTURE, texCoord).a;
        #endif
        #ifdef ALPHAMAP
            alpha *= texture2D(m_AlphaMap, texCoord).r;
        #endif
        if (alpha < m_AlphaDiscardThreshold) {
            discard;
        }
    #endif
    #ifdef EXCLUDED_DECAL_LAYERS
        gl_FragColor = vec4(float(m_ExcludedDecalLayers) / 255.0);
    #else
        gl_FragColor = vec4(0.0);
    #endif
}
