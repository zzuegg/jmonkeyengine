#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/Decal.glsllib"

#if defined(ROUGHNESS) || defined(METALLIC) || defined(MATERIAL_MAP)
    #define HAS_MATERIAL
#endif

uniform vec4 m_Color;
uniform float m_ColorOpacity;
#ifdef COLOR_MAP
    uniform sampler2D m_ColorMap;
#endif
#ifdef NORMAL_MAP
    uniform sampler2D m_NormalMap;
    uniform float m_NormalScale;
    uniform float m_NormalType;
#endif
#ifdef SURFACE_BUMPS
    uniform float m_SurfaceBumps;
#endif
#ifdef ROUGHNESS
    uniform float m_Roughness;
#endif
#ifdef METALLIC
    uniform float m_Metallic;
#endif
#ifdef MATERIAL_MAP
    uniform sampler2D m_MetallicRoughnessMap;
#endif
#ifdef SURFACE_NORMALS
    uniform sampler2D m_SurfaceNormals;
#endif
#ifdef SURFACE_MATERIAL
    uniform sampler2D m_SurfaceMaterial;
#endif
#ifdef EXCLUSION_MASK
    #ifdef DEPTH_SAMPLES
        uniform sampler2DMS m_ExclusionMask;
    #else
        uniform sampler2D m_ExclusionMask;
    #endif
#endif

flat in vec4 centerLayer;
flat in vec3 axisX;
flat in vec3 axisY;
flat in vec3 axisZ;
flat in vec3 halfSize;
flat in vec4 tint;
flat in vec4 atlasRect;
flat in vec2 fadeCosines;

// All are multiplied with their coverage, which is in alpha.
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outNormal;
layout(location = 2) out vec4 outMaterial;

/**
 * Reads the tile of a decal. Mipmaps mix neighboring tiles, so those are not used in which
 * the tile is smaller than 4 pixels, and the coordinates stay half a pixel inside of it.
 */
vec4 readTile(sampler2D tex, vec2 uv, vec2 dx, vec2 dy) {
    vec2 size = vec2(textureSize(tex, 0));
    vec2 tile = abs(atlasRect.zw) * size;
    float lod = 0.5 * log2(max(max(dot(dx * size, dx * size), dot(dy * size, dy * size)), 1e-12));
    float maxLod = max(log2(min(tile.x, tile.y)) - 2.0, 0.0);
    float shrink = exp2(min(maxLod - lod, 0.0));
    vec2 inset = min(0.5 * exp2(ceil(clamp(lod, 0.0, maxLod))) / size, 0.5 * abs(atlasRect.zw));
    vec2 corner = min(atlasRect.xy, atlasRect.xy + atlasRect.zw);
    uv = clamp(uv, corner + inset, corner + abs(atlasRect.zw) - inset);
    return textureGrad(tex, uv, dx * shrink, dy * shrink);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = Decal_getDepth(pixel);
    vec3 offset = Decal_getPosition(pixel, depth) - centerLayer.xyz;
    vec3 local = vec3(dot(offset, axisX), dot(offset, axisY), dot(offset, axisZ)) / halfSize;
    if (Depth_isBackground(depth) || any(greaterThan(abs(local), vec3(1.0)))) {
        discard;
    }

    int excluded = 0;
    #ifdef SURFACE_MATERIAL
        excluded = int(texelFetch(m_SurfaceMaterial, pixel, 0).a * 255.0 + 0.5) >> 4;
    #endif
    #ifdef EXCLUSION_MASK
        excluded = int(texelFetch(m_ExclusionMask, pixel, 0).r * 255.0 + 0.5);
    #endif
    if (((excluded >> int(centerLayer.w + 0.5)) & 1) != 0) {
        discard;
    }

    DecalSurface surface = Decal_getSurface(pixel, depth);
    vec3 front = halfSize.z < 0.0 ? -axisZ : axisZ;
    float alpha = tint.a * m_Color.a * smoothstep(fadeCosines.y, fadeCosines.x, dot(surface.normal, front));
    // Fades close to the front and the back, where the box would cut the picture.
    alpha *= clamp((1.0 - abs(local.z)) * 4.0, 0.0, 1.0);

    vec2 uvScale = 0.5 * atlasRect.zw / halfSize.xy;
    vec2 uv = atlasRect.xy + (local.xy * 0.5 + 0.5) * atlasRect.zw;
    vec2 dx = vec2(dot(surface.dx, axisX), dot(surface.dx, axisY)) * uvScale;
    vec2 dy = vec2(dot(surface.dy, axisX), dot(surface.dy, axisY)) * uvScale;

    vec3 color = tint.rgb * m_Color.rgb;
    #ifdef COLOR_MAP
        vec4 picture = readTile(m_ColorMap, uv, dx, dy);
        color *= picture.rgb;
        alpha *= picture.a;
    #endif
    // Colors above 1 can glow, but more than full coverage would turn the surface negative.
    alpha = clamp(alpha, 0.0, 1.0);
    if (alpha <= 0.0) {
        discard;
    }
    outColor = vec4(color, 1.0) * (alpha * clamp(m_ColorOpacity, 0.0, 1.0));

    outNormal = vec4(0.0);
    #if defined(NORMAL_MAP) || (defined(SURFACE_BUMPS) && defined(SURFACE_NORMALS))
        #ifdef SURFACE_NORMALS
            // Adds the bumps to those of the surface.
            vec3 normal = GBuffer_unpackNormal(texelFetch(m_SurfaceNormals, pixel, 0).rg);
            #ifdef SURFACE_BUMPS
                normal = normalize(mix(surface.normal, normal, clamp(m_SurfaceBumps, 0.0, 1.0)));
            #endif
        #else
            vec3 normal = surface.normal;
        #endif
        #ifdef NORMAL_MAP
            vec3 bump = readTile(m_NormalMap, uv, dx, dy).xyz * 2.0 - 1.0;
            bump.y *= m_NormalType;
            bump.xy *= m_NormalScale;
            // In a mirrored picture, the bumps are mirrored too.
            bump.xy *= sign(halfSize.xy) * sign(atlasRect.zw);
            vec3 tangent = axisX - normal * dot(axisX, normal);
            tangent /= max(length(tangent), 1e-4);
            vec3 bitangent = cross(normal, tangent);
            bitangent *= dot(bitangent, axisY) < 0.0 ? -1.0 : 1.0;
            normal = normalize(tangent * bump.x + bitangent * bump.y + normal * max(bump.z, 1e-3));
        #endif
        outNormal = vec4(normal, 1.0) * alpha;
    #endif

    outMaterial = vec4(0.0);
    #ifdef HAS_MATERIAL
        vec2 roughnessMetallic = vec2(1.0, 0.0);
        #ifdef ROUGHNESS
            roughnessMetallic.x = m_Roughness;
        #endif
        #ifdef METALLIC
            roughnessMetallic.y = m_Metallic;
        #elif defined(MATERIAL_MAP)
            roughnessMetallic.y = 1.0;
        #endif
        #ifdef MATERIAL_MAP
            roughnessMetallic *= readTile(m_MetallicRoughnessMap, uv, dx, dy).gb;
        #endif
        outMaterial = vec4(roughnessMetallic, 0.0, 1.0) * alpha;
    #endif
}
