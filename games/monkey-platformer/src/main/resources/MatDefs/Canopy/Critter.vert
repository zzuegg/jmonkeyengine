#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/MotionVectors.glsllib"

uniform float g_Time;
uniform vec3 m_Limb;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec4 inColor;

varying vec3 wPosition;
varying vec3 wNormal;
varying vec4 shade;

// Moves the limbs of an animal that stands at a place in the world
vec4 swing(vec3 at, float time){
    float t = time * m_Limb.z + inColor.b * 6.2832 + at.x * 3.0 + at.z * 3.0;
    float far = (1.0 - inColor.a) * step(0.0001, m_Limb.z);
    return vec4(inPosition + vec3(0.0, max(sin(t), 0.0) * m_Limb.y, cos(t) * m_Limb.x) * far, 1.0);
}

void main(){
    vec4 pos = swing(TransformWorld(vec4(0.0, 0.0, 0.0, 1.0)).xyz, g_Time);
    gl_Position = TransformWorldViewProjection(pos);
    wPosition = TransformWorld(pos).xyz;
    wNormal = TransformWorldNormal(inNormal);
    shade = vec4(inColor.rg, 0.5, 1.0);
    #ifdef MOTION_VECTORS
        vec3 root = MotionVectors_getPreviousWorld(vec4(0.0, 0.0, 0.0, 1.0));
        MotionVectors_set(wPosition, MotionVectors_getPreviousWorld(swing(root, MotionVectors_getPreviousTime())));
    #endif
}
