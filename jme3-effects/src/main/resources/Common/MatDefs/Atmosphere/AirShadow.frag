#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"
#import "Common/MatDefs/Atmosphere/AerialPerspective.glsllib"
#import "Common/MatDefs/Atmosphere/SunOcclusion.glsllib"
#ifdef SUN_LIGHT_MAP
    #import "Common/ShaderLib/SunLightMap.glsllib"
#endif

// Sums up the sunlight that air in the shadow of the scene would have scattered towards the
// viewer. AirShadowComposite.frag takes it away again.

uniform DEPTHTEXTURE m_DepthTexture;
uniform vec3 m_CameraPosition;
uniform vec3 m_RayCorner;
uniform vec3 m_RayRight;
uniform vec3 m_RayUp;
// View depth = (x + y * depth) / (z + w * depth)
uniform vec4 m_DepthToView;
// How far the camera is above the ground, in world units
uniform float m_CameraHeight;
// The same for the water, or a huge number
uniform float m_SeaDistance;
#ifdef CLOUDS
    uniform sampler2D m_CloudColor;
    uniform sampler2D m_CloudDistance;
    uniform float m_UnitsPerKilometer;
#endif
varying vec2 texCoord;

const int STEPS = 24;

// Every pixel of a 4x4 block starts elsewhere. The blur over 4x4 pixels hides this again.
float ditherAt(ivec2 pixel) {
    int x = pixel.x & 3;
    int y = pixel.y & 3;
    int z = x ^ y;
    int bayer = ((z & 1) << 3) | ((y & 1) << 2) | (z & 2) | (y >> 1);
    return (float(bayer) + 0.5) / 16.0;
}

void main() {
    float depth = getDepth(m_DepthTexture, texCoord).r;
    vec3 ray = m_RayCorner + texCoord.x * m_RayRight + texCoord.y * m_RayUp;
    float rayLength = length(ray);
    float viewDepth = (m_DepthToView.x + m_DepthToView.y * depth) / (m_DepthToView.z + m_DepthToView.w * depth);
    float end = 1.5 * m_SunOcclusionRange.w;
    if (depth < 1.0) {
        end = min(end, viewDepth * rayLength);
    }
    ray /= rayLength;
    if (m_SeaDistance <= 0.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0 / viewDepth);
        return;
    }
    if (ray.y < 0.0) {
        // The water may not be in the depth buffer
        end = min(end, m_SeaDistance / -ray.y);
        // The ground of the sky never is, but terrain can be lower than that
        if (depth == 1.0 && m_CameraHeight > 0.0) {
            end = min(end, m_CameraHeight / -ray.y);
        }
    }

    float cloudStart = 1.0e30;
    float cloudTransmittance = 1.0;
    #ifdef CLOUDS
        vec3 weighted = texture2D(m_CloudDistance, texCoord).xyz;
        if (weighted.z > 1.0e-4) {
            cloudStart = weighted.y / weighted.z * m_UnitsPerKilometer;
            cloudTransmittance = texture2D(m_CloudColor, texCoord).a;
        }
    #endif

    float jitter = ditherAt(ivec2(gl_FragCoord.xy));
    vec3 lost = vec3(0.0);
    float t0 = 0.0;
    vec3 light0 = vec3(0.0);
    for (int i = 0; i < STEPS; i++) {
        float f = float(i + 1) / float(STEPS);
        float t1 = end * f * f;
        vec3 light1 = AerialPerspective_sample(texCoord, t1).rgb;
        vec3 fromCamera = ray * mix(t0, t1, jitter);
        float lit = SunOcclusion_sunlight(m_CameraPosition + fromCamera);
        #ifdef SUN_LIGHT_MAP
            lit *= SunLightMap_getLight(fromCamera);
        #endif
        float visible = t1 > cloudStart ? cloudTransmittance : 1.0;
        lost += visible * (1.0 - lit) * max(light1 - light0, vec3(0.0));
        t0 = t1;
        light0 = light1;
    }
    // Alpha helps the blur to tell near from far. The distance itself may be too large for 16 bits.
    gl_FragColor = vec4(lost, 1.0 / viewDepth);
}
