#import "Common/ShaderLib/GLSLCompat.glsllib"
#define CLUSTERED_LIGHTS
#import "Common/ShaderLib/ClusteredLights.glsllib"
#ifdef AREA_LIGHTS
    #import "Common/ShaderLib/AreaLights.glsllib"
#endif
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/Lighting.glsllib"
#import "Common/MatDefs/FrameGraph/FogCells.glsllib"
#ifdef SUN_SHADOWS
    #import "Common/ShaderLib/SunShadows.glsllib"
#endif
#ifdef LAMP_SHADOWS
    #import "Common/ShaderLib/LampShadows.glsllib"
    #import "Common/ShaderLib/AreaShadows.glsllib"
#endif

// Finds the density of the fog in each cell, and the light that it scatters to the camera.
// Every frame looks at another place in the cells. FogBlend.frag averages them.

uniform sampler2D m_Depth;
uniform mat4 g_ProjectionMatrix;
uniform mat3 m_ViewToWorld;
uniform vec3 g_CameraPosition;
// Where in the cells to look, from 0 to 1
uniform vec3 m_Offset;
// The color of the fog, and its density
uniform vec4 m_Fog;
// Density at the ground, height of the ground, 1 / height over which it falls to 37%
uniform vec3 m_HeightFog;
uniform float m_Anisotropy;
// The mean light of the surroundings, and how it changes with the direction
uniform vec3 m_Ambient[4];
#ifdef VOLUMES
    // Each volume has a column with the way to its local space, color with density, and shape.
    // Below that, each slice has a row with the number of its volumes and which these are.
    uniform sampler2D m_Volumes;
#endif

#ifndef SHADOW_SAMPLES
    #define SHADOW_SAMPLES 4
#endif
// For cells that were not visible in the last frame
const int NEW_SAMPLES = 8;
// For cells in the light of a lamp that moves, where fewer frames are averaged
const int CHANGING_SAMPLES = 4;
const int VOLUME_ROWS = 5;
// How far behind a surface a cell can still change what is in front of it
const float LEAK_SLICES = 3.0;

/**
 * Returns the position in view space of a place in a cell. Places a bit behind a surface
 * move in front of it. Otherwise light would leak through thin walls, because a cell can
 * reach through them.
 */
vec3 getPlace(ivec3 cell, vec3 offset) {
    vec3 place = vec3(cell) + offset;
    vec2 uv = place.xy / m_FogGridData[0].xy;
    float depth = texture2D(m_Depth, uv).r;
    if (!Depth_isBackground(depth)) {
        float distance = -Depth_toViewPosition(depth, uv, g_ProjectionMatrix).z;
        float slice = FogGrid_getSlice(distance, m_FogGridData[1]) * m_FogGridData[0].z;
        // Far behind it can be the surroundings of something else that is visible.
        if (place.z > slice && place.z < slice + LEAK_SLICES) {
            place.z = max(slice - offset.z * 0.5, 0.0);
        }
    }
    return FogCells_getPosition(place);
}

/** Returns how much light is scattered by an angle, times 4 pi. See Henyey and Greenstein. */
float getPhase(float cosine) {
    float g = m_Anisotropy;
    float d = max(1.0 + g * g - 2.0 * g * cosine, 1e-4);
    return (1.0 - g * g) / (d * sqrt(d));
}

/** Returns the scattered part of the light for each color, and in a how much light gets lost, per world unit. */
vec4 getFog(vec3 fromCamera, int slice) {
    float height = g_CameraPosition.y + fromCamera.y - m_HeightFog.y;
    float density = m_Fog.a + m_HeightFog.x * exp(-max(height, 0.0) * m_HeightFog.z);
    vec4 fog = vec4(m_Fog.rgb * density, density);
    #ifdef VOLUMES
        int count = int(texelFetch(m_Volumes, ivec2(0, VOLUME_ROWS + slice), 0).r);
        for (int i = 1; i <= count; i++) {
            int volume = int(texelFetch(m_Volumes, ivec2(i, VOLUME_ROWS + slice), 0).r);
            vec4 position = vec4(fromCamera, 1.0);
            vec3 local = abs(vec3(dot(texelFetch(m_Volumes, ivec2(volume, 0), 0), position),
                    dot(texelFetch(m_Volumes, ivec2(volume, 1), 0), position),
                    dot(texelFetch(m_Volumes, ivec2(volume, 2), 0), position)));
            // 1 for boxes, 1 / width of the soft edge
            vec2 shape = texelFetch(m_Volumes, ivec2(volume, 4), 0).xy;
            float outwards = shape.x > 0.5 ? max(local.x, max(local.y, local.z)) : length(local);
            float amount = smoothstep(0.0, 1.0, (1.0 - outwards) * shape.y);
            vec4 color = texelFetch(m_Volumes, ivec2(volume, 3), 0);
            fog.a += color.a * amount;
            // Volumes with a negative density take fog away, whatever its color is.
            fog.rgb += max(color.a, 0.0) * amount * color.rgb;
            density += max(color.a, 0.0) * amount;
        }
        fog.a = max(fog.a, 0.0);
        fog.rgb *= fog.a / max(density, 1e-6);
    #endif
    return fog;
}

