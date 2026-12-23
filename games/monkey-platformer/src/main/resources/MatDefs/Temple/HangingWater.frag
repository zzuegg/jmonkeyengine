#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/MultiSample.glsllib"

uniform COLORTEXTURE m_Texture;
uniform DEPTHTEXTURE m_DepthTexture;
uniform sampler2D m_Waves;
uniform mat4 m_ViewProjection;
uniform mat4 m_ViewProjectionInverse;
uniform vec3 m_Eye;
uniform float m_Pixel;
uniform float m_Time;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec4 m_Zenith;
uniform vec4 m_Horizon;
uniform int m_Count;
uniform vec4 m_Place[8];
uniform vec4 m_Size[8];
uniform vec4 m_Out[8];
uniform vec4 m_Tint[8];

varying vec2 texCoord;

const float PI = 3.14159265;
const float TEXELS = 512.0;
const vec3 ABSORB = vec3(0.42, 0.075, 0.055);
const float SCATTER = 0.12;
const float RIVER_HALF = 0.95;

float depthAt(vec2 uv) {
    return getDepth(m_DepthTexture, uv).r;
}

vec3 colorAt(vec2 uv) {
    return getColor(m_Texture, uv).rgb;
}

vec3 worldAt(vec2 uv, float depth) {
    vec4 p = m_ViewProjectionInverse * (vec4(uv, depth, 1.0) * 2.0 - 1.0);
    return p.xyz / p.w;
}

// --- shapes: where a ray enters and leaves, and the way out of the water where it enters and where it leaves

bool hitBox(vec3 o, vec3 d, vec3 size, out vec2 t, out vec3 nearNormal, out vec3 farNormal) {
    vec3 inverse = 1.0 / (d + vec3(1e-6) * (step(vec3(0.0), d) * 2.0 - 1.0));
    vec3 a = -o * inverse - abs(inverse) * size;
    vec3 b = -o * inverse + abs(inverse) * size;
    t = vec2(max(a.x, max(a.y, a.z)), min(b.x, min(b.y, b.z)));
    nearNormal = -sign(d) * step(a.yzx, a.xyz) * step(a.zxy, a.xyz);
    farNormal = sign(d) * step(b.xyz, b.yzx) * step(b.xyz, b.zxy);
    return t.x < t.y && t.y > 0.0;
}

bool hitBall(vec3 o, vec3 d, float r, out vec2 t, out vec3 nearNormal, out vec3 farNormal) {
    float b = dot(o, d);
    float h = b * b - dot(o, o) + r * r;
    if (h <= 0.0) {
        return false;
    }
    h = sqrt(h);
    t = vec2(-b - h, -b + h);
    nearNormal = (o + d * t.x) / r;
    farNormal = (o + d * t.y) / r;
    return t.y > 0.0;
}

bool hitColumn(vec3 o, vec3 d, float r, float tall, out vec2 t, out vec3 nearNormal, out vec3 farNormal) {
    float a = max(dot(d.xz, d.xz), 1e-6);
    float b = dot(o.xz, d.xz);
    float h = b * b - a * (dot(o.xz, o.xz) - r * r);
    if (h <= 0.0) {
        return false;
    }
    h = sqrt(h);
    vec2 side = vec2(-b - h, -b + h) / a;
    float dy = abs(d.y) < 1e-5 ? 1e-5 : d.y;
    vec2 lid = vec2(-tall, tall) - o.y;
    lid /= dy;
    lid = vec2(min(lid.x, lid.y), max(lid.x, lid.y));
    t = vec2(max(side.x, lid.x), min(side.y, lid.y));
    vec3 up = vec3(0.0, sign(d.y), 0.0);
    nearNormal = side.x > lid.x ? vec3(o.xz + d.xz * t.x, 0.0).xzy / r : -up;
    farNormal = side.y < lid.y ? vec3(o.xz + d.xz * t.y, 0.0).xzy / r : up;
    return t.x < t.y && t.y > 0.0;
}

float riverBed(float share, float turns) {
    float t = clamp((clamp(share, 0.0, 1.0) - 0.06) / 0.88, 0.0, 1.0);
    float s = t < 0.1 ? t * t * 5.0 / 0.9 : t > 0.9 ? 1.0 - (1.0 - t) * (1.0 - t) * 5.0 / 0.9 : (t - 0.05) / 0.9;
    return turns * 2.0 * PI * s;
}

