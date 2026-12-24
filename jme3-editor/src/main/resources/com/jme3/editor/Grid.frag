#import "Common/ShaderLib/GLSLCompat.glsllib"

#ifdef SCENE_DEPTH
    #import "Common/ShaderLib/Depth.glsllib"
    uniform sampler2D m_SceneDepth;
    uniform vec2 g_Resolution;
    varying float viewDistance;
#endif

uniform vec3 g_CameraPosition;
uniform vec4 m_Color;
uniform vec4 m_AxisX;
uniform vec4 m_AxisZ;
uniform float m_Reach;
varying vec3 worldPosition;

// How much of a pixel is covered by lines that are a distance apart. Lines that are
// too close to each other fade out instead of flickering.
float lines(vec2 position, float distance) {
    vec2 place = position / distance;
    vec2 pixel = max(fwidth(place), vec2(1e-6));
    vec2 away = abs(fract(place - 0.5) - 0.5) / pixel;
    vec2 line = (1.0 - min(away, 1.0)) * (1.0 - smoothstep(0.15, 0.5, pixel));
    return max(line.x, line.y);
}

void main() {
    #ifdef SCENE_DEPTH
        float depth = texture2D(m_SceneDepth, gl_FragCoord.xy / g_Resolution).r;
        if (!Depth_isBackground(depth) && viewDistance > Depth_toDistance(depth) * 1.0005) {
            discard;
        }
    #endif
    vec2 position = worldPosition.xz;
    float alpha = m_Color.a * max(0.35 * lines(position, 1.0), 0.8 * lines(position, 10.0));
    vec3 color = m_Color.rgb;
    vec2 pixel = max(fwidth(position), vec2(1e-6));
    vec2 axis = 1.0 - min(abs(position) / (pixel * 1.5), 1.0);
    color = mix(color, m_AxisX.rgb, axis.y);
    alpha = max(alpha, m_AxisX.a * axis.y);
    color = mix(color, m_AxisZ.rgb, axis.x);
    alpha = max(alpha, m_AxisZ.a * axis.x);
    float distance = length(worldPosition - g_CameraPosition);
    gl_FragColor = vec4(color, alpha * (1.0 - smoothstep(0.3, 1.0, distance / m_Reach)));
}
