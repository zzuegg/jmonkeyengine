#import "Common/ShaderLib/GLSLCompat.glsllib"

// Enlarges the smaller image with a 3x3 tent filter, and mixes it with the larger one.

uniform sampler2D m_Texture;
uniform sampler2D m_Smaller;
uniform float m_Spread;
varying vec2 texCoord;

void main() {
    vec2 t = 1.0 / vec2(textureSize(m_Smaller, 0));
    vec3 sum = texture2D(m_Smaller, texCoord).rgb * 4.0;
    sum += texture2D(m_Smaller, texCoord + vec2(-t.x, 0.0)).rgb * 2.0;
    sum += texture2D(m_Smaller, texCoord + vec2( t.x, 0.0)).rgb * 2.0;
    sum += texture2D(m_Smaller, texCoord + vec2(0.0, -t.y)).rgb * 2.0;
    sum += texture2D(m_Smaller, texCoord + vec2(0.0,  t.y)).rgb * 2.0;
    sum += texture2D(m_Smaller, texCoord + vec2(-t.x, -t.y)).rgb;
    sum += texture2D(m_Smaller, texCoord + vec2( t.x, -t.y)).rgb;
    sum += texture2D(m_Smaller, texCoord + vec2(-t.x,  t.y)).rgb;
    sum += texture2D(m_Smaller, texCoord + vec2( t.x,  t.y)).rgb;
    vec3 color = texture2D(m_Texture, texCoord).rgb;
    gl_FragColor = vec4(mix(color, sum / 16.0, m_Spread), 1.0);
}
