#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"
#import "Common/MatDefs/FrameGraph/ToneCurves.glsllib"

// Finds how much brighter or darker each part of the picture should get, so that details in
// shadows and highlights are visible at the same time. Mixes three exposures of the picture
// at all sizes of detail, which leaves no seams around objects. See Mertens et al., "Exposure Fusion", and
// Bart Wronski, "Exposure Fusion - local tonemapping for real-time rendering".

uniform sampler2D m_Texture;
varying vec2 texCoord;

#if STEP == 0 || STEP == 4
    uniform float m_Exposure;
    uniform vec2 m_Stops;

    const vec3 BRIGHTNESS = vec3(0.2126, 0.7152, 0.0722);

    // How bright a gray surface looks on the display, 0 to 1
    float show(float stops) {
        return pow(clamp(dot(toneMap(vec3(exp2(stops))), BRIGHTNESS), 0.0, 1.0), 1.0 / 2.2);
    }
#endif

// The mean of 4x4 texels
vec4 shrink(sampler2D image) {
    vec2 texel = 1.0 / vec2(textureSize(image, 0));
    return 0.25 * (textureLod(image, texCoord + vec2(-texel.x, -texel.y), 0.0)
            + textureLod(image, texCoord + vec2(texel.x, -texel.y), 0.0)
            + textureLod(image, texCoord + vec2(-texel.x, texel.y), 0.0)
            + textureLod(image, texCoord + vec2(texel.x, texel.y), 0.0));
}

#if STEP == 0
    // The dark, the normal and the bright exposure, and the brightness of the scene in stops
    #ifdef SCENE_EXPOSURE
        uniform sampler2D m_SceneExposure;
    #endif

    void main() {
        float exposure = m_Exposure;
        #ifdef SCENE_EXPOSURE
            exposure *= texelFetch(m_SceneExposure, ivec2(0), 0).r;
        #endif
        vec2 pixel = 0.25 * vec2(dFdx(texCoord.x), dFdy(texCoord.y));
        float stops = 0.0;
        for (int i = 0; i < 4; i++) {
            vec2 place = texCoord + pixel * vec2(i % 2 == 0 ? -1.0 : 1.0, i < 2 ? -1.0 : 1.0);
            vec3 color = cleanColor(textureLod(m_Texture, place, 0.0).rgb) * exposure;
            stops += 0.25 * log2(clamp(dot(color, BRIGHTNESS), 1e-5, 60000.0));
        }
        gl_FragColor = vec4(show(stops - m_Stops.x), show(stops), show(stops + m_Stops.y), stops);
    }
#elif STEP == 1
    // Exposures count more the closer they are to the middle.
    void main() {
        vec3 difference = texture2D(m_Texture, texCoord).rgb - 0.5;
        vec3 weights = exp(-12.5 * difference * difference) + 1e-4;
        gl_FragColor = vec4(weights / (weights.r + weights.g + weights.b), 1.0);
    }
#elif STEP == 2
    void main() {
        gl_FragColor = shrink(m_Texture);
    }
#elif STEP == 3
    // Adds the details of this size to the mixed picture of the next smaller size.
    uniform sampler2D m_Weights;
    #ifdef SMALLER
        uniform sampler2D m_Smaller;
        uniform sampler2D m_SmallerResult;
    #endif

    void main() {
        vec3 exposures = texture2D(m_Texture, texCoord).rgb;
        vec3 weights = texture2D(m_Weights, texCoord).rgb;
        weights /= weights.r + weights.g + weights.b;
        float result = 0.0;
        #ifdef SMALLER
            exposures -= texture2D(m_Smaller, texCoord).rgb;
            result = texture2D(m_SmallerResult, texCoord).r;
        #endif
        gl_FragColor = vec4(result + dot(exposures, weights), 0.0, 0.0, 1.0);
    }
#else
    // Finds how many stops lead to the brightness of the mixed picture.
    uniform sampler2D m_Source;

    void main() {
        float wanted = texture2D(m_Texture, texCoord).r;
        float stops = texture2D(m_Source, texCoord).a;
        float low = -m_Stops.x;
        float high = m_Stops.y;
        for (int i = 0; i < 10; i++) {
            float middle = 0.5 * (low + high);
            if (show(stops + middle) < wanted) {
                low = middle;
            } else {
                high = middle;
            }
        }
        gl_FragColor = vec4(0.5 * (low + high), stops, 0.0, 1.0);
    }
#endif
