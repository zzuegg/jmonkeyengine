/*
 * Writes the surface of the Lighting material into the G-buffer. Reads the same textures as
 * SPLighting.frag. DeferredLighting.frag has the light model.
 */

#define CUSTOM_FRAGMENT_OUTPUTS
#define GBUFFER_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/Parallax.glsllib"

#ifdef HSV_OFFSET
    #import "Common/ShaderLib/HSVUtils.glsllib"
    uniform vec3 m_HSVOffset;
#endif

varying vec2 texCoord;
#ifdef SEPARATE_TEXCOORD
    varying vec2 texCoord2;
#endif

varying vec4 DiffuseSum;
varying vec3 SpecularSum;
varying vec3 vPos;
varying vec3 vNormal;
varying float vMirrored;
#if defined(NORMALMAP) || defined(PARALLAXMAP)
    varying vec4 vTangent;
#endif

uniform mat4 g_ViewMatrix;
uniform mat4 g_ViewProjectionMatrix;
#import "Common/ShaderLib/ViewDirection.glsllib"
uniform float m_Shininess;
uniform float m_AlphaDiscardThreshold;
#ifdef MATERIAL_COLORS
    uniform vec4 m_Ambient;
    uniform vec4 m_Diffuse;
#endif
#ifdef EXCLUDED_DECAL_LAYERS
    uniform int m_ExcludedDecalLayers;
#endif
#ifdef DIFFUSEMAP
    uniform sampler2D m_DiffuseMap;
#endif
#ifdef SPECULARMAP
    uniform sampler2D m_SpecularMap;
#endif
#ifdef PARALLAXMAP
    uniform sampler2D m_ParallaxMap;
#endif
#if defined(PARALLAXMAP) || (defined(NORMALMAP_PARALLAX) && defined(NORMALMAP))
    uniform float m_ParallaxHeight;
#endif
#ifdef LIGHTMAP
    uniform sampler2D m_LightMap;
#endif
#ifdef NORMALMAP
    uniform sampler2D m_NormalMap;
#endif
#ifdef ALPHAMAP
    uniform sampler2D m_AlphaMap;
#endif

#ifndef NORMAL_TYPE
    #define NORMAL_TYPE -1.0
#endif

void main() {
    // A negative scale swaps the front and back of triangles.
    bool isFrontFace = gl_FrontFacing == (vMirrored > 0.0);
    vec3 normal = normalize(vNormal);
    #if defined(NORMALMAP) || defined(PARALLAXMAP)
        vec3 tangent = vTangent.xyz - normal * dot(vTangent.xyz, normal);
        // Without tangents, no direction leans to a side of the texture.
        // Large objects have short tangents.
        float tangentLength = length(tangent);
        bool hasTangents = tangentLength > 0.0001 * length(vTangent.xyz);
        tangent = hasTangents ? tangent / tangentLength : vec3(0.0);
        mat3 tbnMat = mat3(tangent, cross(normal, tangent) * vTangent.w, normal);
        if (!isFrontFace) {
            tbnMat[2] = -tbnMat[2];
        }
        vec3 toCamera = ViewDirection_isParallel(g_ViewProjectionMatrix) ? vec3(0.0, 0.0, 1.0) : -vPos;
        vec3 tangentViewDir = normalize(toCamera * tbnMat);
    #endif
    if (!isFrontFace) {
        normal = -normal;
    }

    vec2 newTexCoord = texCoord;
    #if defined(NORMALMAP_PARALLAX) && defined(NORMALMAP)
        // The height is in the alpha channel of the normal map.
        #ifdef STEEP_PARALLAX
            newTexCoord = steepParallaxOffset(m_NormalMap, tangentViewDir, texCoord, m_ParallaxHeight);
        #else
            newTexCoord = classicParallaxOffset(m_NormalMap, tangentViewDir, texCoord, m_ParallaxHeight);
        #endif
    #elif defined(PARALLAXMAP)
        #ifdef STEEP_PARALLAX
            newTexCoord = steepParallaxOffset(m_ParallaxMap, tangentViewDir, texCoord, m_ParallaxHeight);
        #else
            newTexCoord = classicParallaxOffset(m_ParallaxMap, tangentViewDir, texCoord, m_ParallaxHeight);
        #endif
    #endif

    vec4 diffuseColor = vec4(1.0);
    #ifdef DIFFUSEMAP
        diffuseColor = texture2D(m_DiffuseMap, newTexCoord);
    #endif
    #ifdef HSV_OFFSET
        diffuseColor.rgb = alterColorWithHsvOffset(diffuseColor.rgb, m_HSVOffset);
    #endif
    #ifdef DISCARD_ALPHA
        float alpha = DiffuseSum.a * diffuseColor.a;
        #ifdef ALPHAMAP
            alpha *= texture2D(m_AlphaMap, newTexCoord).r;
        #endif
        if (alpha < m_AlphaDiscardThreshold) {
            discard;
        }
    #endif

    #ifdef NORMALMAP
        if (hasTangents) {
            vec3 bumps = texture2D(m_NormalMap, newTexCoord).xyz;
            normal = normalize(tbnMat * (bumps * vec3(2.0, NORMAL_TYPE * 2.0, 2.0) - vec3(1.0, NORMAL_TYPE, 1.0)));
        }
    #endif

    vec3 specularColor = SpecularSum;
    #ifdef SPECULARMAP
        specularColor *= texture2D(m_SpecularMap, newTexCoord).rgb;
    #endif
    #ifdef LIGHTMAP
        #ifdef SEPARATE_TEXCOORD
            vec3 lightMapColor = texture2D(m_LightMap, texCoord2).rgb;
        #else
            vec3 lightMapColor = texture2D(m_LightMap, texCoord).rgb;
        #endif
        specularColor *= lightMapColor;
        diffuseColor.rgb *= lightMapColor;
    #endif

    // The space of the view only differs by a rotation.
    GBufferSurface surface = GBuffer_newSurface(normal * mat3(g_ViewMatrix));
    // Ambient colors that can't be stored like this are kept out by GBufferObjects.
    float ambient = 1.0;
    #ifdef MATERIAL_COLORS
        float brightest = max(max(m_Diffuse.r, m_Diffuse.g), m_Diffuse.b);
        ambient = brightest > 0.0 ? max(max(m_Ambient.r, m_Ambient.g), m_Ambient.b) / brightest : 0.0;
    #endif
    GBuffer_setPhong(surface, DiffuseSum.rgb * diffuseColor.rgb, ambient, specularColor, m_Shininess);
    #ifdef EXCLUDED_DECAL_LAYERS
        surface.excludedDecalLayers = float(m_ExcludedDecalLayers);
    #endif
    GBuffer_write(surface);
}
