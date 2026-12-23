#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"
#ifdef ATMOSPHERE
    #import "Common/MatDefs/Atmosphere/AerialPerspective.glsllib"
    uniform float m_PlanetRadius;
#endif

// Shades the ocean from the results of the surface pass, over the scene
// rendered so far. Light follows the conventions of the engine's other
// materials: a white surface facing a light has the color of that light.

#import "Common/ShaderLib/Depth.glsllib"

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
uniform sampler2D m_Surface;
uniform sampler2D m_SurfaceDistance;
uniform samplerCube m_SkyMap;
uniform sampler2D m_FoamMap;
uniform sampler2DArray m_Displacement;
uniform sampler2DArray m_Derivatives;
#ifdef REFLECT_OBJECTS
uniform sampler2D m_ReflectionMap;
uniform sampler2D m_ReflectionDepth;
uniform sampler2D m_ReflectionCoverage;
uniform mat4 m_ReflectionViewProjection;
uniform mat4 m_ReflectionInverse;
#endif

#ifdef SUN_LIGHT_MAP
    #import "Common/ShaderLib/SunLightMap.glsllib"
#endif

#ifdef SHADOWS
const int SHADOW_CASCADES = 3;
const int SHADOW_STEPS = 12;
uniform sampler2DShadow m_ShadowMap;
uniform sampler2D m_SeaShadowMap;
uniform float m_ShadowMapSize;
uniform vec3 m_ShadowOrigin;
uniform vec3 m_ShadowAcross;
uniform vec3 m_ShadowUp;
uniform vec2 m_ShadowDepth;
uniform vec4 m_ShadowCascades[SHADOW_CASCADES];
#endif

uniform int m_CascadeCount;
uniform vec4 m_CascadeScales;
uniform vec4 m_CascadeOffsetsX;
uniform vec4 m_CascadeOffsetsZ;
uniform vec3 m_GridOrigin;

uniform vec3 m_EyePosition;
uniform vec3 m_RayCorner;
uniform vec3 m_RayAcross;
uniform vec3 m_RayUp;
uniform vec2 m_NearFar;
uniform mat4 m_SceneViewProjection;

uniform int m_Submersion;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec3 m_Absorption;
uniform vec3 m_Scattering;
uniform float m_WaveHeight;
uniform float m_RefractionStrength;
uniform float m_ShoreFoamDepth;
uniform float m_FoamScale;
uniform float m_HazeDistance;
uniform float m_SkyMapSize;
uniform float m_CausticsStrength;
uniform float m_Resolution;

varying vec2 texCoord;

const float PI = 3.14159265359;
const float INFINITE = 1e9;
const float WATER_IOR = 1.333;
const float FOAM_ALBEDO = 0.75;

vec3 rayThrough(vec2 uv) {
    return m_RayCorner + uv.x * m_RayAcross + uv.y * m_RayUp;
}

vec2 pixelCenter(vec2 uv) {
    vec2 size = vec2(textureSize(m_Surface, 0));
    return (floor(uv * size) + 0.5) / size;
}

// Distance from the eye to the opaque scene
float sceneDistance(vec2 uv) {
    // Between two pixels, a blend of their depths would be the depth of nothing.
    uv = pixelCenter(uv);
    float depth = fetchTextureSample(m_DepthTexture, uv, 0).r;
    if (Depth_isBackground(depth)) {
        return INFINITE;
    }
    return Depth_toDistance(depth) * length(rayThrough(uv));
}

// Color of the scene at a distance found by sceneDistance. Next to the edge of
// an object, this doesn't blend it with what is behind it.
vec3 sceneAt(vec2 uv, float d) {
    vec2 size = vec2(textureSize(m_Surface, 0));
    vec2 corner = floor(uv * size - 0.5) + 0.5;
    float closest = d;
    float farthest = d;
    for (int i = 0; i < 4; i++) {
        float other = sceneDistance((corner + vec2(float(i % 2), float(i / 2))) / size);
        closest = min(closest, other);
        farthest = max(farthest, other);
    }
    if (farthest > 1.1 * closest) {
        uv = pixelCenter(uv);
    }
    return getColor(m_Texture, uv).rgb;
}

