#import "Common/ShaderLib/GLSLCompat.glsllib"

in vec4 inPosition;
in vec4 inTexCoord;

// Texels from the lower left corner of the tile.
out vec2 texel;
flat out vec4 tileValue;

void main() {
    gl_Position = vec4(inPosition.xy, 0.0, 1.0);
    texel = inPosition.zw;
    tileValue = inTexCoord;
}
