/**
 * What RayTracingWorld knows about the surfaces that rays can hit. RayTracingWorld.apply() and
 * applySurfaces() set the parameters. Requires the capability BindlessTexture.
 *
 * Keep the layouts in sync with HitSurfaces.java.
 */
module HitSurfaces;

import Common.ShaderLib.Bindless;

static const uint NO_TEXTURE = 0xffffffff;
static const uint NO_NORMALS = 0xffffffff;
static const uint VERTEX_SIZE = 4;

/** Emits its color and reflects nothing. */
public static const uint UNSHADED = 1;
/** Not physically based: the light of lamps is not divided by pi. */
public static const uint PHONG = 2;
static const uint PACKED = 4;
static const uint VERTEX_COLOR = 8;

struct HitObject {
    /** Where the vertex numbers of the triangles start in m_HitGeometry. */
    uint indices;
    /** Where the vertices start. */
    uint vertices;
    uint material;
    /** How many times a texture repeats per length unit of the mesh. */
    float density;
    /** Where the deformed normals start in m_HitNormals. */
    uint normals;
}

struct HitMaterial {
    float color[4];
    float emission[3];
    float roughness;
    float metallic;
    float reflectance;
    float alphaThreshold;
    uint flags;
    uint colorTexture;
    uint alphaTexture;
    uint roughnessTexture;
    uint metallicTexture;
    uint emissionTexture;
}

StructuredBuffer<HitObject> m_HitObjects;
StructuredBuffer<uint> m_HitGeometry;
StructuredBuffer<HitMaterial> m_HitMaterials;
StructuredBuffer<uint> m_HitNormals;

/** Returns the numbers of the vertices of a triangle. */
uint3 loadTriangle(HitObject object, uint triangle) {
    uint place = object.indices + triangle * 3;
    return uint3(m_HitGeometry[place], m_HitGeometry[place + 1], m_HitGeometry[place + 2]);
}

float2 loadTexCoord(HitObject object, uint vertex) {
    uint place = object.vertices + vertex * VERTEX_SIZE;
    return asfloat(uint2(m_HitGeometry[place], m_HitGeometry[place + 1]));
}

float3 loadNormal(HitObject object, uint vertex) {
    uint packed = object.normals != NO_NORMALS ? m_HitNormals[object.normals + vertex]
            : m_HitGeometry[object.vertices + vertex * VERTEX_SIZE + 2];
    int2 bits = int2(int(packed << 16) >> 16, int(packed) >> 16);
    float2 p = max(float2(bits) / 32767.0, -1.0);
    float3 n = float3(p, 1.0 - abs(p.x) - abs(p.y));
    float t = max(-n.z, 0.0);
    n.xy += select(n.xy >= 0.0, -t, t);
    return normalize(n);
}

float4 loadColor(HitObject object, uint vertex) {
    uint packed = m_HitGeometry[object.vertices + vertex * VERTEX_SIZE + 3];
    return float4(packed & 0xff, packed >> 8 & 0xff, packed >> 16 & 0xff, packed >> 24) / 255.0;
}

/** Reads a texture at the mipmap level in which one pixel is as wide as a part of the texture. */
float4 sampleWide(uint texture, float2 texCoord, float width) {
    if (texture == NO_TEXTURE) {
        return 1.0;
    }
    float2 size = getTextureSize(texture);
    return sampleTexture(texture, texCoord, max(0.0, log2(max(width * sqrt(size.x * size.y), 1e-6))));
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
    uint3 vertices = loadTriangle(o, triangle);
    float2 a = loadTexCoord(o, vertices.x);
    float2 b = loadTexCoord(o, vertices.y);
    float2 c = loadTexCoord(o, vertices.z);
    float2 texCoord = a + (b - a) * barycentrics.x + (c - a) * barycentrics.y;
    width *= o.density;
    float alpha = material.color[3] * sampleWide(material.colorTexture, texCoord, width).a
            * sampleWide(material.alphaTexture, texCoord, width).r;
    return alpha < material.alphaThreshold;
}

/** The surface that a ray hit, without the details of normal maps. */
public struct HitSurface {
    /** UNSHADED, PHONG or neither. */
    public uint flags;
    public float3 color;
    /** In the space of the mesh, and not always on the side of the ray. */
    public float3 normal;
    public float roughness;
    public float metallic;
    /** What is reflected from the front where not metallic (F0). */
    public float reflectance;
    public float3 emission;
}

/**
 * Reads the material and the textures of a surface. The parameters are those of isHole().
 */
public HitSurface loadHitSurface(uint object, uint triangle, float2 barycentrics, float width) {
    HitObject o = m_HitObjects[object];
    HitMaterial material = m_HitMaterials[o.material];
    uint3 vertices = loadTriangle(o, triangle);
    float3 weights = float3(1.0 - barycentrics.x - barycentrics.y, barycentrics);
    float2 texCoord = loadTexCoord(o, vertices.x) * weights.x + loadTexCoord(o, vertices.y) * weights.y
            + loadTexCoord(o, vertices.z) * weights.z;
    width *= o.density;

    HitSurface surface;
    surface.flags = material.flags;
    surface.normal = loadNormal(o, vertices.x) * weights.x + loadNormal(o, vertices.y) * weights.y
            + loadNormal(o, vertices.z) * weights.z;
    surface.color = float3(material.color[0], material.color[1], material.color[2])
            * sampleWide(material.colorTexture, texCoord, width).rgb;
    if ((material.flags & VERTEX_COLOR) != 0) {
        surface.color *= loadColor(o, vertices.x).rgb * weights.x + loadColor(o, vertices.y).rgb * weights.y
                + loadColor(o, vertices.z).rgb * weights.z;
    }
    float4 roughness = sampleWide(material.roughnessTexture, texCoord, width);
    float4 metallic = sampleWide(material.metallicTexture, texCoord, width);
    bool isPacked = (material.flags & PACKED) != 0;
    surface.roughness = material.roughness * (isPacked ? roughness.g : roughness.r);
    surface.metallic = material.metallic * (isPacked ? metallic.b : metallic.r);
    surface.reflectance = material.reflectance;
    surface.emission = float3(material.emission[0], material.emission[1], material.emission[2])
            * sampleWide(material.emissionTexture, texCoord, width).rgb;
    return surface;
}