vec3 sky(vec3 direction, float spread) {
    float lod = max(log2(spread * m_SkyMapSize), 0.0);
    return textureLod(m_SkyMap, direction, lod).rgb;
}

vec3 ambientSky() {
    return textureLod(m_SkyMap, vec3(0.0, 1.0, 0.0), log2(m_SkyMapSize) - 1.0).rgb;
}

// Color of something after a stretch of air
vec3 throughAir(vec3 color, vec2 uv, float d) {
    #ifdef ATMOSPHERE
        vec4 air = AerialPerspective_sample(uv, d);
        color = color * air.a + air.rgb;
    #endif
    return color;
}

// The scene as it looks without the air that was added to it
vec3 withoutAir(vec3 color, vec2 uv, float d) {
    #ifdef ATMOSPHERE
        vec4 air = AerialPerspective_sample(uv, d);
        color = max(color - air.rgb, vec3(0.0)) / max(air.a, 0.05);
    #endif
    return color;
}

// (1 - exp(-rate * d)) / rate, also for a rate near zero
vec3 integrate(vec3 rate, float d) {
    vec3 x = rate * d;
    vec3 series = vec3(d) * (1.0 - 0.5 * x);
    vec3 exact = (1.0 - exp(-x)) / (sign(rate) * max(abs(rate), vec3(1e-6)));
    return mix(exact, series, lessThan(abs(x), vec3(0.01)));
}

// The sun's direction below the surface
vec3 sunInWater() {
    return -refract(-m_SunDirection, vec3(0.0, 1.0, 0.0), 1.0 / WATER_IOR);
}

float sunVisible() {
    return smoothstep(-0.05, 0.05, m_SunDirection.y);
}

// Share of the sunlight that gets through the clouds above a point
float throughClouds(vec3 point) {
    #ifdef SUN_LIGHT_MAP
        vec3 fromEye = point - m_EyePosition;
        return SunLightMap_getLight(fromEye, abs(fromEye.y) / max(length(fromEye), 1e-6));
    #else
        return 1.0;
    #endif
}

#ifdef SHADOWS
float shadowTap(int cascade, vec2 uv, float depth) {
    return textureLod(m_ShadowMap, vec3((uv.x + float(cascade)) / float(SHADOW_CASCADES), uv.y, depth), 0.0);
}
#endif

// Share of the sunlight that reaches a point at the surface. Objects in the way
// block it with a soft edge if smoothly is set.
float sunlit(vec3 point, bool smoothly) {
    float light = 1.0;
    #ifdef SHADOWS
        vec3 p = point - m_ShadowOrigin;
        vec2 seen = vec2(dot(p, m_ShadowAcross), dot(p, m_ShadowUp));
        float depth = min(dot(p, m_SunDirection) * m_ShadowDepth.x + m_ShadowDepth.y, 0.9999);
        float remaining = 1.0;
        light = 0.0;
        for (int i = 0; i < SHADOW_CASCADES && remaining > 0.0; i++) {
            vec2 uv = seen * m_ShadowCascades[i].xy + m_ShadowCascades[i].zw;
            vec2 off = abs(uv * 2.0 - 1.0);
            // Each map fades into the next one, and the last one into sunlight.
            float share = remaining * (1.0 - smoothstep(0.8, 0.97, max(off.x, off.y)));
            if (share > 0.0) {
                float found;
                if (smoothly) {
                    vec4 around = vec4(0.4, 1.2, -0.4, -1.2) / m_ShadowMapSize;
                    found = 0.25 * (shadowTap(i, uv + around.xy, depth) + shadowTap(i, uv + around.yz, depth)
                            + shadowTap(i, uv + around.zw, depth) + shadowTap(i, uv + around.wx, depth));
                } else {
                    found = shadowTap(i, uv, depth);
                }
                light += share * found;
                remaining -= share;
            }
        }
        light += remaining;
    #endif
    return light * throughClouds(point);
}

#ifdef SHADOWS
// Where the sunlight that gets to a point in the water passes through the calm
// sea, as seen from the sun
vec2 entryToward(vec3 point) {
    float depth = max(m_GridOrigin.y - point.y, 0.0);
    vec3 sun = sunInWater();
    vec3 p = point + sun * (depth / max(sun.y, 0.3)) - m_ShadowOrigin;
    return vec2(dot(p, m_ShadowAcross), dot(p, m_ShadowUp));
}

