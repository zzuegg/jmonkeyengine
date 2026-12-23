#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Light;
uniform vec4 m_Shade;

varying vec2 corner;
varying float light;
varying float alpha;

void main(){
    // round at one end, with a notch, and pointed at the other
    float width = 0.95 * sqrt(max(0.0, 1.0 - corner.y * corner.y)) * (0.68 + 0.32 * corner.y);
    float notch = 0.22 * smoothstep(0.35, 0.0, abs(corner.x));
    float edge = min(width - abs(corner.x), (1.0 - notch - corner.y) * 0.8);
    float soft = max(fwidth(edge), 0.02);
    float shape = smoothstep(0.0, soft * 1.5, edge) * alpha;
    if (shape < 0.01) {
        discard;
    }
    vec3 color = mix(m_Shade.rgb, m_Light.rgb, light * (0.75 + 0.25 * corner.y));
    gl_FragColor = vec4(color, shape);
}
