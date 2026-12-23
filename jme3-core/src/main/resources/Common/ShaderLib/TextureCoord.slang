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

/**
 * Moves, turns and scales texture coordinates.
 *
 * @param transform a matrix that is multiplied with (u, v, 1). If it is filled
 *     with zeros, as when a parameter is not set, nothing changes.
 */
public float2 transformTexCoord(float2 uv, float3x3 transform) {
    return transform[2][2] != 0.0 ? mul(transform, float3(uv, 1.0)).xy : uv;
}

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

    /**
     * Moves, turns and scales the coordinates, see transformTexCoord().
     */
    public TextureCoord transformBy(float3x3 transform) {
        TextureCoord result = this;
        result.uv = transformTexCoord(uv, transform);
#ifdef EXPLICIT_GRADIENTS
        if (transform[2][2] != 0.0) {
            result.dx = mul(transform, float3(dx, 0.0)).xy;
            result.dy = mul(transform, float3(dy, 0.0)).xy;
        }
#endif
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

/**
 * The two sets of texture coordinates that a mesh can have.
 */
public struct TextureCoordSets {
    public TextureCoord first;
    public TextureCoord second;

    /**
     * Samples a texture that has coordinates of its own.
     *
     * @param transform see TextureCoord.transformBy()
     * @param set 0 for the first set, 1 for the second one
     */
    public float4 sample(Sampler2D texture, float3x3 transform, int set) {
        TextureCoord texCoord = first;
        if (set != 0) {
            texCoord = second;
        }
        return texCoord.transformBy(transform).sample(texture);
    }
}
