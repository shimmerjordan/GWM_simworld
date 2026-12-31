/* 很小的 WebGL1 引擎：只画一辆车、地面、灯光和周围的车。车机的 WebView 是 66 版，这里不用更新的写法。 */
'use strict';
const M4 = {
  id: () => new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]),
  mul(a, b, o) {
    o = o || new Float32Array(16);
    for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) o[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3];
    return o;
  },
  persp(fov, asp, n, f) { const t = 1 / Math.tan(fov / 2), m = new Float32Array(16); m[0] = t / asp; m[5] = t; m[10] = (f + n) / (n - f); m[11] = -1; m[14] = 2 * f * n / (n - f); return m; },
  look(e, c, u) {
    let z = V3.unit(V3.sub(e, c)), x = V3.unit(V3.cross(u || [0, 1, 0], z)), y = V3.cross(z, x);
    return new Float32Array([x[0], y[0], z[0], 0, x[1], y[1], z[1], 0, x[2], y[2], z[2], 0, -V3.dot(x, e), -V3.dot(y, e), -V3.dot(z, e), 1]);
  },
  move: (x, y, z) => new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, z, 1]),
  scale: (x, y, z) => new Float32Array([x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0, 0, 0, 0, 1]),
  rx(a) { const c = Math.cos(a), s = Math.sin(a); return new Float32Array([1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1]); },
  ry(a) { const c = Math.cos(a), s = Math.sin(a); return new Float32Array([c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1]); },
  rz(a) { const c = Math.cos(a), s = Math.sin(a); return new Float32Array([c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]); },
  all() { let m = arguments[0]; for (let i = 1; i < arguments.length; i++) m = M4.mul(m, arguments[i]); return m; },
  at(m, p) { return [m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12], m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13], m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14], m[3] * p[0] + m[7] * p[1] + m[11] * p[2] + m[15]]; }
};
const V3 = {
  sub: (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]], add: (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]], mul: (a, k) => [a[0] * k, a[1] * k, a[2] * k],
  dot: (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2], cross: (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]],
  unit(a) { const l = Math.hypot(a[0], a[1], a[2]) || 1; return [a[0] / l, a[1] / l, a[2] / l]; }, mix: (a, b, t) => a.map((v, i) => v + (b[i] - v) * t)
};
/* '#rrggbb' → 线性颜色 */
const LIN = {};
function lin(c) {
  if (typeof c !== 'string') return c;
  if (LIN[c]) return LIN[c];
  const n = parseInt(c.slice(1), 16), f = v => Math.pow(v / 255, 2.2);
  return LIN[c] = [f(n >> 16 & 255), f(n >> 8 & 255), f(n & 255)];
}

