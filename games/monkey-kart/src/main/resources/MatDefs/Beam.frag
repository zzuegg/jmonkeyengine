#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;
uniform float m_Strength;
uniform vec3 g_CameraPosition;

varying vec3 position;
varying vec3 normal;
varying float along;

void main() {
    vec3 view = g_CameraPosition - position;
    float far = length(view);
    // The cone is thickest where it is seen straight, and thins out to its sides.
    float thick = abs(dot(normalize(normal), view / far));
    float alpha = thick * thick * (1.0 - smoothstep(0.15, 1.0, along)) * smoothstep(4.0, 22.0, far);
    gl_FragColor = vec4(m_Color.rgb, clamp(alpha * m_Strength, 0.0, 1.0));
}
