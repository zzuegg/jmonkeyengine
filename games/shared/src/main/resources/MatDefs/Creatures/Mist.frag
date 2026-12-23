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
uniform float g_Time;

uniform float m_Density;
uniform float m_Billows;
uniform float m_Rise;

varying vec4 Color;
varying vec3 place;
varying float layer;

#ifdef USE_FOG
    #import "Common/ShaderLib/MaterialFog.glsllib"
#endif

float hash(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1.0, 0.0, 0.0)), f.x), mix(hash(i + vec3(0.0, 1.0, 0.0)), hash(i + vec3(1.0, 1.0, 0.0)), f.x), f.y),
            mix(mix(hash(i + vec3(0.0, 0.0, 1.0)), hash(i + vec3(1.0, 0.0, 1.0)), f.x), mix(hash(i + vec3(0.0, 1.0, 1.0)), hash(i + vec3(1.0, 1.0, 1.0)), f.x), f.y), f.z);
}

void main() {
    vec3 viewDir = normalize(g_CameraPosition - wPosition);
    vec3 q = place * m_Billows - vec3(0.0, g_Time * m_Rise * m_Billows, 0.0);
    float billow = 0.65 * noise(q) + 0.35 * noise(q * 2.1 + 7.0);

    // Every layer fades where it is seen from the side, and the outer ones are torn into billows.
    float facing = clamp(dot(normalize(wNormal), viewDir), 0.0, 1.0);
    float thick = smoothstep(layer * 0.95, layer * 0.95 + 0.45, billow + 0.30);
    float alpha = mix(0.55, 0.10, sqrt(layer)) * smoothstep(0.0, 0.75, facing) * thick;
    // a mist that dissolves is eaten from its billows
    alpha *= smoothstep(1.0 - m_Density, 1.25 - m_Density, billow + 0.25 * m_Density) * Color.a;
    if (alpha < 0.004) {
        discard;
    }

    #ifdef CORE
        if (alpha < 0.30) {
            discard;
        }
        gl_FragColor = vec4(0.0);
        return;
    #endif

    PBRSurface surface = PBRLightingUtils_createPBRSurface(viewDir);
    surface.albedo = Color.rgb * mix(0.78, 1.0, billow);
    surface.roughness = 1.0;
    surface.metallic = 0.0;
    surface.ao = vec3(1.0);
    // light passes through mist, so its shape shades it only a little
    surface.normal = normalize(surface.geometryNormal + vec3(0.0, 0.7, 0.0));
    PBRLightingUtils_calculatePreLightingValues(surface);
    vec3 lamps = SceneLight_add(surface);
    vec3 sky = vec3(0.0);
    PBRLightingUtils_computeProbesContribution(surface);
    if (g_IsFirstLightPass) {
        sky = surface.envLightContribution;
    }
    vec3 color = SceneLight_finish(surface.directLightContribution, sky, lamps).rgb;
    gl_FragColor = vec4(color, alpha);
    #ifdef USE_FOG
        gl_FragColor = MaterialFog_calculateFogColor(gl_FragColor);
    #endif
}
