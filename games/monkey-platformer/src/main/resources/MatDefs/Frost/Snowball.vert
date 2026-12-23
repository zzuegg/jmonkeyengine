#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

attribute vec3 inPosition;
attribute vec3 inNormal;

varying vec3 wPosition;
varying vec3 wNormal;
varying vec3 at;        // on the ball, which turns with it
varying vec3 axisX;     // the axes of the ball in the world
varying vec3 axisY;
varying vec3 axisZ;

void main(){
    vec4 pos = vec4(inPosition, 1.0);
    gl_Position = TransformWorldViewProjection(pos);
    wPosition = TransformWorld(pos).xyz;
    wNormal = TransformWorldNormal(inNormal);
    at = inPosition;
    axisX = normalize(TransformWorldNormal(vec3(1.0, 0.0, 0.0)));
    axisY = normalize(TransformWorldNormal(vec3(0.0, 1.0, 0.0)));
    axisZ = normalize(TransformWorldNormal(vec3(0.0, 0.0, 1.0)));
}
