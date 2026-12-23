/**
 * Leaves out the transparent parts of a texture, in passes that need nothing
 * else of the material, such as the shadow passes.
 *
 * A vertex shader takes a CutoutVertex parameter beside its own inputs, and
 * passes the result of interpolate() to the fragment shader. Both are empty if
 * the material has no texture or no threshold.
 *
 * Defines: DISCARD_ALPHA if there is a threshold, and the texture that holds
 * the alpha values: HAS_COLORMAP, DIFFUSEMAP or BASECOLORMAP.
 */
module Cutout;

#ifdef DISCARD_ALPHA
#if defined(HAS_COLORMAP)
#define ALPHA_TEXTURE m_ColorMap
#elif defined(DIFFUSEMAP)
#define ALPHA_TEXTURE m_DiffuseMap
#elif defined(BASECOLORMAP)
#define ALPHA_TEXTURE m_BaseColorMap
#endif
#endif

#ifdef ALPHA_TEXTURE
uniform float m_AlphaDiscardThreshold;
Sampler2D ALPHA_TEXTURE;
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

    public Cutout interpolate() {
        Cutout cutout;
#ifdef ALPHA_TEXTURE
        cutout.texCoord = inTexCoord;
#endif
        return cutout;
    }
}
