#import "Common/ShaderLib/GLSLCompat.glsllib"
#ifdef HSV_OFFSET
    #import "Common/ShaderLib/HSVUtils.glsllib"
    uniform vec3 m_HSVOffset;
#endif

varying vec3 normal;
varying vec4 tangent;
varying vec2 texCoord;
varying vec4 color;

#ifdef BASECOLORMAP
    uniform sampler2D m_BaseColorMap;
#endif
#ifdef VEGETATION_ALPHA
    uniform float m_AlphaDiscardThreshold;
#endif
#ifdef NORMALMAP
    uniform sampler2D m_NormalMap;
    #ifdef NORMALSCALE
        uniform float m_NormalScale;
    #endif
#endif

vec3 toSrgb(vec3 value) {
    vec3 clamped = clamp(value, 0.0, 1.0);
    return mix(12.92 * clamped, 1.055 * pow(clamped, vec3(1.0 / 2.4)) - 0.055,
            step(vec3(0.0031308), clamped));
}

void main() {
    vec4 result = color;
    #ifdef BASECOLORMAP
        result *= texture2D(m_BaseColorMap, texCoord);
        #ifdef VEGETATION_ALPHA
            if (result.a < m_AlphaDiscardThreshold) {
                discard;
            }
        #endif
    #endif
    #ifdef BAKE_SURFACE
        vec3 n = normalize(normal);
        float side = 1.0;
        #ifndef FIXED_NORMALS
            #ifdef VEGETATION_ALPHA
                side = n.z < 0.0 ? -1.0 : 1.0;
            #else
                side = gl_FrontFacing ? 1.0 : -1.0;
            #endif
        #endif
        #ifdef NORMALMAP
            vec3 t = tangent.xyz - n * dot(tangent.xyz, n);
            if (dot(t, t) > 1e-8) {
                t = normalize(t);
                vec3 mapped = texture2D(m_NormalMap, texCoord).xyz
                        * vec3(2.0, NORMAL_TYPE * 2.0, 2.0) - vec3(1.0, NORMAL_TYPE * 1.0, 1.0);
                #ifdef NORMALSCALE
                    mapped.xy *= m_NormalScale;
                #endif
                n = normalize(mat3(t, cross(n, t) * tangent.w, n) * mapped);
            }
        #endif
        n *= side;
        // Only the side that faces the camera can be stored.
        n.z = max(n.z, 0.0);
        n = normalize(n + vec3(0.0, 0.0, 1e-4));
        #ifdef BAKE_LEAF
            float translucency = 1.0;
        #else
            float translucency = 0.0;
        #endif
        gl_FragColor = vec4(0.5 + 0.5 * n.xy, 1.0 - gl_FragCoord.z, translucency);
    #else
        #ifdef HSV_OFFSET
            result.rgb = alterColorWithHsvOffset(result.rgb, m_HSVOffset);
        #endif
        #ifdef BAKE_SRGB
            result.rgb = toSrgb(result.rgb);
        #endif
        // Without gamma correction, colors are in sRGB all the time.
        gl_FragColor = vec4(result.rgb, 1.0);
    #endif
}
