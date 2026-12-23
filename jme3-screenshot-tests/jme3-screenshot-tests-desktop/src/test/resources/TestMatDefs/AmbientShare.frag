#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec4 g_AmbientLightColor;
uniform vec4 m_Color;

void main() {
    vec3 direct = vec3(0.0);
    for (int i = 0; i < NB_LIGHTS; i += 3) {
        if (i >= g_LightCount * 3) {
            break;
        }
        direct += g_LightData[i].rgb;
    }
    vec3 ambient = g_IsFirstLightPass ? g_AmbientLightColor.rgb : vec3(0.0);
    gl_FragColor.rgb = m_Color.rgb * (direct + ambient);
    gl_FragColor.a = g_IsFirstLightPass ? ambient.g / max(direct.g + ambient.g, 0.0001) : 1.0;
}
