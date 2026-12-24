#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"
#import "Common/MatDefs/FrameGraph/ToneCurves.glsllib"

uniform sampler2D m_Texture;
uniform float m_Exposure;
#ifdef SCENE_EXPOSURE
    uniform sampler2D m_SceneExposure;
#endif
#ifdef LOCAL_EXPOSURE
    // How many stops brighter each part gets, and the logarithm of its brightness.
    uniform sampler2D m_LocalExposure;
    // The most stops down and up
    uniform vec2 m_Stops;
#endif
varying vec2 texCoord;

#ifdef LOCAL_EXPOSURE
    // Finds how the change depends on the brightness around here, and applies that to the
    // brightness of the pixel. So edges stay sharp although the texture is smaller. See
    // He et al., "Guided Image Filtering".
    float getLocalExposure(vec3 color) {
        vec2 texel = 1.0 / vec2(textureSize(m_LocalExposure, 0));
        vec4 sums = vec4(0.0);
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec2 part = textureLod(m_LocalExposure, texCoord + vec2(x, y) * texel, 0.0).rg;
                sums += vec4(part, part.g * part.rg);
            }
        }
        sums /= 9.0;
        float slope = (sums.z - sums.x * sums.y) / (max(sums.w - sums.y * sums.y, 0.0) + 0.01);
        float brightness = log2(max(dot(color, vec3(0.2126, 0.7152, 0.0722)), 1e-5));
        return exp2(clamp(sums.x + slope * (brightness - sums.y), -m_Stops.x, m_Stops.y));
    }
#endif

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    float exposure = m_Exposure;
    #ifdef SCENE_EXPOSURE
        exposure *= texelFetch(m_SceneExposure, ivec2(0), 0).r;
    #endif
    vec3 exposed = cleanColor(cleanColor(color.rgb) * exposure);
    #ifdef LOCAL_EXPOSURE
        exposed = cleanColor(exposed * getLocalExposure(exposed));
    #endif
    vec3 mapped = toneMap(exposed);
    #ifdef DITHER
        // Moves each pixel by up to half a step of an 8 bit display, which turns the
        // edges of smooth gradients into a fine pattern that is not visible. Adapted from
        // Jimenez, "Next Generation Post Processing in Call of Duty: Advanced Warfare".
        vec3 position = vec3(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)));
        vec3 noise = fract(52.9829189 * fract(position + vec3(0.0, 0.33, 0.67)));
        vec3 encoded = pow(max(mapped, 0.0), vec3(1.0 / 2.2)) + (noise - 0.5) / 255.0;
        mapped = pow(max(encoded, 0.0), vec3(2.2));
    #endif
    gl_FragColor = vec4(clamp(mapped, 0.0, 1.0), color.a);
}
