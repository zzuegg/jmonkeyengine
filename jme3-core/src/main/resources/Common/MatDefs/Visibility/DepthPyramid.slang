import Common.ShaderLib.Depth;

// Writes one level of the depth pyramid. Each texel holds the farthest depth
// of the pixels it covers.

#ifdef FIRST_LEVEL
Sampler2D m_Depth;
uniform float2 m_DepthSize;
#else
[[vk::image_format("r32f")]]
RWTexture2D<float> m_Source;
#endif
[[vk::image_format("r32f")]]
RWTexture2D<float> m_Target;
uniform float2 m_TargetSize;

float getFarther(float a, float b) {
    return isDepthNearer(a, b) ? b : a;
}

[shader("compute")]
[numthreads(8, 8, 1)]
void main(uint3 id : SV_DispatchThreadID) {
    int2 texel = int2(id.xy);
    int2 targetSize = int2(m_TargetSize);
    if (any(texel >= targetSize)) {
        return;
    }
    float farthest = isDepthReversed() ? 1 : 0;
#ifdef FIRST_LEVEL
    // The target has the next smaller power of two as its size.
    int2 depthSize = int2(m_DepthSize);
    int2 first = texel * depthSize / targetSize;
    int2 last = min(((texel + 1) * depthSize + targetSize - 1) / targetSize, depthSize);
    for (int y = first.y; y < last.y; y++) {
        for (int x = first.x; x < last.x; x++) {
            farthest = getFarther(farthest, m_Depth.Load(int3(x, y, 0)).r);
        }
    }
#else
    int sourceWidth, sourceHeight;
    m_Source.GetDimensions(sourceWidth, sourceHeight);
    int2 last = int2(sourceWidth, sourceHeight) - 1;
    for (int i = 0; i < 4; i++) {
        farthest = getFarther(farthest, m_Source[min(texel * 2 + int2(i & 1, i >> 1), last)]);
    }
#endif
    m_Target[texel] = farthest;
}
