#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
uniform mat4 m_ViewProjectionMatrixInverse;
uniform vec3 m_Eye;
uniform sampler2D m_Map;
uniform vec4 m_MapArea;
uniform sampler2D m_Noise;
uniform vec4 m_FogColor;
uniform vec4 m_DeepColor;
uniform vec4 m_GlowColor;
uniform vec3 m_Layer;
uniform float m_Density;
uniform float m_Haze;
uniform float m_Distance;
uniform float m_Closing;
uniform vec2 m_Drift;

varying vec2 texCoord;

// The steps are spread over this distance. Whatever lies behind it is one step.
const float DETAILED = 130.0;
const int FAR_READS = 6;

// Two layers of noise that drift against each other. The height shifts them, so that the fog hangs in banks and not in curtains.
// A long step reads a smaller size of the noise, or neighbouring pixels would find very different fog.
float wisps(vec3 p, float stepSize){
    float size = log2(stepSize * float(textureSize(m_Noise, 0).x));
    float a = textureLod(m_Noise, p.xz * 0.021 + p.y * vec2(0.047, 0.061) + m_Drift, size - 5.6).r;
    float b = textureLod(m_Noise, p.zx * 0.057 - p.y * vec2(0.118, 0.087) - m_Drift * 1.7, size - 4.1).r;
    return a * 0.65 + b * 0.35;
}

// How much fog there is above a height, added up from far below; t runs from 0 to 1 through the soft top of the layer.
float below(float t){
    float s = clamp(t, 0.0, 1.0);
    return t - (s * s * s * (1.0 - 0.5 * s) + max(t - 1.0, 0.0));
}

void main(){
    vec4 scene = getColor(m_Texture, texCoord);
    float depth = getDepth(m_DepthTexture, texCoord).r;
    vec4 world = m_ViewProjectionMatrixInverse * (vec4(texCoord, depth, 1.0) * 2.0 - 1.0);
    vec3 way = world.xyz / world.w - m_Eye;
    float far = length(way);
    way /= far;
    far = min(far, m_Distance);

    // only the part of the ray inside the layer
    float near = 0.0;
    float over = m_Layer.y + m_Layer.z;
    float up = abs(way.y) < 1e-4 ? 1e-4 : way.y;
    float toTop = (over - m_Eye.y) / up;
    float toBottom = (m_Layer.x - m_Eye.y) / up;
    near = max(near, min(toTop, toBottom));
    far = min(far, max(toTop, toBottom));
    if(far <= near){
        gl_FragColor = scene;
        return;
    }

    // interleaved gradient noise hides the steps; it stays where it is, so nothing flickers in a still picture
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float through = 1.0;
    vec3 light = vec3(0.0);
    float size = min(far - near, DETAILED);
    float before = 0.0;
    for(int i = 0; i <= STEPS; i++){
        // short steps close to the eye, where they show, and one last step for everything far away
        float t = (float(i) + 1.0) / float(STEPS);
        float after = i < STEPS ? t * t * size : far - near;
        if(after <= before){
            break;
        }
        float stepSize = after - before;
        vec3 p = m_Eye + way * (near + before + stepSize * jitter);
        float enters = m_Eye.y + way.y * (near + before);
        float leaves = enters + way.y * stepSize;
        before = after;

        vec4 map;
        if(i < STEPS){
            map = texture2D(m_Map, (p.xz - m_MapArea.xy) * m_MapArea.zw);
        } else {
            // so long that one place in it says nothing about the rest
            map = vec4(0.0);
            for(int k = 0; k < FAR_READS; k++){
                vec3 q = p + way * stepSize * ((float(k) + 0.5) / float(FAR_READS) - jitter);
                map += texture2D(m_Map, (q.xz - m_MapArea.xy) * m_MapArea.zw) / float(FAR_READS);
            }
        }
        // far away the wisps are finer than the steps, so only their average is left
        float noise = mix(wisps(p, stepSize), 0.4, smoothstep(25.0, 90.0, near + before));
        // the average over the whole step, because the top of the layer is thinner than the long steps far away
        float lift = (noise - 0.5) * m_Layer.z * 1.6 - m_Layer.y + m_Layer.z;
        float t0 = (enters + lift) / (2.0 * m_Layer.z);
        float t1 = (leaves + lift) / (2.0 * m_Layer.z);
        t1 = abs(t1 - t0) < 0.01 ? t0 + 0.01 : t1;
        float height = clamp((below(t1) - below(t0)) / (t1 - t0), 0.0, 1.0);
        // the noise eats into the edges of the holes
        float gone = smoothstep(0.12, 0.88, map.r + (noise - 0.5) * 0.5 * (1.0 - abs(map.r * 2.0 - 1.0)));
        // thin around the eye, so that whoever it follows stays visible; sleep brings the fog closer
        float away = smoothstep(mix(4.0, 2.0, m_Closing), mix(16.0, 9.0, m_Closing), near + before);
        float thick = m_Density * (1.0 + 0.8 * m_Closing) * (0.15 + 0.85 * away) * (0.15 + 1.7 * noise);
        float density = height * (thick * (1.0 - gone) + m_Haze);
        float stays = exp(-density * stepSize);
        vec3 color = mix(m_DeepColor.rgb, m_FogColor.rgb, clamp(noise * noise * 1.5 + 0.18 * (0.5 * (enters + leaves) - m_Layer.x) / (over - m_Layer.x) - 0.08, 0.0, 1.0));
        color += m_GlowColor.rgb * map.g;
        light += through * (1.0 - stays) * color;
        through *= stays;
        if(through < 0.01){
            break;
        }
    }
    gl_FragColor = vec4(scene.rgb * through + light, scene.a);
}