// The distance to the river. here is x share of the way, y angle from its middle, z distance to the axis of the tunnel.
float river(vec3 p, vec3 size, vec3 way, out vec3 here) {
    float around = atan(p.x, p.z) - way.x;
    around = mod(around + 0.14, 2.0 * PI) - 0.14;
    here.x = around / way.y;
    float side = length(p.xz) - size.x;
    here.z = length(vec2(side, p.y));
    float a = atan(side, -p.y) - riverBed(here.x, way.z);
    here.y = mod(a + PI, 2.0 * PI) - PI;
    float ends = max(-here.x, here.x - 1.0) * way.y * size.x;
    return max(max(size.y - size.z - here.z, here.z - size.y - 0.1), max((abs(here.y) - RIVER_HALF) * here.z, ends));
}

vec3 riverOut(vec3 p, vec3 size) {
    vec3 axis = vec3(p.x, 0.0, p.z) * (size.x / max(length(p.xz), 1e-3));
    return normalize(axis - p);
}

bool hitRiver(vec3 o, vec3 d, vec3 size, vec3 way, float end, out vec2 t, out vec3 nearNormal, out vec3 farNormal) {
    vec3 here;
    float at = 0.0;
    float dist = river(o, size, way, here);
    bool inside = dist < 0.0;
    t = vec2(0.0, 0.0);
    if (!inside) {
        bool found = false;
        for (int i = 0; i < 70; i++) {
            at += max(dist * 0.72, 0.02);
            if (at > end) {
                break;
            }
            dist = river(o + d * at, size, way, here);
            if (dist < 0.012) {
                found = true;
                break;
            }
        }
        if (!found) {
            return false;
        }
        t.x = at;
    }
    vec3 p = o + d * at;
    nearNormal = riverOut(p, size);
    if (here.z > size.y - size.z + 0.12) {                       // a side of the band
        vec3 along = normalize(vec3(p.z, 0.0, -p.x));
        nearNormal = normalize(cross(along, nearNormal) * -sign(here.y) + nearNormal * 0.4);
    }
    at += 0.05;
    for (int i = 0; i < 24; i++) {
        dist = river(o + d * at, size, way, here);
        if (dist > 0.0 || at > end) {
            break;
        }
        at += max(-dist * 0.8, 0.04);
    }
    t.y = at;
    farNormal = riverOut(o + d * at, size);
    return true;
}

bool hit(int i, vec3 d, float end, out vec2 t, out vec3 nearNormal, out vec3 farNormal) {
    vec3 o = m_Eye - m_Place[i].xyz;
    int kind = int(m_Place[i].w + 0.5);
    vec3 size = m_Size[i].xyz;
    if (kind == 0) {
        return hitBox(o, d, size, t, nearNormal, farNormal);
    } else if (kind == 1) {
        return hitBall(o, d, size.x, t, nearNormal, farNormal);
    } else if (kind == 2) {
        return hitColumn(o, d, size.x, size.y, t, nearNormal, farNormal);
    }
    return hitRiver(o, d, size, m_Out[i].xyz, end, t, nearNormal, farNormal);
}

// --- the surface

// Two coordinates on a face of the water, and how fast the waves run over it
vec2 onFace(int i, vec3 p, vec3 n, out vec2 speed) {
    int kind = int(m_Place[i].w + 0.5);
    vec3 q = p - m_Place[i].xyz;
    speed = vec2(0.035, 0.05);
    if (kind == 3) {
        vec3 here;
        river(q, m_Size[i].xyz, m_Out[i].xyz, here);
        // drawn out along the current: fast water shows streaks, and small waves would only flicker
        speed = vec2(0.0, -0.75);
        return vec2(here.y * m_Size[i].y, here.x * m_Out[i].y * m_Size[i].x * 0.25);
    }
    if (kind == 2 && abs(n.y) < 0.7) {
        speed = vec2(0.02, -0.9);
        // twice around fits the texture
        return vec2(atan(q.x, q.z) / PI * 3.0, q.y * 0.5);
    }
    vec3 a = abs(n);
    if (a.y >= a.x && a.y >= a.z) {
        return p.xz;
    }
    speed = vec2(0.02, -0.16);                                   // on walls it seems to run down a little
    return a.x > a.z ? p.zy : p.xy;
}

vec4 waves(vec2 q, vec2 speed, float lod) {
    vec2 drift = speed * m_Time;
    vec4 a = textureLod(m_Waves, (q + drift) * 0.16, lod);
    vec4 b = textureLod(m_Waves, (q.yx * vec2(-1.0, 1.0) + drift.yx * vec2(-1.0, 1.0) * 1.3 + 7.3) * 0.27, lod + 0.75);
    return vec4((a.rg - 0.5) + (b.gr * vec2(1.0, -1.0) + vec2(-0.5, 0.5)), min(a.b, b.b), a.a * b.a);
}

