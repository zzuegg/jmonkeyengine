#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Depth;
// The projection of the depth buffer, which can contain jitter.
uniform mat4 m_ClipToView;
// Without jitter, and without the movement of the camera.
uniform mat4 m_ViewToClip;
uniform mat4 m_ViewToPreviousClip;
// The movement of the camera since the previous frame.
uniform vec4 m_PreviousClipOffset;

varying vec2 texCoord;

void main() {
    float depth = texture2D(m_Depth, texCoord).r;
    vec4 view = m_ClipToView * vec4(vec3(texCoord, depth) * 2.0 - 1.0, 1.0);
    view /= view.w;
    vec4 now = m_ViewToClip * view;
    vec4 before = m_ViewToPreviousClip * view;
    if (depth < 1.0) {
        before += m_PreviousClipOffset;
    } // The sky is infinitely far away.
    // What was behind the camera comes from outside of the previous picture.
    vec2 motion = before.w > 1e-6 ? now.xy / now.w - before.xy / before.w : vec2(4.0);
    gl_FragColor = vec4(motion * 0.5, 0.0, 0.0);
}
