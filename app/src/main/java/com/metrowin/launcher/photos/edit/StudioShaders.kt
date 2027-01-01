package com.metrowin.launcher.photos.edit

/** The shaders of the colour tools of step B; each one is the same maths as its reference in StudioColor.kt. */

internal val WHITE = HEAD + """
uniform sampler2D src;
uniform vec3 gains;
void main() { o = vec4(clamp(texture(src, uv).rgb * gains, 0.0, 1.0), 1.0); }
"""

/** The tables of the curves are a picture of 256 by 1: red, green and blue in its channels; a colour is looked up in the middle of its place. */
internal val CURVES = HEAD + """
uniform sampler2D src;
uniform sampler2D lut;
float look(float c, int k) { return texture(lut, vec2((clamp(c, 0.0, 1.0) * 255.0 + 0.5) / 256.0, 0.5))[k]; }
void main() { vec3 c = texture(src, uv).rgb; o = vec4(look(c.r, 0), look(c.g, 1), look(c.b, 2), 1.0); }
"""

internal val HSL = HEAD + """
uniform sampler2D src;
uniform float adj[24];
const float C[8] = float[8](0.0, 30.0, 60.0, 120.0, 180.0, 240.0, 270.0, 320.0);
vec3 at(float deg) {
  for (int i = 0; i < 8; i++) {
    float lo = C[i];
    float hi = i == 7 ? 360.0 : C[i + 1];
    if (deg >= lo && deg < hi) {
      int j = (i + 1) % 8;
      float t = (deg - lo) / (hi - lo);
      return vec3(mix(adj[i * 3], adj[j * 3], t), mix(adj[i * 3 + 1], adj[j * 3 + 1], t), mix(adj[i * 3 + 2], adj[j * 3 + 2], t));
    }
  }
  return vec3(adj[0], adj[1], adj[2]);
}
vec3 toHsv(vec3 c) {
  float mx = max(c.r, max(c.g, c.b));
  float d = mx - min(c.r, min(c.g, c.b));
  float h = 0.0;
  if (d > 1e-6) {
    if (mx == c.r) h = mod((c.g - c.b) / d, 6.0);
    else if (mx == c.g) h = (c.b - c.r) / d + 2.0;
    else h = (c.r - c.g) / d + 4.0;
    h /= 6.0;
  }
  return vec3(h, mx > 1e-6 ? d / mx : 0.0, mx);
}
vec3 fromHsv(float h, float s, float v) {
  vec3 p = abs(fract(vec3(h) + vec3(1.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0);
  return v * mix(vec3(1.0), clamp(p - 1.0, 0.0, 1.0), s);
}
void main() {
  vec3 c = texture(src, uv).rgb;
  vec3 hsv = toHsv(c);
  float w = min(1.0, hsv.y * 3.0);
  vec3 a = at(hsv.x * 360.0);
  vec3 r = fromHsv(fract(hsv.x + a.x * w * 30.0 / 360.0), clamp(hsv.y * (1.0 + a.y * w), 0.0, 1.0), hsv.z);
  float k = a.z * w * 0.5;
  r = k > 0.0 ? r + (1.0 - r) * k : r * (1.0 + k);
  o = vec4(clamp(r, 0.0, 1.0), 1.0);
}
"""

