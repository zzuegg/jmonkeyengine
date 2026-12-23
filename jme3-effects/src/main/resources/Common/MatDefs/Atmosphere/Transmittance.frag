#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Atmosphere/Atmosphere.glsllib"

uniform vec2 m_LutSize;
varying vec2 texCoord;

const int STEPS = 64;

void main() {
    vec2 unit = Atmosphere_uvToUnit(texCoord, m_LutSize);
    float H = Atmosphere_horizonDistance(m_PlanetSize.y);
    float rho = H * unit.y;
    float altitude = rho * rho / (sqrt(rho * rho + m_PlanetSize.x * m_PlanetSize.x) + m_PlanetSize.x);
    float dMin = m_PlanetSize.y - altitude;
    float dMax = rho + H;
    float d = dMin + unit.x * (dMax - dMin);
    float r = m_PlanetSize.x + altitude;
    float mu = d <= 0.0 ? 1.0 : clamp((H * H - rho * rho - d * d) / (2.0 * r * d), -1.0, 1.0);

    vec3 depth = vec3(0.0);
    float dt = d / float(STEPS);
    for (int i = 0; i < STEPS; i++) {
        depth += Atmosphere_getMedium(Atmosphere_altitudeAt(altitude, mu, (float(i) + 0.5) * dt)).extinction * dt;
    }
    gl_FragColor = vec4(exp(-depth), 1.0);
}
