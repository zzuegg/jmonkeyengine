#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"
#import "Common/MatDefs/Atmosphere/AerialPerspective.glsllib"

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
uniform sampler2D m_CloudColor;
uniform sampler2D m_CloudDistance;
uniform vec3 m_RayCorner;
uniform vec3 m_RayRight;
uniform vec3 m_RayUp;
// View depth = (x + y * depth) / (z + w * depth)
uniform vec4 m_DepthToView;
uniform float m_UnitsPerKilometer;
varying vec2 texCoord;

vec3 addClouds(vec3 color, float depth, float rayLength, vec4 cloud, vec2 distances, vec4 air) {
    float visible = 1.0;
    if (depth < 1.0) {
        float viewDepth = (m_DepthToView.x + m_DepthToView.y * depth) / (m_DepthToView.z + m_DepthToView.w * depth);
        // The part of the cloud in front of the surface, if it extends as far behind its average depth as in front
        float surface = rayLength * viewDepth / m_UnitsPerKilometer;
        visible = clamp((surface - distances.x) / max(2.0 * (distances.y - distances.x), 1.0e-3), 0.0, 1.0);
    }
    float opacity = visible * (1.0 - cloud.a);
    // The air in front of the cloud covers it. The air behind it is hidden along with the scene.
    return color * (1.0 - opacity) + visible * cloud.rgb * m_SunIlluminance * air.a + opacity * air.rgb;
}

void main() {
    vec4 cloud = texture2D(m_CloudColor, texCoord);
    vec3 weighted = texture2D(m_CloudDistance, texCoord).xyz;
    vec2 distances = weighted.xy / max(weighted.z, 1.0e-4);
    float rayLength = length(m_RayCorner + texCoord.x * m_RayRight + texCoord.y * m_RayUp);
    vec4 air = AerialPerspective_sample(texCoord, distances.y * m_UnitsPerKilometer);
#ifdef RESOLVE_DEPTH_MS
    vec4 sum = vec4(0.0);
    for (int i = 0; i < m_NumSamplesDepth; i++) {
        vec4 color = fetchTextureSample(m_Texture, texCoord, i);
        sum += vec4(addClouds(color.rgb, fetchTextureSample(m_DepthTexture, texCoord, i).r, rayLength,
                cloud, distances, air), color.a);
    }
    gl_FragColor = sum / float(m_NumSamplesDepth);
#else
    vec4 color = getColor(m_Texture, texCoord);
    gl_FragColor = vec4(addClouds(color.rgb, getDepth(m_DepthTexture, texCoord).r, rayLength,
            cloud, distances, air), color.a);
#endif
}
