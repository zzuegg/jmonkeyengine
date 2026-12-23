#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/SunLightMap.glsllib"

uniform sampler2D m_Scene;

// Red: the picture of the view, green: the light at the camera
void main() {
    float scene = texelFetch(m_Scene, ivec2(gl_FragCoord.xy), 0).r;
    gl_FragColor = vec4(scene, SunLightMap_getLight(vec3(0.0)), 0.0, 1.0);
}
