#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_ViewMatrix;
varying vec3 wNormal;

void main(){
    vec3 n = normalize((g_ViewMatrix * vec4(gl_FrontFacing ? wNormal : -wNormal, 0.0)).xyz);
    gl_FragColor = vec4(n.xy * 0.5 + 0.5, -n.z * 0.5 + 0.5, 1.0);
}
