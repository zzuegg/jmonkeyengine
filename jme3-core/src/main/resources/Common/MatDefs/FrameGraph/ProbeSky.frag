#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Octahedron.glsllib"
#import "Common/MatDefs/FrameGraph/ProbeCube.glsllib"

// Turns the sides of a cube that show the sky into one square.

uniform sampler2D m_Texture;

const float SIZE = 32.0;

void main() {
    vec3 sum = vec3(0.0);
    for (int y = 0; y < 3; y++) {
        for (int x = 0; x < 3; x++) {
            vec2 place = (floor(gl_FragCoord.xy) + (vec2(x, y) + 0.5) / 3.0) / SIZE;
            ivec2 pixel = ivec2(ProbeCube_getTexel(Octahedron_decode(place)).xy);
            sum += min(texelFetch(m_Texture, pixel, 0).rgb, vec3(64000.0));
        }
    }
    gl_FragColor = vec4(sum / 9.0, 1.0);
}
