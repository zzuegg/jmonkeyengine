#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Atmosphere/Atmosphere.glsllib"

uniform vec2 m_LutSize;
uniform sampler2D m_TransmittanceLut;
varying vec2 texCoord;

const int RINGS = 8;
// Sectors of a half circle. The other half is a mirror image.
const int SECTORS = 4;
const int STEPS = 20;

// Radiance of all scattering orders above the first, as an isotropic source.
void main() {
    vec2 unit = Atmosphere_uvToUnit(texCoord, m_LutSize);
    float sunMu = unit.x * 2.0 - 1.0;
    float altitude = unit.y * m_PlanetSize.y;
    vec3 sun = vec3(sqrt(max(1.0 - sunMu * sunMu, 0.0)), sunMu, 0.0);

    vec3 secondOrder = vec3(0.0);
    vec3 transfer = vec3(0.0);
    for (int i = 0; i < RINGS * SECTORS; i++) {
        float y = 1.0 - 2.0 * (float(i / SECTORS) + 0.5) / float(RINGS);
        float phi = ATMOSPHERE_PI * (float(i % SECTORS) + 0.5) / float(SECTORS);
        float s = sqrt(1.0 - y * y);
        vec3 direction = vec3(s * cos(phi), y, s * sin(phi));
        float cosTheta = dot(direction, sun);

        bool ground = Atmosphere_hitsGround(altitude, y);
        float end = ground ? Atmosphere_groundDistance(altitude, y) : Atmosphere_intersectTop(altitude, y).y;
        float dt = end / float(STEPS);
        vec3 transmittance = vec3(1.0);
        for (int j = 0; j < STEPS; j++) {
            float t = (float(j) + 0.5) * dt;
            float h = max(Atmosphere_altitudeAt(altitude, y, t), 0.0);
            float mu = ((m_PlanetSize.x + altitude) * sunMu + t * cosTheta) / (m_PlanetSize.x + h);
            Medium medium = Atmosphere_getMedium(h);
            vec3 scattering = medium.rayleigh + medium.mie;
            vec3 stepTransmittance = exp(-medium.extinction * dt);
            vec3 weight = transmittance * scattering * (1.0 - stepTransmittance) / max(medium.extinction, vec3(1.0e-9));
            secondOrder += weight * Atmosphere_transmittanceToSun(m_TransmittanceLut, h, mu) / (4.0 * ATMOSPHERE_PI);
            transfer += weight;
            transmittance *= stepTransmittance;
        }
        if (ground) {
            float mu = ((m_PlanetSize.x + altitude) * sunMu + end * cosTheta) / m_PlanetSize.x;
            secondOrder += transmittance * Atmosphere_transmittanceToSun(m_TransmittanceLut, 0.0, mu)
                    * max(mu, 0.0) * m_GroundAlbedo / ATMOSPHERE_PI;
        }
    }
    float directions = float(RINGS * SECTORS);
    secondOrder /= directions;
    transfer /= directions;
    gl_FragColor = vec4(secondOrder / (1.0 - transfer), 1.0);
}
