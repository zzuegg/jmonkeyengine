#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

uniform COLORTEXTURE m_Texture;
uniform sampler2D m_DecalColor;
uniform sampler2D m_DecalLight;
uniform sampler2D m_DecalBumps;

in vec2 texCoord;

void main() {
    vec4 scene = getColor(m_Texture, texCoord);
    float coverage = texture2D(m_DecalColor, texCoord).a;
    vec2 bumps = texture2D(m_DecalBumps, texCoord).rg;
    if (bumps.g > 0.0 || bumps.r > 0.0) {
        // The color of the surface is not known, but how much more or less light it gets is.
        scene.rgb *= clamp((bumps.r + 0.01) / (bumps.g + 0.01), 0.0, 3.0);
    }
    gl_FragColor = vec4(scene.rgb * (1.0 - coverage) + texture2D(m_DecalLight, texCoord).rgb, scene.a);
}
