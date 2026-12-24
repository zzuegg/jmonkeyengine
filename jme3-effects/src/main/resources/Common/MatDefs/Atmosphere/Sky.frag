#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Atmosphere/Atmosphere.glsllib"

uniform sampler2D m_TransmittanceLut;
uniform sampler2D m_SkyViewLut;
uniform float m_CameraAltitude;
uniform vec3 m_SunDirection;
uniform vec3 m_SunIlluminance;
uniform float m_SunDiskLimit;
varying vec3 direction;
#ifdef NIGHT_SKY
    #import "Common/MatDefs/Atmosphere/NightSky.glsllib"
#endif

// The air between the camera and space
vec3 transmittanceToSpace(float mu) {
    vec2 range = Atmosphere_intersectTop(m_CameraAltitude, mu);
    if (m_CameraAltitude < m_PlanetSize.y) {
        return Atmosphere_transmittanceToTop(m_TransmittanceLut, m_CameraAltitude, mu);
    } else if (range.y > range.x) {
        float h = m_PlanetSize.y;
        float entry = ((m_PlanetSize.x + m_CameraAltitude) * mu + range.x) / (m_PlanetSize.x + h);
        return Atmosphere_transmittanceToTop(m_TransmittanceLut, h, entry);
    }
    return vec3(1.0);
}

void main() {
    vec3 dir = normalize(direction);
    vec3 color = Atmosphere_skyRadiance(m_SkyViewLut, m_CameraAltitude, dir, m_SunDirection) * m_SunIlluminance;

    // The chord is more precise than the cosine for an angle this small.
    float offset = length(dir - m_SunDirection) / m_SunAngularRadius;
    float edge = max(fwidth(offset), 1.0e-4);
    float disk = clamp((1.0 - offset) / edge + 0.5, 0.0, 1.0);
    if (disk > 0.0 && m_SunDiskLimit > 0.0 && !Atmosphere_hitsGround(m_CameraAltitude, dir.y)) {
        float centerCos = sqrt(max(1.0 - offset * offset, 0.0));
        vec3 limbDarkening = pow(vec3(max(centerCos, 1.0e-3)), vec3(0.397, 0.503, 0.652));
        vec3 radiance = m_SunIlluminance / (ATMOSPHERE_PI * m_SunAngularRadius * m_SunAngularRadius);
        // Limit the disk before the air dims it, so that it still reddens at sunset.
        float peak = max(max(radiance.r, radiance.g), radiance.b);
        radiance *= min(1.0, m_SunDiskLimit / max(peak, 1.0e-6));
        color += disk * limbDarkening * radiance * transmittanceToSpace(dir.y);
    }
#ifdef NIGHT_SKY
    float pixel = max(length(dFdx(dir)), length(dFdy(dir)));
    #ifdef MOONLIT
        color += Atmosphere_skyRadiance(m_MoonViewLut, m_CameraAltitude, dir, m_MoonDirection) * m_MoonIlluminance;
    #endif
    if (!Atmosphere_hitsGround(m_CameraAltitude, dir.y)) {
        float strength = max(max(m_SunIlluminance.r, m_SunIlluminance.g), m_SunIlluminance.b);
        float brightness = max(max(color.r, color.g), color.b) / max(strength, 1.0e-6);
        vec3 lights = NightSky_glow() * m_StarBrightness;
        // Like the disk of the sun, they stay out of light probes.
        if (m_SunDiskLimit > 0.0) {
            float moon = NightSky_moonCoverage(dir, pixel);
            // A bright sky outshines the stars.
            float visible = max(1.0 - brightness / 0.02, 0.0) * (1.0 - moon);
            if (visible > 0.0 && m_StarBrightness > 0.0) {
                lights += NightSky_stars(dir, pixel) * m_StarBrightness * visible * visible;
            }
            if (moon > 0.0) {
                // By day it is only as bright as the sky itself.
                float day = clamp(brightness / 0.02, 0.0, 1.0);
                lights += moon * NightSky_moon(dir, m_SunDirection) * mix(1.0, 0.12, day);
            }
        }
        color += lights * strength * transmittanceToSpace(dir.y);
    }
#endif
    gl_FragColor = vec4(color, 1.0);
}
