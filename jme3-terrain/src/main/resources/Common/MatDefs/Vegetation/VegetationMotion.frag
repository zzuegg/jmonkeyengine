#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Vegetation/VegetationCoverage.glsllib"

// How far plants have moved on the screen since the previous frame, see MotionVectors.glsllib.

uniform highp sampler2D m_MotionDepth;
// described in MotionVectors.glsllib
uniform vec4 m_MotionData[14];

#ifndef IMPOSTOR
    varying vec3 wPosition;
#endif
#ifdef WIND
    varying vec3 windMotion;
#endif

vec3 project(int first, vec3 position) {
    vec4 point = vec4(position, 1.0);
    return vec3(dot(m_MotionData[first], point), dot(m_MotionData[first + 1], point),
            dot(m_MotionData[first + 3], point));
}

void main() {
    // The other passes have left out pixels of leaves and of fading plants. Something else is
    // visible there, so its depth is different.
    vec3 position = wPosition;
    float depth = gl_FragCoord.z;
    float tolerance = fwidth(depth) + 1e-6;
    #ifdef IMPOSTOR
        position = Impostor_getPosition(Impostor_read());
        depth = Impostor_getDepth(position);
        tolerance = 1e-6;
    #endif
    if (abs(depth - texelFetch(m_MotionDepth, ivec2(gl_FragCoord.xy), 0).r) > tolerance) {
        discard;
    }
    vec3 before = position;
    #ifdef WIND
        before -= windMotion;
    #endif
    vec3 now = project(0, position - m_MotionData[11].xyz);
    vec3 previous = project(4, before - m_MotionData[12].xyz);
    if (previous.z <= 1e-6) {
        discard;
    }
    gl_FragColor = vec4((now.xy / now.z - previous.xy / previous.z) * 0.5, 0.0, 0.0);
}
