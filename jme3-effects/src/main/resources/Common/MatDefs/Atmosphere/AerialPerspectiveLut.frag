#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Atmosphere/Atmosphere.glsllib"

// x: width and height of a slice, y: number of slices, which lie side by side
uniform vec2 m_LutSize;
uniform sampler2D m_TransmittanceLut;
uniform sampler2D m_MultiScatteringLut;
uniform float m_CameraAltitude;
uniform vec3 m_SunDirection;
// World space directions with a view depth of 1
uniform vec3 m_RayCorner;
uniform vec3 m_RayRight;
uniform vec3 m_RayUp;
// Kilometers. x: distance at which the first slice starts, y: distance from there to the end of the last
uniform vec2 m_SliceRange;
varying vec2 texCoord;

void main() {
    vec2 pixel = floor(texCoord * vec2(m_LutSize.x * m_LutSize.y, m_LutSize.x));
    float slice = floor(pixel.x / m_LutSize.x);
    pixel.x -= slice * m_LutSize.x;
    vec2 view = pixel / (m_LutSize.x - 1.0);
    vec3 direction = normalize(m_RayCorner + view.x * m_RayRight + view.y * m_RayUp);

    float f = (slice + 1.0) / m_LutSize.y;
    // Terrain may lie below the ideal sphere, so the ground does not end the ray.
    vec2 range = Atmosphere_intersectTop(m_CameraAltitude, direction.y);
    range.y = min(range.y, m_SliceRange.x + m_SliceRange.y * f * f);
    vec3 radiance = vec3(0.0);
    vec3 transmittance = vec3(1.0);
    if (range.y > range.x) {
        Atmosphere_integrate(m_TransmittanceLut, m_MultiScatteringLut, m_CameraAltitude, direction, m_SunDirection,
                range.x, range.y, 6 + int(slice * 0.5), radiance, transmittance);
    }
    gl_FragColor = vec4(radiance, dot(transmittance, vec3(1.0 / 3.0)));
}
