#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "ShaderLib/SceneSurface.glsllib"

uniform vec4 m_Second;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec4 m_FogColor;
uniform float m_FogDensity;
uniform vec3 g_CameraPosition;

varying vec3 position;
varying vec3 normal;
varying vec3 cloth;
varying float along;

void main() {
    // Bands, narrower to the end.
    float band = fract(along * (3.0 + along));
    float soft = max(fwidth(along) * 5.0, 0.02);
    float second = smoothstep(0.5 - soft, 0.5, band) * (1.0 - smoothstep(1.0 - soft, 1.0, band));
    vec3 color = mix(cloth, m_Second.rgb, second);
    float sun = dot(normalize(normal), m_SunDirection);
    // Thin cloth: some light comes through from behind.
    float light = max(sun, 0.0) + 0.40 * max(-sun, 0.0);
    color *= m_SunColor.rgb * light * 0.95 + vec3(0.36, 0.38, 0.46);
    float far = distance(g_CameraPosition, position);
    float fog = 1.0 - exp(-far * far * m_FogDensity * m_FogDensity);
    SceneSurface_writeGlow(mix(color, m_FogColor.rgb, fog), normal);
}
