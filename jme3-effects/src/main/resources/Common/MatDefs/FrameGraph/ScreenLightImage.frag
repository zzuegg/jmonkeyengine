#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"
#import "Common/MatDefs/FrameGraph/ScreenLight.glsllib"

// Keeps the lit image for the next frame at half the resolution, with the distances to tell
// later which surface it shows. Each frame adds a bounce to the light of the ones before.

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
// The part of the bounced light that does not bounce again. Without it, the light between
// white surfaces would grow in every frame, and so would light that is exaggerated.
uniform float m_Lost;

#import "Common/MatDefs/FrameGraph/OcclusionHistory.glsllib"

void main() {
    ivec2 size = textureSize(m_Depth, 0);
    ivec2 first = ivec2(gl_FragCoord.xy) * 2;
    vec3 sum = vec3(0.0);
    float count = 0.0;
    float nearest = 1e10;
    for (int i = 0; i < 4; i++) {
        ivec2 pixel = min(first + ivec2(i & 1, i >> 1), size - 1);
        float distance = Occlusion_distance(texelFetch(m_Depth, pixel, 0).r, (vec2(pixel) + 0.5) / vec2(size));
        if (distance > 0.0) {
            vec3 color = texelFetch(m_Texture, pixel, 0).rgb - ScreenLight_getReflected(pixel) * m_Lost;
            // Broken values would come back in every frame.
            if (!any(isnan(color)) && !any(isinf(color))) {
                sum += max(color, vec3(0.0));
            }
            count += 1.0;
            nearest = min(nearest, distance);
        }
    }
    gl_FragColor = count == 0.0 ? vec4(0.0, 0.0, 0.0, -1.0)
            : vec4(min(sum / count, vec3(60000.0)), Occlusion_storedDistance(nearest));
}
