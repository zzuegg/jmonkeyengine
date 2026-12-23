#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

uniform float m_LeastSize;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec2 corner;
varying float light;

void main(){
    vec4 middle = TransformWorldView(vec4(inPosition, 1.0));
    float away = length(middle.xyz);
    float size = abs(inTexCoord.x);
    float shown = max(size, away * m_LeastSize);
    corner = sign(vec2(inTexCoord.x, inNormal.y));
    light = size / shown;
    // a little closer than the bulb, which would cut the glow in half
    middle.xyz *= max(1.0 - size / max(away, 0.01), 0.2);
    middle.xy += corner * shown;
    gl_Position = g_ProjectionMatrix * middle;
}
