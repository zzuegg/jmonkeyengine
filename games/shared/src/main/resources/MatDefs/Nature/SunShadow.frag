#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"
#import "Common/ShaderLib/Shadows.glsllib"
#import "ShaderLib/AmbientShare.glsllib"

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
uniform mat4 m_ViewProjectionMatrixInverse;
uniform vec4 m_ViewProjectionMatrixRow2;
uniform vec4 m_ShadeColor;

uniform mat4 m_LightViewProjectionMatrix0;
uniform mat4 m_LightViewProjectionMatrix1;
uniform mat4 m_LightViewProjectionMatrix2;
uniform mat4 m_LightViewProjectionMatrix3;

#ifdef FADE
    uniform vec2 m_FadeInfo;
#endif

varying vec2 texCoord;

const mat4 biasMat = mat4(0.5, 0.0, 0.0, 0.0,
                          0.0, 0.5, 0.0, 0.0,
                          0.0, 0.0, 0.5, 0.0,
                          0.5, 0.5, 0.5, 1.0);

vec3 shade(int numSample){
    float depth = fetchTextureSample(m_DepthTexture, texCoord, numSample).r;
    vec4 color = fetchTextureSample(m_Texture, texCoord, numSample);
    if(depth == 1.0){
        return color.rgb;
    }
    vec4 world = m_ViewProjectionMatrixInverse * (vec4(texCoord, depth, 1.0) * 2.0 - 1.0);
    world /= world.w;

    float shadow = 1.0;
    #ifdef PSSM
        float shadowPosition = dot(m_ViewProjectionMatrixRow2, world);
        shadow = getDirectionalLightShadows(m_Splits, shadowPosition,
                       m_ShadowMap0, m_ShadowMap1, m_ShadowMap2, m_ShadowMap3,
                       biasMat * (m_LightViewProjectionMatrix0 * world), biasMat * (m_LightViewProjectionMatrix1 * world),
                       biasMat * (m_LightViewProjectionMatrix2 * world), biasMat * (m_LightViewProjectionMatrix3 * world));
        #ifdef FADE
            shadow = clamp(mix(shadow, 1.0, (shadowPosition - m_FadeInfo.x) * m_FadeInfo.y), 0.0, 1.0);
        #endif
        shadow = mix(1.0, shadow, m_ShadowIntensity);
    #endif
    // the more of its light a pixel owes to the sun, the more of the sun's color it loses
    float share = AmbientShare_decode(color.a);
    vec3 shaded = share * mix(m_ShadeColor.rgb, vec3(1.0), share);
    return color.rgb * mix(shaded, vec3(1.0), shadow);
}

void main(){
    #ifdef RESOLVE_MS
        vec3 color = vec3(0.0);
        for(int i = 0; i < m_NumSamples; i++){
            color += shade(i);
        }
        gl_FragColor = vec4(color / float(m_NumSamples), 1.0);
    #else
        gl_FragColor = vec4(shade(0), 1.0);
    #endif
}
