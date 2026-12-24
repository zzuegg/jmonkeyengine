#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#define SCENE_LIGHT_SOLID 1
#import "ShaderLib/SceneShadow.glsllib"
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "ShaderLib/SceneLight.glsllib"

uniform vec3 g_CameraPosition;

// How bright the ground stays in shade, compared with its brightness in the sun
#define DEEPEST_SHADE 0.4

#ifdef USE_FOG
    #import "Common/ShaderLib/MaterialFog.glsllib"
#endif

uniform sampler2D m_Color0;
uniform sampler2D m_Detail0;
uniform sampler2D m_Color1;
uniform sampler2D m_Detail1;
uniform sampler2D m_Color2;
uniform sampler2D m_Detail2;
uniform sampler2D m_Color3;
uniform sampler2D m_Detail3;
uniform vec4 m_Repeat;
uniform float m_Wet;

#ifdef LAVA
    uniform float m_LavaHeight;
#endif

varying vec4 Color;

#if defined(SNOW_MAP) || defined(ICY)
    varying vec2 texCoord;
#endif
#ifdef ICY
    uniform vec2 m_Icy;
#endif
#ifdef SNOW_MAP
    uniform sampler2D m_SnowMap;
    uniform vec2 m_SnowSize;

    // How deep the snow is that karts press down, in metres
    #define SNOW_DEPTH 0.2

    float pressedAt(vec2 st) {
        return texture2D(m_SnowMap, vec2(st.x / m_SnowSize.x + 0.5, st.y / m_SnowSize.y)).r;
    }
#endif

// Seen from above, x runs along u and -z along v.
vec2 planar(vec3 p) {
    return vec2(p.x, -p.z);
}

// A second, larger and turned copy hides the repetition.
void layer(sampler2D colorMap, sampler2D detailMap, vec2 uv, float far, out vec3 color, out vec4 detail) {
    vec2 turned = vec2(uv.x * 0.8 - uv.y * 0.6, uv.x * 0.6 + uv.y * 0.8) * 0.31;
    vec3 large = texture2D(colorMap, turned).rgb;
    color = mix(texture2D(colorMap, uv).rgb, large, 0.35 + 0.35 * far);
    detail = texture2D(detailMap, uv);
}

