#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform vec2 g_Resolution;
uniform vec4 m_Clips[96];

// Place on the panel, before room for smooth edges is added
in vec3 inPosition;
// Place in the shape, and how the panel position changes per unit when the shape grows
in vec4 inTexCoord;
// Half size of the quad, kind + 16 * clip, softness
in vec4 inTexCoord2;
in vec4 inTexCoord3;
in vec4 inTexCoord4;
in vec4 inTexCoord5;
in vec4 inTexCoord6;
in vec4 inColor;
in vec4 inTexCoord7;
in vec4 inTexCoord8;

out vec2 local;
out vec2 clipPos;
flat out vec2 halfSize;
flat out float softness;
flat out int kind;
flat out vec4 radii;
flat out vec4 uvRect;
flat out vec4 extra;
flat out vec4 gradient;
flat out vec4 colorA;
flat out vec4 colorB;
flat out vec4 colorC;
flat out vec2 clipHalf;
flat out vec4 clipRadii;

void main() {
    int code = int(inTexCoord2.z + 0.5);
    kind = code % 16;
    int clip = (code / 16) * 3;

    // Grow the quad by a little more than one screen pixel, so that the outer
    // half of the smooth edge has pixels to be drawn on.
    vec4 center = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    vec4 step = g_WorldViewProjectionMatrix * vec4(inTexCoord.zw, 0.0, 0.0);
    float margin = 0.0;
    if (center.w > 1e-5) {
        vec2 pixels = (step.xy * center.w - center.xy * step.w) / (center.w * center.w) * g_Resolution * 0.5;
        margin = min(1.75 / max(length(pixels), 1e-5), 1000.0);
    }
    vec2 corner = inPosition.xy + inTexCoord.zw * margin;
    bool grows = dot(inTexCoord.zw, inTexCoord.zw) > 0.0;
    local = inTexCoord.xy + (grows ? sign(inTexCoord.xy) * margin : vec2(0.0));

    halfSize = inTexCoord2.xy;
    softness = inTexCoord2.w;
    radii = inTexCoord3;
    uvRect = inTexCoord4;
    extra = inTexCoord5;
    gradient = inTexCoord6;
    colorA = inColor;
    colorB = inTexCoord7;
    colorC = inTexCoord8;

    vec4 matrix = m_Clips[clip];
    vec4 place = m_Clips[clip + 1];
    clipPos = vec2(dot(matrix.xy, corner), dot(matrix.zw, corner)) + place.xy;
    clipHalf = place.zw;
    clipRadii = m_Clips[clip + 2];

    gl_Position = g_WorldViewProjectionMatrix * vec4(corner, inPosition.z, 1.0);
}
