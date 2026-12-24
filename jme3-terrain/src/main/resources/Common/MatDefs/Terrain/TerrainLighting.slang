/**
 * Terrain with Blinn-Phong lighting. With SINGLE_PASS_LIGHTING, each pixel sums
 * up all lights. Otherwise there is a pass for each light.
 */
import Common.ShaderLib.VertexTransform;
#ifndef SINGLE_PASS_LIGHTING
import Common.ShaderLib.PassLight;
#endif
import Common.ShaderLib.TextureCoord;
import Common.MatDefs.Terrain.PhongTerrainMaterial;

// PhongTerrainMaterial.slang has the same condition.
#ifdef NORMALMAP
#define USE_TANGENTS
#endif
#for i=1..12 (#ifdef NORMALMAP_$i $0 #endif)
#ifndef USE_TANGENTS
#define USE_TANGENTS
#endif
#endfor

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float2 inTexCoord;
#ifdef USE_TANGENTS
    float4 inTangent;
#endif
};

struct Varyings {
    float3 position;
    float3 normal;
#ifdef USE_TANGENTS
    float4 tangent;
#endif
    float2 texCoord;
    float3 localPosition;
    float3 localNormal;
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    float3 position = input.inPosition;
    float3 normal = input.inNormal;
#ifdef USE_TANGENTS
    float3 tangent = input.inTangent.xyz;
    transform.deform(position, normal, tangent);
#ifdef STREAMING_TERRAIN
    float bitangentSide = 1;
#else
    float bitangentSide = input.inTangent.w;
#endif
    output.varyings.tangent = float4(transform.tangentToView(tangent), bitangentSide);
#else
    transform.deform(position, normal);
#endif
    output.position = transform.toClip(position);
    output.varyings.position = transform.toView(position);
    output.varyings.normal = normalize(transform.normalToView(normal));
    output.varyings.texCoord = transform.getTexCoord(position, input.inTexCoord);
#ifdef TERRAIN_GRID
    output.varyings.texCoord *= 2;
#endif
    output.varyings.localPosition = transform.toObject(position);
    output.varyings.localNormal = normal;
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    SurfaceInput point;
    point.position = input.position;
    point.normal = input.normal;
#ifdef USE_TANGENTS
    point.tangent = input.tangent;
#endif
    point.texCoord = TextureCoord(input.texCoord);
    point.localPosition = input.localPosition;
    point.localNormal = input.localNormal;

    float alpha;
    PhongTerrainSurface surface = evaluateSurface(point, alpha);
#ifdef SINGLE_PASS_LIGHTING
    float3 color = shade(surface);
#else
    float3 color = shadeAmbient(surface) + shade(surface, getPassLight());
#endif
    return float4(color, alpha);
}
