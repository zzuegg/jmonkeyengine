/**
 * Combines the choice of a pixel with those of its neighbors, and turns it into the part of the
 * light of all lamps that arrives.
 */
import Common.ShaderLib.Fullscreen;
import Common.ShaderLib.RayTracing;
import Common.MatDefs.RayTracing.LampSampling;
import Common.MatDefs.RayTracing.Surface;

Sampler2D m_BlueNoise;
uniform int m_Frame;
Sampler2D m_Reservoirs;
Sampler2D m_Surfaces;
Sampler2D m_Light;
/** What the new choices alone say about the light that arrives. */
Sampler2D m_FreshVisibility;

static const int NEIGHBORS = 2;
/** How far away neighbors are at most, in pixels. */
static const float RADIUS = 16.0;
/**
 * How much the new choice of a pixel counts next to the shared one. The new ones differ evenly
 * from pixel to pixel, so they are best where most lamps are visible. The shared ones are best
 * where many are hidden. The average has less noise than both.
 */
static const float FRESH_PART = 0.5;

/** Only rounding errors get this far. */
static const float LIMIT = 16.0;

/** Returns how likely another pixel chooses a lamp. */
float getChance(int lamp, LitSurface other, int2 pixel) {
    return getChance(getLampLight(lamp, other), unpackLight(m_Light.Load(int3(pixel, 0))), other);
}

[shader("fragment")]
float4 resolveFragment(FullscreenVaryings input) : SV_Target0 {
    int2 pixel = int2(input.position.xy);
    LitSurface lit = getLitSurface(pixel);
    if (!lit.surface.exists) {
        return 1.0;
    }
    uint width;
    uint height;
    m_Surfaces.GetDimensions(width, height);
    float4 total = unpackLight(m_Light.Load(int3(pixel, 0)));
    if (!any(total > 0.0)) {
        return 1.0; // no lamp reaches this place
    }

    float4 rest = m_FreshVisibility.Load(int3(pixel, 0)) * FRESH_PART;

    Reservoir own = unpackReservoir(m_Reservoirs.Load(int3(pixel, 0)));
    LampPoint chosen = own.point;
    float4 light = getLampLight(chosen.lamp, lit);
    float weight = own.visible > 0.0 ? getChance(light, total, lit) : 0.0;

    float sum = own.visible * own.count;
    int source = -1;
    float2 random = blueNoise(m_BlueNoise, pixel, m_Frame, 3);
    float choice = random.y;
    int2 places[NEIGHBORS];
    float counts[NEIGHBORS];
    for (int i = 0; i < NEIGHBORS; i++) {
        // Spread around the pixel.
        float angle = (random.x + float(i) / float(NEIGHBORS)) * 6.28318530718;
        float distance = sqrt((float(i) + frac(random.x * 7.0 + 0.5)) / float(NEIGHBORS)) * RADIUS + 1.0;
        int2 q = pixel + int2(round(float2(cos(angle), sin(angle)) * distance));
        places[i] = q;
        counts[i] = 0.0;
        if (any(q < 0) || q.x >= int(width) || q.y >= int(height)) {
            continue;
        }
        float4 packed = m_Surfaces.Load(int3(q, 0));
        if (packed.x <= 0.0 || abs(packed.x - lit.surface.packed.x) > 0.05 * lit.surface.packed.x
                || dot(unpackNormal(packed.yz), lit.surface.normal) < 0.9) {
            continue;
        }
        Reservoir reservoir = unpackReservoir(m_Reservoirs.Load(int3(q, 0)));
        counts[i] = reservoir.count;
        if (reservoir.visible <= 0.0) {
            continue;
        }
        float4 otherLight = getLampLight(reservoir.point.lamp, lit);
        float otherWeight = getChance(otherLight, total, lit);
        // How often the neighbor chooses this lamp, compared with this pixel.
        LitSurface other = getLitSurface(q);
        float weightThere = getChance(reservoir.point.lamp, other, q);
        if (weightThere <= 0.0) {
            continue;
        }
        float share = otherWeight * reservoir.visible / weightThere * reservoir.count;
        sum += share;
        float part = sum > 0.0 ? share / sum : 0.0;
        if (choice < part) {
            choice /= part;
            chosen = reservoir.point;
            light = otherLight;
            weight = otherWeight;
            source = i;
        } else {
            choice = (choice - part) / max(1.0 - part, 1e-6);
        }
    }
    if (weight <= 0.0 || (source >= 0 && !isVisible(chosen, lit.surface))) {
        return rest;
    }
    // Only the pixels that could have chosen this lamp count. Without that, shadows of one lamp
    // would darken the surroundings.
    float chance = weight * own.count;
    float sourceWeight = weight;
    for (int i = 0; i < NEIGHBORS; i++) {
        if (counts[i] > 0.0) {
            LitSurface other = getLitSurface(places[i]);
            float otherWeight = getChance(chosen.lamp, other, places[i]);
            if (i == source) {
                sourceWeight = otherWeight;
            } else if (otherWeight > 0.0 && !isVisible(chosen, other.surface)) {
                otherWeight = 0.0;
            }
            chance += otherWeight * counts[i];
        }
    }
    float times = sum * sourceWeight / (weight * chance);
    // What one lamp says about all of them. The average is between 0 and 1, but a lamp with a
    // strong color has to stand for others too, so the numbers of its colors are higher.
    return rest + min(getParts(light, total) * times, LIMIT) * (1.0 - FRESH_PART);
}
