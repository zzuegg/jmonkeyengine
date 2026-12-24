#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Moves the lit image of the previous frame to where its surfaces are now, or halves the
// result.

uniform sampler2D m_Texture;

#ifdef FROM_IMAGE
    uniform sampler2D m_Distance;
    uniform sampler2D m_Velocity;
    #import "Common/MatDefs/FrameGraph/OcclusionHistory.glsllib"

    // How much brighter a texel can be than those around it. A single bright one is hit by few
    // rays, which would make it flicker.
    const float FIREFLY = 2.0;

    float brightness(vec3 color) {
        return max(color.r, max(color.g, color.b));
    }

    void main() {
        ivec2 texel = ivec2(gl_FragCoord.xy);
        float distance = texelFetch(m_Distance, texel, 0).r;
        gl_FragColor = vec4(0.0);
        #ifdef HISTORY
            if (distance == 0.0) {
                return;
            }
            ivec2 fullSize = textureSize(m_Velocity, 0);
            ivec2 pixel = Occlusion_source(texel, fullSize);
            vec2 uv = (vec2(pixel) + 0.5) / vec2(fullSize);
            vec2 previousUv;
            float expected;
            float allowed;
            // Here a wrong surface is less bad than none, so steep ones get more room.
            if (!Occlusion_findPrevious(uv, distance, texelFetch(m_Velocity, pixel, 0).rg,
                    0.02 * distance + 0.05 * m_Radius, previousUv, expected, allowed)) {
                return;
            }
            ivec2 last = textureSize(m_Texture, 0) - 1;
            vec2 corner = previousUv * vec2(fullSize) * 0.5 - 0.5;
            ivec2 first = ivec2(floor(corner));
            vec2 part = corner - vec2(first);
            vec3 sum = vec3(0.0);
            float weights = 0.0;
            for (int i = 0; i < 4; i++) {
                ivec2 offset = ivec2(i & 1, i >> 1);
                vec4 value = texelFetch(m_Texture, clamp(first + offset, ivec2(0), last), 0);
                float weight = (offset.x == 1 ? part.x : 1.0 - part.x) * (offset.y == 1 ? part.y : 1.0 - part.y);
                if (value.a >= 0.0 && Occlusion_storedDifference(value.a, expected) <= allowed) {
                    sum += value.rgb * weight;
                    weights += weight;
                }
            }
            if (weights < 0.02) {
                return;
            }
            vec3 color = sum / weights;
            float around = 0.0;
            for (int i = 0; i < 4; i++) {
                ivec2 offset = ivec2(i & 1, i >> 1) * 4 - 1;
                around = max(around, brightness(texelFetch(m_Texture, clamp(first + offset, ivec2(0), last), 0).rgb));
            }
            float bright = brightness(color);
            gl_FragColor = vec4(color * min(1.0, FIREFLY * around / max(bright, 1e-10)), 1.0);
        #endif
    }
#else
    void main() {
        ivec2 last = textureSize(m_Texture, 0) - 1;
        ivec2 first = ivec2(gl_FragCoord.xy) * 2;
        vec4 sum = vec4(0.0);
        for (int i = 0; i < 4; i++) {
            sum += texelFetch(m_Texture, min(first + ivec2(i & 1, i >> 1), last), 0);
        }
        gl_FragColor = sum * 0.25;
    }
#endif
