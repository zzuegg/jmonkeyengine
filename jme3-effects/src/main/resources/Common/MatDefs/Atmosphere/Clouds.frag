#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp sampler3D;
#endif
#define texture2D texture
#import "Common/MatDefs/Atmosphere/Atmosphere.glsllib"
#import "Common/MatDefs/Atmosphere/Clouds.glsllib"

uniform sampler2D m_TransmittanceLut;
uniform float m_CameraAltitude;
uniform vec3 m_SunDirection;
uniform vec3 m_RayCorner;
uniform vec3 m_RayRight;
uniform vec3 m_RayUp;
// Light from above and below, for a sun of illuminance 1
uniform vec3 m_SkyLight;
uniform vec3 m_GroundLight;
uniform vec2 m_Jitter;
uniform float m_FrameOffset;
uniform vec2 m_TargetSize;
uniform float m_MaxDistance;

in vec2 texCoord;
// Light towards the viewer and transmittance
layout(location = 0) out vec4 outColor;
// Kilometers to the front and to the average depth of the cloud, and opacity. The
// distances are multiplied by the opacity, so that filters ignore clear sky.
layout(location = 1) out vec4 outDistance;

const int MAX_STEPS = 256;
// Steps grow with the distance, as the size of a pixel does: by this share of the distance plus START
const float STEP_GROWTH = 0.012;
const float STEP_START = 3.3;
const int SUN_STEPS = 6;

float henyeyGreenstein(float cosTheta, float g) {
    float base = 1.0 + g * g - 2.0 * g * cosTheta;
    return (1.0 - g * g) / (4.0 * ATMOSPHERE_PI * base * sqrt(base));
}

// Light that reaches a point from the sun, times the phase function. Follows
// Wrenninge et al. (2013): each further scattering order sees thinner clouds and scatters more evenly.
float sunlight(vec3 offset, float lod, float cosTheta) {
    float depth = 0.0;
    float previous = 0.0;
    for (int i = 0; i < SUN_STEPS; i++) {
        float f = float(i + 1) / float(SUN_STEPS);
        float next = 1.6 * f * f * f + 0.02 * f;
        vec3 p = offset + m_SunDirection * 0.5 * (previous + next);
        float altitude = Atmosphere_altitudeAt(m_CameraAltitude, p.y / max(length(p), 1.0e-6), length(p));
        depth += Clouds_extinction(p, altitude, lod + float(i) * 0.5) * (next - previous);
        previous = next;
    }
    float result = 0.0;
    float energy = 1.0;
    float thinning = 1.0;
    float eccentricity = 1.0;
    for (int i = 0; i < 4; i++) {
        float phase = mix(henyeyGreenstein(cosTheta, -0.2 * eccentricity),
                henyeyGreenstein(cosTheta, 0.8 * eccentricity), 0.7);
        result += energy * phase * exp(-depth * thinning);
        energy *= 0.85;
        thinning *= 0.4;
        eccentricity *= 0.5;
    }
    return result;
}

// Where the ray is inside the cloud layer
vec2 layerRange(float mu) {
    float bottom = m_CloudLayer.x;
    float top = m_CloudLayer.x + m_CloudLayer.y;
    float h = m_CameraAltitude;
    float rmu = (m_PlanetSize.x + h) * mu;
    float discTop = rmu * rmu + (top - h) * (2.0 * m_PlanetSize.x + top + h);
    if (discTop <= 0.0) {
        return vec2(0.0);
    }
    float rootTop = sqrt(discTop);
    float discBottom = rmu * rmu + (bottom - h) * (2.0 * m_PlanetSize.x + bottom + h);
    float rootBottom = sqrt(max(discBottom, 0.0));
    vec2 range = vec2(max(-rmu - rootTop, 0.0), -rmu + rootTop);
    if (h < bottom) {
        if (Atmosphere_hitsGround(h, mu)) {
            return vec2(0.0);
        }
        range.x = -rmu + rootBottom;
    } else if (discBottom > 0.0 && mu < 0.0) {
        range.y = -rmu - rootBottom;
    }
    return range;
}

void main() {
    vec2 view = texCoord + m_Jitter / m_TargetSize;
    vec3 direction = normalize(m_RayCorner + view.x * m_RayRight + view.y * m_RayUp);
    vec2 range = layerRange(direction.y);
    range.y = min(range.y, m_MaxDistance);
    outColor = vec4(0.0, 0.0, 0.0, 1.0);
    outDistance = vec4(0.0);
    if (range.y <= range.x) {
        return;
    }

    // Interleaved gradient noise (Jimenez 2014), moved every frame
    vec2 pixel = gl_FragCoord.xy + 5.588238 * m_FrameOffset;
    float noise = fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));

    float cosTheta = dot(direction, m_SunDirection);
    vec3 light = vec3(0.0);
    float transmittance = 1.0;
    float front = -1.0;
    float weightedDistance = 0.0;
    float weights = 0.0;
    float t = range.x;
    // Always reaches the far end, with longer steps if need be
    float growth = max(STEP_GROWTH,
            pow((range.y + STEP_START) / (range.x + STEP_START), 1.0 / float(MAX_STEPS)) - 1.0);
    for (int i = 0; i < MAX_STEPS && t < range.y; i++) {
        float dt = min(growth * (STEP_START + t), range.y - t);
        float s = t + noise * dt;
        t += dt;
        float altitude = Atmosphere_altitudeAt(m_CameraAltitude, direction.y, s);
        float lod = clamp(log2(max(s * 0.05, 1.0e-3)), -2.0, 3.0);
        vec3 offset = direction * s;
        float extinction = Clouds_extinction(offset, altitude, lod);
        if (extinction <= 0.0) {
            continue;
        }
        if (front < 0.0) {
            front = s;
        }
        float sunMu = ((m_PlanetSize.x + m_CameraAltitude) * m_SunDirection.y + s * cosTheta) / (m_PlanetSize.x + altitude);
        vec3 sun = Atmosphere_transmittanceToSun(m_TransmittanceLut, altitude, sunMu) * sunlight(offset, max(lod, 0.0), cosTheta);
        float height = clamp((altitude - m_CloudLayer.x) / m_CloudLayer.y, 0.0, 1.0);
        vec3 ambient = mix(m_GroundLight, m_SkyLight, 0.25 + 0.75 * height) * (0.35 + 0.65 * height);
        float stepTransmittance = exp(-extinction * dt);
        float absorbed = transmittance * (1.0 - stepTransmittance);
        light += absorbed * (sun + ambient);
        weightedDistance += absorbed * s;
        weights += absorbed;
        transmittance *= stepTransmittance;
        if (transmittance < 0.005) {
            transmittance = 0.0;
            break;
        }
    }
    if (weights > 0.0) {
        // Clouds melt into the haze where the layer ends.
        float fade = 1.0 - smoothstep(0.6 * m_MaxDistance, m_MaxDistance, weightedDistance / weights);
        outColor = vec4(light * fade, mix(1.0, transmittance, fade));
        outDistance = vec4(vec2(front, weightedDistance / weights), 1.0, 0.0) * (1.0 - outColor.a);
    }
}
