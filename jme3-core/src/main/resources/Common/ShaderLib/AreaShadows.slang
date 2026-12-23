/**
 * The soft shadows of lights with a size, from the maps of LampShadows.java. Materials need the
 * defines AREA_LIGHTS and LAMP_SHADOWS with their parameters. AreaShadows.glsllib is the same in
 * GLSL and describes how it works. Change both together.
 */
module AreaShadows;

import Common.ShaderLib.Lights;
import Common.ShaderLib.AreaLights;
import Common.ShaderLib.LampShadows;

#if defined(AREA_LIGHTS) && defined(LAMP_SHADOWS) && defined(CLUSTERED_LIGHTS)
static const int SEARCH = 64;
static const int SAMPLES = 64;
// A place on the way from the surface to the light is described by the distance to the surface
// divided by that to the light. Objects outside of these limits are treated as if they were on
// the limit.
static const float CLOSEST = 0.05;
static const float FARTHEST = 5.0;
// The steps between these limits. Each is the same factor larger than the one before.
static const int LAYERS = 8;
static const float LAYER_SCALE = 1.52003069; // (LAYERS - 1) / log(FARTHEST / CLOSEST)

/** A surface and the light as seen from it. All vectors have the axes of the cube. */
struct View {
    int3 faces;        // the places of two faces each
    int missing;       // a bit for each face that was not rendered
    int size;          // of a face in texels
    int2 unit;         // the size of a unit of places in texels
    float texelSize;   // for a distance of 1
    float invNear;
    float smallest;    // the radius of the smallest filter for a distance of 1
    float3 position;   // of the surface, relative to the center of the light
    float distance;    // from there
    float3 plane;      // the normal of the surface
    float planeOffset; // of the surface along the normal
    float3 center;     // the middle of the flat shape that looks like the light
    float3 right;
    float3 up;
    bool isRound;
    float3 facing;     // the normal of this shape, away from the surface
    float height;      // of this shape above the surface along that normal
    float strictness;  // how close to a line surfaces have to be
};

/** Reads where the map is. Returns false if there is none. */
bool find(AreaLight light, float3 position, out View view) {
    view = {};
    if (light.shadowMap == 0) {
        return false;
    }
    float4 data0 = loadClusterLight(light.shadowMap - 1, 0);
    float4 sizes = loadClusterLight(light.shadowMap - 1, 1);
    float4 data2 = loadClusterLight(light.shadowMap - 1, 2);
    view.faces = int3(sizes.xyz);
    view.missing = int(data2.x) - 2;
    view.size = 1 << int(sizes.w) % 16;
    int width;
    int height;
    m_LampShadowMap.GetDimensions(width, height);
    view.unit = width / LAMP_SHADOW_UNITS;
    view.texelSize = 2.0 / (float(view.size) - 2.0 * max(11.0, float(view.size) / 32.0));
    view.invNear = 1.0 / abs(data0.w);
    view.smallest = 2.5 * min(1.0 / frac(sizes.w), 2.2) * view.texelSize;
    // The map can be older than the light.
    view.position = mul(LAMP_SHADOW_CUBE, position - light.center + data0.xyz);
    view.distance = length(view.position);
    if (view.distance * view.invNear <= 1.0) {
        return false;
    }
    AreaView seen = AreaView(light, position);
    if (!any(seen.color > 0.0)) {
        return false;
    }
    view.center = mul(LAMP_SHADOW_CUBE, seen.center);
    view.right = mul(LAMP_SHADOW_CUBE, seen.right);
    view.up = mul(LAMP_SHADOW_CUBE, seen.up);
    view.isRound = seen.isRound;
    view.facing = normalize(cross(view.right, view.up));
    view.height = dot(view.facing, view.center);
    if (view.height < 0.0) {
        view.facing = -view.facing;
        view.height = -view.height;
    }
    view.strictness = 4.0;
    return view.height > 1e-4 * view.distance;
}

/** Finds the face of a direction. Returns the direction with the axes of the face. */
float3 toFace(float3 direction, out int face, out float side) {
    float3 size = abs(direction);
    float3 result;
    if (size.x >= size.y && size.x >= size.z) {
        face = 0;
        result = direction.yzx;
    } else if (size.y >= size.z) {
        face = 2;
        result = direction.zxy;
    } else {
        face = 4;
        result = direction;
    }
    side = result.z < 0.0 ? -1.0 : 1.0;
    face += side < 0.0 ? 1 : 0;
    return result * float3(-side, 1.0, side);
}

/** Turns another vector in the same way. */
float3 turn(float3 vector, int face, float side) {
    return (face < 2 ? vector.yzx : face < 4 ? vector.zxy : vector) * float3(-side, 1.0, side);
}