// Share of sunlight that gets through the calm sea around a place
float sunlitArea(vec2 entry, float width) {
    float light = 0.0;
    float remaining = 1.0;
    for (int i = 0; i < SHADOW_CASCADES && remaining > 0.0; i++) {
        vec4 cascade = m_ShadowCascades[i];
        vec2 uv = entry * cascade.xy + cascade.zw;
        float blur = width * cascade.x;
        // Blurring must not mix in the map next to this one.
        vec2 off = abs(uv * 2.0 - 1.0) + 2.0 * blur;
        float share = remaining * (1.0 - smoothstep(0.7, 0.95, max(off.x, off.y)));
        if (share > 0.0) {
            float lod = max(log2(blur * m_ShadowMapSize), 0.0);
            light += share * textureLod(m_SeaShadowMap,
                    vec2((uv.x + float(i)) / float(SHADOW_CASCADES), uv.y), lod).r;
            remaining -= share;
        }
    }
    return light + remaining;
}
#endif

// Share of the sunlight that reaches a point below the surface
float sunlitBelow(vec3 point) {
    float light = throughClouds(point);
    #ifdef SHADOWS
        light *= sunlitArea(entryToward(point), 0.0);
    #endif
    return light;
}

// Share of the sunlight that reaches the water along a stretch of the view ray,
// weighted by how much of it gets to the eye
float sunlitAlong(vec3 start, vec3 direction, float d) {
    float light = 1.0;
    #ifdef SHADOWS
        vec3 extinction = m_Absorption + m_Scattering;
        float rate = min(extinction.x, min(extinction.y, extinction.z)) * (1.0 - min(direction.y, 0.0));
        float used = 1.0 - exp(-rate * d);
        light = 0.0;
        vec2 from = entryToward(start);
        for (int i = 1; i <= SHADOW_STEPS; i++) {
            float share = min(float(i) / float(SHADOW_STEPS) * used, 0.99);
            vec2 to = entryToward(start - direction * log(1.0 - share) / rate);
            light += sunlitArea(0.5 * (from + to), distance(from, to));
            from = to;
        }
        light /= float(SHADOW_STEPS);
    #endif
    // Clouds are much larger than the distance that light gets through water.
    return light * throughClouds(start);
}

// Light that the water scatters toward the eye over a stretch of the view ray.
// startDepth is the depth below the surface where the stretch starts.
// lit is the share of the sunlight that reaches this water.
vec3 scatteredLight(float startDepth, vec3 direction, float d, float lit) {
    vec3 extinction = m_Absorption + m_Scattering;
    vec3 sun = sunInWater();
    float toward = max(dot(direction, sun), 0.0);
    // Water scatters mostly forward, so it glows around the sun.
    float phase = 0.25 + 1.5 * pow(toward, 12.0);

    float sunPath = 1.0 / max(sun.y, 0.3);
    vec3 sunLight = m_SunColor.rgb * sunVisible() * lit * phase * exp(-extinction * startDepth * sunPath)
            * integrate(extinction * max(1.0 - direction.y * sunPath, 0.02), d);
    float skyPath = 1.2;
    vec3 skyLight = ambientSky() * 0.5 * exp(-extinction * startDepth * skyPath)
            * integrate(extinction * max(1.0 - direction.y * skyPath, 0.02), d);
    return m_Scattering * (sunLight + skyLight);
}

// Light from the scene below the surface, after passing through the water
vec3 throughWater(vec3 color, float depth, float d) {
    return color * exp(-(m_Absorption + m_Scattering) * (d + max(depth, 0.0)));
}

// Average Fresnel reflectance of a rough surface (Bruneton et al. 2010)
float roughFresnel(float cosView, float deviation) {
    return 0.02 + 0.98 * pow(1.0 - cosView, 5.0 * exp(-2.69 * deviation))
            / (1.0 + 22.7 * pow(deviation, 1.5));
}

