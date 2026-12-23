#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform vec3 g_CameraPosition;
uniform float m_Now;
uniform float m_Life;
uniform float m_End;
uniform float m_Front;
attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;
attribute vec2 inTexCoord2;
varying vec2 at;
varying float left;
varying float faint;

void main(){
    float strand = inTexCoord2.y;
    left = min(inTexCoord2.x + m_Life, m_End) - m_Now;

    // the strands wind around the way, and open from a point at the front
    vec3 right = normalize(cross(inNormal, vec3(0.0, 1.0, 0.0)) + vec3(1.0e-4, 0.0, 0.0));
    vec3 up = cross(right, inNormal);
    float angle = strand * 2.0944 + inTexCoord.x * 0.30 - m_Now * 1.3;
    float open = smoothstep(0.0, 6.0, m_Front - inTexCoord.x);
    float fading = smoothstep(0.0, 6.0, left);
    vec3 p = inPosition + (right * cos(angle) + up * sin(angle)) * (0.12 + 0.5 * open);

    // each strand turns its flat side to the camera, and never gets thinner than a few pixels
    vec3 view = g_CameraPosition - p;
    float distance = length(view);
    vec3 side = cross(inNormal, view / distance);
    side /= max(length(side), 0.25);
    float width = (0.10 + 0.20 * open) * (0.35 + 0.65 * fading) * (strand < 0.5 ? 1.5 : 1.0);
    float shown = max(width, distance * 0.0035);
    faint = width / shown * smoothstep(0.8, 4.0, distance);
    p += side * inTexCoord.y * shown;

    at = vec2(inTexCoord.x, inTexCoord.y * 0.5 + 0.5);
    gl_Position = g_WorldViewProjectionMatrix * vec4(p, 1.0);
}
