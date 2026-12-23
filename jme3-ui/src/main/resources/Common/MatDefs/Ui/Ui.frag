#import "Common/ShaderLib/GLSLCompat.glsllib"

// Draws every shape of the user interface from signed distances, so that edges
// are smooth at any size, rotation and perspective. y points down in shapes.

#define KIND_BOX 0
#define KIND_GLYPH 1
#define KIND_SHADOW 2
#define KIND_INNER_SHADOW 3
#define KIND_IMAGE 4
#define KIND_LINE 5
#define KIND_PLAIN 6
#define KIND_RING 7
#define KIND_TRIANGLE 8
#define KIND_PLAIN_IMAGE 9

#ifdef HAS_ATLAS
uniform sampler2D m_Atlas;
#endif
#ifdef HAS_IMAGE
uniform sampler2D m_Image;
#endif

in vec2 local;
in vec2 clipPos;
flat in vec2 halfSize;
flat in float softness;
flat in int kind;
flat in vec4 radii;
flat in vec4 uvRect;
flat in vec4 extra;
flat in vec4 gradient;
flat in vec4 colorA;
flat in vec4 colorB;
flat in vec4 colorC;
flat in vec2 clipHalf;
flat in vec4 clipRadii;

vec3 toOutput(vec3 srgb) {
    #ifdef LINEAR_OUTPUT
        return mix(srgb / 12.92, pow((srgb + 0.055) / 1.055, vec3(2.4)), step(0.04045, srgb));
    #else
        return srgb;
    #endif
}

// Styles are written for blending in sRGB, as browsers do it. The frame buffer
// may blend linear light, where a faint white is much brighter and a faint black
// much weaker. This finds the opacity that gives the same look on dark gray,
// which is close to right on other backgrounds too.
float blendAlpha(vec3 srgb, float a) {
    #ifdef LINEAR_OUTPUT
        const float BACK = 0.14;
        const float BACK_LINEAR = 0.0177;
        float light = dot(srgb, vec3(0.299, 0.587, 0.114));
        // Close to the background any opacity looks the same.
        light += light < BACK ? min(0.0, BACK - 0.02 - light) : max(0.0, BACK + 0.02 - light);
        float mixed = toOutput(vec3(mix(BACK, light, a))).r;
        return clamp((mixed - BACK_LINEAR) / (toOutput(vec3(light)).r - BACK_LINEAR), 0.0, 1.0);
    #else
        return a;
    #endif
}

vec4 premultiply(vec4 srgb) {
    float a = blendAlpha(srgb.rgb, srgb.a);
    return vec4(toOutput(srgb.rgb) * a, a);
}

float saturate1(float x) {
    return clamp(x, 0.0, 1.0);
}

// How much of a pixel that is w wide lies between -h and h
float span(float x, float h, float w) {
    return saturate1((min(h, x + 0.5 * w) - max(-h, x - 0.5 * w)) / w);
}

float cornerRadius(vec2 p, vec4 r) {
    return p.y < 0.0 ? (p.x < 0.0 ? r.x : r.y) : (p.x < 0.0 ? r.w : r.z);
}

// The covered part of a pixel. Straight edges are exact, even for boxes that
// are thinner than a pixel, which keeps thin lines steady under motion.
float boxCoverage(vec2 p, vec2 h, vec4 r, vec2 dx, vec2 dy) {
    if (h.x <= 0.0 || h.y <= 0.0) {
        return 0.0;
    }
    float result = span(p.x, h.x, max(length(vec2(dx.x, dy.x)), 1e-6))
                 * span(p.y, h.y, max(length(vec2(dx.y, dy.y)), 1e-6));
    float radius = cornerRadius(p, r);
    vec2 q = abs(p) - h + radius;
    if (radius > 0.0 && q.x > 0.0 && q.y > 0.0) {
        float len = max(length(q), 1e-6);
        vec2 n = q / len * vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
        float w = max(length(vec2(dot(n, dx), dot(n, dy))), 1e-6);
        result = min(result, saturate1(0.5 - (len - radius) / w));
    }
    return result;
}