float exactFresnel(float cosIn, float cosOut, float ior) {
    float s = (ior * cosIn - cosOut) / (ior * cosIn + cosOut);
    float p = (ior * cosOut - cosIn) / (ior * cosOut + cosIn);
    return 0.5 * (s * s + p * p);
}

// Slope of the surface, without waves shorter than a length
vec2 smoothSlope(vec2 point, float smallest) {
    vec2 slope = vec2(0.0);
    for (int i = 0; i < m_CascadeCount; i++) {
        vec2 uv = point * m_CascadeScales[i] + vec2(m_CascadeOffsetsX[i], m_CascadeOffsetsZ[i]);
        float lod = max(log2(smallest * m_CascadeScales[i] * m_Resolution), 0.0);
        slope += textureLod(m_Derivatives, vec3(uv, float(i)), lod).xy;
    }
    return slope;
}

// How much brighter the waves make the sunlight at a point below the surface:
// the inverse of how much they stretch the area that the light falls on.
// pixelSize is the size of a pixel at the point.
float caustics(vec3 point, float pixelSize) {
    float depth = m_GridOrigin.y - point.y;
    if (m_CausticsStrength <= 0.0 || depth <= 0.0) {
        return 1.0;
    }
    vec3 sun = sunInWater();
    // The size of the sun blurs the pattern with depth.
    float blur = max(max(pixelSize, 0.03 * depth), 0.06);
    vec2 entry = point.xz - m_GridOrigin.xz + sun.xz / max(sun.y, 0.3) * depth;
    // A slope turns light by about 1 - 1 / 1.333 of its angle.
    float bend = 0.25 * depth;
    entry += bend * smoothSlope(entry, blur);
    vec2 center = smoothSlope(entry, blur);
    vec2 alongX = (smoothSlope(entry + vec2(blur, 0.0), blur) - center) / blur;
    vec2 alongZ = (smoothSlope(entry + vec2(0.0, blur), blur) - center) / blur;
    float area = abs((1.0 - bend * alongX.x) * (1.0 - bend * alongZ.y) - bend * bend * alongX.y * alongZ.x);
    float light = min(1.15 / (area + 0.15), 5.0);
    float shallow = clamp(depth * 4.0, 0.0, 1.0);
    return mix(1.0, light, m_CausticsStrength * shallow * sunVisible() * sunlitBelow(point));
}

// Reflection of the sun by waves that are too small to see. The slopes of a sea
// are normally distributed, so this is a Beckmann distribution.
vec3 sunGlitter(vec3 normal, vec3 toEye, float variance) {
    vec3 middle = normalize(toEye + m_SunDirection);
    float nh = max(dot(normal, middle), 0.0);
    float nl = max(dot(normal, m_SunDirection), 0.0);
    float nv = max(dot(normal, toEye), 0.02);
    float a2 = min(variance, 0.5);
    float nh2 = max(nh * nh, 1e-4);
    float distribution = exp((nh2 - 1.0) / (a2 * nh2)) / (a2 * nh2 * nh2);
    float visibility = 0.5 / (nl * sqrt(nv * nv * (1.0 - a2) + a2)
            + nv * sqrt(nl * nl * (1.0 - a2) + a2) + 1e-5);
    float fresnel = 0.02 + 0.98 * pow(1.0 - max(dot(toEye, middle), 0.0), 5.0);
    return m_SunColor.rgb * sunVisible() * distribution * visibility * fresnel * nl;
}

