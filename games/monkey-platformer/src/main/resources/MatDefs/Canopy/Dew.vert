#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

attribute vec3 inPosition;
attribute vec3 inNormal;

varying vec3 wPosition;
varying vec3 wNormal;

void main(){
    vec4 pos = vec4(inPosition, 1.0);
    gl_Position = TransformWorldViewProjection(pos);
    wPosition = TransformWorld(pos).xyz;
    wNormal = TransformWorldNormal(inNormal);
}
