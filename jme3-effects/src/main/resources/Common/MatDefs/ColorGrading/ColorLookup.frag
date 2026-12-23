#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Texture;
uniform sampler3D m_Table;
uniform float m_Strength;
varying vec2 texCoord;

// The table is for sRGB colors.
vec3 encode(vec3 color) {
    return mix(1.055 * pow(color, vec3(1.0 / 2.4)) - 0.055, color * 12.92, vec3(lessThan(color, vec3(0.0031308))));
}

vec3 decode(vec3 color) {
    return mix(pow((color + 0.055) / 1.055, vec3(2.4)), color / 12.92, vec3(lessThan(color, vec3(0.04045))));
}

vec3 lookUp(vec3 color) {
    int last = textureSize(m_Table, 0).x - 1;
    vec3 position = color * float(last);
    ivec3 cell = min(ivec3(position), last - 1);
    vec3 f = position - vec3(cell);
    // Mixes 4 corners instead of 8, those along the way from black to white. That keeps
    // gray free of color, and is more exact than the filter of the graphics card.
    ivec3 first;
    ivec3 second;
    vec3 sorted;
    if (f.r > f.g) {
        if (f.g > f.b) {
            first = ivec3(1, 0, 0);
            second = ivec3(1, 1, 0);
            sorted = f.rgb;
        } else if (f.r > f.b) {
            first = ivec3(1, 0, 0);
            second = ivec3(1, 0, 1);
            sorted = f.rbg;
        } else {
            first = ivec3(0, 0, 1);
            second = ivec3(1, 0, 1);
            sorted = f.brg;
        }
    } else {
        if (f.b > f.g) {
            first = ivec3(0, 0, 1);
            second = ivec3(0, 1, 1);
            sorted = f.bgr;
        } else if (f.b > f.r) {
            first = ivec3(0, 1, 0);
            second = ivec3(0, 1, 1);
            sorted = f.gbr;
        } else {
            first = ivec3(0, 1, 0);
            second = ivec3(1, 1, 0);
            sorted = f.grb;
        }
    }
    return texelFetch(m_Table, cell, 0).rgb * (1.0 - sorted.x)
            + texelFetch(m_Table, cell + first, 0).rgb * (sorted.x - sorted.y)
            + texelFetch(m_Table, cell + second, 0).rgb * (sorted.y - sorted.z)
            + texelFetch(m_Table, cell + ivec3(1), 0).rgb * sorted.z;
}

void main() {
    vec4 source = texture2D(m_Texture, texCoord);
    vec3 color = encode(clamp(source.rgb, 0.0, 1.0));
    color = mix(color, lookUp(color), m_Strength);
    gl_FragColor = vec4(decode(clamp(color, 0.0, 1.0)), source.a);
}
