/**
 * Finds the surfaces around light probes, for RayTracedProbeSource. ProbeSurfaces.frag does the
 * same for probes that draw the scene. ProbeBatch describes the outputs.
 */
import Common.ShaderLib.HitSurfaces;
import Common.ShaderLib.RayTracing;

static const int MAX_PROBES = 320;
static const float TILE_SIZE = 16.0;
/** Rays along each side of a texel. All of them are always the same, so there is no noise. */
static const int SAMPLES = 4;
static const float NOTHING = 60000.0;
/** How far apart rays are, compared with their length: sqrt(4 * pi) / (TILE_SIZE * SAMPLES) */
static const float SPREAD = 0.055;

uniform RaytracingAccelerationStructure m_Scene;
uniform float4 m_Probes[MAX_PROBES];
uniform float3 m_TargetSize;
uniform float m_MaxDistance;

struct Input {
    /** The corner of the tile, and the number of the probe. */
    float3 inPosition;
}

struct Varyings {
    float4 position : SV_Position;
    /** Texels from the lower left corner of the tile. */
    float2 texel;
    nointerpolation float3 probe;
}

struct Output {
    float4 color : SV_Target0;
    float4 normal : SV_Target1;
    float4 emission : SV_Target2;
    float4 distance : SV_Target3;
}

[shader("vertex")]
Varyings placeTile(Input input) {
    float4 probe = m_Probes[int(input.inPosition.z + 0.5)];
    Varyings output;
    output.probe = probe.xyz;
    output.texel = input.inPosition.xy * TILE_SIZE;
    if (probe.w < 0.0) {
        output.position = float4(2.0, 2.0, 0.0, 1.0);
        return output;
    }
    float row = floor(probe.w / 1024.0);
    float2 place = (float2(probe.w - row * 1024.0, row) + input.inPosition.xy) / m_TargetSize.xy;
    output.position = float4(place * 2.0 - 1.0, 0.0, 1.0);
    return output;
}

[shader("fragment")]
Output traceTexel(Varyings input) {
    float2 corner = floor(input.texel);
    float3 color = 0;
    float3 normal = 0;
    float3 emission = 0;
    float hits = 0;
    float fronts = 0;
    float inverseDistance = 0;
    for (int i = 0; i < SAMPLES * SAMPLES; i++) {
        float2 place = (corner + (float2(i % SAMPLES, i / SAMPLES) + 0.5) / float(SAMPLES)) / TILE_SIZE;
        // The same as Octahedron_decode()
        float3 direction = unpackNormal(place * 2.0 - 1.0);
        RayHit hit = traceNearest(m_Scene, VISIBLE, input.probe, direction, m_MaxDistance);
        if (!hit.found) {
            continue;
        }
        hits += 1.0;
        inverseDistance += 1.0 / max(hit.distance, 1e-4);
        float3x3 toObject = float3x3(hit.worldToObject[0].xyz, hit.worldToObject[1].xyz, hit.worldToObject[2].xyz);
        HitSurface surface = loadHitSurface(hit.customId, hit.triangle, hit.barycentrics,
                hit.distance * SPREAD * length(mul(toObject, direction)));
        if (!hit.isFront && (surface.flags & TWO_SIDED) == 0) {
            continue;
        }
        fronts += 1.0;
        if ((surface.flags & UNSHADED) != 0) {
            // It always looks like this, so this is the light that it sends out.
            emission += surface.color + surface.emission;
        } else {
            color += surface.color;
            emission += surface.emission;
        }
        float3 n = mul(surface.normal, toObject);
        float size = length(n);
        n = size > 0.0 ? n / size : -direction;
        normal += hit.isFront || surface.isBackLitAsFront() ? n : -n;
    }
    Output output;
    output.color = float4(0, 0, 0, 1);
    output.normal = 0;
    output.emission = 0;
    output.distance = NOTHING;
    if (hits * 2.0 < float(SAMPLES * SAMPLES)) {
        // Mostly sky. Small lamps in front of it still count.
        output.emission = float4(emission / float(SAMPLES * SAMPLES), 1);
        return output;
    }
    float distance = hits / inverseDistance;
    if (fronts * 2.0 < hits) {
        output.distance = -distance;
        return output;
    }
    output.color = float4(sqrt(max(color / fronts, 0.0)), 1);
    float size = length(normal);
    float3 middle = unpackNormal((corner + 0.5) / TILE_SIZE * 2.0 - 1.0);
    output.normal = float4(packNormal(size > 1e-3 ? normal / size : -middle), 0, 0);
    output.emission = float4(emission / fronts, 1);
    output.distance = distance;
    return output;
}