vec2 erf2(vec2 x) {
    vec2 s = sign(x);
    vec2 a = abs(x);
    x = 1.0 + (0.278393 + (0.230389 + 0.078108 * (a * a)) * a) * a;
    x *= x;
    return s - s / (x * x);
}

// A box with round corners after a gaussian blur, solved exactly along x and
// sampled along y.
float blurredBox(vec2 p, vec2 h, vec4 r, float sigma) {
    if (h.x <= 0.0 || h.y <= 0.0) {
        return 0.0;
    }
    float low = p.y - h.y;
    float high = p.y + h.y;
    float start = clamp(-3.0 * sigma, low, high);
    float end = clamp(3.0 * sigma, low, high);
    const int SAMPLES = 8;
    float stepSize = (end - start) / float(SAMPLES);
    float y = start + stepSize * 0.5;
    float value = 0.0;
    for (int i = 0; i < SAMPLES; i++) {
        float py = p.y - y;
        vec2 round = py < 0.0 ? vec2(r.x, r.y) : vec2(r.w, r.z);
        vec2 delta = min(vec2(h.y) - round - abs(py), 0.0);
        vec2 curved = h.x - round + sqrt(max(vec2(0.0), round * round - delta * delta));
        vec2 integral = 0.5 + 0.5 * erf2((p.x + vec2(curved.x, -curved.y)) * (0.70710678 / sigma));
        value += (integral.x - integral.y) * exp(-(y * y) / (2.0 * sigma * sigma)) * stepSize;
        y += stepSize;
    }
    return value / (2.50662827 * sigma);
}

vec4 fill() {
    float t = gradient.w > 1.5 ? length(local / max(halfSize, vec2(1e-6))) * 0.70710678
            : dot(local, gradient.xy) + gradient.z;
    vec4 c = colorA;
    if (gradient.w > 0.5) {
        vec4 a = vec4(colorA.rgb * colorA.a, colorA.a);
        vec4 b = vec4(colorB.rgb * colorB.a, colorB.a);
        c = mix(a, b, saturate1(t));
        // A fixed pattern below one color step hides the bands of slow gradients.
        float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        c.rgb += (noise - 0.5) / 255.0 * c.a;
        c.rgb = c.a > 0.0 ? clamp(c.rgb / c.a, 0.0, 1.0) : vec3(0.0);
    }
    return premultiply(c);
}

#ifdef HAS_ATLAS
float median(vec3 v) {
    return max(min(v.r, v.g), min(max(v.r, v.g), v.b));
}

// Signed distance to the outline in panel units, positive inside: sharp in x, round in y
vec2 glyphDistance(vec2 uv) {
    vec4 s = texture(m_Atlas, uv);
    return (vec2(median(s.rgb), s.a) - 0.5) * softness;
}

float textWeight(float c, vec3 srgb) {
    #ifdef LINEAR_OUTPUT
        // Blending linear light makes dark text thin and light text fat. This
        // gives both the weight they have when sRGB values are blended.
        float light = dot(srgb, vec3(0.299, 0.587, 0.114));
        return mix(1.0 - pow(1.0 - c, 2.2), pow(c, 1.0 / mix(1.0, 0.7, light)), light);
    #else
        return c;
    #endif
}