/** Returns the first texel of a face, or false if it was not rendered. */
bool getTile(View view, int face, out int2 tile) {
    int tiles = view.faces[face >> 1];
    int place = (face & 1) == 0 ? tiles & 4095 : tiles >> 12;
    tile = int2(place & (LAMP_SHADOW_UNITS - 1), place / LAMP_SHADOW_UNITS) * view.unit;
    return (view.missing >> face & 1) == 0;
}

/** Returns a point of the light, from a direction and a distance in a circle with a radius of 1. */
float2 toShape(View view, float radius, float2 point) {
    if (view.isRound) {
        return point * radius;
    }
    // From rings to square rings with the same area.
    float2 size = abs(point);
    float ratio = min(size.x, size.y) / max(size.x, size.y);
    ratio *= 1.27323954 - 0.27323954 * ratio * ratio; // about atan(ratio) * 4 / pi
    return (size.x > size.y ? float2(1.0, ratio) : float2(ratio, 1.0)) * sign(point) * radius;
}

/** Returns a vector in the circle in which the smallest filter reads. */
float3 getSmall(View view, float2x3 axes, float2 direction, int i) {
    return mul(direction, axes)
            * (sqrt(frac(float(i) * 0.4142135624 + 0.5)) * view.smallest * view.distance);
}

/** Two directions that are different for each sample. The first are those of a golden spiral. */
static const float4 FIRST_DIRECTIONS = float4(1.0, 0.0, -1.0, 0.0);
float4 getNext(float4 directions) {
    return float4(directions.x * -0.73736888 - directions.y * 0.67549029,
            directions.x * 0.67549029 - directions.y * 0.73736888,
            directions.z * -0.90525315 + directions.w * 0.42487260,
            directions.z * -0.42487260 - directions.w * 0.90525315);
}

float2x3 getAxes(float3 direction) {
    float3 side = normalize(abs(direction.y) < 0.9 * length(direction) ? float3(direction.z, 0.0, -direction.x)
            : float3(0.0, -direction.z, direction.y));
    return float2x3(side, cross(normalize(direction), side));
}

/**
 * Finds out in which layers there are objects between the surface and the light.
 *
 * @param firstLayer receives the first layer to look at, with one more than needed
 * @param lastLayer receives the last one
 * @return about how many samples found an object, less for those that only hide the edge of
 *     the light
 */
float findBlockers(View view, out int firstLayer, out int lastLayer) {
    float found = 0.0;
    firstLayer = LAYERS;
    lastLayer = 0;
    float invWidth = 1.0 / dot(view.right, view.right);
    float invHeight = 1.0 / dot(view.up, view.up);
    float3 center = view.position + view.center;
    float slack = view.planeOffset - dot(view.plane, view.position) + 0.7 * view.texelSize * view.distance;
    float place = CLOSEST;
    float4 directions = FIRST_DIRECTIONS;
    for (int i = 0; i < SEARCH; i++, directions = getNext(directions)) {
        // Many places close to the surface, and few close to the light, where objects have
        // large shadows. Together they are even in logarithms.
        place *= place < FARTHEST / 32.3492 ? 32.3492 : 0.323492;
        // Most of them at the edge, because objects first hide that.
        float radius = sqrt(sqrt((float(i) + 0.5) / float(SEARCH)));
        float2 point = toShape(view, radius, directions.xy);
        int face;
        float side;
        float3 way = view.position + (center + view.right * point.x + view.up * point.y) * place;
        float3 direction = toFace(way, face, side);
        int2 tile;
        if (!getTile(view, face, tile)) {
            // Not rendered yet, so it could hide the light anywhere.
            firstLayer = 0;
            lastLayer = LAYERS - 1;
            found += 1.0;
            continue;
        }
        float2 texel = direction.xy / (direction.z * view.texelSize) + float(view.size) * 0.5;
        texel = clamp(texel, 0.0, float2(float(view.size) - 1.0));
        float depth = m_LampShadowMap.Load(int3(tile + int2(texel), 0)).r;
        // The line goes through a texel somewhere, so this can be off by half of one.
        float3 surface = way / (direction.z * (1.0 - depth * LAMP_SHADOW_DEPTH) * view.invNear);
        float3 toSurface = surface - view.position;
        float part = dot(view.facing, toSurface) / view.height;
        if (dot(view.plane, toSurface) <= slack || part <= 1e-3 || part >= 0.999) {
            continue;
        }
        // Where the line through this surface meets the light.
        float3 hit = toSurface / part - view.center;
        float2 onLight = abs(float2(dot(hit, view.right) * invWidth, dot(hit, view.up) * invHeight));
        float closeness = clamp(part / (1.0 - part), CLOSEST, FARTHEST);
        float2 more = view.smallest * view.distance / closeness * sqrt(float2(invWidth, invHeight));
        onLight /= 1.0 + more;
        float outwards = view.isRound ? length(onLight) : max(onLight.x, onLight.y);
        if (outwards > 1.0) {
            continue;
        }
        int layer = int(clamp(log(closeness / CLOSEST) * LAYER_SCALE + 0.5, 0.0,
                float(LAYERS) - 0.5));
        firstLayer = min(firstLayer, max(layer - 1, 0));
        lastLayer = max(lastLayer, min(layer + 1, LAYERS - 1));
        found += min(4.0 - 4.0 * outwards, 1.0);
    }
    return found;
}

