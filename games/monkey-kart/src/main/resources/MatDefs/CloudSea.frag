#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/CloudSea.glsllib"
#ifdef SUN_SHADOWS
    #import "Common/ShaderLib/SunShadows.glsllib"
#endif

uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec4 m_Light;
uniform vec4 m_Shade;
uniform vec4 m_FogColor;
uniform float m_FogDensity;
uniform float m_Height;
uniform vec3 g_CameraPosition;

varying vec3 position;
varying float depth;

void main() {
    vec2 p = position.xz;
    vec3 way = position - g_CameraPosition;
    float far = length(way);
    way /= far;

    // What is smaller than a pixel is left out before it can flicker.
    float pixel = max(length(dFdx(p)), length(dFdy(p)));
    float lod = max(log2(pixel * 1024.0 / 104.0), 1.5);
    float e = max(0.7, pixel * 1.5);
    float here = CloudSea_height(p, lod);
    float dx = CloudSea_height(p + vec2(e, 0.0), lod) - here;
    float dz = CloudSea_height(p + vec2(0.0, e), lod) - here;
    float puff = textureLod(m_Noise, (p - m_Moved) / 33.0, max(log2(pixel * 1024.0 / 33.0), 1.0)).r;
    vec3 n = normalize(vec3(-dx * m_Height * 1.8 / e, 1.0, -dz * m_Height * 1.8 / e));

    float lit = clamp(dot(n, m_SunDirection) * 0.62 + 0.38, 0.0, 1.0);
    float tall = clamp(here * 0.85 + puff * 0.30, 0.0, 1.0);
    vec3 color = mix(m_Shade.rgb, m_Light.rgb, clamp(lit * lit * (0.10 + 1.45 * tall), 0.0, 1.0));
    // Light that comes through the crests on the side of the sun.
    float toSun = clamp(dot(way, m_SunDirection), 0.0, 1.0);
    color += m_SunColor.rgb * 0.30 * pow(toSun, 5.0) * smoothstep(0.45, 0.9, tall);

    #ifdef SUN_SHADOWS
        // Hard edges would look like stone.
        float close = 1.0 - smoothstep(25.0, 95.0, far);
        if (close > 0.0) {
            float sunlight = SunShadows_getLight(position - m_SunShadowData[9].xyz, vec3(0.0, 1.0, 0.0), 0.0);
            color *= 1.0 - 0.15 * close * (1.0 - sunlight);
        }
    #endif
    float fog = 1.0 - exp(-far * far * m_FogDensity * m_FogDensity);
    color = mix(color, m_FogColor.rgb, fog * 0.8);

    // The land disappears in it little by little.
    float alpha = smoothstep(-0.3, 3.2, depth + 2.4 * (puff - 0.5));
    // A cloud in front of the lens is no wall.
    alpha *= smoothstep(1.0, 7.0, far);
    // The far end becomes the haze of the sky, without a line between them.
    alpha *= 1.0 - smoothstep(220.0, 1100.0, far);
    gl_FragColor = vec4(color, alpha);
}
