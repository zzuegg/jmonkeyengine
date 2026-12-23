#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/ShaderLib/Skinning.glsllib"

in vec3 inPosition;
in vec3 inNormal;
in vec2 inTexCoord;

out vec3 normal;
out vec2 texCoord;

void main() {
    vec4 position = vec4(inPosition, 1.0);
    vec3 modelNormal = inNormal;
    #ifdef NUM_BONES
        Skinning_Compute(position, modelNormal);
    #endif
    gl_Position = TransformWorldViewProjection(position);
    normal = TransformWorldNormal(modelNormal);
    texCoord = inTexCoord;
}