/**
 * Looks at 2x2 texels around a direction.
 *
 * @param toPlace a point on a line from the surface to the light
 * @param closeness how close to the light this point is
 * @param away how far a surface has to be above this one to count
 * @return how much of them is near this point and hides the light, as a smooth value, how much
 *     of them is anywhere between the surface and the light, and how close to the light that is,
 *     or 0 if there is none
 */
float3 getHidden(View view, float3 toPlace, float closeness, float away) {
    int face;
    float side;
    float3 direction = toFace(toPlace, face, side);
    int2 tile;
    if (!getTile(view, face, tile)) {
        return float3(1.0, 1.0, 0.0);
    }
    float2 texel = direction.xy / (direction.z * view.texelSize) + float(view.size) * 0.5 - 0.5;
    float2 first = clamp(floor(texel), 0.0, float2(float(view.size) - 2.0));
    float2 part = clamp(texel - first, 0.0, 1.0);
    float4 inverse = gatherLampShadow(tile + int2(first)) * view.invNear;
    float2 start = (first + 0.5 - float(view.size) * 0.5) * view.texelSize;
    float4 x = start.x + float4(0.0, 1.0, 1.0, 0.0) * view.texelSize;
    float4 y = start.y + float4(1.0, 1.0, 0.0, 0.0) * view.texelSize;

    // Above the plane of the surface
    float3 v = turn(view.plane, face, side);
    float4 blocks = step(view.planeOffset * inverse, v.x * x + v.y * y + v.z - 1e-7);
    // Between the surface and the light. The smallest filter also reaches other surfaces next to
    // this one, such as a wall on the ground. These only count further up.
    v = turn(view.facing, face, side);
    float4 up = v.x * x + v.y * y + v.z - dot(view.facing, view.position) * inverse;
    float4 height = view.height * inverse;
    blocks *= step(max(away * inverse, 1e-3 * height), up) * step(up, 0.999 * height);
    blocks *= float4(1.0 - part.x, part.x, part.x, 1.0 - part.x) * float4(part.y, part.y, 1.0 - part.y, 1.0 - part.y);
    float sum = dot(blocks, float4(1.0, 1.0, 1.0, 1.0));
    if (sum < 1e-4) {
        return 0.0;
    }
    float4 values = clamp(up / max(height - up, 1e-3 * height), CLOSEST, FARTHEST);
    // From the side of the light, surfaces hide what is behind them, so those count from further
    // away. This is about the logarithm of the ratio, as long as it is small.
    float4 ratio = values / closeness;
    ratio -= 1.0 / ratio;
    float4 near = clamp(1.1 - view.strictness * max(0.3 * ratio, -0.75 * ratio), 0.0, 1.0);
    return float3(dot(blocks, near), sum, dot(blocks, values) / sum);
}

/**
 * Returns whether a line goes through a surface between two places, as a smooth value. At the
 * first it is behind the surface, seen from the light, and at the second in front of it. This
 * also finds surfaces that are not near to any of the places, so shadows are dark inside.
 *
 * @param first the place on the line, and what getHidden() returns there
 * @param second the same closer to the light
 */
float getCrossing(float4 first, float4 second) {
    if (first.w <= 0.0 || second.w <= 0.0) {
        return 0.0;
    }
    float behind = clamp((first.w / first.x - 1.0) * 8.0 + 0.5, 0.0, 1.0);
    float before = clamp((second.x / second.w - 1.0) * 8.0 + 0.5, 0.0, 1.0);
    // Two surfaces with a large gap are not one.
    float gap = max(first.w / second.w, second.w / first.w);
    return first.z * second.z * behind * before * clamp(5.0 - gap, 0.0, 1.0);
}

