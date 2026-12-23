#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif
#import "Common/ShaderLib/GpuParticles.glsllib"

#ifdef SHADOW_MAP
// how much light the particles stop, as a Fourier series over the depth
layout(location = 0) out vec4 outOne;
layout(location = 1) out vec4 outTwo;
flat in vec2 vShadowDepth;
#else
layout(location = 0) out vec4 outColor;
#endif

in vec4 vColor;
in vec3 vCorner;
in float vViewZ;
#if defined(TRAIL) && !defined(TEXTURE)
in float vTip;
#endif

#ifdef TEXTURE
uniform sampler2D m_Texture;
#endif
#ifdef FLIPBOOK
in vec4 vTexCoord;
flat in float vFrameBlend;
#endif

#ifdef SOFT
#ifdef DEPTH_SAMPLES
  #ifdef GL_ES
    precision highp sampler2DMS;
  #endif
uniform sampler2DMS m_DepthTexture;
#else
uniform sampler2D m_DepthTexture;
#endif
uniform mat4 g_ProjectionMatrix;
uniform float m_Softness;
#endif

#ifdef LIT
PARTICLE_LIGHT in vec3 vLight;
PARTICLE_LIGHT in vec3 vLightX;
PARTICLE_LIGHT in vec3 vLightY;
PARTICLE_LIGHT in vec3 vLightZ;
PARTICLE_LIGHT in vec3 vRight;
PARTICLE_LIGHT in vec3 vUp;
#endif

void main() {
#ifdef TRAIL
    // x across the trail, y along it
    float r2 = vCorner.x * vCorner.x;
  #ifndef TEXTURE
    float tip = max(vTip, 0.0);
    r2 += tip * tip;
  #endif
#else
    float r2 = dot(vCorner.xy, vCorner.xy);
#endif
#ifdef TEXTURE
  #ifdef FLIPBOOK
    vec4 color = texture(m_Texture, vTexCoord.xy);
    #ifdef FLIPBOOK_BLEND
    color = mix(color, texture(m_Texture, vTexCoord.zw), vFrameBlend);
    #endif
  #else
    #ifdef TRAIL
    vec4 color = texture(m_Texture, vCorner.yx * 0.5 + 0.5);
    #else
    vec4 color = texture(m_Texture, vCorner.xy * 0.5 + 0.5);
    #endif
  #endif
  #ifdef ALPHA_FROM_BRIGHTNESS
    // the same picture for additive particles, but black no longer covers
    color.a = max(color.r, max(color.g, color.b));
    color.rgb /= max(color.a, 1e-4);
  #endif
#else
    // a soft round spot
    float edge = max(1.0 - r2, 0.0);
    vec4 color = vec4(1.0, 1.0, 1.0, edge * edge);
#endif
    color *= vColor;

#ifdef SOFT
    float sceneZ = particleDepthToViewZ(texelFetch(m_DepthTexture, ivec2(gl_FragCoord.xy), 0).r, g_ProjectionMatrix);
    color.a *= smoothstep(0.0, 1.0, (vViewZ - sceneZ) / max(m_Softness, 1e-5));
#endif
    if (color.a <= 0.0) {
        discard;
    }

#ifdef LIT
    // the flat quad is lit like a ball, and a trail like a tube
    vec3 normal = vRight * vCorner.x;
  #ifndef TRAIL
    normal += vUp * vCorner.y;
  #endif
    float bulge = sqrt(max(1.0 - r2, 0.0));
    normal = normalize(normal + cross(vRight, vUp) * (bulge + 1e-3));
    color.rgb *= max(vLight + vLightX * normal.x + vLightY * normal.y + vLightZ * normal.z, vec3(0.0));
#endif

#ifdef SHADOW_MAP
    float stopped = -log(1.0 - min(color.a * (1.0 - vCorner.z), 0.98));
    vec3 angle = PARTICLE_TAU * vShadowDepth.x * vec3(1.0, 2.0, 3.0);
    // a particle reaches over some depth, which also keeps the series from ringing
    vec3 spread = PARTICLE_TAU * min(vShadowDepth.y, 0.5) * vec3(1.0, 2.0, 3.0) + 1e-3;
    vec3 weight = 2.0 * stopped * sin(spread) / spread;
    vec3 cosines = weight * cos(angle);
    vec3 sines = weight * sin(angle);
    outOne = vec4(2.0 * stopped, cosines.x, sines.x, cosines.y);
    outTwo = vec4(sines.y, cosines.z, sines.z, 0.0);
#else
    // Premultiplied: light is added, and hides what is behind unless the particle is additive
    outColor = vec4(color.rgb * color.a, color.a * (1.0 - vCorner.z));
#endif
}
