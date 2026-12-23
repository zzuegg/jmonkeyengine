#import "Common/ShaderLib/GLSLCompat.glsllib"

// For the technique MotionVectors of materials, see MotionVectors.glsllib.

uniform highp sampler2D m_MotionDepth;

varying vec4 motionNow;
varying vec4 motionBefore;

void main() {
    // Only where this object is the visible one, as in ObjectMotion.frag.
    float depth = texelFetch(m_MotionDepth, ivec2(gl_FragCoord.xy), 0).r;
    float tolerance = fwidth(gl_FragCoord.z) + 1e-6;
    if (abs(gl_FragCoord.z - depth) > tolerance || motionBefore.w <= 1e-6) {
        discard;
    }
    gl_FragColor = vec4((motionNow.xy / motionNow.w - motionBefore.xy / motionBefore.w) * 0.5, 0.0, 0.0);
}
