/*
 * Adds the reflections of the previous frame to the picture, so that they are there when other
 * surfaces reflect it.
 */

#import "Common/ShaderLib/GLSLCompat.glsllib"

varying vec2 texCoord;

uniform sampler2D m_Color;
uniform sampler2D m_AmbientSpecular;
uniform sampler2D m_PreviousChange;
uniform sampler2D m_PreviousSurface;
uniform sampler2D m_Velocity;
/** From the distances of the lighting to those in the history. */
uniform float m_DistanceShift;
uniform bool m_HistoryValid;
uniform vec2 m_JitterChange;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    gl_FragColor = texelFetch(m_Color, pixel, 0);
    float distance = texelFetch(m_AmbientSpecular, pixel, 0).a;
    distance = distance == 0.0 ? 0.0 : distance + m_DistanceShift;
    vec2 place = texCoord - texelFetch(m_Velocity, pixel, 0).rg + m_JitterChange;
    if (m_HistoryValid && distance > 0.0 && all(greaterThan(place, vec2(0.0))) && all(lessThan(place, vec2(1.0)))
            && abs(textureLod(m_PreviousSurface, place, 0.0).x - distance) < 0.05 * distance) {
        gl_FragColor.rgb = max(gl_FragColor.rgb + textureLod(m_PreviousChange, place, 0.0).rgb, 0.0);
    }
}
