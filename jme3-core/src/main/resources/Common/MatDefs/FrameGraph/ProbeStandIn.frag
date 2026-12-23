#define CUSTOM_FRAGMENT_OUTPUTS
#define GBUFFER_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

// Draws an object around a light probe if its own material has no G-buffer technique.

uniform vec4 m_Color;
#ifdef COLORMAP
    uniform sampler2D m_ColorMap;
#endif

in vec3 normal;
in vec2 texCoord;

void main() {
    vec4 color = m_Color;
    #ifdef COLORMAP
        color *= texture(m_ColorMap, texCoord);
    #endif
    float size = length(normal);
    GBufferSurface surface = GBuffer_newSurface(size > 0.0 ? normal / size : vec3(0.0, 1.0, 0.0));
    #ifdef UNSHADED
        // It always looks like this, so this is the light that it sends out.
        surface.baseColor = vec3(0.0);
        surface.emission = color.rgb;
    #else
        surface.baseColor = color.rgb;
    #endif
    GBuffer_write(surface);
}
