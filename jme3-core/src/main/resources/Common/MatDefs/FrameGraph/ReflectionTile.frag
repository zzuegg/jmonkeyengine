#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Octahedron.glsllib"

// Copies one roughness of a light probe into its square of the texture of LocalReflections.

uniform samplerCube m_CubeMap;

in vec2 texel;
// The width of the square, and the mip map.
flat in vec4 tileValue;

void main() {
    // The outermost texels repeat the other side, so that filtering shows no edges.
    float inner = tileValue.x - 2.0;
    vec3 sum = vec3(0.0);
    for (int y = 0; y < 2; y++) {
        for (int x = 0; x < 2; x++) {
            vec2 place = (floor(texel) - 1.0 + (vec2(x, y) + 0.5) * 0.5) / inner;
            vec3 direction = Octahedron_decode(Octahedron_wrap(place));
            // Without this, a single broken texel would stay for as long as the probe is used.
            sum += clamp(textureLod(m_CubeMap, direction, tileValue.y).rgb, 0.0, 64000.0);
        }
    }
    gl_FragColor = vec4(sum * 0.25, 1.0);
}
