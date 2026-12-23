#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Vegetation/VegetationCoverage.glsllib"

#ifdef VEGETATION_HAS_ALPHA
    uniform sampler2D m_BaseColorMap;
    varying vec2 texCoord;
#endif

#ifdef EXCLUDED_DECAL_LAYERS
    uniform int m_ExcludedDecalLayers;
#endif

void main() {
    Vegetation_applyFade();
    #ifdef IMPOSTOR
        ImpostorSample impostor = Impostor_read();
        vec3 position = Impostor_getPosition(impostor);
        #ifdef SHADOW_CASTER
            // The images are too coarse to cast shadows on themselves without a margin.
            position += normalize(impostorRay) * (0.14 * impostorRadius);
        #endif
        gl_FragDepth = Impostor_getDepth(position);
        #ifdef DECAL_MASK
            // The offset of the render state has no effect here. Without one, rounding hides
            // some pixels behind what the main technique has drawn.
            // Rounding is relative to the value, and reversed depth has tiny ones far away.
            gl_FragDepth = Impostor_isDepthReversed() ? min(gl_FragDepth * 1.00001 + 6e-8, 1.0)
                    : max(gl_FragDepth - 5e-7, 0.0);
        #endif
    #endif
    #ifdef VEGETATION_HAS_ALPHA
        float alpha = texture2D(m_BaseColorMap, texCoord).a;
        if (Vegetation_sharpenAlpha(alpha, texCoord, vec2(textureSize(m_BaseColorMap, 0)))
                < m_AlphaDiscardThreshold) {
            discard;
        }
    #endif
    #if defined(EXCLUDED_DECAL_LAYERS)
        gl_FragColor = vec4(float(m_ExcludedDecalLayers) / 255.0);
    #elif defined(DECAL_MASK)
        gl_FragColor = vec4(0.0);
    #else
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
    #endif
}