vec4 glyph(vec2 dx, vec2 dy) {
    vec2 scale = (uvRect.zw - uvRect.xy) / (2.0 * halfSize);
    vec2 uv = uvRect.xy + (local + halfSize) * scale;
    float w = sqrt(0.5 * (dot(dx, dx) + dot(dy, dy)));
    // Soft edges have to end before the distance field does, or they would fill the box around the glyph.
    float outline = max(0.0, min(extra.x, 0.5 * softness - 0.6 * w));
    float blur = extra.y;
    float grow = extra.z;

    if (blur > 0.0) {
        float reach = max(blur, w);
        float d = glyphDistance(uv).y + min(grow, 0.5 * softness - 0.5 * reach);
        return premultiply(vec4(colorA.rgb, colorA.a * smoothstep(-0.5 * reach, 0.5 * reach, d)));
    }

    float inside = 0.0;
    float outside = 0.0;
    if (softness < 2.5 * w) {
        // Small on screen: one sample per pixel would flicker when it moves.
        vec2 ux = dx * scale;
        vec2 uy = dy * scale;
        float half1 = 0.55 * w;
        for (int i = 0; i < 4; i++) {
            vec2 o = i == 0 ? vec2(-0.125, -0.375) : i == 1 ? vec2(0.375, -0.125)
                   : i == 2 ? vec2(-0.375, 0.125) : vec2(0.125, 0.375);
            vec2 d = glyphDistance(uv + o.x * ux + o.y * uy) + grow;
            inside += 0.25 * saturate1(0.5 + d.x / half1);
            outside += 0.25 * saturate1(0.5 + (d.y + outline) / half1);
        }
    } else {
        vec2 d = glyphDistance(uv) + grow;
        inside = saturate1(0.5 + d.x / w);
        outside = saturate1(0.5 + (d.y + outline) / w);
    }
    inside = textWeight(inside, colorA.rgb);
    vec4 result = premultiply(colorA) * inside;
    if (outline > 0.0) {
        result += premultiply(colorC) * textWeight(max(outside, inside), colorC.rgb) * (1.0 - inside);
    }
    return result;
}
#endif

float lineCoverage(vec2 dx, vec2 dy) {
    float len = extra.x;
    float thick = extra.y;
    vec2 a = local + vec2(len, 0.0);
    vec2 b = local - vec2(len, 0.0);
    // At a joint each pixel belongs to exactly one of the two segments, so
    // transparent curves have no darker spots. The small overlap keeps rounding
    // errors from leaving a gap.
    if (dot(a, radii.xy) < 0.0 || (dot(radii.zw, radii.zw) > 0.0 && dot(b, radii.zw) >= 0.002 * length(radii.zw))) {
        return 0.0;
    }
    float wy = max(length(vec2(dx.y, dy.y)), 1e-6);
    float result = span(local.y, thick, wy);
    float over = abs(local.x) - len;
    if (extra.z > 0.5) {
        result *= span(local.x, len, max(length(vec2(dx.x, dy.x)), 1e-6));
    } else if (over > 0.0) {
        float d = length(vec2(over, local.y)) - thick;
        float w = sqrt(0.5 * (dot(dx, dx) + dot(dy, dy)));
        result = min(result, saturate1(0.5 - d / max(w, 1e-6)));
    }
    if (uvRect.x > 0.0) {
        float period = uvRect.x + uvRect.y;
        float x = mod(a.x + uvRect.z, period) - 0.5 * uvRect.x;
        x -= period * floor(x / period + 0.5);
        result *= span(x, 0.5 * uvRect.x, max(length(vec2(dx.x, dy.x)), 1e-6));
    }
    return result;
}

float ringCoverage(float w) {
    float mid = 0.5 * (radii.x + radii.y);
    float thick = 0.5 * (radii.x - radii.y);
    float d = length(local);
    float body = span(d - mid, thick, w);
    float sweep = radii.w;
    if (sweep < 3.14159) {
        float s = sin(radii.z);
        float c = cos(radii.z);
        vec2 p = vec2(abs(local.x * c + local.y * s), local.x * s - local.y * c);
        vec2 edge = vec2(sin(sweep), cos(sweep));
        float side = p.x * edge.y - p.y * edge.x;
        if (extra.x > 0.5) {
            if (side > 0.0) {
                body = saturate1(0.5 - (length(p - edge * mid) - thick) / w);
            }
        } else {
            body *= saturate1(0.5 - side / w);
        }
    }
    return body;
}