float levelOf(float t, float facing) {
    return log2(max(1.0, t * m_Pixel * 0.16 * TEXELS / max(facing, 0.12)));
}

vec3 bend(vec3 n, vec2 slope) {
    vec3 u = abs(n.y) > 0.7 ? vec3(1.0, 0.0, 0.0) : normalize(cross(vec3(0.0, 1.0, 0.0), n));
    vec3 v = cross(n, u);
    return normalize(n - u * slope.x - v * slope.y);
}

vec3 around(int i, vec3 r) {
    float up = r.y;
    vec3 sky = mix(m_Horizon.rgb, m_Zenith.rgb, smoothstep(0.0, 0.7, up));
    sky = mix(m_Tint[i].rgb * 0.8, sky, smoothstep(-0.25, 0.2, up));
    float open = int(m_Place[i].w + 0.5) == 3 ? 0.0 : m_Out[i].w;
    return mix(m_Tint[i].rgb * 0.9, sky, open);
}

vec3 mirrored(int i, vec3 p, vec3 r) {
    vec3 far = around(i, r);
    #ifdef REFLECTIONS
        float stride = 0.35;
        float at = 0.25;
        for (int k = 0; k < 22; k++) {
            vec4 q = m_ViewProjection * vec4(p + r * at, 1.0);
            vec3 s = q.xyz / q.w * 0.5 + 0.5;
            if (q.w < 0.0 || s.x < 0.0 || s.x > 1.0 || s.y < 0.0 || s.y > 1.0) {
                break;
            }
            float d = depthAt(s.xy);
            if (d < s.z) {
                float behind = distance(m_Eye, p + r * at) - distance(m_Eye, worldAt(s.xy, d));
                if (behind < stride * 1.6 + 0.3) {
                    vec2 edge = min(s.xy, 1.0 - s.xy);
                    float sure = smoothstep(0.0, 0.12, min(edge.x, edge.y)) * (1.0 - float(k) / 22.0);
                    return mix(far, colorAt(s.xy), sure);
                }
            }
            stride *= 1.16;
            at += stride;
        }
    #endif
    return far;
}

