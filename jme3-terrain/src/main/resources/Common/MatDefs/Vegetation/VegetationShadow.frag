#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Shadows.glsllib"
#import "Common/MatDefs/Vegetation/VegetationCoverage.glsllib"
#import "Common/MatDefs/Vegetation/ShadowCoordinates.glsllib"

#ifdef VEGETATION_HAS_ALPHA
    uniform sampler2D m_BaseColorMap;
    varying vec2 texCoord;
#endif

#ifdef FADE
    uniform vec2 m_FadeInfo;
#endif

void main() {
    Vegetation_applyFade();
    #ifdef IMPOSTOR
        ImpostorSample impostor = Impostor_read();
        vec3 position = Impostor_getPosition(impostor);
        // slightly in front of what was drawn before
        float depth = Impostor_getDepth(position);
        gl_FragDepth = Impostor_isDepthReversed() ? depth * 1.00001 : depth - 1e-6;
        float clipZ = Depth_toOrdinaryClipZ(g_ViewProjectionMatrix * vec4(position, 1.0));
        Shadow_setCoordinates(vec4(position, 1.0), impostor.normal, clipZ);
    #endif
    #ifdef VEGETATION_HAS_ALPHA
        float alpha = texture2D(m_BaseColorMap, texCoord).a;
        if (Vegetation_sharpenAlpha(alpha, texCoord, vec2(textureSize(m_BaseColorMap, 0)))
                < m_AlphaDiscardThreshold) {
            discard;
        }
    #endif

    // Light shines through leaves, so their back can be in the shadow too. The two sides of
    // leaves that are cut out of a texture are often mixed up.
    #if !defined(BACKFACE_SHADOWS) && !defined(TRANSLUCENCY) && !defined(BLADES) && !defined(VEGETATION_ALPHA)
        float facing = nDotL;
        #if !defined(IMPOSTOR) && !defined(FIXED_NORMALS)
            // The light on the back is that of a surface that faces the other way.
            facing *= gl_FrontFacing ? 1.0 : -1.0;
        #endif
        if (facing > 0.0) {
            discard;
        }
    #endif

    float shadow = 1.0;
    #ifdef POINTLIGHT
        shadow = getPointLightShadows(worldPos, m_LightPos,
                m_ShadowMap0, m_ShadowMap1, m_ShadowMap2, m_ShadowMap3, m_ShadowMap4, m_ShadowMap5,
                projCoord0, projCoord1, projCoord2, projCoord3, projCoord4, projCoord5);
    #else
        #ifdef PSSM
            shadow = getDirectionalLightShadows(m_Splits, shadowPosition,
                    m_ShadowMap0, m_ShadowMap1, m_ShadowMap2, m_ShadowMap3,
                    projCoord0, projCoord1, projCoord2, projCoord3);
        #else
            // a spotlight
            if (lightDot < 0.0) {
                gl_FragColor = vec4(1.0);
                return;
            }
            shadow = getSpotLightShadows(m_ShadowMap0, projCoord0);
        #endif
    #endif

    #ifdef FADE
        shadow = max(0.0, mix(shadow, 1.0,
                max(0.0, (shadowPosition - m_FadeInfo.x) * m_FadeInfo.y)));
    #endif
    shadow = shadow * m_ShadowIntensity + (1.0 - m_ShadowIntensity);
    gl_FragColor = vec4(shadow, shadow, shadow, 1.0);
}
