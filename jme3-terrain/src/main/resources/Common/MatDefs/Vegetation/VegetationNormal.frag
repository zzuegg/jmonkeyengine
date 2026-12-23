#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Vegetation/VegetationCoverage.glsllib"

uniform mat4 g_ViewMatrix;
uniform vec3 g_CameraPosition;
#ifndef IMPOSTOR
    uniform mat4 g_ViewProjectionMatrix;
#endif
#import "Common/ShaderLib/ViewDirection.glsllib"
varying vec3 wNormal;
#ifndef IMPOSTOR
    varying vec3 wPosition;
#endif

#ifdef VEGETATION_HAS_ALPHA
    uniform sampler2D m_BaseColorMap;
    varying vec2 texCoord;
#endif

void main() {
    Vegetation_applyFade();
    vec3 normal = wNormal;
    #ifdef IMPOSTOR
        ImpostorSample impostor = Impostor_read();
        gl_FragDepth = Impostor_getDepth(Impostor_getPosition(impostor));
        normal = impostor.normal;
    #endif
    #ifdef VEGETATION_HAS_ALPHA
        float alpha = texture2D(m_BaseColorMap, texCoord).a;
        if (Vegetation_sharpenAlpha(alpha, texCoord, vec2(textureSize(m_BaseColorMap, 0)))
                < m_AlphaDiscardThreshold) {
            discard;
        }
    #endif
    #if !defined(IMPOSTOR) && !defined(BLADES) && !defined(FIXED_NORMALS)
        if (Vegetation_isBackSide(normal, ViewDirection_get(wPosition, g_CameraPosition,
                g_ViewMatrix, g_ViewProjectionMatrix))) {
            normal = -normal;
        }
    #endif
    // the same encoding as Common/MatDefs/SSAO/normal.frag
    normal = normalize((g_ViewMatrix * vec4(normal, 0.0)).xyz);
    gl_FragColor = vec4(normal.xy * 0.5 + 0.5, -normal.z * 0.5 + 0.5, 1.0);
}
