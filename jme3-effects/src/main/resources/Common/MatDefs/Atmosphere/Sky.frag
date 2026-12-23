#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Atmosphere/Atmosphere.glsllib"

uniform sampler2D m_TransmittanceLut;
uniform sampler2D m_SkyViewLut;
uniform float m_CameraAltitude;
uniform vec3 m_SunDirection;
uniform vec3 m_SunIlluminance;
uniform float m_SunDiskLimit;
varying vec3 direction;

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
        vec3 transmittance = vec3(1.0);
        vec2 range = Atmosphere_intersectTop(m_CameraAltitude, dir.y);
        if (m_CameraAltitude < m_PlanetSize.y) {
            transmittance = Atmosphere_transmittanceToTop(m_TransmittanceLut, m_CameraAltitude, dir.y);
        } else if (range.y > range.x) {
            float h = m_PlanetSize.y;
            float mu = ((m_PlanetSize.x + m_CameraAltitude) * dir.y + range.x) / (m_PlanetSize.x + h);
            transmittance = Atmosphere_transmittanceToTop(m_TransmittanceLut, h, mu);
        }
        color += disk * limbDarkening * radiance * transmittance;
    }
    gl_FragColor = vec4(color, 1.0);
}