void main() {
    float depth = depthAt(texCoord);
    vec3 scene = worldAt(texCoord, depth);
    vec3 ray = scene - m_Eye;
    float end = length(ray);
    ray /= end;
    if (depth == 1.0) {
        end = 1000.0;
    }

    vec2 span[8];
    vec3 front[8];
    vec3 back[8];
    int first = -1;
    float nearest = end;
    for (int i = 0; i < 8; i++) {
        span[i] = vec2(1e9, -1.0);
        if (i >= m_Count) {
            continue;
        }
        vec2 t = vec2(0.0);
        vec3 a = vec3(0.0);
        vec3 b = vec3(0.0);
        if (hit(i, ray, end, t, a, b) && t.x < end) {
            span[i] = t;
            front[i] = a;
            back[i] = b;
            if (t.x < nearest) {
                nearest = t.x;
                first = i;
            }
        }
    }
    vec3 color = colorAt(texCoord);
    if (first < 0) {
        gl_FragColor = vec4(color, 1.0);
        return;
    }

    // The nearest surface bends the picture of what is behind it
    bool within = span[first].x <= 0.0;
    float at = within ? span[first].y : span[first].x;
    vec3 normal = within ? -back[first] : front[first];
    if (at < end) {
        vec3 p = m_Eye + ray * at;
        vec2 speed;
        vec2 q = onFace(first, p, normal, speed);
        float facing = abs(dot(ray, normal));
        vec4 wave = waves(q, speed, levelOf(at, facing) + (int(m_Place[first].w + 0.5) == 3 ? 1.5 : 0.0));
        vec3 bent = bend(normal, wave.rg * (0.13 + m_Size[first].w));
        float thick = min(span[first].y, end) - max(span[first].x, 0.0);
        vec3 shift = (bent - normal) * 0.9;
        if (int(m_Place[first].w + 0.5) == 1) {
            shift -= normal * 0.55 * (1.0 - facing);              // a drop is a lens
        }
        vec4 moved = m_ViewProjection * vec4(p + ray * 2.0 + shift * clamp(within ? 1.5 : thick * 0.5, 0.0, 1.2), 1.0);
        vec4 still = m_ViewProjection * vec4(p + ray * 2.0, 1.0);
        vec2 uv = clamp(texCoord + (moved.xy / moved.w - still.xy / still.w) * 0.5, 0.002, 0.998);
        float other = depthAt(uv);
        vec3 there = worldAt(uv, other);
        float reach = other == 1.0 ? 1000.0 : distance(m_Eye, there);
        if (reach - at < 1.5) {                                   // what is just below the surface is hardly moved
            uv = mix(texCoord, uv, clamp((reach - at) / 1.5, 0.0, 1.0));
            other = depthAt(uv);
            there = worldAt(uv, other);
            reach = other == 1.0 ? 1000.0 : distance(m_Eye, there);
        }
        if (reach > at + 0.02) {                                  // or something in front of the water would smear
            color = colorAt(uv);
            scene = there;
            end = reach;
        }
    }

    // From the farthest body of water to the nearest
    for (int k = 0; k < 4; k++) {
        int i = -1;
        float far = -1.0;
        for (int j = 0; j < 8; j++) {
            if (span[j].y > 0.0 && max(span[j].x, 0.0) > far) {
                far = max(span[j].x, 0.0);
                i = j;
            }
        }
        if (i < 0) {
            break;
        }
        vec2 t = span[i];
        vec3 n = front[i];
        vec3 m = back[i];
        span[i].y = -1.0;
        float start = max(t.x, 0.0);
        if (start >= end) {
            continue;
        }
        bool isRiver = int(m_Place[i].w + 0.5) == 3;
        // Light comes in through the surface, so it is darker towards the bed
        vec3 tint = m_Tint[i].rgb * (isRiver ? 1.0 : mix(0.3, 1.1, smoothstep(-0.7, 0.8, dot(ray, m_Out[i].xyz))));
        float leave = min(t.y, end);
        float len = leave - start;
        float grain = levelOf(leave, 0.6);

        if (end < t.y + 0.05) {                                   // light that the waves gather on what lies in the water
            vec3 way = isRiver ? riverOut(scene - m_Place[i].xyz, m_Size[i].xyz) : m_Out[i].xyz;
            vec2 speed;
            vec2 q = onFace(i, scene, way, speed);
            float c = waves(q * 1.4 + 3.1, speed * 0.4, grain + (isRiver ? 1.0 : 0.0)).b;
            float fade = exp(-end * 0.02) * (1.0 - clamp(grain * 0.18, 0.0, 1.0)) * smoothstep(0.1, 1.2, len);
            color *= 1.0 + (c * 3.4 - 0.45) * fade;
        } else if (t.x <= 0.0) {                                  // seen from inside, the surface is a mirror at a low angle
            float facing = clamp(dot(ray, m), 0.0, 1.0);
            color = mix(color, tint * 1.15, smoothstep(0.72, 0.42, facing) * 0.85);
        }
        color = color * exp(-ABSORB * len) + tint * (1.0 - exp(-SCATTER * len));

        if (t.x > 0.0) {
            vec3 p = m_Eye + ray * t.x;
            vec2 speed;
            vec2 q = onFace(i, p, n, speed);
            float facing = clamp(-dot(ray, n), 0.0, 1.0);
            float lod = levelOf(t.x, facing) + (isRiver ? 0.8 : 0.0);
            vec4 wave = waves(q, speed, lod);
            float rough = m_Size[i].w;
            vec3 bent = bend(n, wave.rg * (0.22 + rough));
            float f = 0.025 + 0.975 * pow(1.0 - clamp(-dot(ray, bent), 0.0, 1.0), 5.0);
            vec3 r = reflect(ray, bent);
            r = normalize(r + n * max(0.0, 0.03 - dot(r, n)));
            color = mix(color, i == first ? mirrored(i, p, r) : around(i, r), min(f, 0.8));
            float open = isRiver ? 0.0 : m_Out[i].w;
            float glint = pow(max(dot(r, -m_SunDirection), 0.0), 260.0);
            color += m_SunColor.rgb * glint * 3.0 * open;
            // foam where something breaks the surface, where it ends, and everywhere while it rushes
            float foam = smoothstep(0.30, 0.02, end - t.x) * 0.75;
            if (int(m_Place[i].w + 0.5) == 0) {
                vec3 e = m_Size[i].xyz - abs(p - m_Place[i].xyz) + abs(n) * 100.0;
                foam = max(foam, smoothstep(0.22, 0.0, min(e.x, min(e.y, e.z))) * 0.7);
            }
            if (isRiver) {
                foam = max(foam, 0.18);
            }
            foam = max(foam, clamp(rough * 1.4 - 0.15, 0.0, 1.0));
            float lace = smoothstep(0.62 - foam * 0.6, 0.86 - foam * 0.35, wave.a * 1.9);
            float light = isRiver ? 1.6 : 1.0;
            color = mix(color, (tint * 1.6 + vec3(0.10) + m_Zenith.rgb * open * 0.35) * light, lace * foam);
        }
    }
    gl_FragColor = vec4(color, 1.0);
}
