#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Atmosphere/Atmosphere.glsllib"

uniform vec2 m_LutSize;
uniform sampler2D m_TransmittanceLut;
uniform sampler2D m_MultiScatteringLut;
uniform float m_CameraAltitude;
uniform vec3 m_SunDirection;
varying vec2 texCoord;

const int STEPS = 32;

void main() {
    vec2 unit = Atmosphere_uvToUnit(texCoord, m_LutSize);
    float altitude = m_CameraAltitude;
    float beta = acos(clamp(Atmosphere_horizonDistance(altitude) / (m_PlanetSize.x + altitude), 0.0, 1.0));
    float horizonAngle = ATMOSPHERE_PI - beta;
    bool ground = unit.y >= 0.5;
    float c = ground ? 2.0 * unit.y - 1.0 : 1.0 - 2.0 * unit.y;
    float angle = ground ? horizonAngle + beta * c * c : horizonAngle * (1.0 - c * c);
    float mu = cos(angle);
    float s = sin(angle);

    float cosAzimuth = 1.0 - 2.0 * unit.x * unit.x;
    float sinAzimuth = sqrt(max(1.0 - cosAzimuth * cosAzimuth, 0.0));
    vec3 direction = vec3(s * cosAzimuth, mu, s * sinAzimuth);
    float sunMu = m_SunDirection.y;
    vec3 sun = vec3(sqrt(max(1.0 - sunMu * sunMu, 0.0)), sunMu, 0.0);

    vec2 range = Atmosphere_intersectTop(altitude, mu);
    if (ground) {
        range.y = Atmosphere_groundDistance(altitude, mu);
    }
    if (range.y <= range.x) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec3 radiance;
    vec3 transmittance;
    Atmosphere_integrate(m_TransmittanceLut, m_MultiScatteringLut, altitude, direction, sun,
            range.x, range.y, STEPS, radiance, transmittance);
    if (ground) {
        float groundMu = ((m_PlanetSize.x + altitude) * sunMu + range.y * dot(direction, sun)) / m_PlanetSize.x;
        vec3 irradiance = Atmosphere_transmittanceToSun(m_TransmittanceLut, 0.0, groundMu) * max(groundMu, 0.0)
                + ATMOSPHERE_PI * Atmosphere_multiScattering(m_MultiScatteringLut, 0.0, groundMu);
        radiance += transmittance * irradiance * m_GroundAlbedo / ATMOSPHERE_PI;
    }
    gl_FragColor = vec4(radiance, 1.0);
}
