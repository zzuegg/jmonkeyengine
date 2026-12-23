#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"

in vec3 inPosition;
in vec3 inNormal;
in vec2 inTexCoord;

out vec3 normal;
out vec2 texCoord;

void main() {
    gl_Position = TransformWorldViewProjection(vec4(inPosition, 1.0));
    normal = TransformWorldNormal(inNormal);
    texCoord = inTexCoord;
}
