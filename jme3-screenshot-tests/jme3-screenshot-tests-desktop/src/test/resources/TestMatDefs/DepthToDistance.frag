#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

// Shows the position in view space, and the distance after writing it to a depth buffer
// and reading it again.

uniform sampler2D m_Depth;
uniform mat4 g_ProjectionMatrix;

varying vec2 texCoord;

void main() {
    float depth = texture2D(m_Depth, texCoord).r;
    if (Depth_isBackground(depth)) {
        gl_FragColor = vec4(0.0);
        return;
    }
    vec3 position = Depth_toViewPosition(depth, texCoord, g_ProjectionMatrix);
    gl_FragColor = vec4(position, Depth_toDistance(Depth_fromDistance(-position.z)));
}
