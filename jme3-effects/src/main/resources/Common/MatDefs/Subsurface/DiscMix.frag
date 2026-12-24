#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Subsurface/Disc.glsllib"

/*
 * Takes the average of the squares of Disc.frag, and adds the light to the picture.
 */

uniform sampler2D m_Spread;
uniform sampler2D m_SceneColor;
uniform sampler2D m_GBufferColor;
// False if no visible object scatters light. The textures have old contents then.
uniform bool m_Active;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(m_SceneColor, pixel, 0);
    vec4 center = m_Active ? texelFetch(m_Light, pixel, 0) : vec4(0.0);
    if (center.a > 0.0) {
        float distance = getDistance(pixel);
        vec2 pixelSize = getPixelSize(distance);
        float inner = getInnerRadius(pixelSize);
        vec3 range = max(getRange(pixel), vec3(0.01 * inner));
        ivec2 last = textureSize(m_Spread, 0) - 1;
        // Light does not get across gaps.
        float falloff = -1.0 / max(max(range.r, range.g), range.b);
        vec4 sum = vec4(0.0);
        for (int y = -2; y <= 2; y++) {
            for (int x = -2; x <= 2; x++) {
                vec4 light = texelFetch(m_Spread, clamp(pixel + ivec2(x, y), ivec2(0), last), 0);
                if (light.a == 0.0) {
                    continue;
                }
                // Both ends count half, so that each of the 16 has the same weight.
                float weight = (abs(x) == 2 ? 0.5 : 1.0) * (abs(y) == 2 ? 0.5 : 1.0)
                        * exp(max(abs(light.a - distance) - 4.0 * pixelSize.y, 0.0) * falloff);
                sum += vec4(light.rgb, 1.0) * weight;
            }
        }
        vec3 light = mix(sum.rgb / max(sum.a, 1e-6), center.rgb, getInside(inner, range));
        vec3 surface = texelFetch(m_GBufferColor, pixel, 0).rgb;
        color.rgb += light * surface * surface;
    }
    gl_FragColor = color;
}
