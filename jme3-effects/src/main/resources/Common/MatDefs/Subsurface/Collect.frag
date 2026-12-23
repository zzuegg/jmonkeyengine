#import "Common/ShaderLib/GLSLCompat.glsllib"

// Leaves out light that another object covers. The result is 1 in alpha where there is light to
// spread, and 0 in all channels elsewhere, so that both can be filtered together.

uniform sampler2D m_Light;
uniform sampler2D m_Depth;
uniform vec4 m_DepthToDistance;
uniform float m_DistanceShift;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 light = texelFetch(m_Light, pixel, 0);
    gl_FragColor = vec4(0.0);
    if (light.a == 0.0) {
        return;
    }
    float depth = texelFetch(m_Depth, pixel, 0).r;
    float distance = (m_DepthToDistance.x * depth + m_DepthToDistance.y)
            / (m_DepthToDistance.z * depth + m_DepthToDistance.w);
    // Half floats are exact to 0.0005. Broken values must not spread.
    if (abs(light.a + m_DistanceShift - distance) < 0.002 * abs(distance)
            && !any(isnan(light.rgb))) {
        gl_FragColor = vec4(min(light.rgb, 65000.0), 1.0);
    }
}