vec3 reflection(vec3 position, vec3 direction, float deviation) {
    // Light can't come from below the horizon. At a flat angle, the waves that
    // are seen face the eye and reflect what is higher up.
    float spread = 1.5 * deviation;
    direction = normalize(vec3(direction.x, sqrt(direction.y * direction.y + spread * spread), direction.z));
    vec3 color = sky(direction, spread);
    #ifdef REFLECT_OBJECTS
        // Look up how far away the reflected object is, then aim at it. The
        // picture is blurred, so blur the outline of the objects too. Otherwise
        // each pixel shows either an object or the sky.
        float lod = clamp(log2(deviation * float(textureSize(m_ReflectionMap, 0).y)), 0.0, 5.0);
        float reach = 10.0;
        vec2 uv = vec2(0.5);
        float hit = 0.0;
        for (int i = 0; i < 2; i++) {
            vec4 clip = m_ReflectionViewProjection * vec4(position + direction * reach, 1.0);
            if (clip.w <= 0.0) {
                return color;
            }
            uv = clip.xy / clip.w * 0.5 + 0.5;
            vec2 covered = textureLod(m_ReflectionCoverage, uv, lod).rg;
            hit = covered.r;
            if (hit > 0.0) {
                reach = max(covered.g / hit - distance(position, m_EyePosition), 0.1);
            }
        }
        float depth = textureLod(m_ReflectionDepth, uv, 0.0).r;
        if (depth < 1.0) {
            vec4 mirroredPoint = m_ReflectionInverse * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
            float ahead = dot(mirroredPoint.xyz / mirroredPoint.w - position, direction);
            // An object in front of this spot can't be reflected in it.
            hit *= smoothstep(0.0, 0.2, ahead);
        }
        vec2 border = smoothstep(vec2(0.0), vec2(0.05), uv) * smoothstep(vec2(0.0), vec2(0.05), 1.0 - uv);
        // The mirrored scene has no air in it.
        vec3 object = throughAir(textureLod(m_ReflectionMap, uv, lod).rgb, texCoord, reach);
        color = mix(color, object, hit * border.x * border.y);
    #endif
    return color;
}

vec3 foamColor(vec3 normal, float lit) {
    vec3 light = m_SunColor.rgb * sunVisible() * lit * max(dot(normal, m_SunDirection), 0.0) + ambientSky();
    return FOAM_ALBEDO * light;
}

// Where a refracted ray meets the scene, as a texture coordinate
vec2 refractedCoord(vec3 position, vec3 direction, float reach) {
    vec4 clip = m_SceneViewProjection * vec4(position + direction * reach, 1.0);
    if (clip.w <= 0.0) {
        return texCoord;
    }
    vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
    // The picture ends at the border, so bend less toward it.
    vec2 inside = smoothstep(vec2(0.0), vec2(0.1), uv) * smoothstep(vec2(0.0), vec2(0.1), 1.0 - uv);
    return mix(texCoord, uv, m_RefractionStrength * inside.x * inside.y);
}