/**
 * Returns how much of the light reaches a surface, from 0 to 1. The first value is for diffuse
 * light, the second one for reflections.
 *
 * @param light in the world, from readAreaLight()
 * @param position in the world
 * @param meshNormal without a normal map
 * @param normal with a normal map
 * @param toCamera the direction to the camera, with a length of 1
 * @param roughness perceptual
 * @param error how far the position can be wrong, in world units
 */
public float2 getAreaShadow(AreaLight light, float3 position, float3 meshNormal, float3 normal, float3 toCamera,
        float roughness, float error) {
    View view;
    if (!find(light, position, view)) {
        return 1.0;
    }
    view.plane = mul(LAMP_SHADOW_CUBE, meshNormal);
    // Rounding, and that of the map
    error += view.distance * (3e-4 + 0.15 * view.texelSize) + max(length(position), length(light.center)) * 6e-7;
    view.planeOffset = dot(view.plane, view.position) + error;

    float2x3 axes = getAxes(view.position);
    int firstLayer;
    int lastLayer;
    float found = findBlockers(view, firstLayer, lastLayer);
    if (found <= 0.0) {
        return 1.0;
    }

    normal = mul(LAMP_SHADOW_CUBE, normal);
    float3 reflected = reflect(-(mul(LAMP_SHADOW_CUBE, toCamera)), normal);
    // How narrow reflections are. There have to be enough samples in them.
    float alpha = max(roughness * roughness, 1e-3);
    float visibleSize = length(cross(view.right, view.up)) * 4.0 * view.height
            / pow(dot(view.center, view.center), 1.5);
    float sharpness = min(0.5 / (alpha * alpha), 14.0 / max(visibleSize, 1e-3));

    float2 sum = 0.0;
    float2 weights = 0.0;
    float3 center = view.position + view.center;
    float4 directions = FIRST_DIRECTIONS;
    for (int i = 0; i < SAMPLES; i++, directions = getNext(directions)) {
        float2 point = toShape(view, sqrt((float(i) + 0.5) / float(SAMPLES)),
                directions.xy);
        float3 onLight = view.right * point.x + view.up * point.y;
        float3 toLight = view.center + onLight;
        float invDistance = rsqrt(dot(toLight, toLight));
        // How much light comes from this part.
        float amount = invDistance * invDistance * invDistance;
        float2 weight = float2(max(dot(normal, toLight) * invDistance, 1e-3),
                pow(max(dot(reflected, toLight) * invDistance, 0.0), sharpness) + 1e-4) * amount;
        float3 small = getSmall(view, axes, directions.zw, i);
        float away = length(small);
        // Each line starts at other places within the layers, so that these can't be seen.
        float shift = frac(float(i) * 0.7548776662) - 0.5;
        float hidden = 0.0;
        float4 last = float4(0.0);
        for (int k = firstLayer; k <= lastLayer && hidden < 0.99; k++) {
            float closeness = CLOSEST * exp((float(k) + shift) / LAYER_SCALE);
            float3 result = getHidden(view, view.position + small + (center + onLight) * closeness,
                    closeness, away);
            hidden = max(hidden, result.x);
            if (result.z > 0.0 && hidden < 0.99) {
                // There is a surface, but closer or farther away than the line is here.
                float other = sqrt(closeness * result.z);
                float3 second = getHidden(view, view.position + small + (center + onLight) * other,
                        other, away);
                hidden = max(hidden, second.x);
                bool isBehind = result.z > closeness;
                float4 a = float4(closeness, result);
                float4 b = float4(other, second);
                hidden = max(hidden, max(getCrossing(isBehind ? a : b, isBehind ? b : a),
                        getCrossing(last, isBehind ? a : b)));
                last = isBehind ? b : a;
            } else {
                if (result.y < 0.999 && last.w > last.x && hidden < 0.99) {
                    // The line has left what it was behind, through a surface or past its edge.
                    float other = sqrt(last.x * closeness);
                    float3 second = getHidden(view, view.position + small + (center + onLight) * other,
                            other, away);
                    hidden = max(hidden, max(second.x, getCrossing(last, float4(other, second))));
                }
                last = float4(closeness, result);
            }
        }
        sum += weight * (1.0 - min(1.25 * hidden, 1.0));
        weights += weight;
    }
    // A bit less light, so that a few wrong lines don't light a full shadow. With few hits, only a
    // part of the shadow, so that it does not begin suddenly.
    return lerp(1.0, max(sum / weights * 1.03 - 0.03, 0.0), min(found, 1.0));
}
#elif defined(AREA_LIGHTS) && defined(CLUSTERED_LIGHTS)
/** Without shadows, all light arrives. */
public float2 getAreaShadow(AreaLight light, float3 position, float3 meshNormal, float3 normal, float3 toCamera,
        float roughness, float error) {
    return 1.0;
}
#endif
