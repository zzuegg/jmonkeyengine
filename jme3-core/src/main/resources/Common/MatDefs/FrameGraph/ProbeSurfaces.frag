#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#import "Common/ShaderLib/Octahedron.glsllib"
#import "Common/MatDefs/FrameGraph/ProbeCube.glsllib"

// Turns the sides of a cube into the tile of a probe. See ProbeBatch for the outputs.

uniform sampler2D m_GBufferColor;
uniform sampler2D m_Normals;
uniform sampler2D m_GBufferMaterial;
uniform sampler2D m_GBufferEmissive;
uniform sampler2D m_Depth;
uniform vec3 m_Range;

in vec2 texel;
flat in vec4 tileValue;

layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outNormal;
layout(location = 2) out vec4 outEmission;
layout(location = 3) out vec4 outDistance;

const float TILE_SIZE = 16.0;
const int SAMPLES = 4;

void main() {
    vec2 corner = floor(texel);
    vec3 color = vec3(0.0);
    vec3 normal = vec3(0.0);
    vec3 emission = vec3(0.0);
    float hits = 0.0;
    float fronts = 0.0;
    float inverseDistance = 0.0;
    for (int y = 0; y < SAMPLES; y++) {
        for (int x = 0; x < SAMPLES; x++) {
            vec2 place = (corner + (vec2(x, y) + 0.5) / float(SAMPLES)) / TILE_SIZE;
            vec3 direction = Octahedron_decode(place);
            vec3 source = ProbeCube_getTexel(direction);
            ivec2 pixel = ivec2(tileValue.xy + source.xy);
            float depth = texelFetch(m_Depth, pixel, 0).r;
            if (depth == 1.0) {
                continue;
            }
            float z = m_Range.x * m_Range.y / (m_Range.y - depth * (m_Range.y - m_Range.x));
            hits += 1.0;
            inverseDistance += source.z / z;
            GBufferSurface surface = GBuffer_unpack(texelFetch(m_GBufferColor, pixel, 0),
                    texelFetch(m_Normals, pixel, 0).rg, texelFetch(m_GBufferMaterial, pixel, 0),
                    texelFetch(m_GBufferEmissive, pixel, 0).rgb);
            // Normal maps can tilt the normal of a front away a little.
            if (dot(surface.normal, direction) < 0.2) {
                fronts += 1.0;
                color += surface.baseColor;
                normal += surface.normal;
                if (surface.shadingModel != GBUFFER_MODEL_PHONG) {
                    // Those have their specular color there.
                    emission += surface.emission;
                }
            }
        }
    }
    outColor = vec4(0.0, 0.0, 0.0, 1.0);
    outNormal = vec4(0.0);
    outEmission = vec4(0.0);
    outDistance = vec4(m_Range.z);
    if (hits * 2.0 < float(SAMPLES * SAMPLES)) {
        // Mostly sky. Small lamps in front of it still count.
        outEmission = vec4(emission / float(SAMPLES * SAMPLES), 1.0);
        return;
    }
    float distance = hits / inverseDistance;
    if (fronts * 2.0 < hits) {
        outDistance = vec4(-distance);
        return;
    }
    outColor = vec4(sqrt(color / fronts), 1.0);
    float size = length(normal);
    outNormal = vec4(GBuffer_packNormal(size > 1e-3 ? normal / size : -Octahedron_decode((corner + 0.5) / TILE_SIZE)), 0.0, 0.0);
    outEmission = vec4(emission / fronts, 1.0);
    outDistance = vec4(distance);
}
