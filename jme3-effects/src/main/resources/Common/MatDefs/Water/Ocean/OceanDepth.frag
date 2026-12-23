#import "Common/ShaderLib/GLSLCompat.glsllib"

// Adds the surface of the water to the depth of the scene.

uniform sampler2D m_SceneDepth;
uniform sampler2D m_SurfaceDistance;
uniform vec3 m_RayCorner;
uniform vec3 m_RayAcross;
uniform vec3 m_RayUp;
uniform vec2 m_NearFar;

varying vec2 texCoord;

void main() {
    float depth = texture2D(m_SceneDepth, texCoord).r;
    float hit = texture2D(m_SurfaceDistance, texCoord).r;
    if (hit > 0.0) {
        float z = hit / length(m_RayCorner + texCoord.x * m_RayAcross + texCoord.y * m_RayUp);
        z = max(z, m_NearFar.x);
        float surface = m_NearFar.y * (z - m_NearFar.x) / (z * (m_NearFar.y - m_NearFar.x));
        // The sea goes on behind the far plane, but it is not sky.
        depth = min(depth, min(surface, 0.9999998));
    }
    gl_FragColor = vec4(1.0);
    gl_FragDepth = depth;
}
