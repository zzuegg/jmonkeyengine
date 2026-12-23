#import "Common/ShaderLib/GLSLCompat.glsllib"

// Red is 1 where the mirrored scene shows an object and 0 where it shows the
// sky, green is the distance of the object. In contrast to the depth, this can be
// blurred: then green / red is the average distance.

uniform sampler2D m_Depth;
uniform mat4 m_Inverse;
uniform vec3 m_MirroredEye;

varying vec2 texCoord;

void main() {
    float depth = texture2D(m_Depth, texCoord).r;
    gl_FragColor = vec4(0.0);
    if (depth < 1.0) {
        vec4 point = m_Inverse * vec4(vec3(texCoord, depth) * 2.0 - 1.0, 1.0);
        gl_FragColor = vec4(1.0, min(distance(point.xyz / point.w, m_MirroredEye), 60000.0), 0.0, 0.0);
    }
}
