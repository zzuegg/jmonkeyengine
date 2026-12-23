/**
 * Reads the textures of a com.jme3.texture.TextureTable by their number. Requires the
 * capability BindlessTexture. Declare the table in the material definition as
 * "TextureTable Textures".
 */
module Bindless;

Sampler2D m_Textures[];

/**
 * Reads a texture. Unlike other textures, the number can be different in each pixel.
 *
 * @param number what TextureTable.add() returned
 * @param level the mipmap level, since nothing else tells which one a ray needs
 */
public float4 sampleTexture(uint number, float2 texCoord, float level) {
    return m_Textures[NonUniformResourceIndex(number)].SampleLevel(texCoord, level);
}

/**
 * Reads a texture in a fragment shader, which chooses the mipmap level.
 *
 * @param number what TextureTable.add() returned
 */
public float4 sampleTexture(uint number, float2 texCoord) {
    return m_Textures[NonUniformResourceIndex(number)].Sample(texCoord);
}

/** Returns the size of the first level of a texture in pixels. */
public float2 getTextureSize(uint number) {
    uint width;
    uint height;
    m_Textures[NonUniformResourceIndex(number)].GetDimensions(width, height);
    return float2(width, height);
}
