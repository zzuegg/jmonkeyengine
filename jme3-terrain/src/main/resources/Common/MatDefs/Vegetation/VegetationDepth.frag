#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Vegetation/VegetationCoverage.glsllib"

#ifdef VEGETATION_HAS_ALPHA
    uniform sampler2D m_BaseColorMap;
    varying vec2 texCoord;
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
    #endif
    #ifdef VEGETATION_HAS_ALPHA
        float alpha = texture2D(m_BaseColorMap, texCoord).a;
        if (Vegetation_sharpenAlpha(alpha, texCoord, vec2(textureSize(m_BaseColorMap, 0)))
                < m_AlphaDiscardThreshold) {
            discard;
        }
    #endif
    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
}
