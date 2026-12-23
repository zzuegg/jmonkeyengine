#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2DArray;
#endif

// Places a tile of the ocean grid and moves its vertices with the waves.
// Vertices merge gradually into the next coarser grid with distance, so that
// tiles of different sizes meet without cracks or popping.

uniform sampler2DArray m_Displacement;
uniform int m_CascadeCount;
uniform int m_Resolution;
uniform vec4 m_CascadeScales;
uniform vec4 m_CascadeOffsetsX;
uniform vec4 m_CascadeOffsetsZ;
uniform vec3 m_GridOrigin;
uniform vec3 m_EyePosition;
uniform float m_TileQuads;
uniform float m_DetailRange;
uniform mat4 m_SurfaceViewProjection;

in vec3 inPosition;
// Corner relative to the grid origin, and size
in vec4 inInstanceData;

// Position of the water at rest, relative to the grid origin
out vec2 restPosition;
out vec3 worldPosition;

const float MORPH_START = 0.8;

void main() {
    float tileSize = inInstanceData.z;
    vec2 rest = inInstanceData.xy + inPosition.xz * tileSize;
    vec3 toEye = m_EyePosition - (m_GridOrigin + vec3(rest.x, 0.0, rest.y));
    float range = length(toEye) / (m_DetailRange * tileSize);
    float morph = clamp((range - MORPH_START) / (1.0 - MORPH_START), 0.0, 1.0);

    vec2 odd = fract(inPosition.xz * m_TileQuads * 0.5) * 2.0;
    float spacing = tileSize / m_TileQuads;
    rest -= odd * spacing * morph;

    // Leave out waves that are too short for the grid.
    float gridLod = log2(spacing * float(m_Resolution)) + morph;
    vec3 displacement = vec3(0.0);
    for (int i = 0; i < m_CascadeCount; i++) {
        vec2 uv = rest * m_CascadeScales[i] + vec2(m_CascadeOffsetsX[i], m_CascadeOffsetsZ[i]);
        float lod = max(gridLod + log2(m_CascadeScales[i]), 0.0);
        displacement += textureLod(m_Displacement, vec3(uv, float(i)), lod).xyz;
    }

    restPosition = rest;
    worldPosition = m_GridOrigin + vec3(rest.x, 0.0, rest.y) + displacement;
    gl_Position = m_SurfaceViewProjection * vec4(worldPosition, 1.0);
}
