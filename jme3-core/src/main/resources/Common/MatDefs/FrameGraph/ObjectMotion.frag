#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

uniform sampler2D m_Depth;
uniform vec2 m_InverseResolution;
uniform float m_DepthStep;

varying vec4 now;
varying vec4 before;

void main() {
    // Only where this object is the visible one. This also leaves out the holes of
    // materials that discard pixels. Another shader has drawn the depth, so it can
    // be slightly different.
    float depth = texture2D(m_Depth, gl_FragCoord.xy * m_InverseResolution).r;
    float tolerance = fwidth(gl_FragCoord.z)
            // Rounding is relative to the value, and reversed depth has tiny ones far away.
            + (Depth_isReversed() ? 1e-5 * depth + m_DepthStep : 1e-6);
    if (abs(gl_FragCoord.z - depth) > tolerance || before.w <= 1e-6) {
        discard;
    }
    gl_FragColor = vec4((now.xy / now.w - before.xy / before.w) * 0.5, 0.0, 0.0);
}
