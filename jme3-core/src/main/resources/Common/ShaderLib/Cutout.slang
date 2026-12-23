/**
 * Leaves out the transparent parts of a texture, in passes that need nothing
 * else of the material, such as the shadow passes.
 *
 * A vertex shader takes a CutoutVertex parameter beside its own inputs, and
 * passes the result of interpolate() to the fragment shader. Both are empty if
 * the material has no texture or no threshold.
 *
 * Defines: DISCARD_ALPHA if there is a threshold, and the texture that holds
 * the alpha values: HAS_COLORMAP, DIFFUSEMAP or BASECOLORMAP. The last one can
 * have TEXTURE_TRANSFORMS. IGNORE_ALPHA leaves out nothing.
 */
module Cutout;

import Common.ShaderLib.TextureCoord;

#if defined(DISCARD_ALPHA) && !defined(IGNORE_ALPHA)
#if defined(HAS_COLORMAP)
#define ALPHA_TEXTURE m_ColorMap
#elif defined(DIFFUSEMAP)
#define ALPHA_TEXTURE m_DiffuseMap
#elif defined(BASECOLORMAP)
#define ALPHA_TEXTURE m_BaseColorMap
#endif
#endif

#if defined(DISCARD_ALPHA) && !defined(IGNORE_ALPHA)
uniform float m_AlphaDiscardThreshold;
#endif
#ifdef ALPHA_TEXTURE
Sampler2D ALPHA_TEXTURE;
#if defined(BASECOLORMAP) && defined(TEXTURE_TRANSFORMS)
#define HAS_TRANSFORM
uniform float3x3 m_BaseColorMapTransform;
uniform int m_BaseColorMapTexCoord;
#endif
#endif

public struct Cutout {
#ifdef ALPHA_TEXTURE
    float2 texCoord;
#endif

    /**
     * Discards the fragment if its alpha is below the threshold.
     */
    public void discardBelow() {
#ifdef ALPHA_TEXTURE
        if (ALPHA_TEXTURE.Sample(texCoord).a < m_AlphaDiscardThreshold) {
            discard;
        }
#endif
    }

    /**
     * Discards the fragment if its alpha is below the threshold, also if there
     * is no texture.
     *
     * @param opacity the alpha of the colors that the texture is multiplied with
     */
    public void discardBelow(float opacity) {
#if defined(DISCARD_ALPHA) && !defined(IGNORE_ALPHA)
#ifdef ALPHA_TEXTURE
        opacity *= ALPHA_TEXTURE.Sample(texCoord).a;
#endif
        if (opacity < m_AlphaDiscardThreshold) {
            discard;
        }
#endif
    }

    /**
     * Discards the fragment if its alpha is not above the threshold. The
     * shadow passes do this, so with a threshold of 0 they still leave out
     * what is fully transparent.
     */
    public void discardNotAbove() {
#ifdef ALPHA_TEXTURE
        if (ALPHA_TEXTURE.Sample(texCoord).a <= m_AlphaDiscardThreshold) {
            discard;
        }
#endif
    }
}

public struct CutoutVertex {
#ifdef ALPHA_TEXTURE
    float2 inTexCoord;
#endif
#ifdef HAS_TRANSFORM
    float2 inTexCoord2;
#endif

    public Cutout interpolate() {
        Cutout cutout;
#ifdef ALPHA_TEXTURE
        cutout.texCoord = inTexCoord;
#endif
#ifdef HAS_TRANSFORM
        cutout.texCoord = transformTexCoord(m_BaseColorMapTexCoord != 0 ? inTexCoord2 : inTexCoord,
                m_BaseColorMapTransform);
#endif
        return cutout;
    }
}
