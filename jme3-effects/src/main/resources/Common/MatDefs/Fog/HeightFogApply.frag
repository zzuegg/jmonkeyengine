#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/MatDefs/Fog/HeightFogLight.glsllib"

// Puts the fog over the scene.

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
uniform mat4 g_ProjectionMatrix;
uniform vec2 m_Range;
varying vec2 texCoord;
#ifdef SHAFTS
    // How much of the fog is lit, and the distance along the view direction
    uniform sampler2D m_Shafts;

    /** Reads the four closest values. Those from another distance do not count. */
    float getLit(float distance) {
        ivec2 size = textureSize(m_Shafts, 0);
        vec2 position = texCoord * vec2(size) - 0.5;
        ivec2 first = ivec2(floor(position));
        vec2 part = position - vec2(first);
        vec2 sum = vec2(0.0);
        for (int i = 0; i < 4; i++) {
            ivec2 offset = ivec2(i % 2, i / 2);
            vec2 value = texelFetch(m_Shafts, clamp(first + offset, ivec2(0), size - 1), 0).rg;
            vec2 near = mix(1.0 - part, part, vec2(offset));
            float weight = (near.x * near.y + 1e-3) / (0.02 + abs(value.g - distance) / distance);
            sum += vec2(value.r, 1.0) * weight;
        }
        return sum.x / sum.y;
    }
#endif

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    float depth = texture2D(m_Depth, texCoord).r;
    vec3 position;
    if (Depth_isBackground(depth)) {
        // Any place on the ray, moved to the end of the fog
        position = Depth_toViewPosition(0.5, texCoord, g_ProjectionMatrix);
        #ifdef ORTHOGRAPHIC
            position.z = -m_Range.y;
        #else
            position *= m_Range.y / -position.z;
        #endif
    } else {
        position = Depth_toViewPosition(depth, texCoord, g_ProjectionMatrix);
    }
    float lit = 1.0;
    #ifdef SHAFTS
        lit = getLit(max(min(-position.z, m_Range.y) - m_Range.x, 1e-3));
    #endif
    vec4 fog = HeightFogLight_get(HeightFog_getRay(position, m_Range), lit);
    // Alpha is below 1 if the view port lies over another one, which is behind the fog then.
    gl_FragColor = vec4(color.rgb * fog.a + fog.rgb, 1.0 - (1.0 - color.a) * fog.a);
}
