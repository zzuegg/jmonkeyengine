/**
 * Texture coordinates that know how to be sampled.
 *
 * Pixel shaders find the right mip map from the coordinates of neighboring
 * pixels. That fails where neighbors belong to different triangles, as in a
 * visibility buffer, and in other shader stages. Such shaders define
 * EXPLICIT_GRADIENTS and pass the change of the coordinates from pixel to
 * pixel themselves.
 */
module TextureCoord;

public struct TextureCoord {
    public float2 uv;
#ifdef EXPLICIT_GRADIENTS
    /** The change to the next pixel on the right. */
    public float2 dx;
    /** The change to the next pixel above. */
    public float2 dy;

    public __init(float2 uv, float2 dx, float2 dy) {
        this.uv = uv;
        this.dx = dx;
        this.dy = dy;
    }
#else
    public __init(float2 uv) {
        this.uv = uv;
    }
#endif

    public float4 sample(Sampler2D texture) {
#ifdef EXPLICIT_GRADIENTS
        return texture.SampleGrad(uv, dx, dy);
#else
        return texture.Sample(uv);
#endif
    }

    /**
     * Reads one layer of an array of textures.
     */
    public float4 sample(Sampler2DArray textures, int layer) {
        float3 location = float3(uv, layer);
#ifdef EXPLICIT_GRADIENTS
        return textures.SampleGrad(location, dx, dy);
#else
        return textures.Sample(location);
#endif
    }

    /**
     * Samples somewhere else, with the mip map that fits these coordinates.
     * Needed where the coordinates jump between neighboring pixels.
     */
    public float4 sampleAt(Sampler2D texture, float2 otherUv) {
        return texture.SampleGrad(otherUv, getDx(), getDy());
    }

    /**
     * Returns coordinates that repeat a texture more often.
     */
    public TextureCoord scale(float2 factor) {
        TextureCoord result = this;
        result.uv *= factor;
#ifdef EXPLICIT_GRADIENTS
        result.dx *= factor;
        result.dy *= factor;
#endif
        return result;
    }

    /**
     * Returns other coordinates of the same surface, such as those that
     * parallax mapping finds.
     */
    public TextureCoord moveTo(float2 newUv) {
        TextureCoord result = this;
        result.uv = newUv;
        return result;
    }

    public float2 getDx() {
#ifdef EXPLICIT_GRADIENTS
        return dx;
#else
        return ddx(uv);
#endif
    }

    public float2 getDy() {
#ifdef EXPLICIT_GRADIENTS
        return dy;
#else
        return ddy(uv);
#endif
    }
}