void main() {
    vec3 position = PBRLightingUtils_getWorldPosition();
    vec3 toCamera = g_CameraPosition - position;
    PBRSurface surface = PBRLightingUtils_createPBRSurface(normalize(toCamera));
    vec2 uv = planar(position);
    float far = smoothstep(15.0, 90.0, length(toCamera));

    vec3 color0, color1, color2, color3;
    vec4 detail0, detail1, detail2, detail3;
    #if defined(SNOW_MAP) || defined(ICY)
        // The prints of tyres follow the road.
        color0 = texture2D(m_Color0, texCoord * m_Repeat.x).rgb;
        detail0 = texture2D(m_Detail0, texCoord * m_Repeat.x);
    #else
        layer(m_Color0, m_Detail0, uv * m_Repeat.x, far, color0, detail0);
    #endif
    layer(m_Color1, m_Detail1, uv * m_Repeat.y, far, color1, detail1);
    layer(m_Color2, m_Detail2, uv * m_Repeat.z, far, color2, detail2);

    // Slopes are rock. It is projected from the side that the slope faces.
    vec3 n = surface.geometryNormal;
    vec2 rockUv = abs(n.y) > 0.6 ? uv
            : (abs(n.x) > abs(n.z) ? vec2(position.z, position.y) : vec2(position.x, position.y));
    layer(m_Color3, m_Detail3, rockUv * m_Repeat.w, far, color3, detail3);

    // The higher parts of a layer show first where two layers meet.
    vec4 heights = vec4(detail0.a, detail1.a, detail2.a, detail3.a);
    vec4 weights = Color * (0.25 + heights);
    float top = max(max(weights.x, weights.y), max(weights.z, weights.w));
    weights = max(weights - top * 0.72, 0.0);
    weights /= weights.x + weights.y + weights.z + weights.w;

    surface.albedo = color0 * weights.x + color1 * weights.y + color2 * weights.z + color3 * weights.w;
    vec4 detail = detail0 * weights.x + detail1 * weights.y + detail2 * weights.z + detail3 * weights.w;
    surface.roughness = clamp(detail.b, 0.2, 1.0);
    surface.ao = vec3(0.6 + 0.4 * smoothstep(0.0, 0.5, detail.a));
    #if defined(SNOW_MAP) || defined(ICY)
        vec2 dent = vec2(0.0);
        vec3 dentSlope = vec3(0.0);
        #ifdef ICY
            // The same numbers as in the class Snow.
            float along = texCoord.y - m_Icy.x;
            float pressed = smoothstep(9.0, 30.0, min(along, m_Icy.y - along));
        #else
            float pressed;
        #endif
        #ifdef SNOW_MAP
            // The directions to the right and along the road.
            vec3 px = dFdx(position);
            vec3 py = dFdy(position);
            vec2 sx = dFdx(texCoord);
            vec2 sy = dFdy(texCoord);
            float area = sx.x * sy.y - sy.x * sx.y;
            area = abs(area) < 1e-9 ? 1e-9 : area;
            vec3 right = normalize((px * sy.y - py * sx.y) / area);
            vec3 along = normalize((py * sx.x - px * sy.x) / area);
            // Ruts lie below the snow around them, so they move against the view.
            vec3 view = normalize(toCamera);
            vec2 st = texCoord - vec2(dot(view, right), dot(view, along)) / max(view.y, 0.25) * SNOW_DEPTH * 0.5;
            pressed = pressedAt(st);
            dent = vec2(pressedAt(st + vec2(0.16, 0.0)) - pressedAt(st - vec2(0.16, 0.0)),
                    (pressedAt(st + vec2(0.0, 0.3)) - pressedAt(st - vec2(0.0, 0.3))) * 0.53) / 0.32 * SNOW_DEPTH;
            dentSlope = right * dent.x + along * dent.y;
        #endif
        // Crumbs of snow lie in the ruts, and the edges are ragged.
        float crumbs = clamp(pressed + (detail0.a - 0.5) * 1.1 * pressed * (1.0 - pressed) + (detail1.a - 0.5) * 0.5
                * pressed * (1.0 - pressed), 0.0, 1.0);
        float packed = smoothstep(0.12, 0.62, crumbs);
        float ice = smoothstep(0.80, 0.97, crumbs);
        surface.albedo = mix(color1, color0, packed);
        surface.albedo = mix(surface.albedo, vec3(0.24, 0.44, 0.58) * (0.6 + 0.8 * detail0.a), ice * 0.8);
        surface.albedo *= 1.0 - min(0.35, length(dent) * 0.5);
        detail = mix(detail1, detail0, packed);
        detail.xy = mix(detail.xy, vec2(0.5), ice * 0.85);
        surface.roughness = mix(clamp(detail.b, 0.2, 1.0), 0.14 + 0.25 * far, ice);
        surface.ao = vec3((0.6 + 0.4 * smoothstep(0.0, 0.5, detail.a)) * (1.0 - min(0.4, length(dent) * 0.6)));
    #endif
    // Water darkens the ground, and fills the low places of the road until they are smooth.
    float puddle = m_Wet * weights.x * (1.0 - smoothstep(0.35, 0.75, detail.a)) * smoothstep(0.6, 0.95, n.y);
    surface.albedo *= 1.0 - 0.4 * m_Wet;
    surface.roughness = mix(surface.roughness * (1.0 - 0.35 * m_Wet), 0.12, puddle * 0.8);
    detail.xy = mix(detail.xy, vec2(0.5), puddle);
    vec2 slope = (detail.xy * 2.0 - 1.0) * (1.0 - 0.6 * far);
    surface.normal = normalize(n + vec3(slope.x, 0.0, -slope.y));
    #ifdef SNOW_MAP
        surface.normal = normalize(surface.normal + dentSlope * (1.0 - 0.5 * far));
    #endif

    vec3 glow = vec3(0.0);
    #ifdef LAVA
        // Close to the lava the ground is burnt black, and hot in its cracks.
        float heat = 1.0 - smoothstep(0.1, 3.6, position.y - m_LavaHeight + 1.6 * (detail2.a - 0.5));
        float cracks = 1.0 - smoothstep(0.12, 0.42, detail.a);
        surface.albedo *= 1.0 - 0.45 * heat;
        glow = mix(vec3(0.45, 0.025, 0.001), vec3(1.05, 0.18, 0.006), heat * cracks) * heat * heat * cracks;
        glow += vec3(0.75, 0.10, 0.006) * (1.0 - smoothstep(0.0, 0.55, position.y - m_LavaHeight));
    #endif

    PBRLightingUtils_calculatePreLightingValues(surface);
    #ifdef SCENE_SURFACE
        SceneSurface_write(surface, glow);
    #else
        vec3 lamps = SceneLight_add(surface) + glow;
        vec3 sky = SceneLight_getSky(surface);

        #ifdef SCENE_SHADOWS
            // Shadows on the ground tell how high a kart flies, so the sky lights them up only so far.
            const vec3 brightness = vec3(0.3, 0.5, 0.2);
            float sunToSky = dot(surface.directLightContribution, brightness) / max(dot(sky, brightness), 1e-5);
            // Slopes that face away from the sun have no shadows that could tell anything.
            float shadow = (1.0 - sceneSunlight) * smoothstep(0.0, 0.4, sunToSky);
            sky *= mix(1.0, min(1.0, DEEPEST_SHADE * (1.0 + sunToSky)), shadow);
        #endif
        gl_FragColor = SceneLight_finish(surface.directLightContribution, sky, lamps);
        #ifndef SCENE_SHADOWS
            gl_FragColor.a = 1.0;
        #endif
        #ifdef USE_FOG
            gl_FragColor = MaterialFog_calculateFogColor(gl_FragColor);
        #endif
    #endif
}
