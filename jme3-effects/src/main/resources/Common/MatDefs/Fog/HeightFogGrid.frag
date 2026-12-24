#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/FogCells.glsllib"
#import "Common/MatDefs/Fog/HeightFogLight.glsllib"

// Writes the fog between the camera and the end of each cell, for transparent objects.

uniform vec2 m_Range;
#ifdef SHAFTS
    uniform sampler2D m_Shafts;
#endif

void main() {
    ivec3 cell = FogCells_getCell();
    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
    if (cell.z < int(m_FogGridData[0].z)) {
        vec3 position = FogCells_getPosition(vec3(cell) + vec3(0.5, 0.5, 1.0));
        float lit = 1.0;
        #ifdef SHAFTS
            // This is the value for the whole way to the scene, but close enough.
            lit = textureLod(m_Shafts, (vec2(cell.xy) + 0.5) / m_FogGridData[0].xy, 0.0).r;
        #endif
        gl_FragColor = HeightFogLight_get(HeightFog_getRay(position, m_Range), lit);
    }
}