const GLSL = {
  head: 'precision highp float;\n',
  carV: `attribute vec3 aP; attribute float aA; attribute vec3 aN;
uniform mat4 uVP, uM; uniform vec2 uGrow; uniform vec3 uEye;
varying vec3 vN, vW, vL; varying float vA;
#ifdef SKIN
attribute vec2 aT; varying vec2 vT;
#endif
#ifdef WRAP
uniform vec3 uPv; varying vec3 vC, vO;
#endif
void main(){
#ifdef SKIN
  vT = aT;
#endif
#ifdef WRAP
  vC = aP * 3.2767 + uPv; vO = aN;
#endif
  vec3 n = normalize(mat3(uM[0].xyz, uM[1].xyz, uM[2].xyz) * aN);
  vec4 w = uM * vec4(aP * 3.2767, 1.);
  vN = n; vW = w.xyz; vL = aP * 3.2767; vA = aA; gl_Position = uVP * w; gl_Position.xy += uGrow * gl_Position.w; }`,
  /* 摄影棚：天空、地平线、地面三种颜色，加头顶两条灯带和正面一块柔光 */
  env: `uniform vec3 uSky, uHor, uGnd, uKeyC, uKey; uniform vec4 uBox;
float strip(vec2 p, vec2 c, vec2 h, float s){ vec2 d = abs(p - c) - h; return smoothstep(s, -s, max(d.x, d.y)); }
vec3 env(vec3 d, float r){
  vec3 c = mix(uHor, uSky, smoothstep(0., .85, d.y));
  c = mix(c, uGnd, smoothstep(.02 + r * .3, -.10 - r * .5, d.y));
  if (d.y > .03) { vec2 p = d.xz / d.y; float s = .05 + r * 1.4;
    float l = strip(p, vec2(-1.25, 0.), vec2(.20, 3.6), s) + strip(p, vec2(1.25, 0.), vec2(.20, 3.6), s) + .55 * strip(p, vec2(0., -2.1), vec2(.8, .22), s) + .55 * strip(p, vec2(0., 2.1), vec2(.8, .22), s);
    c += uKeyC * l * uBox.x / (1. + r * 3.); }
  return c; }`,
  carF: `uniform vec3 uEye, uBase, uEmit; uniform vec4 uMat; uniform float uAlpha, uX, uTime; uniform vec3 uXc; uniform vec4 uStripe; uniform vec3 uStripeC;
varying vec3 vN, vW, vL; varying float vA;
#ifdef SKIN
varying vec2 vT; uniform sampler2D uTex; uniform vec3 uPaint; uniform float uLit;
#endif
#ifdef WRAP
/* 车衣的展开图。按车漆朝哪边，取左、右、上、前、后五块里的一块，位置和 wrap.js 里一样。uWa：半宽、1/宽、1/高、顶；uWb：最前、1/长；uWon：这一块是不是车漆 */
varying vec3 vC, vO; uniform sampler2D uWrap; uniform vec4 uWa, uWb; uniform float uWon;
vec3 wrapAt(vec3 p){
  if (uWon < .5) return p;
  vec3 q = vec3((vC.x + uWa.x) * uWa.y, clamp((uWa.w - vC.y) * uWa.z, 0., 1.), clamp((vC.z - uWb.x) * uWb.y, 0., 1.)), o = normalize(vO), a = abs(o);
  /* 翼子板的肩部朝上也算侧面，不然机盖那一面的图会漏到两边 */
  float k = .26 * smoothstep(.72, .90, abs(vC.x) / uWa.x), t = smoothstep(.50 + k, .64 + k, o.y), z = (1. - t) * smoothstep(-.07, .07, a.z - a.x * 1.2);
  vec4 s = texture2D(uWrap, o.x < 0. ? vec2(q.z, q.y * .28) : vec2(1. - q.z, .28 + q.y * .28)), u = texture2D(uWrap, vec2(q.z, .56 + q.x * .28)), e = texture2D(uWrap, o.z < 0. ? vec2((1. - q.x) * .5, .84 + q.y * .16) : vec2(.5 + q.x * .5, .84 + q.y * .16));
  vec4 c = mix(mix(s, e, z), u, t); return mix(p, pow(c.rgb / max(c.a, .004), vec3(2.2)), c.a); }
#else
#define wrapAt(p) (p)
#endif
vec3 tone(vec3 c){ c *= .92; return pow(clamp(c * (2.51 * c + .03) / (c * (2.43 * c + .59) + .14), 0., 1.), vec3(1. / 2.2)); }
void main(){
  vec3 v = normalize(uEye - vW), n = normalize(vN); if (dot(n, v) < 0. && uMat.w > .5) n = -n;
  float nv = clamp(dot(n, v), 0., 1.), ao = vA * vA * (1.6 - .6 * vA);
  vec3 bas = wrapAt(uBase), emi = uEmit; float metal = uMat.x, coat = uMat.y, rough = uMat.z;
#ifdef SKIN
  /* 贴图里纯绿的地方是车漆，绿的深浅是细节，换成选的颜色 */
  vec3 tx = texture2D(uTex, vT).rgb; float pm = smoothstep(.10, .32, tx.g - max(tx.r, tx.b)); vec3 raw = pow(mix(tx, vec3(min(tx.r, tx.b)), step(.03, tx.g - max(tx.r, tx.b)) * (1. - pm)), vec3(2.2));
  bas = mix(raw, wrapAt(uPaint) * mix(.45, 1., tx.g), pm); coat = mix(.32, 1., pm); rough = mix(.48, .22, pm); emi *= mix(1., clamp(max(tx.r, max(tx.g, tx.b)) * 1.9 - .25, .04, 1.), uLit);
#endif
#ifdef INNER
  if (!gl_FrontFacing) { bas = vec3(.012, .013, .015); coat = 0.; rough = 1.; metal = 0.; n = -n; nv = clamp(dot(n, v), 0., 1.); emi = vec3(0.); }
#endif
#ifdef HOLO
  float f = pow(1. - nv, 1.6), e = 0.;
#if defined(EDGE) && defined(DERIV)
  vec3 dn = fwidth(n); e = smoothstep(.10, .55, dn.x + dn.y + dn.z);
#endif
  float scan = .90 + .10 * sin(vW.y * 120. - uTime * 3.), nk = clamp(dot(n, uKey), 0., 1.), lm = mix(.38, 1., smoothstep(.0, .45, dot(bas, vec3(.33))));
  float sh = (.07 + .34 * nk + .12 * clamp(n.y, 0., 1.)) * lm * mix(.45, 1., ao) + .85 * f * f + e * .22;
  float a = clamp(uX * (.72 + .28 * f) + e * .3 + dot(emi, vec3(.5)), 0., 1.) * uAlpha;
  gl_FragColor = vec4((mix(uXc, vec3(1.), .35 * f * f) * sh * scan * 1.25 + emi) * a, a);
#else
  float nl = dot(n, uKey);
#ifdef TOON
  float t = nl * .5 + .5; t *= mix(.55, 1., ao);
  float s = .60 + .22 * smoothstep(.40, .43, t) + .18 * smoothstep(.66, .69, t);
  vec3 c = bas * s * (uHor * .35 + .75);
  vec3 h = normalize(uKey + v); c += coat * smoothstep(.955, .965, dot(n, h)) * .55;
  c += uHor * .22 * smoothstep(.62, .70, 1. - nv);
  c += emi; float a = uAlpha;
  gl_FragColor = vec4(pow(clamp(c, 0., 1.), vec3(1. / 2.2)) * a, a);
#else
  vec3 base = bas; if (uStripe.w > 0.) { float q = abs(vL.x - uStripe.x); base = mix(base, uStripeC, smoothstep(uStripe.y + .004, uStripe.y - .004, abs(q - uStripe.z)) * uStripe.w); }
  vec3 amb = mix(uGnd, mix(uHor, uSky, .55), n.y * .5 + .5);
  vec3 dif = base * (1. - metal) * (amb * ao + uKeyC * max(nl, 0.) * .85 * mix(.35, 1., ao));
  vec3 r = reflect(-v, n); float fr = pow(1. - nv, 5.);
  vec3 spec = env(r, rough) * mix(vec3(.04), base, metal) * (1. + metal * .6);
  vec3 cl = env(r, .016) * coat * (.055 + .945 * fr);
  vec3 h = normalize(uKey + v); float sp = pow(max(dot(n, h), 0.), mix(480., 16., sqrt(rough)));
  vec3 c = dif + (spec + cl) * mix(.25, 1., ao) + uKeyC * sp * (coat * .9 + metal * .5) * ao + emi;
  float a = uAlpha;
#ifdef GLASS
  float g = .05 + .95 * fr; c = env(r, .02) * g * 1.15 + uBase * (.35 + .65 * nv) + uKeyC * sp; a = clamp(uAlpha + g, 0., 1.);
#endif
  if (uX > 0.) { float f = pow(1. - nv, 2.2); a = mix(a, .05 + .75 * f, uX); c = mix(c, uXc * (.25 + f), uX); }
  gl_FragColor = vec4(tone(c) * a, a);
#endif
#endif
}`,
  gndV: `attribute vec2 aQ; uniform mat4 uVP; uniform vec4 uRect; varying vec2 vP; void main(){ vP = uRect.xy + aQ * uRect.zw; gl_Position = uVP * vec4(vP.x, 0., vP.y, 1.); }`,
  /* 地面：影子、车道线（带弯度，随车速滚动）、灯光投影，外加每个主题自己的花纹 */
  gndF: `varying vec2 vP; uniform vec4 uG, uFade; uniform vec3 uC0, uC1, uC2; uniform float uCurve, uRun, uTime, uShadow; uniform vec4 uLane; uniform vec4 uLamp, uTurn; uniform vec3 uBeam; uniform vec4 uCars[6]; uniform float uYaw;
float box(vec2 p, vec2 b, float r){ vec2 q = abs(p) - b + r; return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - r; }
#ifdef DERIV
#define FW(x, k) fwidth(x)
#else
/* 显卡没有求导扩展：按离相机的远近估一个像素在地上有多大 */
#define FW(x, k) (.0014 * length(vP - vec2(0., 13.)) * k)
#endif
float line(float x, float w){ float a = max(FW(x, 1.5), 1e-4); return smoothstep(w + a, w, abs(x)) * min(1., w * 3. / a + .15); }
float hash(vec2 p){ return fract(sin(dot(p, vec2(41.3, 289.1))) * 43758.5); }
float noise(vec2 p){ vec2 i = floor(p), f = fract(p); f = f * f * (3. - 2. * f); return mix(mix(hash(i), hash(i + vec2(1., 0.)), f.x), mix(hash(i + vec2(0., 1.)), hash(i + vec2(1., 1.)), f.x), f.y); }
void main(){
  float z = -vP.y, x = vP.x - uCurve * z * z * step(0., z); float s = z + uRun; vec3 c = uC0; float a = uFade.w, lum = 0.;
  float d = length(vP * vec2(1., uFade.z)); float fade = smoothstep(uFade.y, uFade.x, d);
  if (uG.x > .5 && uG.x < 1.5) {                                    /* 公路 */
    float w = uLane.z * .5; float road = smoothstep(uLane.w + .3, uLane.w, abs(x)); a = mix(a * .35, a, road);
    float e = line(x - w, .06) + line(x + w, .06); float dash = smoothstep(.0, .04, fract(s / 9.) - .02) * smoothstep(.46, .42, fract(s / 9.));
    float o = (line(x - w * 3., .06) + line(x + w * 3., .06)) * uG.y; float l = max(line(x + w, .06) * mix(dash, 1., step(1.5, uLane.x)) * min(uLane.x, 1.), line(x - w, .06) * mix(dash, 1., step(1.5, uLane.y)) * min(uLane.y, 1.));
    l = max(l, o * mix(.6, .6, dash)); c = mix(c, uC1, l); lum = l * .9; }
  else if (uG.x > 1.5 && uG.x < 2.5) {                              /* 网格 */
    vec2 g = vec2(x, s) / uG.z; vec2 q = abs(fract(g - .5) - .5) * uG.z; vec2 w = FW(vec2(x, s), vec2(1.5, 6.)); vec2 l = smoothstep(w * 1.4 + .012, vec2(.004), q); float m = max(l.x, l.y) * clamp(.25 / max(w.x, w.y) * uG.z * .5, 0., 1.);
    c = mix(c, uC1, m); lum = m * uG.w; }
  else if (uG.x > 2.5 && uG.x < 3.5) {                              /* 等高线地形 */
    float h = noise(vec2(x, s) * .23) * .65 + noise(vec2(x, s) * .61 + 7.) * .35; float t = h * 9.; float w = FW(t, 7.) + 1e-3; float m = smoothstep(w * 1.6, w * .4, abs(fract(t) - .5)); 
    c = mix(mix(uC0, uC2, h), uC1, m * .55); lum = m * uG.w; }
  else if (uG.x > 3.5 && uG.x < 4.5) {                              /* 圆点 */
    vec2 g = vec2(x, s) / uG.z; g.x += .5 * mod(floor(g.y), 2.); float r = length(fract(g) - .5); float m = smoothstep(.20, .17, r); c = mix(c, uC1, m); lum = m * uG.w; }
  else if (uG.x > 4.5 && uG.x < 5.5) {                              /* 沙地 */
    float h = noise(vec2(x, s) * vec2(1.6, .5)) * .5 + noise(vec2(x * 7. + 3. * noise(vec2(x, s) * .7), s * 1.3)) * .5; c = mix(uC0, uC2, h * .8); float track = smoothstep(.13, .10, abs(abs(x) - .815)) * step(z, -.9); c = mix(c, uC1, track * (.45 + .35 * step(.5, fract(s * 7.)))); }
  vec2 q = vP; float cy = cos(uYaw), sy = sin(uYaw);
  float b = box(q, vec2(.90, 2.36), .35), sh = smoothstep(.62, -.30, b) * .80 + smoothstep(.10, -.10, b) * .12;
  for (int i = 0; i < 6; i++) if (uCars[i].w > 0.) sh = max(sh, smoothstep(.5, -.3, box(vP - uCars[i].xy, vec2(.88, 2.2), .4)) * .8 * uCars[i].w);
  sh *= uShadow; c *= 1. - sh; a = max(a, sh * .85 * step(.001, uShadow)); lum *= 1. - sh;
  vec3 g = vec3(0.);                                               /* 灯照在地上 */
  if (z > 1.8) { float f = z - 2.2; float r = f / (6. + 10. * uLamp.y); float w = .75 + f * .32; vec2 k = vec2(abs(vP.x) - .55, f); 
    float m = exp(-pow(k.x / w, 2.)) * smoothstep(-.3, 1.2, f) * exp(-r * r); g += uBeam * m * (uLamp.x * .55 + uLamp.y * .75); }
  float br = exp(-pow(length((vP - vec2(0., 2.7)) * vec2(.8, 1.2)), 2.) * .9); g += vec3(1., .03, .01) * br * (uLamp.z * .55 + uLamp.w * .10);
  g += vec3(1., .33, .02) * .5 * (uTurn.x * (exp(-dot(vP - vec2(-1.1, -2.2), vP - vec2(-1.1, -2.2)) * 1.6) + exp(-dot(vP - vec2(-1.1, 2.4), vP - vec2(-1.1, 2.4)) * 1.6)) + uTurn.y * (exp(-dot(vP - vec2(1.1, -2.2), vP - vec2(1.1, -2.2)) * 1.6) + exp(-dot(vP - vec2(1.1, 2.4), vP - vec2(1.1, 2.4)) * 1.6)));
  g *= mix(1., .15, smoothstep(.25, -.25, b)); float ga = clamp(max(g.r, max(g.g, g.b)), 0., 1.);
  a = clamp(a + lum * .6 * uFade.w, 0., 1.) * fade; c = pow(clamp(c + c * g * 1.5, 0., 1.), vec3(1. / 2.2)) * a + pow(g, vec3(1. / 1.6)) * .55 * fade; a = max(a, ga * .5 * fade);
  gl_FragColor = vec4(c, a); }`,
  /* 路边的景物：立着的图片，永远朝着相机 */
  propV: `attribute vec2 aQ; uniform mat4 uVP; uniform vec4 uAt, uUv; uniform vec4 uRt; varying vec2 vT; void main(){ vec2 q = vec2(aQ.x * .5, aQ.y * .5 + .5); vT = uUv.xy + vec2(q.x + .5, q.y) * uUv.zw; gl_Position = uVP * vec4(uAt.xyz + uRt.xyz * q.x * uAt.w + vec3(0., 1., 0.) * q.y * uRt.w, 1.); }`,
  propF: `varying vec2 vT; uniform sampler2D uTex; uniform vec4 uFog; uniform float uTexA; void main(){ vec4 c = texture2D(uTex, vT); gl_FragColor = vec4(mix(c.rgb, uFog.rgb * c.a, uFog.a), c.a) * uTexA; }`,
  glowV: `attribute vec2 aQ; uniform mat4 uVP; uniform vec3 uAt, uRt, uUp; uniform vec2 uSz; varying vec2 vQ; void main(){ vQ = aQ; vec4 p = uVP * vec4(uAt + uRt * aQ.x * uSz.x + uUp * aQ.y * uSz.y, 1.); p.z -= .012 * p.w; gl_Position = p; }`,
  glowF: `varying vec2 vQ; uniform vec3 uCol; void main(){ float r = length(vQ); float g = pow(max(1. - r, 0.), 2.6) * .8 + pow(max(1. - r * 2.6, 0.), 2.) * .9; gl_FragColor = vec4(uCol * g, 0.); }`
};

