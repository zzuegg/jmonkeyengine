/**
 * What RayTracingWorld knows about the surfaces that rays can hit. RayTracingWorld.apply() sets
 * the parameters. Requires the capability BindlessTexture.
 *
 * Keep the layouts in sync with HitSurfaces.java.
 */
module HitSurfaces;

import Common.ShaderLib.Bindless;

static const uint NO_TEXTURE = 0xffffffff;

struct HitObject {
    /** Where the vertex numbers of the triangles start in m_HitGeometry. */
    uint indices;
    /** Where the vertices start. */
    uint vertices;
    uint material;
    /** How many times a texture fits into one length unit of the mesh. */
    float density;
}

struct HitMaterial {
    float alpha;
    float alphaThreshold;
    uint colorTexture;
    uint alphaTexture;
}

StructuredBuffer<HitObject> m_HitObjects;
StructuredBuffer<uint> m_HitGeometry;
StructuredBuffer<HitMaterial> m_HitMaterials;

float2 loadTexCoord(HitObject object, uint corner) {
    uint place = object.vertices + m_HitGeometry[object.indices + corner] * 2;
    return asfloat(uint2(m_HitGeometry[place], m_HitGeometry[place + 1]));
}

/** Returns the mipmap level in which one pixel is as wide as a part of the texture. */
float getLevel(uint texture, float width) {
    float2 size = getTextureSize(texture);
    return max(0.0, log2(max(width * sqrt(size.x * size.y), 1e-6)));
}

/**
 * Tests whether an object has a hole where a ray hits it.
 *
 * @param object the custom number of the instance
 * @param barycentrics of the hit
 * @param width how wide the ray is there, in the space of the mesh
 */
public bool isHole(uint object, uint triangle, float2 barycentrics, float width) {
    HitObject o = m_HitObjects[object];
    HitMaterial material = m_HitMaterials[o.material];
    float2 a = loadTexCoord(o, triangle * 3);
    float2 b = loadTexCoord(o, triangle * 3 + 1);
    float2 c = loadTexCoord(o, triangle * 3 + 2);
    float2 texCoord = a + (b - a) * barycentrics.x + (c - a) * barycentrics.y;
    width *= o.density;
    float alpha = material.alpha;
    if (material.colorTexture != NO_TEXTURE) {
        alpha *= sampleTexture(material.colorTexture, texCoord, getLevel(material.colorTexture, width)).a;
    }
    if (material.alphaTexture != NO_TEXTURE) {
        alpha *= sampleTexture(material.alphaTexture, texCoord, getLevel(material.alphaTexture, width)).r;
    }
    return alpha < material.alphaThreshold;
}
