#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"

// Brings occlusion to the full resolution, without mixing surfaces.

// From 0.5 for no light to 1 for all of it.
uniform sampler2D m_Texture;
uniform sampler2D m_Distance;
uniform sampler2D m_Depth;
uniform float m_Intensity;

void main() {
    ivec2 size = textureSize(m_Depth, 0);
    ivec2 last = textureSize(m_Texture, 0) - 1;
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float distance = Occlusion_distance(texelFetch(m_Depth, pixel, 0).r, (vec2(pixel) + 0.5) / vec2(size));
    if (distance == 0.0) {
        gl_FragColor = vec4(1.0);
        return;
    }
    float tolerance = Occlusion_tolerance(distance);
    vec2 corner = (vec2(pixel) - m_TexelOffset) * 0.5;
    ivec2 first = ivec2(floor(corner));
    vec2 part = corner - vec2(first);
    ivec2 end = min(first + 1, last);
    vec4 values = vec4(texelFetch(m_Texture, first, 0).r, texelFetch(m_Texture, ivec2(end.x, first.y), 0).r,
            texelFetch(m_Texture, ivec2(first.x, end.y), 0).r, texelFetch(m_Texture, end, 0).r);
    vec4 distances = vec4(texelFetch(m_Distance, first, 0).r, texelFetch(m_Distance, ivec2(end.x, first.y), 0).r,
            texelFetch(m_Distance, ivec2(first.x, end.y), 0).r, texelFetch(m_Distance, end, 0).r);
    vec4 x = (distances - distance) / tolerance;
    x *= x;
    // Never 0, so that the best of four bad texels wins.
    vec4 weights = (vec4(1.0 - part.x, part.x, 1.0 - part.x, part.x)
            * vec4(1.0 - part.y, 1.0 - part.y, part.y, part.y) + 0.01) / (1.0 + x * x);
    weights *= vec4(greaterThan(distances, vec4(0.0)));
    float sum = dot(weights, vec4(1.0));
    float occlusion = sum > 0.0 ? dot(values, weights) / sum : 1.0;
    occlusion = clamp(occlusion * 2.0 - 1.0, 0.0, 1.0);
    gl_FragColor = vec4(pow(occlusion, m_Intensity));
}