function Gl(canvas, opt) {
  const o = Object.assign({ alpha: true, premultipliedAlpha: true, antialias: true, depth: true, stencil: true, powerPreference: 'high-performance' }, opt || {});
  const gl = canvas.getContext('webgl', o) || canvas.getContext('experimental-webgl', o);
  if (!gl) return null;
  const deriv = !!gl.getExtension('OES_standard_derivatives');
  /* 兼容画法和没有显卡的机器要把像素取出来再放回去，这一来一回要求“颜色不比不透明度大”，光晕这类只加亮的正好相反，颜色会乱。这时把不透明度补够 */
  const who = gl.getExtension('WEBGL_debug_renderer_info'), slow = !!who && /swiftshader|llvmpipe|software/i.test(gl.getParameter(who.UNMASKED_RENDERER_WEBGL) || '');
  const keep = slow || typeof Soft !== 'undefined' && Soft.three, full = 'void main(){ main0(); vec4 q = gl_FragColor; gl_FragColor = vec4(q.rgb, max(q.a, max(q.r, max(q.g, q.b)))); }';
  const progs = {};
  function prog(name, vs, fs, defs) {
    if (progs[name]) return progs[name];
    if (keep) fs = fs.replace('void main()', 'void main0()') + '\n' + full;
    const ext = deriv ? '#extension GL_OES_standard_derivatives : enable\n#define DERIV\n' : '', d = (defs || []).map(x => '#define ' + x + '\n').join('');
    const mk = (t, src) => { const s = gl.createShader(t); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error(name + ' ' + gl.getShaderInfoLog(s)); return s; };
    const p = gl.createProgram(); gl.attachShader(p, mk(gl.VERTEX_SHADER, d + GLSL.head + vs)); gl.attachShader(p, mk(gl.FRAGMENT_SHADER, ext + d + GLSL.head + fs));
    gl.linkProgram(p); if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error(name + ' ' + gl.getProgramInfoLog(p));
    const u = {}, a = {};
    for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i < n; i++) { const q = gl.getActiveUniform(p, i), k = q.name.replace(/\[0\]$/, ''); u[k] = gl.getUniformLocation(p, q.name); }
    for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_ATTRIBUTES); i < n; i++) { const q = gl.getActiveAttrib(p, i); a[q.name] = gl.getAttribLocation(p, q.name); }
    return progs[name] = { p, u, a };
  }
  function buf(target, data) { const b = gl.createBuffer(); gl.bindBuffer(target, b); gl.bufferData(target, data, gl.STATIC_DRAW); return b; }
  const quad = buf(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]));
  return { gl, prog, buf, quad, deriv, canvas, keep };
}
