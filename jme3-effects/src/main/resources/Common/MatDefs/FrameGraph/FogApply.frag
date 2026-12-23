#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/FogGrid.glsllib"

// Puts the fog over the scene.

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
uniform sampler2D m_FogGrid;
uniform mat4 g_ProjectionMatrix;
varying vec2 texCoord;

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    float depth = texture2D(m_Depth, texCoord).r;
    float distance = 1e30;
    if (!Depth_isBackground(depth)) {
        distance = -Depth_toViewPosition(depth, texCoord, g_ProjectionMatrix).z;
    }
    vec4 fog = FogGrid_get(m_FogGrid, texCoord, distance, true);
    // Alpha is below 1 if the view port lies over another one, which is behind the fog then.
    gl_FragColor = vec4(color.rgb * fog.a + fog.rgb, 1.0 - (1.0 - color.a) * fog.a);
}
