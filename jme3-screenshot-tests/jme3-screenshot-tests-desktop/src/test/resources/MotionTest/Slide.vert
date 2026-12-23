#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/Skinning.glsllib"
#import "Common/ShaderLib/MotionVectors.glsllib"

uniform float g_Time;
uniform vec3 m_Speed;

attribute vec3 inPosition;

void main() {
    vec4 position = vec4(inPosition, 1.0);
    #ifdef NUM_BONES
        Skinning_Compute(position);
    #endif
    vec3 world = TransformWorld(position).xyz + m_Speed * g_Time;
    gl_Position = g_ViewProjectionMatrix * vec4(world, 1.0);
    #ifdef MOTION_VECTORS
        vec4 before = vec4(inPosition, 1.0);
        #ifdef NUM_BONES
            MotionVectors_skinPrevious(before);
        #endif
        MotionVectors_set(world, MotionVectors_getPreviousWorld(before) + m_Speed * MotionVectors_getPreviousTime());
    #endif
}
