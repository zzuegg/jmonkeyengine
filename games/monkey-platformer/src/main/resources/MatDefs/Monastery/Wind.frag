#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Brush;
uniform vec4 m_Fresh;
uniform vec4 m_Old;
uniform float m_Now;
uniform float m_Life;
uniform float m_Speed;
uniform float m_Strength;
varying vec2 at;
varying float left;
varying float faint;

void main(){
    // the brush strokes run along the way at the speed at which the wind carries
    float run = at.x - m_Now * m_Speed;
    float brush = texture2D(m_Brush, vec2(run / 16.0, at.y)).r;
    float age = clamp(1.0 - left / m_Life, 0.0, 1.0);

    // a bright swoosh every nine meters, sharp at its front and long behind, says which way it blows
    float swoosh = fract(run / 9.0);
    swoosh = swoosh * swoosh * (1.0 - smoothstep(0.93, 1.0, swoosh));

    // in its last seconds it dries out like a brush, and blinks
    float dry = 1.0 - smoothstep(0.0, 6.0, left);
    float body = smoothstep(dry * 0.85, dry * 0.85 + 0.35, brush);
    float edge = smoothstep(0.0, 0.22, at.y) * (1.0 - smoothstep(0.78, 1.0, at.y));
    float blink = 1.0 - 0.35 * dry * (0.5 + 0.5 * sin(m_Now * 9.0));

    vec3 color = mix(m_Fresh.rgb, m_Old.rgb, smoothstep(0.0, 0.75, age));
    color = mix(color, vec3(1.0), 0.55 * swoosh) * (0.85 + 0.75 * swoosh);
    float alpha = body * edge * blink * (0.50 + 0.45 * swoosh) * faint * m_Strength;
    alpha *= smoothstep(0.0, 0.5, left);
    gl_FragColor = vec4(color, clamp(alpha, 0.0, 1.0));
}
