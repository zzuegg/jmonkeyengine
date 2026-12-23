#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#define SPECULAR_AA 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "ShaderLib/Nature.glsllib"
#import "ShaderLib/AmbientShare.glsllib"

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec3 g_CameraPosition;

uniform sampler2D m_SnowColor;
uniform sampler2D m_SnowSurface;
uniform float m_Radius;
uniform float m_Hidden;
uniform vec3 m_Behind;

varying vec3 at;
varying vec3 axisX;
varying vec3 axisY;
varying vec3 axisZ;

vec3 hash(vec3 p){
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

// Little stones in some cells of a grid on the ball: how much of one is here
float pebbles(vec3 q){
    vec3 c = floor(q);
    vec3 h = hash(c);
    float size = 0.12 + 0.14 * h.y;
    float d = length(q - c - 0.35 - 0.3 * h);
    float w = max(fwidth(d), 0.02);
    return step(0.80, h.x) * smoothstep(size + w, size - w, d) * (1.0 - smoothstep(0.35, 0.9, w));
}

void main(){
    // A round window with a pattern of holes that stays on the screen, for a ball that stands in front of Jaime
    if(m_Hidden > 0.01){
        vec3 way = normalize(m_Behind - g_CameraPosition);
        float hidden = m_Hidden * smoothstep(1.45, 0.75, length(cross(PBRLightingUtils_getWorldPosition() - g_CameraPosition, way)));
        ivec2 s = ivec2(gl_FragCoord.xy) & 3;
        int order = ((s.x ^ s.y) & 1) * 8 + (s.y & 1) * 4 + (((s.x ^ s.y) >> 1) & 1) * 2 + ((s.y >> 1) & 1);
        if(float(order) + 0.5 < hidden * 16.0) discard;
    }
    vec3 p = PBRLightingUtils_getWorldPosition();
    vec3 n = PBRLightingUtils_getWorldNormal();
    vec3 o = normalize(at);
    NatureLayer l = Nature_readTriplanar(m_SnowColor, m_SnowSurface, o * m_Radius, o, 0.55);
    l.normal = normalize(axisX * l.normal.x + axisY * l.normal.y + axisZ * l.normal.z);
    // Layers like the rings of a tree on both sides, where it was rolled up
    float side = length(o.yz);
    float turns = side * (3.0 + 2.5 * m_Radius) + atan(o.z, o.y) * 0.1591549;
    float ring = abs(fract(turns) - 0.5) * 2.0;
    float w = fwidth(side * (3.0 + 2.5 * m_Radius)) * 2.0;
    float layer = smoothstep(0.30 + w, 0.0, 1.0 - ring) * smoothstep(0.98, 0.80, side) * (1.0 - smoothstep(0.3, 0.9, w));
    // and a trodden belt around the middle
    float belt = smoothstep(0.34, 0.22, abs(o.x + 0.05 * sin(o.y * 9.0) + 0.04 * sin(o.z * 13.0)));
    l.color.rgb *= mix(vec3(1.0), vec3(0.60, 0.74, 0.90), 0.75 * layer);
    l.color.rgb *= mix(vec3(1.0), vec3(0.80, 0.89, 0.98), belt);
    float stones = pebbles(o * m_Radius * 4.2 + 7.0) * smoothstep(0.1, 0.4, belt + 0.25);
    l.color.rgb = mix(l.color.rgb, vec3(0.13, 0.11, 0.10), stones);

    PBRSurface surface = PBRLightingUtils_createPBRSurface(normalize(g_CameraPosition - p));
    surface.albedo = l.color.rgb;
    surface.normal = l.normal;
    surface.roughness = clamp(l.roughness, 0.05, 1.0);
    surface.metallic = 0.0;
    surface.ao = vec3(l.ao * (0.72 + 0.28 * n.y));
    PBRLightingUtils_calculatePreLightingValues(surface);

    vec3 local = vec3(0.0);  // point and spot lights, which the sun's shadows leave alone
    for(int i = 0; i < NB_LIGHTS; i += 3){
        if(i >= g_LightCount * 3) break;
        vec3 before = surface.directLightContribution;
        PBRLightingUtils_computeDirectLightContribution(g_LightData[i], g_LightData[i+1], g_LightData[i+2], surface);
        if(g_LightData[i].w > 0.5){
            local += surface.directLightContribution - before;
            surface.directLightContribution = before;
        }
    }
    surface.directLightContribution *= mix(1.0, l.ao, 0.45);
    PBRLightingUtils_computeProbesContribution(surface);

    vec3 ambient = local;
    if(g_IsFirstLightPass){
        ambient += surface.envLightContribution;
    }
    gl_FragColor.rgb = surface.directLightContribution + ambient;
    gl_FragColor.a = AmbientShare_encode(ambient, surface.directLightContribution);
}