vec3 getLight(vec3 position, vec3 fromCamera, vec3 ray, vec3 shadowPlaces[SHADOW_SAMPLES], vec3 random) {
    // The mean light, plus more from the side that the fog scatters more light from.
    vec3 sum = max(m_Ambient[0] + m_Anisotropy
            * (m_Ambient[1] * ray.x + m_Ambient[2] * ray.y + m_Ambient[3] * ray.z), vec3(0.0));

    vec3 inWorld = g_CameraPosition + fromCamera;
    ClusterRange lights = ClusteredLights_find(position);
    for (int i = 0; i < lights.count; i++) {
        vec4 light0;
        vec4 light1;
        vec4 light2;
        int shadowMap;
        #ifdef AREA_LIGHTS
        AreaLight area;
        if (AreaLights_read(ClusteredLights_getIndex(lights, i), area)) {
            // Close to the light, how large it looks changes a lot within a cell, not only the shadows.
            float amount = 0.0;
            for (int k = 0; k < SHADOW_SAMPLES; k++) {
                vec3 place = g_CameraPosition + shadowPlaces[k];
                vec3 toLight[4];
                float share = AreaLights_getLightInAir(area, place, toLight);
                if (share <= 0.0) {
                    continue;
                }
                share *= 0.25 * (getPhase(dot(toLight[0], ray)) + getPhase(dot(toLight[1], ray))
                        + getPhase(dot(toLight[2], ray)) + getPhase(dot(toLight[3], ray)));
                #ifdef LAMP_SHADOWS
                    // Another part of the light for each place
                    vec3 point = fract(random + float(k) * vec3(0.0, 0.6180339887, 0.4142135624));
                    point.x = (point.x + float(k)) / float(SHADOW_SAMPLES);
                    share *= AreaShadows_getLightInAir(area, place, point);
                #endif
                amount += share;
            }
            // The color of the light is that of its surface.
            sum += area.color * (amount / float(SHADOW_SAMPLES));
            continue;
        }
        #endif
        ClusteredLights_read(ClusteredLights_getIndex(lights, i), light0, light1, light2, shadowMap);
        vec4 direction;
        vec3 vector;
        lightComputeDir(inWorld, light0.w, light1, direction, vector);
        float amount = direction.w;
        if (light0.w > 1.5) {
            amount *= computeSpotFalloff(light2, vector);
        }
        if (amount <= 0.0) {
            continue;
        }
        #ifdef SUN_SHADOWS
            if (light0.w < 0.5 && SunShadows_isSun(light1.xyz)) {
                float lit = 0.0;
                for (int k = 0; k < SHADOW_SAMPLES; k++) {
                    lit += SunShadows_getLightInAir(shadowPlaces[k]);
                }
                amount *= lit / float(SHADOW_SAMPLES);
            }
        #endif
        #ifdef LAMP_SHADOWS
            if (shadowMap > 0) {
                float lit = 0.0;
                for (int k = 0; k < SHADOW_SAMPLES; k++) {
                    lit += LampShadows_getLightInAir(shadowMap, g_CameraPosition - light1.xyz + shadowPlaces[k]);
                }
                amount *= lit / float(SHADOW_SAMPLES);
            }
        #endif
        // A white surface reflects 1 / pi of the light that hits it, and has the color of the
        // light in this engine. Fog scatters 1 / (4 pi).
        sum += light0.rgb * (amount * 0.25 * getPhase(dot(direction.xyz, ray)));
    }
    return sum;
}

vec4 sampleCell(ivec3 cell, vec3 offset) {
    vec3 position = getPlace(cell, offset);
    vec3 fromCamera = m_ViewToWorld * position;
    vec4 fog = getFog(fromCamera, cell.z);
    if (fog.a <= 0.0) {
        return vec4(0.0);
    }
    vec3 ray = normalize(m_ViewToWorld * FogCells_getRay((vec2(cell.xy) + offset.xy) / m_FogGridData[0].xy));
    vec3 shadowPlaces[SHADOW_SAMPLES];
    #if defined(SUN_SHADOWS) || defined(LAMP_SHADOWS) || defined(AREA_LIGHTS)
        for (int i = 0; i < SHADOW_SAMPLES; i++) {
            // More places, because shadows and lights with a size have the finest details.
            vec3 place = fract(offset + float(i) * vec3(0.8191725134, 0.6710436067, 0.5497004779));
            shadowPlaces[i] = m_ViewToWorld * getPlace(cell, place);
        }
    #endif
    // Other points of lights with a size than in the cells around. Together they show how much the
    // light varies, and that is how much FogBlend.frag lets a cell differ from them.
    vec3 random = fract(offset.zxy * 7.0 + float(cell.x) * vec3(0.8191725134, 0.6710436067, 0.5497004779)
            + float(cell.y) * vec3(0.2360679775, 0.4142135624, 0.7320508076)
            + float(cell.z) * vec3(0.6457513111, 0.3166247904, 0.6055512755));
    vec4 result = vec4(fog.rgb * getLight(position, fromCamera, ray, shadowPlaces, random), fog.a);
    // One broken value, from a light with a wrong color for example, would spread and stay.
    return any(isnan(result)) || any(isinf(result)) ? vec4(0.0) : result;
}

void main() {
    ivec3 cell = FogCells_getCell();
    if (cell.z >= int(m_FogGridData[0].z)) {
        gl_FragColor = vec4(0.0);
        return;
    }
    int count = NEW_SAMPLES;
    #ifdef HISTORY
        vec3 position = FogCells_getPosition(vec3(cell) + 0.5);
        vec3 previous;
        if (FogCells_getPrevious(position, previous)) {
            count = FogCells_getChange(position) > 0 ? CHANGING_SAMPLES : 1;
        }
    #endif
    vec4 result = vec4(0.0);
    for (int i = 0; i < count; i++) {
        result += sampleCell(cell, fract(m_Offset + float(i) * vec3(0.8191725134, 0.6710436067, 0.5497004779)));
    }
    gl_FragColor = clamp(result / float(count), vec4(0.0), vec4(60000.0));
}
