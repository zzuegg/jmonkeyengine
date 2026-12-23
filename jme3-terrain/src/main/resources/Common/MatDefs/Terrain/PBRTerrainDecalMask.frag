#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Terrain/TerrainWeights.glsllib"

// Draws which layers of decals terrain does not receive. See DecalLayers.
// It must leave out the same pixels as Modular/PBRTerrainSurface.glsllib.

#if defined(USE_FIRST_LAYER_AS_TRANSPARENCY) && defined(ALBEDOMAP_0)
    #define HAS_HOLES
#endif

varying vec2 texCoord;

#if defined(HAS_HOLES) && defined(ALPHAMAP)
    uniform sampler2D m_AlphaMap;
#endif
#ifdef EXCLUDED_DECAL_LAYERS
    uniform int m_ExcludedDecalLayers;
#endif

void main() {
    #ifdef HAS_HOLES
        float transparency = 1.0;
        #ifdef ALPHAMAP
            transparency = TerrainWeights_read(m_AlphaMap, texCoord).r;
        #endif
        if (transparency > 0.01) {
            discard;
        }
    #endif
    #ifdef EXCLUDED_DECAL_LAYERS
        gl_FragColor = vec4(float(m_ExcludedDecalLayers) / 255.0);
    #else
        gl_FragColor = vec4(0.0);
    #endif
}
