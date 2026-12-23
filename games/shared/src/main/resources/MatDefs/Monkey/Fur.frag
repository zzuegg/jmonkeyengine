#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_getTexCoord 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#import "ShaderLib/SceneShadow.glsllib"
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "ShaderLib/SceneLight.glsllib"

uniform vec3 g_CameraPosition;

uniform float m_Roughness;
uniform float m_StrandScale;
uniform float m_RootShade;
uniform float m_TipShade;
uniform float m_Shine;
uniform sampler2D m_StrandMap;
#ifdef BASECOLORMAP
    uniform sampler2D m_BaseColorMap;
#endif

varying vec4 Color;
varying vec3 wStrand;
varying float layer;
varying float cover;

#ifdef USE_FOG
    #import "Common/ShaderLib/MaterialFog.glsllib"
#endif

/** The highlights of a cylinder: a white one from the surface of the hair, a colored one from inside. */
vec3 getShine(PBRSurface surface, vec3 strand, vec3 albedo, vec4 light0, vec4 light1, vec4 light2) {
    Light light = PBRLightingUtils_newLight(vec4(light0.rgb, 1.0), light1.xyz, light0.w, light1.w, light2.w, light2.xyz);
    PBRLightingUtils_computeLightInWorldSpace(surface.position, surface.geometryNormal, surface.viewDir, light);
    float along = dot(strand, normalize(light.dir + surface.viewDir));
    float across = sqrt(max(0.0, 1.0 - along * along));
    float facing = smoothstep(-0.2, 0.5, dot(surface.geometryNormal, light.dir));
    return light.color.rgb * light.fallOff * facing * (0.10 * pow(across, 60.0) + 0.7 * albedo * pow(across, 14.0));
}

void main() {
    // A hair is there as long as it is higher than this layer. Its edge gets softer the more of the strand map falls
    // into one pixel, so hairs thinner than a pixel turn into even fuzz instead of flickering. The width comes from the
    // map's scale on the screen: the change of the height itself would jump from one pixel to the next.
    vec2 uv = texCoord * m_StrandScale;
    float height = texture2D(m_StrandMap, uv).r;
    vec2 texels = fwidth(uv) * vec2(textureSize(m_StrandMap, 0));
    float soft = 0.12 + 0.30 * log2(max(max(texels.x, texels.y), 1.0));
    float alpha = clamp((height - layer) / soft + 0.5, 0.0, 1.0) * cover;
    if (alpha < 0.02) {
        discard;
    }

    vec3 viewDir = normalize(g_CameraPosition - wPosition);
    PBRSurface surface = PBRLightingUtils_createPBRSurface(viewDir);
    vec3 albedo = Color.rgb;
    #ifdef BASECOLORMAP
        albedo *= texture2D(m_BaseColorMap, texCoord).rgb;
    #endif
    // neighbours keep light from the roots
    float open = mix(m_RootShade, 1.0, layer);
    surface.albedo = albedo * mix(m_RootShade, m_TipShade, layer);
    surface.roughness = m_Roughness;
    surface.metallic = 0.0;
    surface.ao = vec3(open);
    surface.normal = normalize(mix(surface.geometryNormal, wStrand, 0.35));
    PBRLightingUtils_calculatePreLightingValues(surface);

    vec3 lamps = SceneLight_add(surface);
    vec3 sky = vec3(0.0);
    vec3 strand = normalize(wStrand);
    vec3 sunShine = vec3(0.0);
    vec3 lampShine = vec3(0.0);
    for (int i = 0; i < NB_LIGHTS; i += 3) {
        if (i >= g_LightCount * 3) {
            break;
        }
        vec3 shine = getShine(surface, strand, albedo, g_LightData[i], g_LightData[i + 1], g_LightData[i + 2]);
        if (g_LightData[i].w > 0.5) {
            lampShine += shine;
        } else {
            sunShine += shine;
        }
    }
    #ifdef CLUSTERED_LIGHTS
        if (g_IsFirstLightPass) {
            ClusterRange lights = ClusteredLights_find((g_ViewMatrix * vec4(wPosition, 1.0)).xyz);
            for (int i = 0; i < lights.count; i++) {
                vec4 light0;
                vec4 light1;
                vec4 light2;
                ClusteredLights_read(ClusteredLights_getIndex(lights, i), light0, light1, light2);
                lampShine += getShine(surface, strand, albedo, light0, light1, light2);
            }
        }
    #endif
    PBRLightingUtils_computeProbesContribution(surface);

    lamps += lampShine * m_Shine * open * layer;
    if (g_IsFirstLightPass) {
        sky = surface.envLightContribution;
    }
    vec3 color = SceneLight_finish(surface.directLightContribution + sunShine * m_Shine * open * layer, sky, lamps).rgb;
    gl_FragColor = vec4(color, alpha);
    #ifdef USE_FOG
        gl_FragColor = MaterialFog_calculateFogColor(gl_FragColor);
    #endif
}