internal val DETAILS = HEAD + """
uniform sampler2D src;
uniform sampler2D mid;
uniform sampler2D fine;
uniform float structure, sharpen;
void main() {
  vec3 c = texture(src, uv).rgb;
  c += 1.5 * structure * (c - texture(mid, uv).rgb) + 1.5 * sharpen * (c - texture(fine, uv).rgb);
  o = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""

internal val TONALITY = HEAD + """
uniform sampler2D src;
uniform sampler2D blurred;
uniform float low, mid, high;
void main() {
  vec3 c = texture(src, uv).rgb;
  vec3 b = texture(blurred, uv).rgb;
  float l = dot(b, vec3(0.2126, 0.7152, 0.0722));
  float lo = 1.0 - smoothstep(0.2, 0.5, l);
  float hi = smoothstep(0.5, 0.8, l);
  float md = max(0.0, 1.0 - lo - hi);
  c += 1.5 * (low * lo + mid * md + high * hi) * (c - b);
  o = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""

internal val VIGNETTE = HEAD + """
uniform sampler2D src;
uniform float amount, size, feather;
void main() {
  vec3 c = texture(src, uv).rgb;
  float r = length((guv - 0.5) * 2.0) / 1.41421356;
  float a = size * 0.8;
  float m = smoothstep(a, a + 0.05 + feather * 0.7, r);
  c = amount < 0.0 ? c * (1.0 + amount * m) : c + (1.0 - c) * amount * m * 0.8;
  o = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""

internal val MONO = HEAD + """
uniform sampler2D src;
uniform vec3 weights;
uniform float amount;
void main() {
  vec3 c = texture(src, uv).rgb;
  c = mix(c, vec3(dot(c, weights)), amount);
  o = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""

/** The grain is a number for each cell of a grid laid over the picture, made of whole numbers only (a hash), so every chip draws the same grain. */
internal val GRAIN = HEAD + """
uniform sampler2D src;
uniform vec2 cells;
uniform float amount;
uint pcg(uint v) {
  uint s = v * 747796405u + 2891336453u;
  uint w = ((s >> ((s >> 28u) + 4u)) ^ s) * 277803737u;
  return (w >> 22u) ^ w;
}
void main() {
  vec3 c = texture(src, uv).rgb;
  ivec2 cell = ivec2(floor(guv * cells));
  uint h = pcg(uint(cell.x) + pcg(uint(cell.y)));
  float n = float(h & 0xFFFFu) / 32767.5 - 1.0;
  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c += amount * 0.3 * n * (0.4 + 0.6 * (1.0 - abs(2.0 * l - 1.0)));
  o = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""

internal val LENS = HEAD + """
uniform sampler2D src;
uniform sampler2D blurred;
uniform vec2 aspect;
uniform vec2 middle;
uniform float linear, size, feather, angle;
void main() {
  vec2 p = (guv - middle) * aspect;
  float a = angle * 1.57079633;
  float d = linear > 0.5 ? abs(p.x * sin(a) + p.y * cos(a)) : length(p);
  float r0 = 0.05 + size * 0.6;
  float m = smoothstep(r0, r0 + 0.02 + feather * 0.5, d);
  o = vec4(mix(texture(src, uv).rgb, texture(blurred, uv).rgb, m), 1.0);
}
"""

internal val SELECTIVE = HEAD + """
uniform sampler2D src;
uniform sampler2D mid;
uniform vec2 aspect;
uniform float count;
uniform vec4 pa[8];
uniform vec4 pb[8];
void main() {
  vec3 c = texture(src, uv).rgb;
  vec3 m = texture(mid, uv).rgb;
  for (int i = 0; i < 8; i++) {
    if (float(i) >= count) break;
    float k = 1.0 - smoothstep(0.0, pa[i].z, length((guv - pa[i].xy) * aspect));
    if (k <= 0.0) continue;
    vec4 q = pb[i];
    vec3 t = c + 1.5 * q.w * (c - m) + 0.25 * q.x;
    t = (t - 0.5) * (1.0 + q.y) + 0.5;
    float g = dot(t, vec3(0.2126, 0.7152, 0.0722));
    t = clamp(vec3(g) + (t - vec3(g)) * (1.0 + q.z), 0.0, 1.0);
    c += (t - c) * k;
  }
  o = vec4(c, 1.0);
}
"""

/** The painted area is the alpha of a picture of 1024 on its longest side; the change is the same as [BrushMath.apply]. */
internal val BRUSH = HEAD + """
uniform sampler2D src;
uniform sampler2D mask;
uniform float exposure, warmth, saturation, contrast;
void main() {
  vec3 c = texture(src, uv).rgb;
  float m = texture(mask, guv).a;
  vec3 t = c + exposure * 0.35;
  t.r += warmth * 0.1; t.b -= warmth * 0.1;
  t = (t - 0.5) * (1.0 + contrast) + 0.5;
  float g = dot(t, vec3(0.2126, 0.7152, 0.0722));
  t = clamp(vec3(g) + (t - vec3(g)) * (1.0 + saturation), 0.0, 1.0);
  o = vec4(c + (t - c) * m, 1.0);
}
"""

/** The same maths as [PerspectiveMath]. */
internal val PERSPECTIVE = HEAD + """
uniform sampler2D src;
uniform vec3 pg;
void main() {
  vec2 p = uv - 0.5;
  float w = pg.z + pg.x * p.x + pg.y * p.y;
  o = vec4(texture(src, 0.5 + p / w).rgb, 1.0);
}
"""

/** The same maths as [FrameMath]. */
internal val FRAME = HEAD + """
uniform sampler2D src;
uniform vec2 aspect;
uniform float width, corner, mirror, aa;
uniform vec3 colour;
vec2 reflectUv(vec2 t) { vec2 r = t - 2.0 * floor(t / 2.0); return mix(r, 2.0 - r, step(1.0, r)); }
void main() {
  float s = 1.0 - 2.0 * width;
  vec2 su = (uv - 0.5) / s + 0.5;
  if (mirror > 0.5) { o = vec4(texture(src, reflectUv(su)).rgb, 1.0); return; }
  vec3 c = texture(src, clamp(su, 0.0, 1.0)).rgb;
  vec2 hh = 0.5 * s * aspect;
  float r = corner * min(hh.x, hh.y);
  vec2 q = abs((uv - 0.5) * aspect) - hh + r;
  float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
  float k = 1.0 - smoothstep(-0.5 * aa, 0.5 * aa, d);
  o = vec4(mix(colour, c, k), 1.0);
}
"""

/** The same maths as [TextMath]; the letters are the alpha of a small picture that sits at [centre], [ext] big (in fractions of the picture), and the shadow is the same shifted by [soff]. */
internal val TEXT = HEAD + """
uniform sampler2D src;
uniform sampler2D ov;
uniform vec2 centre, ext, soff;
uniform vec3 colour;
uniform float shadow;
float cover(vec2 l) { return (l.x < 0.0 || l.x > 1.0 || l.y < 0.0 || l.y > 1.0) ? 0.0 : texture(ov, l).a; }
void main() {
  vec3 c = texture(src, uv).rgb;
  vec2 l = (guv - centre) / ext + 0.5;
  float ta = cover(l);
  float sa = shadow * 0.6 * cover(l - soff);
  c = c * (1.0 - sa);
  o = vec4(c + (colour - c) * ta, 1.0);
}
"""

/** The same maths as [DoubleMath]; [fit] is how much of the second picture shows (it is cut about its middle). */
internal val DOUBLE = HEAD + """
uniform sampler2D src;
uniform sampler2D other;
uniform vec2 fit;
uniform float mode, amount;
void main() {
  vec3 c = texture(src, uv).rgb;
  vec3 d = texture(other, (guv - 0.5) * fit + 0.5).rgb;
  vec3 r = d;
  if (mode > 2.5) r = max(c, d); else if (mode > 1.5) r = c * d; else if (mode > 0.5) r = 1.0 - (1.0 - c) * (1.0 - d);
  o = vec4(c + (r - c) * amount, 1.0);
}
"""

/** The same maths as [PortraitMath]. */
internal val PORTRAIT = HEAD + """
uniform sampler2D src;
uniform sampler2D blurred;
uniform float amount;
void main() {
  vec3 c = texture(src, uv).rgb;
  vec3 b = texture(blurred, uv).rgb;
  float skin = smoothstep(0.30, 0.45, c.r) * smoothstep(0.0, 0.03, c.r - c.g) * smoothstep(0.0, 0.03, c.g - c.b) * (1.0 - smoothstep(0.20, 0.35, c.r - c.g));
  float edge = 1.0 - smoothstep(0.04, 0.14, abs(dot(c, vec3(0.2126, 0.7152, 0.0722)) - dot(b, vec3(0.2126, 0.7152, 0.0722))));
  o = vec4(c + (b - c) * amount * skin * edge, 1.0);
}
"""

/** The same maths as [GradientMath] and [BrushMath]. */
internal val GRADIENT = HEAD + """
uniform sampler2D src;
uniform vec2 aspect, middle;
uniform float circle, flip, angle, size, feather, exposure, warmth, saturation, contrast;
void main() {
  vec3 c = texture(src, uv).rgb;
  vec2 p = (guv - middle) * aspect;
  float width = 0.02 + feather * 0.5;
  float m;
  if (circle > 0.5) { float r0 = 0.05 + size * 0.6; m = 1.0 - smoothstep(r0, r0 + width, length(p)); }
  else { float a = angle * 1.57079633; m = 1.0 - smoothstep(-width, width, p.x * sin(a) + p.y * cos(a)); }
  if (flip > 0.5) m = 1.0 - m;
  vec3 t = c + exposure * 0.35;
  t.r += warmth * 0.1; t.b -= warmth * 0.1;
  t = (t - 0.5) * (1.0 + contrast) + 0.5;
  float g = dot(t, vec3(0.2126, 0.7152, 0.0722));
  t = clamp(vec3(g) + (t - vec3(g)) * (1.0 + saturation), 0.0, 1.0);
  o = vec4(c + (t - c) * m, 1.0);
}
"""

/** The same maths as [DenoiseMath]. */
internal val DENOISE = HEAD + """
uniform sampler2D src;
uniform sampler2D small;
uniform sampler2D wide;
uniform float luma, colour;
float L(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
void main() {
  vec3 c = texture(src, uv).rgb;
  vec3 s = texture(small, uv).rgb;
  vec3 w = texture(wide, uv).rgb;
  float k = luma * (1.0 - smoothstep(0.02, 0.10, abs(L(c) - L(s))));
  vec3 y = c + (s - c) * k;
  float lw = L(w);
  float dc = length((c - L(c)) - (w - lw));
  float kc = colour * (1.0 - smoothstep(0.05, 0.20, dc));
  o = vec4(clamp(y + ((L(y) + w - lw) - y) * kc, 0.0, 1.0), 1.0);
}
"""

/** The same maths as [LensFixMath]. */
internal val LENSFIX = HEAD + """
uniform sampler2D src;
uniform vec2 dims;
uniform float distortion, fringe, zoom;
void main() {
  vec2 d = uv - 0.5;
  vec2 px = d * dims / (0.5 * length(dims));
  float base = (1.0 + distortion * 0.25 * dot(px, px)) / zoom;
  float fr = fringe * 0.01;
  o = vec4(texture(src, 0.5 + d * base * (1.0 + fr)).r, texture(src, 0.5 + d * base).g, texture(src, 0.5 + d * base * (1.0 - fr)).b, 1.0);
}
"""

/** The same maths as [HdrMath]. */
internal val HDR = HEAD + """
uniform sampler2D src;
uniform sampler2D base;
uniform sampler2D fine;
uniform float amount;
void main() {
  vec3 c = texture(src, uv).rgb;
  float s = 1.0 + amount * 0.6 * (0.5 - dot(texture(base, uv).rgb, vec3(0.2126, 0.7152, 0.0722)));
  vec3 t = c * s + amount * 0.8 * (c - texture(fine, uv).rgb);
  float g = dot(t, vec3(0.2126, 0.7152, 0.0722));
  o = vec4(clamp(vec3(g) + (t - vec3(g)) * (1.0 + 0.25 * amount), 0.0, 1.0), 1.0);
}
"""
