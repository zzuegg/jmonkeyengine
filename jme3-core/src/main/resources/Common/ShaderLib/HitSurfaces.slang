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
static const uint NONE = 0xffffffff;
static const uint VERTEX_SIZE = 4;
static const uint TRANSFORM_SIZE = 7;

// The order of the textures in HitMaterial and among the transforms.
static const uint COLOR_MAP = 0;
static const uint ALPHA_MAP = 1;
static const uint ROUGHNESS_MAP = 2;
static const uint METALLIC_MAP = 3;
static const uint EMISSION_MAP = 4;

/** Emits its color and reflects nothing. */
public static const uint UNSHADED = 1;
/** Not physically based: the light of lamps is not divided by pi. */
public static const uint PHONG = 2;
static const uint PACKED = 4;
static const uint VERTEX_COLOR = 8;
/** The back can be seen too. */
public static const uint TWO_SIDED = 16;
/** The back has a normal of its own. Otherwise it is lit as if it was the front. */
static const uint TWO_NORMALS = 32;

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
    /** Where the second texture coordinates start in m_HitGeometry, or NONE. */
    uint texCoords2;
    float density2;
}

struct HitMaterial {
    float color[4];
    float emission[3];
    float roughness;
    float metallic;
    float reflectance;
    float alphaThreshold;
    uint flags;
    uint textures[5];
    /** Where the transforms of the textures start in m_HitGeometry, or NONE. */
    uint transforms;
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

float2 loadFloat2(uint place) {
    return asfloat(uint2(m_HitGeometry[place], m_HitGeometry[place + 1]));
}

float2 loadTexCoord(HitObject object, uint3 vertices, float3 weights) {
    uint start = object.vertices;
    return loadFloat2(start + vertices.x * VERTEX_SIZE) * weights.x
            + loadFloat2(start + vertices.y * VERTEX_SIZE) * weights.y
            + loadFloat2(start + vertices.z * VERTEX_SIZE) * weights.z;
}

/** Meshes without them have zeros, as when they are drawn. */
float2 loadTexCoord2(HitObject object, uint3 vertices, float3 weights) {
    uint start = object.texCoords2;
    return start == NONE ? 0.0 : loadFloat2(start + vertices.x * 2) * weights.x
            + loadFloat2(start + vertices.y * 2) * weights.y + loadFloat2(start + vertices.z * 2) * weights.z;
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

/** Where on the textures of an object a ray has hit it. */
struct HitPlace {
    HitObject object;
    HitMaterial material;
    uint3 vertices;
    float3 weights;
    float2 texCoord;
    float width;

    /** Reads one of the textures, for example COLOR_MAP, or 1 if the material doesn't have it. */
    float4 sample(uint map) {
        uint texture = material.textures[map];
        if (texture == NO_TEXTURE || material.transforms == NONE) {
            return sampleWide(texture, texCoord, width * object.density);
        }
        uint place = material.transforms + map * TRANSFORM_SIZE;
        float2 uv = texCoord;
        float density = object.density;
        if (m_HitGeometry[place + 6] != 0) {
            uv = loadTexCoord2(object, vertices, weights);
            density = object.density2;
        }
        float3 x = float3(loadFloat2(place), asfloat(m_HitGeometry[place + 2]));
        float3 y = float3(loadFloat2(place + 3), asfloat(m_HitGeometry[place + 5]));
        density *= sqrt(abs(x.x * y.y - x.y * y.x));
        return sampleWide(texture, float2(dot(x, float3(uv, 1.0)), dot(y, float3(uv, 1.0))), width * density);
    }
}

HitPlace findPlace(uint object, uint triangle, float2 barycentrics, float width) {
    HitPlace place;
    place.object = m_HitObjects[object];
    place.material = m_HitMaterials[place.object.material];
    place.vertices = loadTriangle(place.object, triangle);
    place.weights = float3(1.0 - barycentrics.x - barycentrics.y, barycentrics);
    place.texCoord = loadTexCoord(place.object, place.vertices, place.weights);
    place.width = width;
    return place;
}

/**
 * Tests whether an object has a hole where a ray hits it.
 *
 * @param object the custom number of the instance
 * @param barycentrics of the hit
 * @param width how wide the ray is there, in the space of the mesh
 */
public bool isHole(uint object, uint triangle, float2 barycentrics, float width) {
    HitPlace place = findPlace(object, triangle, barycentrics, width);
    float alpha = place.material.color[3] * place.sample(COLOR_MAP).a * place.sample(ALPHA_MAP).r;
    return alpha < place.material.alphaThreshold;
}

/** The surface that a ray hit, without the details of normal maps. */
public struct HitSurface {
    /** UNSHADED, PHONG and TWO_SIDED, or none of them. */
    public uint flags;
    public float3 color;
    /** In the space of the mesh, and not always on the side of the ray. */
    public float3 normal;
    public float roughness;
    public float metallic;
    /** What is reflected from the front where not metallic (F0). */
    public float reflectance;
    public float3 emission;

    /** Tells whether the back is lit as if it was the front, as many materials do it. */
    public bool isBackLitAsFront() {
        return (flags & (TWO_SIDED | TWO_NORMALS)) == TWO_SIDED;
    }
}

/**
 * Reads the material and the textures of a surface. The parameters are those of isHole().
 */
public HitSurface loadHitSurface(uint object, uint triangle, float2 barycentrics, float width) {
    HitPlace place = findPlace(object, triangle, barycentrics, width);
    HitObject o = place.object;
    HitMaterial material = place.material;
    uint3 vertices = place.vertices;
    float3 weights = place.weights;

    HitSurface surface;
    surface.flags = material.flags;
    surface.normal = loadNormal(o, vertices.x) * weights.x + loadNormal(o, vertices.y) * weights.y
            + loadNormal(o, vertices.z) * weights.z;
    surface.color = float3(material.color[0], material.color[1], material.color[2])
            * place.sample(COLOR_MAP).rgb;
    if ((material.flags & VERTEX_COLOR) != 0) {
        surface.color *= loadColor(o, vertices.x).rgb * weights.x + loadColor(o, vertices.y).rgb * weights.y
                + loadColor(o, vertices.z).rgb * weights.z;
    }
    float4 roughness = place.sample(ROUGHNESS_MAP);
    float4 metallic = place.sample(METALLIC_MAP);
    bool isPacked = (material.flags & PACKED) != 0;
    surface.roughness = material.roughness * (isPacked ? roughness.g : roughness.r);
    surface.metallic = material.metallic * (isPacked ? metallic.b : metallic.r);
    surface.reflectance = material.reflectance;
    surface.emission = float3(material.emission[0], material.emission[1], material.emission[2])
            * place.sample(EMISSION_MAP).rgb;
    return surface;
}
