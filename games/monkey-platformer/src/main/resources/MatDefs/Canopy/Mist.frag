#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
uniform sampler2D m_Noise;
uniform mat4 m_ViewProjectionMatrixInverse;
uniform vec3 m_Eye;
uniform vec3 m_Sun;
uniform float m_Moment;
uniform float m_Closeness;

varying vec2 texCoord;

const float SEA = -9.0;       // where the fog begins to look solid
const float SOFT = 3.0;       // how fast it thins out above that
const float THICK = 0.22;
const float HAZE = 0.0022;
const float FAR = 420.0;

float billows(vec2 p, float soft){
    // soft is how blurred the noise has to be, so that waves far away do not flicker
    float a = textureLod(m_Noise, p * 0.0105 + m_Moment * vec2(0.0011, 0.0007), soft).r;
    float b = textureLod(m_Noise, p * 0.027 - m_Moment * vec2(0.0016, -0.0009), soft + 1.2).b;
    return a * 0.65 + b * 0.35;
}

void main(){
    vec4 scene = getColor(m_Texture, texCoord);
    float depth = getDepth(m_DepthTexture, texCoord).r;
    vec4 world = m_ViewProjectionMatrixInverse * (vec4(texCoord, depth, 1.0) * 2.0 - 1.0);
    vec3 way = world.xyz / world.w - m_Eye;
    float far = length(way);
    way /= far;
    far = min(far, FAR);

    // the surface of the fog has waves; they are read where the ray meets it
    float wave = 0.5;
    if(way.y < -0.01){
        float t = (SEA + 1.0 - m_Eye.y) / way.y;
        if(t > 0.0){
            float soft = log2(max(t * 0.05 / max(-way.y, 0.05), 1.0));
            wave = mix(0.5, billows(m_Eye.xz + way.xz * t, soft), exp(-t * 0.006));
        }
    }
    float sea = SEA + (wave - 0.5) * 7.0;

    // density THICK * exp((sea - y) / SOFT), integrated along the ray
    float start = clamp((sea - m_Eye.y) / SOFT, -30.0, 6.0);
    float k = way.y / SOFT;
    float end = min(start - k * far, 8.0);
    float od = THICK * (abs(k) < 1e-4 ? exp(start) * far : max((exp(start) - exp(end)) / k, 0.0));
    od += HAZE * far * clamp(1.15 - way.y * 1.6, 0.0, 1.0);
    // haze close to the eye, for tiny Jaime
    od += m_Closeness * 0.028 * max(min(far, 60.0) - 1.6, 0.0);
    float stays = exp(-min(od, 40.0));

    float toSun = max(dot(way, -m_Sun), 0.0);
    vec3 cool = vec3(0.36, 0.39, 0.55);
    vec3 warm = vec3(1.02, 0.72, 0.46);
    vec3 color = mix(cool, warm, 0.30 + 0.45 * toSun * toSun + 0.25 * clamp(way.y * 3.0 + 0.4, 0.0, 1.0));
    color += vec3(1.0, 0.62, 0.28) * 0.55 * pow(toSun, 12.0);
    color *= mix(0.70, 1.30, smoothstep(0.25, 0.75, wave));
    gl_FragColor = vec4(mix(color, scene.rgb, stays), scene.a);
}
