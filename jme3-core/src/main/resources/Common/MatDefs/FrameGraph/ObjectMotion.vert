#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/Skinning.glsllib"

// From the object to the screen in this frame and in the previous one, without jitter.
// For instances, from the world to the screen.
uniform mat4 m_CurrentMatrix;
uniform mat4 m_PreviousMatrix;

attribute vec3 inPosition;

varying vec4 now;
varying vec4 before;

#if defined(NUM_BONES) && !defined(JOINT_PALETTE) && !defined(JOINT_PALETTE_MAP)
uniform highp sampler2D m_PreviousBones;
uniform int m_FirstPreviousBone;

// Must match MotionVectors.
const int TEXELS_PER_ROW = 1536;

vec4 previousRow(int bone, int row) {
    int texel = (m_FirstPreviousBone + bone) * 3 + row;
    return texelFetch(m_PreviousBones, ivec2(texel % TEXELS_PER_ROW, texel / TEXELS_PER_ROW), 0);
}

void Skinning_ComputePrevious(inout vec4 position) {
    if (inHWBoneWeight.x == 0.0) {
        return;
    }
    vec3 result = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        if (inHWBoneWeight[i] != 0.0) {
            int bone = int(inHWBoneIndex[i]);
            result += inHWBoneWeight[i] * vec3(dot(previousRow(bone, 0), position),
                    dot(previousRow(bone, 1), position), dot(previousRow(bone, 2), position));
        }
    }
    position = vec4(result, 1.0);
}
#endif

void main() {
    vec4 position = vec4(inPosition, 1.0);
    vec4 previousPosition = position;
    #ifdef NUM_BONES
        Skinning_Compute(position);
        Skinning_ComputePrevious(previousPosition);
    #endif
    gl_Position = TransformWorldViewProjection(position);
    #ifdef INSTANCING
        now = m_CurrentMatrix * TransformWorld(position);
        before = m_PreviousMatrix * TransformWorld(previousPosition);
    #else
        now = m_CurrentMatrix * position;
        before = m_PreviousMatrix * previousPosition;
    #endif
}