vec3 seaFromAbove(vec3 sceneColor, vec3 direction, float hit, vec4 surface) {
    vec3 position = m_EyePosition + direction * hit;
    vec3 normal = normalize(vec3(-surface.x, 1.0, -surface.y));
    float variance = abs(surface.z);
    float deviation = sqrt(variance);
    float cosView = max(dot(normal, -direction), 0.001);

    float lit = sunlit(position, true);

    // Below the surface
    vec3 bent = refract(direction, normal, 1.0 / WATER_IOR);
    float behind = sceneDistance(texCoord);
    vec2 uv = refractedCoord(position, bent, min(behind - hit, 10.0));
    float bentBehind = sceneDistance(uv);
    if (bentBehind < hit) {
        // That is something in front of the water.
        uv = texCoord;
        bentBehind = behind;
    }
    // The distance belongs to the center of the pixel. From far away, even half a
    // pixel beside it, the bottom would be meters too high or too low.
    vec3 bottom = m_EyePosition + normalize(rayThrough(pixelCenter(uv))) * min(bentBehind, 1e5);
    float thickness = min(distance(bottom, position), 1e5);
    float bottomDepth = position.y - bottom.y;
    if (bottomDepth > 0.0) {
        // Where the bent ray can't be looked up, at least use its length.
        thickness = min(thickness, bottomDepth / max(-bent.y, 0.1));
    }
    vec3 below = vec3(0.0);
    if (bentBehind < INFINITE) {
        // Ripples on the surface blur what is below. So does looking at a flat angle.
        float pixel = bentBehind * length(m_RayUp) / float(textureSize(m_Surface, 0).y);
        float blur = pixel / max(-direction.y, 0.05) + 0.25 * deviation * thickness;
        vec3 ground = withoutAir(sceneAt(uv, bentBehind), uv, bentBehind);
        below = throughWater(ground, bottomDepth, thickness) * caustics(bottom, blur);
    }
    below += scatteredLight(0.0, bent, thickness, sunlitAlong(position, bent, thickness));

    // Sunlight shining through thin wave crests
    float crest = clamp((position.y - m_GridOrigin.y) / max(m_WaveHeight, 0.01) + 0.2, 0.0, 1.0);
    float against = max(dot(direction, m_SunDirection), 0.0);
    vec3 tint = m_Scattering / (m_Absorption + m_Scattering);
    below += tint * m_SunColor.rgb * sunVisible() * lit * crest * crest * (0.05 + 0.6 * pow(against, 4.0));

    // Above the surface
    vec3 mirrored = reflect(direction, normal);
    mirrored.y = abs(mirrored.y) + 0.5 * variance;
    vec3 above = reflection(position, normalize(mirrored), deviation);

    float fresnel = roughFresnel(cosView, deviation);
    vec3 color = mix(below, above, fresnel) + sunGlitter(normal, -direction, variance) * lit;

    // Foam from breaking waves and along the shore
    float foam = surface.w;
    float bottomHeight = (m_EyePosition + direction * min(behind, 1e5)).y;
    float waterDepth = position.y - bottomHeight;
    if (waterDepth > 0.0 && waterDepth < 4.0 * m_ShoreFoamDepth) {
        // Something far behind a crest is no shore.
        float close = clamp(2.0 - (behind - hit) / (10.0 * m_ShoreFoamDepth), 0.0, 1.0);
        float shore = max(1.0 - waterDepth / m_ShoreFoamDepth, 0.0) * close;
        float pattern = texture2D(m_FoamMap, position.xz * m_FoamScale).r;
        float detailed = shore * smoothstep(0.6 - 0.6 * shore, 1.1 - 0.6 * shore, pattern);

        // From far away, the foam is narrower than a pixel. Then find out which
        // share of the pixel it covers.
        vec2 pixel = 1.0 / vec2(textureSize(m_Surface, 0));
        float range = 1e-3;
        for (int i = 0; i < 4; i++) {
            vec2 beside = texCoord + (i < 2 ? vec2(pixel.x, 0.0) : vec2(0.0, pixel.y)) * float(i % 2 * 2 - 1);
            vec3 other = m_EyePosition + normalize(rayThrough(beside)) * min(sceneDistance(beside), 1e5);
            range = max(range, abs(other.y - bottomHeight) / m_ShoreFoamDepth);
        }
        vec2 ends = 1.0 - clamp(waterDepth / m_ShoreFoamDepth + vec2(-0.5, 0.5) * range, 0.0, 1.0);
        ends *= ends * ends;
        float covered = 0.6 * close * (ends.x - ends.y) / (3.0 * range);
        foam = max(foam, mix(detailed, covered, smoothstep(0.2, 0.8, range)));
    }
    color = mix(color, foamColor(normal, lit), foam);

    // The sea fades into the sky at the horizon.
    #ifdef ATMOSPHERE
        // The sea is flat, but the sky belongs to a round planet. Look at the
        // sea where the planet's surface is in the same direction, which is
        // farther away, or not there at all beyond the horizon.
        float height = max(m_EyePosition.y - m_GridOrigin.y, 0.0) + m_WaveHeight;
        float halfway = height / hit * (m_PlanetRadius + height);
        float horizon = height * (2.0 * m_PlanetRadius + height);
        float inside = halfway * halfway / horizon;
        float d = horizon / (halfway + sqrt(max(halfway * halfway - horizon, 0.0)));
        color = throughAir(color, texCoord, d);
        if (inside < 1.5) {
            float edge = clamp(fwidth(inside), 1e-4, 0.4);
            vec3 beyond = behind < INFINITE ? sky(direction, 0.02) : sceneColor;
            color = mix(beyond, color, smoothstep(1.0 - edge, 1.0 + edge, inside));
        }
    #else
        float haze = 1.0 - exp(-hit / m_HazeDistance);
        color = mix(color, sky(normalize(vec3(direction.x, max(direction.y, 0.01), direction.z)), 0.02), haze);
    #endif

    // No hard edge where the water ends on a beach
    return mix(sceneColor, color, clamp((behind - hit) * 8.0, 0.0, 1.0));
}

