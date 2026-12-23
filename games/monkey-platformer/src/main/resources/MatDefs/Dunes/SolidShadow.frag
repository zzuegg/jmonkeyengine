#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "ShaderLib/SceneSurface.glsllib"

uniform vec4 m_Night;
uniform vec4 m_Haze;
uniform vec4 m_Dusk;
uniform vec4 m_Afterglow;
uniform sampler2D m_CloudNoise;
uniform float g_Time;

varying vec3 place;
varying vec2 uv;

#ifdef SCENE_SURFACE
    varying vec3 toCamera;
#else
    const vec3 toCamera = vec3(0.0, 1.0, 0.0);
#endif

void main(){
    float rim = uv.x;
    float breath = 0.88 + 0.12 * sin(g_Time * 1.7 + place.x * 0.35 + place.z * 0.27);
    if(uv.y > 1.5){
        // the last light around it, on the ground
        float a = rim * rim * 0.42;
        #ifdef SCENE_SURFACE
            discard;
        #else
            gl_FragColor = vec4(mix(m_Dusk.rgb, m_Afterglow.rgb, 0.35) * a * 0.55 * breath, a);
        #endif
        return;
    }
    vec2 p = place.xz + vec2(place.y * 0.7, place.y);
    float haze = texture2D(m_CloudNoise, p * 0.045 + vec2(g_Time * 0.006, 0.0)).b;
    haze *= texture2D(m_CloudNoise, p * 0.11 - vec2(0.0, g_Time * 0.009)).b * 1.6;
    vec3 color = mix(m_Night.rgb, m_Haze.rgb, clamp(haze, 0.0, 1.0));
    if(uv.y > 0.5){
        color = mix(color, m_Dusk.rgb * 0.55, rim * rim);
    } else {
        // wide and faint first, then a thin bright line right at the outline
        color += m_Dusk.rgb * (0.40 * rim * rim + 0.0) * breath;
        color += mix(m_Dusk.rgb, m_Afterglow.rgb, 0.5) * smoothstep(0.80, 1.0, rim) * 1.15 * breath;
    }
    SceneSurface_writeGlow(color, toCamera);  // the sun's own shadows must not darken it
}
