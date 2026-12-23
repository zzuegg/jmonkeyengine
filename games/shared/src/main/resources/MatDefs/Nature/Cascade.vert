#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
attribute vec4 inColor;

varying vec3 wPosition;
varying vec3 wNormal;
varying vec2 uv;
varying vec4 shade;

void main(){
    vec4 pos = vec4(inPosition, 1.0);
    gl_Position = TransformWorldViewProjection(pos);
    wPosition = TransformWorld(pos).xyz;
    wNormal = TransformWorldNormal(inNormal);
    uv = inTexCoord;
    shade = inColor;
}
