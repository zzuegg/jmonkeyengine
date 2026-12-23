#import "Common/ShaderLib/GLSLCompat.glsllib"

// Takes the motion of an object where one has moved, and that of the camera elsewhere.

uniform sampler2D m_CameraVelocity;
uniform sampler2DMS m_ObjectVelocity;
uniform int m_Samples;

varying vec2 texCoord;

void main() {
    ivec2 pixel = ivec2(texCoord * vec2(textureSize(m_ObjectVelocity)));
    vec2 velocity = texelFetch(m_CameraVelocity, pixel, 0).rg;
    for (int i = 0; i < m_Samples; i++) {
        // Only objects that match the depth of the pixel are here, so all samples agree.
        vec2 motion = texelFetch(m_ObjectVelocity, pixel, i).rg;
        if (motion != vec2(1000.0)) {
            velocity = motion;
            break;
        }
    }
    gl_FragColor = vec4(velocity, 0.0, 0.0);
}
