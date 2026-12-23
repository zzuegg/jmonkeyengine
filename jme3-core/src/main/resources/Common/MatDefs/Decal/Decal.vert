#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

uniform mat4 m_WorldToClip;

in vec3 inPosition;
// One of each per decal. See DecalRenderer.
in vec4 inTexCoord2; // rotation
in vec4 inTexCoord3; // position relative to the camera, layer
in vec4 inTexCoord4; // half of the size, cosine of the angle where it begins to fade
in vec4 inTexCoord5; // color, opacity
in vec4 inTexCoord6; // corner and size in the texture
in vec4 inTexCoord7; // cosine of the angle where it is invisible

flat out vec4 centerLayer;
flat out vec3 axisX;
flat out vec3 axisY;
flat out vec3 axisZ;
flat out vec3 halfSize;
flat out vec4 tint;
flat out vec4 atlasRect;
flat out vec2 fadeCosines;

vec3 rotate(vec4 q, vec3 v) {
    return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v);
}

void main() {
    centerLayer = inTexCoord3;
    halfSize = inTexCoord4.xyz;
    axisX = rotate(inTexCoord2, vec3(1.0, 0.0, 0.0));
    axisY = rotate(inTexCoord2, vec3(0.0, 1.0, 0.0));
    axisZ = rotate(inTexCoord2, vec3(0.0, 0.0, 1.0));
    tint = inTexCoord5;
    atlasRect = inTexCoord6;
    fadeCosines = vec2(inTexCoord4.w, inTexCoord7.x);

    // A mirrored box must still show its back.
    vec3 corner = inPosition * abs(halfSize);
    vec3 position = centerLayer.xyz + axisX * corner.x + axisY * corner.y + axisZ * corner.z;
    gl_Position = m_WorldToClip * vec4(position, 1.0);
    // Keeps the back when it is behind the far plane.
    gl_Position.z = min(gl_Position.z, gl_Position.w);
    if (Depth_isReversed()) {
        // The matrix is the one of the camera, which is always ordinary.
        gl_Position.z = 0.5 * (gl_Position.w - gl_Position.z);
    }
}
