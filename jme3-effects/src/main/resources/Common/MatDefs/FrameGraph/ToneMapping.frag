#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/CleanColor.glsllib"

uniform sampler2D m_Texture;
uniform float m_Exposure;
#ifdef SCENE_EXPOSURE
    uniform sampler2D m_SceneExposure;
#endif
varying vec2 texCoord;

// The MIT License applies to the parts that are marked with it below:
// Permission is hereby granted, free of charge, to any person obtaining a copy of this
// software and associated documentation files (the "Software"), to deal in the Software
// without restriction, including without limitation the rights to use, copy, modify,
// merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
// permit persons to whom the Software is furnished to do so, subject to the following
// conditions: The above copyright notice and this permission notice shall be included in
// all copies or substantial portions of the Software.
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED,
// INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR
// PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE
// FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
// OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
// DEALINGS IN THE SOFTWARE.

#if CURVE == 0
    // AgX by Troy Sobotka. Adapted from the minimal version,
    // https://iolite-engine.com/blog_posts/minimal_agx_implementation
    // MIT License, Copyright (c) 2024 Missing Deadlines (Benjamin Wrensch)
    vec3 toneMap(vec3 color) {
        const mat3 inset = mat3(
            0.842479062253094, 0.0423282422610123, 0.0423756549057051,
            0.0784335999999992, 0.878468636469772, 0.0784336,
            0.0792237451477643, 0.0791661274605434, 0.879142973793104);
        const mat3 outset = mat3(
            1.19687900512017, -0.0528968517574562, -0.0529716355144438,
            -0.0980208811401368, 1.15190312990417, -0.0980434501171241,
            -0.0990297440797205, -0.0989611768448433, 1.15107367264116);
        const float minEv = -12.47393;
        const float maxEv = 4.026069;
        vec3 x = clamp(log2(max(inset * color, 1e-10)), minEv, maxEv);
        x = (x - minEv) / (maxEv - minEv);
        vec3 x2 = x * x;
        vec3 x4 = x2 * x2;
        x = 15.5 * x4 * x2 - 40.14 * x4 * x + 31.96 * x4 - 6.868 * x2 * x + 0.4298 * x2 + 0.1191 * x - 0.00232;
        // The curve is made for a display with a gamma of 2.2.
        return pow(max(outset * x, 0.0), vec3(2.2));
    }
#elif CURVE == 1
    // Fit of the ACES film curve by Stephen Hill. Adapted from Baking Lab by MJP and
    // David Neubelt, https://github.com/TheRealMJP/BakingLab, MIT License
    vec3 toneMap(vec3 color) {
        const mat3 inputMatrix = mat3(
            0.59719, 0.07600, 0.02840,
            0.35458, 0.90834, 0.13383,
            0.04823, 0.01566, 0.83777);
        const mat3 outputMatrix = mat3(
            1.60475, -0.10208, -0.00327,
            -0.53108, 1.10813, -0.07276,
            -0.07367, -0.00605, 1.07602);
        color = inputMatrix * color;
        vec3 a = color * (color + 0.0245786) - 0.000090537;
        vec3 b = color * (0.983729 * color + 0.4329510) + 0.238081;
        return outputMatrix * (a / b);
    }
#elif CURVE == 2
    // Khronos PBR Neutral, https://github.com/KhronosGroup/ToneMapping (Apache 2.0)
    vec3 toneMap(vec3 color) {
        const float startCompression = 0.8 - 0.04;
        const float desaturation = 0.15;
        float x = min(color.r, min(color.g, color.b));
        float offset = x < 0.08 ? x - 6.25 * x * x : 0.04;
        color -= offset;
        float peak = max(color.r, max(color.g, color.b));
        if (peak < startCompression) {
            return color;
        }
        float d = 1.0 - startCompression;
        float newPeak = 1.0 - d * d / (peak + d - startCompression);
        color *= newPeak / peak;
        float g = 1.0 - 1.0 / (desaturation * (peak - newPeak) + 1.0);
        return mix(color, vec3(newPeak), g);
    }
#else
    vec3 toneMap(vec3 color) {
        return color;
    }
#endif

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    float exposure = m_Exposure;
    #ifdef SCENE_EXPOSURE
        exposure *= texelFetch(m_SceneExposure, ivec2(0), 0).r;
    #endif
    vec3 mapped = toneMap(cleanColor(cleanColor(color.rgb) * exposure));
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
