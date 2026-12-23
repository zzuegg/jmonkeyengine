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
/** For each lamp: how much it has changed since the last frame, from 0 to 1 for new or moved ones. */
StructuredBuffer<float> m_ChangedLamps;
/** For each lamp of the previous frame: its position in this one, or -1. */
StructuredBuffer<int> m_LampChanges;
uniform bool m_HistoryValid;
uniform float3 m_PreviousLocation;
uniform float3 m_PreviousForward;
uniform float2 m_JitterChange;
/** How many frames the choice of the past counts for at most. */
static const float MAX_COUNT = 10.0;

struct Output {
    float4 reservoir : SV_Target0;
    /** What the denoiser needs, and in alpha the brightness of the diffuse light in 'light'. */
    float4 surface : SV_Target1;
    /** The light of all lamps without shadows, packed. */
    float4 light : SV_Target2;
    /** What the new choices alone say about how much of it arrives. */
    float4 visibility : SV_Target3;
}

/**
 * Finds what the last frame knew about this surface point.
 *
 * @param brightness receives the diffuse light of all lamps at that time
 */
Reservoir findPrevious(FullscreenVaryings input, Surface surface, float random, inout float brightness) {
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
    brightness = other.w;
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

    // The new choices look at every lamp that reaches this place. Each color and the reflections
    // choose a lamp of their own, so each of them only has to know if its lamp is visible. Most
    // of the time all choose the same one, because they use the same random number.
    float2 random = blueNoise(m_BlueNoise, pixel, m_Frame, 0);
    float4 choice = random.x;
    float4 total = 0.0;
    int4 chosen = -1;
    float unchanged = 0.0;
    LightRange lamps = findLamps(lit.surface);
    for (int i = 0; i < lamps.count; i++) {
        int lamp = lamps.getClusterIndex(i);
        float4 light = getLampLight(lamp, lit);
        if (!any(light > 0.0)) {
            continue;
        }
        total += light;
        unchanged += dot(light.rgb, 1.0 / 3.0) * (1.0 - m_ChangedLamps[lamp]);
        // What is left of the random number after a choice is just as random.
        float4 share = getParts(light, total);
        bool4 isChosen = choice < share;
        chosen = select(isChosen, lamp, chosen);
        choice = select(isChosen, choice / max(share, 1e-20), (choice - share) / max(1.0 - share, 1e-6));
    }
    output.light = packLight(total);
    float brightness = dot(total.rgb, 1.0 / 3.0);
    output.surface.w = min(brightness, 65000.0);
    if (!any(total > 0.0)) {
        output.visibility = 1.0; // no lamp reaches this place
        return output;
    }

    float2 place = blueNoise(m_BlueNoise, pixel, m_Frame, 1);
    LampPoint points[4];
    float4 visibility = 0.0;
    for (int i = 0; i < 4; i++) {
        if (chosen[i] < 0) {
            continue;
        }
        int same = 0;
        while (chosen[same] != chosen[i]) {
            same++;
        }
        if (same < i) {
            points[i] = points[same];
            visibility[i] = visibility[same];
        } else {
            points[i] = choosePoint(chosen[i], lit.surface, place);
            visibility[i] = isVisible(points[i], lit.surface) ? 1.0 : 0.0;
        }
    }

    // One of the visible ones is remembered.
    Reservoir result = {};
    result.point.lamp = -1;
    result.count = 1.0;
    float4 importance = getImportance(total, lit) * visibility;
    float sum = dot(importance, 1.0);
    float rest = random.y * sum;
    for (int i = 0; i < 4; i++) {
        if (importance[i] > 0.0) {
            result.point = points[i];
            rest -= importance[i];
            if (rest < 0.0) {
                break;
            }
        }
    }
    // Colors that no lamp has get what their neighbors have.
    output.visibility = select(total > 0.0, visibility, sum);

    float2 random2 = blueNoise(m_BlueNoise, pixel, m_Frame, 2);
    float brightnessBefore = 0.0;
    Reservoir previous = findPrevious(input, lit.surface, random2.x, brightnessBefore);
    // Old choices are wrong about light that is new and about light that is gone. They would count
    // up to ten times as much as the new ones, so even a small change makes them count much less.
    // The brightness of neighbors differs a little even if nothing has changed.
    float same = saturate(min(unchanged / max(brightness, 1e-20), 1.1 * unchanged / max(brightnessBefore, 1e-20)));
    previous.count = min(previous.count, MAX_COUNT * pow(same, 8.0));
    if (previous.visible > 0.0 && (getChance(getLampLight(previous.point.lamp, lit), total, lit) <= 0.0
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
