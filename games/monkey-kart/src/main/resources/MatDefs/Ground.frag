#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec3 g_CameraPosition;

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

varying vec4 Color;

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
    layer(m_Color0, m_Detail0, uv * m_Repeat.x, far, color0, detail0);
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
    vec2 slope = (detail.xy * 2.0 - 1.0) * (1.0 - 0.6 * far);
    surface.normal = normalize(n + vec3(slope.x, 0.0, -slope.y));

    PBRLightingUtils_calculatePreLightingValues(surface);
    for (int i = 0; i < NB_LIGHTS; i += 3) {
        if (i >= g_LightCount * 3) {
            break;
        }
        PBRLightingUtils_computeDirectLightContribution(
                g_LightData[i], g_LightData[i + 1], g_LightData[i + 2], surface);
    }
    PBRLightingUtils_computeProbesContribution(surface);

    gl_FragColor.rgb = surface.directLightContribution;
    if (g_IsFirstLightPass) {
        gl_FragColor.rgb += surface.envLightContribution;
    }
    gl_FragColor.a = 1.0;
    #ifdef USE_FOG
        gl_FragColor = MaterialFog_calculateFogColor(gl_FragColor);
    #endif
}
