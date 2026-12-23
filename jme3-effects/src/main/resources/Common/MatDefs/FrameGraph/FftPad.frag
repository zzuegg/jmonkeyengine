#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

// Places the image in the lower left corner, and leaves the rest black. Alpha marks the
// part that is covered by the image.
// The four samples cover the pixel, because the source can be up to twice as large.

uniform sampler2D m_Texture;
uniform vec2 m_AreaSize;

vec4 fetch(vec2 offset) {
    vec3 color = cleanColor(texture2D(m_Texture, (gl_FragCoord.xy + offset) / m_AreaSize).rgb);
    #ifdef STABILIZE
        float weight = 1.0 / (1.0 + max(color.r, max(color.g, color.b)));
    #else
        float weight = 1.0;
    #endif
    return vec4(color * weight, weight);
}

void main() {
    if (any(greaterThan(gl_FragCoord.xy, m_AreaSize))) {
        gl_FragColor = vec4(0.0);
        return;
    }
    vec4 sum = fetch(vec2(-0.25, -0.25)) + fetch(vec2(0.25, -0.25))
             + fetch(vec2(-0.25,  0.25)) + fetch(vec2(0.25,  0.25));
    gl_FragColor = vec4(sum.rgb / sum.a, 1.0);
}
