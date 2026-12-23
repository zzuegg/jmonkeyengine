#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/Terrain/StreamingTerrain.glsllib"
uniform float m_tilingFactor;
uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;
uniform mat3 g_NormalMatrix;

uniform float m_terrainSize;

attribute vec4 inTexCoord;
attribute vec3 inNormal;
attribute vec3 inPosition;

varying vec3 normal;
varying vec4 position;

void main()
{
    vec3 vertexPosition = inPosition;
    vec3 vertexNormal = inNormal;
    StreamingTerrain_Compute(vertexPosition, vertexNormal);

    normal = normalize(vertexNormal);
    position = g_WorldMatrix * vec4(StreamingTerrain_LocalPosition(vertexPosition), 0.0);
    #if defined(HIDE_TILING) && !defined(STREAMING_TERRAIN)
        // The patches of a TerrainQuad each begin at 0, but the pattern must continue across them.
        position.xz += g_WorldMatrix[3].xz;
    #endif
    gl_Position = g_WorldViewProjectionMatrix * vec4(vertexPosition, 1);
}
