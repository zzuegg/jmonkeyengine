#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"
#import "Common/MatDefs/Atmosphere/AerialPerspective.glsllib"

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
uniform vec3 m_RayCorner;
uniform vec3 m_RayRight;
uniform vec3 m_RayUp;
// View depth = (x + y * depth) / (z + w * depth)
uniform vec4 m_DepthToView;
varying vec2 texCoord;

vec3 applyAir(vec3 color, float depth) {
    if (depth >= 1.0) {
        // The sky already contains the light scattered along its rays.
        return color;
    }
    float viewDepth = (m_DepthToView.x + m_DepthToView.y * depth) / (m_DepthToView.z + m_DepthToView.w * depth);
    vec3 ray = m_RayCorner + texCoord.x * m_RayRight + texCoord.y * m_RayUp;
    vec4 air = AerialPerspective_sample(texCoord, length(ray) * viewDepth);
    return color * air.a + air.rgb;
}

void main() {
#ifdef RESOLVE_DEPTH_MS
    // Shade every sample, because an averaged depth is wrong along silhouettes.
    vec4 sum = vec4(0.0);
    for (int i = 0; i < m_NumSamplesDepth; i++) {
        vec4 color = fetchTextureSample(m_Texture, texCoord, i);
        sum += vec4(applyAir(color.rgb, fetchTextureSample(m_DepthTexture, texCoord, i).r), color.a);
    }
    gl_FragColor = sum / float(m_NumSamplesDepth);
#else
    vec4 color = getColor(m_Texture, texCoord);
    gl_FragColor = vec4(applyAir(color.rgb, getDepth(m_DepthTexture, texCoord).r), color.a);
#endif
}