float triangleDistance(vec2 p, vec2 p0, vec2 p1, vec2 p2) {
    vec2 e0 = p1 - p0;
    vec2 e1 = p2 - p1;
    vec2 e2 = p0 - p2;
    vec2 v0 = p - p0;
    vec2 v1 = p - p1;
    vec2 v2 = p - p2;
    vec2 q0 = v0 - e0 * saturate1(dot(v0, e0) / dot(e0, e0));
    vec2 q1 = v1 - e1 * saturate1(dot(v1, e1) / dot(e1, e1));
    vec2 q2 = v2 - e2 * saturate1(dot(v2, e2) / dot(e2, e2));
    float s = sign(e0.x * e2.y - e0.y * e2.x);
    vec2 d = min(min(vec2(dot(q0, q0), s * (v0.x * e0.y - v0.y * e0.x)),
                     vec2(dot(q1, q1), s * (v1.x * e1.y - v1.y * e1.x))),
                     vec2(dot(q2, q2), s * (v2.x * e2.y - v2.y * e2.x)));
    return -sqrt(d.x) * sign(d.y);
}

vec4 shade() {
    vec2 dx = dFdx(local);
    vec2 dy = dFdy(local);
    float w = max(sqrt(0.5 * (dot(dx, dx) + dot(dy, dy))), 1e-6);

    if (kind == KIND_BOX) {
        float outer = boxCoverage(local, halfSize, radii, dx, dy);
        vec4 inside = fill();
        if (extra.x + extra.y + extra.z + extra.w <= 0.0) {
            return inside * outer;
        }
        // extra holds the border widths: top, right, bottom, left
        vec2 innerHalf = halfSize - 0.5 * vec2(extra.y + extra.w, extra.x + extra.z);
        vec2 innerCenter = 0.5 * vec2(extra.w - extra.y, extra.x - extra.z);
        vec4 innerRadii = max(radii - max(extra.xxzz, extra.wyyw), 0.0);
        float inner = min(outer, boxCoverage(local - innerCenter, innerHalf, innerRadii, dx, dy));
        vec4 edge = premultiply(colorC);
        edge += inside * (1.0 - edge.a);
        return inside * inner + edge * (outer - inner);
    }
    #ifdef HAS_ATLAS
    if (kind == KIND_GLYPH) {
        return glyph(dx, dy);
    }
    #endif
    if (kind == KIND_SHADOW) {
        // extra: half size of the shadow and how much its corners grow.
        // uvRect: center and half size of the box that casts it.
        vec4 round = min(radii + step(vec4(0.001), radii) * extra.z, vec4(min(extra.x, extra.y)));
        float s = blurredBox(local, extra.xy, max(round, 0.0), max(softness, 0.5 * w));
        return premultiply(vec4(colorA.rgb, colorA.a * s)) * (1.0 - boxCoverage(local - uvRect.xy, uvRect.zw, radii, dx, dy));
    }
    if (kind == KIND_INNER_SHADOW) {
        float s = blurredBox(local - uvRect.xy, uvRect.zw, max(radii - extra.z, 0.0), max(softness, 0.5 * w));
        return premultiply(vec4(colorA.rgb, colorA.a * (1.0 - s))) * boxCoverage(local, halfSize, radii, dx, dy);
    }
    #ifdef HAS_IMAGE
    if (kind == KIND_IMAGE || kind == KIND_PLAIN_IMAGE) {
        vec2 uv = mix(uvRect.xy, uvRect.zw, clamp(local / (2.0 * halfSize) + 0.5, 0.0, 1.0));
        vec4 texel = texture(m_Image, uv);
        texel.rgb *= toOutput(colorA.rgb);
        texel.a *= colorA.a;
        float c = kind == KIND_IMAGE ? boxCoverage(local, halfSize, radii, dx, dy) : 1.0;
        return vec4(texel.rgb * texel.a, texel.a) * c;
    }
    #endif
    if (kind == KIND_LINE) {
        return fill() * lineCoverage(dx, dy);
    }
    if (kind == KIND_RING) {
        return fill() * ringCoverage(w);
    }
    if (kind == KIND_TRIANGLE) {
        float d = triangleDistance(local, radii.xy, radii.zw, extra.xy) - softness;
        return fill() * saturate1(0.5 - d / w);
    }
    return fill();
}

void main() {
    vec4 color = shade();
    if (clipHalf.x < 1e8) {
        color *= boxCoverage(clipPos, clipHalf, clipRadii, dFdx(clipPos), dFdy(clipPos));
    }
    if (color.a <= 0.0) {
        discard;
    }
    gl_FragColor = color;
}
