#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

uniform sampler2D m_Texture;
uniform vec2 m_Step;

varying vec2 texCoord;

// The mean brightness of one part of the picture, in stops. The second value tells how
// much of it isn't black.
void main() {
    float sum = 0.0;
    float count = 0.0;
    for (int y = 0; y < 6; y++) {
        for (int x = 0; x < 6; x++) {
            vec3 color = cleanColor(textureLod(m_Texture, texCoord + (vec2(x, y) - 2.5) * m_Step, 0.0).rgb);
            float brightness = dot(color, vec3(0.2126, 0.7152, 0.0722));
            if (brightness > 1e-5) {
                sum += log2(brightness);
                count += 1.0;
            }
        }
    }
    gl_FragColor = vec4(count > 0.0 ? sum / count : 0.0, count / 36.0, 0.0, 1.0);
}