// The surface seen from below: a window to the sky, and a mirror around it
vec3 seaFromBelow(vec3 direction, float hit, vec4 surface) {
    vec3 position = m_EyePosition + direction * hit;
    vec3 normal = -normalize(vec3(-surface.x, 1.0, -surface.y));
    if (dot(normal, direction) > -0.001) {
        normal = normalize(normal - direction * (dot(normal, direction) + 0.001));
    }
    vec3 mirrored = reflect(direction, normal);
    mirrored.y = -abs(mirrored.y);
    vec3 inside = scatteredLight(0.0, mirrored, 1e4, sunlitAlong(position, mirrored, 1e4));
    vec3 bent = refract(direction, normal, WATER_IOR);
    if (dot(bent, bent) < 0.5) {
        return inside;
    }
    float fresnel = exactFresnel(-dot(direction, normal), -dot(bent, normal), 1.0 / WATER_IOR);

    vec3 outside = sky(normalize(vec3(bent.x, max(bent.y, 0.0), bent.z)), sqrt(abs(surface.z)));
    vec2 uv = refractedCoord(position, bent, 10.0);
    float behind = sceneDistance(uv);
    if (behind > hit && behind < INFINITE) {
        outside = getColor(m_Texture, uv).rgb;
    }
    float a2 = abs(surface.z);
    float cosSun = max(dot(bent, m_SunDirection), 0.0);
    float denominator = cosSun * cosSun * (a2 - 1.0) + 1.0;
    float lit = sunlit(position, true);
    outside += m_SunColor.rgb * sunVisible() * lit * a2 / (denominator * denominator);
    outside = mix(outside, foamColor(vec3(0.0, 1.0, 0.0), lit) * 0.3, surface.w);
    return mix(outside, inside, fresnel);
}

// Height of the surface above or below a point in the world
float surfaceHeight(vec2 point) {
    vec2 target = point - m_GridOrigin.xz;
    vec2 rest = target;
    vec3 displacement = vec3(0.0);
    for (int step = 0; step < 4; step++) {
        displacement = vec3(0.0);
        for (int i = 0; i < m_CascadeCount; i++) {
            vec2 uv = rest * m_CascadeScales[i] + vec2(m_CascadeOffsetsX[i], m_CascadeOffsetsZ[i]);
            displacement += textureLod(m_Displacement, vec3(uv, float(i)), 0.0).xyz;
        }
        rest = target - displacement.xz;
    }
    return m_GridOrigin.y + displacement.y;
}

void main() {
    vec3 sceneColor = getColor(m_Texture, texCoord).rgb;
    vec3 ray = rayThrough(texCoord);
    vec3 direction = normalize(ray);
    vec4 surface = texture2D(m_Surface, texCoord);
    float hit = texture2D(m_SurfaceDistance, texCoord).r;
    if (hit <= 0.0) {
        hit = INFINITE;
    }

    bool submerged = m_Submersion > 0;
    if (m_Submersion == 0) {
        vec3 start = m_EyePosition + ray * m_NearFar.x;
        submerged = start.y < surfaceHeight(start.xz);
    }

    vec3 color = sceneColor;
    float behind = sceneDistance(texCoord);
    if (!submerged) {
        if (hit < behind) {
            color = seaFromAbove(sceneColor, direction, hit, surface);
        }
    } else {
        float end = min(hit, behind);
        float startDepth = max(m_GridOrigin.y - m_EyePosition.y, 0.0);
        if (hit < behind) {
            color = seaFromBelow(direction, hit, surface);
            color *= exp(-(m_Absorption + m_Scattering) * hit);
        } else if (behind < INFINITE) {
            color = throughWater(sceneColor, startDepth - direction.y * behind, behind)
                    * caustics(m_EyePosition + direction * behind,
                            behind * length(m_RayUp) * 2.0 / float(textureSize(m_Surface, 0).y));
        } else {
            color = vec3(0.0);
        }
        color += scatteredLight(startDepth, direction, min(end, 1e4),
                sunlitAlong(m_EyePosition, direction, min(end, 1e4)));
    }
    gl_FragColor = vec4(color, 1.0);
}
