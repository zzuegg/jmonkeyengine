#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/FogCells.glsllib"

// Adds up the fog from the camera to the end of each slice. Every pass joins four pieces
// that follow each other, so three passes are enough for 64 slices.

uniform sampler2D m_Texture;
// How many slices each piece has so far
uniform int m_Stride;

vec4 readPiece(ivec3 cell) {
    vec4 piece = texelFetch(m_Texture, FogCells_getTexel(cell), 0);
    #ifdef FROM_CELLS
        // The light and the loss per world unit become the light and what gets through.
        float slices = m_FogGridData[0].z;
        float depth = FogGrid_getDistance(float(cell.z + 1) / slices, m_FogGridData[1])
                - FogGrid_getDistance(float(cell.z) / slices, m_FogGridData[1]);
        depth *= length(FogCells_getRay((vec2(cell.xy) + 0.5) / m_FogGridData[0].xy));
        float loss = piece.a * depth;
        float through = exp(-loss);
        piece = vec4(piece.rgb * (loss < 1e-3 ? depth * (1.0 - 0.5 * loss) : (1.0 - through) / piece.a), through);
    #endif
    return piece;
}

void main() {
    ivec3 cell = FogCells_getCell();
    if (cell.z >= int(m_FogGridData[0].z)) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec4 result = vec4(0.0, 0.0, 0.0, 1.0);
    for (int i = 3; i >= 0; i--) {
        ivec3 other = cell - ivec3(0, 0, i * m_Stride);
        if (other.z >= 0) {
            vec4 piece = readPiece(other);
            result = vec4(result.rgb + result.a * piece.rgb, result.a * piece.a);
        }
    }
    gl_FragColor = result;
}
