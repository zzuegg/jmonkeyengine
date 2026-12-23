/**
 * Chooses a lamp for each pixel, tests whether it is visible, and combines the choice with that
 * of the last frames.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.Lights;
import Common.ShaderLib.RayTracing;
import Common.MatDefs.RayTracing.LampSampling;
import Common.MatDefs.RayTracing.Surface;

Sampler2D m_BlueNoise;
uniform int m_Frame;
Sampler2D m_Velocity;
Sampler2D m_PreviousSurface;
Sampler2D m_PreviousReservoirs;
/** For each lamp: 1 if it is new or has moved since the last frame. */
StructuredBuffer<int> m_MovedLamps;
/** For each lamp of the previous frame: its position in this one, or -1. */
StructuredBuffer<int> m_LampChanges;
uniform bool m_HistoryValid;
uniform float3 m_PreviousLocation;
uniform float3 m_PreviousForward;
uniform float2 m_JitterChange;
/** How many frames the choice of the past counts for at most. */
static const float MAX_COUNT = 20.0;

struct Output {
    float4 reservoir : SV_Target0;
    float4 surface : SV_Target1;
    /** The light of all lamps without shadows. */
    float4 light : SV_Target2;
    /** What the new choice alone says about how much of it arrives. */
    float4 visibility : SV_Target3;
}

/** Finds what the last frame knew about this surface point. */
Reservoir findPrevious(FullscreenVaryings input, Surface surface, float random) {
    Reservoir none = {};
    none.point.lamp = -1;
    int2 pixel = int2(input.position.xy);
    uint width;
    uint height;
    m_PreviousSurface.GetDimensions(width, height);
    float2 size = float2(width, height);
    float expectedDistance = dot(surface.position - m_PreviousLocation, m_PreviousForward);
    if (!m_HistoryValid || expectedDistance <= 0.0) {
        return none;
    }
    float2 place = (input.texCoord - m_Velocity.Load(int3(pixel, 0)).rg + m_JitterChange) * size;
    // Always taking the closest one would drag the choices along with the camera.
    int2 q = int2(floor(place + frac(random * float2(1.0, 73.0)) - 0.5));
    if (any(q < 0) || any(q >= int2(size))) {
        return none;
    }
    float4 other = m_PreviousSurface.Load(int3(q, 0));
    if (other.x <= 0.0 || abs(other.x - expectedDistance) > 0.02 * expectedDistance + 0.02
            || dot(unpackNormal(other.yz), surface.normal) < 0.8) {
        return none;
    }
    Reservoir result = unpackReservoir(m_PreviousReservoirs.Load(int3(q, 0)));
    if (result.point.lamp >= 0) {
        result.point.lamp = m_LampChanges[result.point.lamp];
        if (result.point.lamp < 0) {
            return none;
        }
    }
    return result;
}

[shader("fragment")]
Output traceFragment(FullscreenVaryings input) {
    int2 pixel = int2(input.position.xy);
    LitSurface lit = getLitSurface(pixel);
    Output output = {};
    output.reservoir = float4(-1.0, 0.0, 0.0, 0.0);
    output.surface = lit.surface.packed;
    if (!lit.surface.exists) {
        return output;
    }

    // The new choice looks at every lamp that reaches this place.
    float2 random = blueNoise(m_BlueNoise, pixel, m_Frame, 0);
    float choice = random.x;
    float moved = 0.0;
    LampLight total = {};
    float sum = 0.0;
    float chosenWeight = 0.0;
    int chosen = -1;
    LightRange lamps = findLamps(lit.surface);
    for (int i = 0; i < lamps.count; i++) {
        int lamp = lamps.getClusterIndex(i);
        LampLight light = getLampLight(lamp, lit);
        float weight = light.getWeight(lit);
        if (!(weight > 0.0)) {
            continue;
        }
        total.diffuse += light.diffuse;
        total.specular += light.specular;
        sum += weight;
        moved += m_MovedLamps[lamp] > 0 ? weight : 0.0;
        // What is left of the random number after a choice is just as random.
        float share = weight / sum;
        if (choice < share) {
            chosen = lamp;
            chosenWeight = weight;
            choice /= share;
        } else {
            choice = (choice - share) / max(1.0 - share, 1e-6);
        }
    }
    output.light = float4(total.diffuse, total.specular);

    float totalWeight = total.getWeight(lit);
    if (totalWeight <= 0.0) {
        output.visibility = 1.0; // no lamp reaches this place
        return output;
    }

    Reservoir result = {};
    result.point.lamp = -1;
    result.count = 1.0;
    sum = 0.0;
    if (chosen >= 0) {
        result.point = choosePoint(chosen, lit.surface, blueNoise(m_BlueNoise, pixel, m_Frame, 1));
        if (isVisible(result.point, lit.surface)) {
            sum = 1.0;
            output.visibility = getVisibility(getLampLight(chosen, lit), totalWeight / chosenWeight, total, lit);
        }
    }
    float2 random2 = blueNoise(m_BlueNoise, pixel, m_Frame, 2);
    Reservoir previous = findPrevious(input, lit.surface, random2.x);
    // Old choices say little about where moving lamps are visible now.
    previous.count = min(previous.count, MAX_COUNT * (1.0 - moved / totalWeight));
    if (previous.visible > 0.0 && (getLampLight(previous.point.lamp, lit).getWeight(lit) <= 0.0
            || !isVisible(previous.point, lit.surface))) {
        // Something has moved into its way. If this counted as darkness, light would get lost,
        // because lamps that become visible at the same time are not known yet.
        previous.count = 0.0;
    }
    if (previous.visible > 0.0 && previous.count > 0.0) {
        float share = previous.visible * previous.count;
        sum += share;
        if (random2.y * sum < share) {
            result.point = previous.point;
        }
    }
    result.count += previous.count;
    result.visible = sum / result.count;
    output.reservoir = result.pack();
    return output;
}
