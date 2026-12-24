#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec4 inColor;

varying vec3 wPosition;
varying vec3 wNormal;
varying vec4 shade;

#if defined(TEXTURED) && !defined(TRIPLANAR)
    attribute vec2 inTexCoord;
    attribute vec4 inTangent;
    varying vec2 uv;
    varying vec4 wTan;
#endif

void main(){
    vec4 pos = vec4(inPosition, 1.0);
    gl_Position = TransformWorldViewProjection(pos);
    wPosition = TransformWorld(pos).xyz;
    wNormal = TransformWorldNormal(inNormal);
    shade = inColor;
    #if defined(TEXTURED) && !defined(TRIPLANAR)
        uv = inTexCoord;
        wTan = vec4(TransformWorld(vec4(inTangent.xyz, 0.0)).xyz, inTangent.w);
    #endif
}
