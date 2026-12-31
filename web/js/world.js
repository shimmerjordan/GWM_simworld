/* 小世界的零件：拼着色器、一节一节往前铺的地、镜头、碎片、给地图窗口挖洞。卡丁和方块两个主题共用，长什么样由主题自己写。
   坐标和三维车一样：单位米，x 向右、y 向上、车头朝 -z，车停在原点，动的是地。 */
'use strict';
const World = {
  prog(gl, vs, fs) {
    const sh = (t, s) => { const o = gl.createShader(t); gl.shaderSource(o, s); gl.compileShader(o); if (!gl.getShaderParameter(o, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error('背景着色器：' + gl.getShaderInfoLog(o)); return o; };
    const p = gl.createProgram(), v = sh(gl.VERTEX_SHADER, 'precision highp float;\n' + vs), f = sh(gl.FRAGMENT_SHADER, 'precision highp float;\n' + fs); gl.attachShader(p, v); gl.attachShader(p, f); gl.linkProgram(p); gl.deleteShader(v); gl.deleteShader(f);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error('背景着色器：' + gl.getProgramInfoLog(p)); const u = {}, a = {};
    for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS) || 0; i < n; i++) { const q = gl.getActiveUniform(p, i), k = q.name.replace(/\[0\]$/, ''); u[k] = gl.getUniformLocation(p, q.name); }
    for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_ATTRIBUTES) || 0; i < n; i++) { const q = gl.getActiveAttrib(p, i); a[q.name] = gl.getAttribLocation(p, q.name); } return {p, u, a};
  },
  /* 画笔：记住开着哪些顶点数据。fmt 是 [名字, 几个数, 类型, 归一, 偏移]，一个点占 st 字节 */
  pen(gl) {
    let on = 0, cur = null;
    return {
      use(P) { if (cur !== P) { gl.useProgram(P.p); cur = P; } return P.u; },
      bind(P, vb, st, fmt) { gl.bindBuffer(gl.ARRAY_BUFFER, vb); let want = 0; for (const f of fmt) { const l = P.a[f[0]]; if (l == null || l < 0) continue; want |= 1 << l; gl.vertexAttribPointer(l, f[1], f[2], f[3], st, f[4]); } for (let l = 0; l < 8; l++) { const b = 1 << l; if ((want & b) !== (on & b)) { if (want & b) gl.enableVertexAttribArray(l); else gl.disableVertexAttribArray(l); } } on = want; }
    };
  },
  buf(gl, data, kind) { const b = gl.createBuffer(), t = kind || gl.ARRAY_BUFFER; gl.bindBuffer(t, b); gl.bufferData(t, data, gl.STATIC_DRAW); return b; },
  /* 四个点一块的序号，所有节共用一份 */
  quads(gl, n) { const q = new Uint16Array(n * 6); for (let i = 0, a = 0; i < n; i++, a += 4) q.set([a, a + 1, a + 2, a, a + 2, a + 3], i * 6); return World.buf(gl, q, gl.ELEMENT_ARRAY_BUFFER); },
  /* 没有俯仰的镜头：竖线永远是竖的。f 是焦距，cx、cy 是正前方落在屏上的哪一点，都按 1920×720 的像素算 */
  lens(eye, yaw, roll, f, cx, cy, n, far) {
    const p = new Float32Array(16), c = Math.cos(yaw), s = Math.sin(yaw); p[0] = f / 960; p[5] = f / 360; p[8] = -(cx - 960) / 960; p[9] = -(360 - cy) / 360; p[10] = (far + n) / (n - far); p[11] = -1; p[14] = 2 * far * n / (n - far);
    /* 先挪到镜头处，再转过去；yaw 为 0 时朝 -z 看，正数是镜头绕到车的右边 */
    const v = new Float32Array([c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0, 0, 0, 0, 1]); return M4.all(p, roll ? M4.rz(roll) : M4.id(), v, M4.move(-eye[0], -eye[1], -eye[2]));
  },
  /* 把三维车小窗里的镜头换成整块屏的：同一个机位，车和路才对得上。box 是小窗的 [x, y, 宽, 高] */
  widen(vp, box, n, far) {
    const o = new Float32Array(16), sx = box[2] / 1920, tx = (box[0] + box[2] / 2) / 960 - 1, sy = box[3] / 720, ty = 1 - (box[1] + box[3] / 2) / 360, a = (far + n) / (far - n), b = -2 * far * n / (far - n);
    for (let c = 0; c < 4; c++) { const w = vp[c * 4 + 3]; o[c * 4] = vp[c * 4] * sx + w * tx; o[c * 4 + 1] = vp[c * 4 + 1] * sy + w * ty; o[c * 4 + 2] = w * a + (c === 3 ? b : 0); o[c * 4 + 3] = w; } return o;
  },
  /* 一节一节的地。o：len 一节多长，back 身后留多远，ahead 往前铺多远，make(第几节, 旧的那一节) 做好一节交回来，key() 现在该是什么样子。
     缺哪节做哪节，先做离车近的；样子变了，从车边开始一节一节换过去。每帧只花 ms 毫秒，不卡画面 */
  roll(o) {
    let list = [], old = []; const me = {list: () => list, full: false};
    me.step = function (pos, ms) {
      const a = Math.floor((pos - o.back) / o.len), b = Math.ceil((pos + o.ahead) / o.len), key = o.key ? o.key() : '', c = Math.floor(pos / o.len), t0 = performance.now(), has = {};
      list = list.filter(q => { if (q.i >= a && q.i < b) { has[q.i] = q; return true; } old.push(q); return false; });
      me.full = true; let miss = null; for (let d = 0; d <= b - a; d++) for (const i of d ? [c + d, c - d] : [c]) if (i >= a && i < b && !has[i]) { if (miss == null) miss = []; miss.push(i); }
      if (miss) { for (const i of miss) { if (performance.now() - t0 > ms) { me.full = false; break; } const q = o.make(i, old.pop() || null); q.i = i; q.key = key; list.push(q); } }
      else for (;;) { let w = null; for (const q of list) if (q.key !== key && (!w || Math.abs(q.i - c) < Math.abs(w.i - c))) w = q; if (!w) break; const q = o.make(w.i, w); q.i = w.i; q.key = key; list[list.indexOf(w)] = q; if (performance.now() - t0 > ms) break; }
      return list;
    };
    me.drop = function (f) { list.concat(old).forEach(f); list = []; old = []; }; return me;
  },
  /* 飞的碎片：最多 n 片，满了换掉最老的。每片：位置、速度、寿命、大小、颜色、下坠、种类 */
  motes(n) {
    const l = []; return {l, add(q) { q.t = 0; if (l.length >= n) l.shift(); l.push(q); }, step(dt, move) { for (let i = l.length - 1; i >= 0; i--) { const q = l[i]; q.t += dt; if (q.t >= q.life) { l.splice(i, 1); continue; } q.v[1] -= (q.g || 0) * dt; q.p[0] += q.v[0] * dt; q.p[1] += q.v[1] * dt; q.p[2] += (q.v[2] + (q.ride ? 0 : move)) * dt; if (q.p[1] < (q.low || .05) && !q.free) { q.p[1] = q.low || .05; q.v[1] *= -.35; q.v[0] *= .6; q.v[2] *= .6; } } }};
  },
  /* 要给底下的原生画面（地图、视频、摄像头）让出哪几块。旧舞台给一个 hole，新舞台给一组 holes；win 是主题自己的地图窗口 */
  holes: S => S.holes || (S.hole ? [{x: S.hole.x, y: S.hole.y, w: S.hole.w, h: S.hole.h, win: 1}] : []),
  /* 把一块擦成透明。r 圆角，h.a 不透明度，h.f 边上淡多宽（短边的百分之几），h.fs 只淡左右 lr 或上下 tb */
  hole(gl, pen, h, r) {
    if (!World.H || World.H.gl !== gl) World.H = {gl, P: World.prog(gl, 'attribute vec2 aQ;varying vec2 vP;void main(){vP=vec2(aQ.x*960.+960.,360.-aQ.y*360.);gl_Position=vec4(aQ,0.,1.);}', 'varying vec2 vP;uniform vec4 uH,uS;void main(){vec2 d=abs(vP-uH.xy)-uH.zw,e=d+uS.w;float k=length(max(e,0.))+min(max(e.x,e.y),0.)-uS.w,m=clamp(.5-k,0.,1.);if(uS.y+uS.z>0.)m=clamp(-d.x/max(uS.y,.5),0.,1.)*clamp(-d.y/max(uS.z,.5),0.,1.);gl_FragColor=vec4(0.,0.,0.,m*uS.x);}'), b: World.buf(gl, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]))};
    const q = World.H, u = pen.use(q.P); pen.bind(q.P, q.b, 8, [['aQ', 2, gl.FLOAT, false, 0]]); gl.uniform4f(u.uH, h.x + h.w / 2, h.y + h.h / 2, h.w / 2, h.h / 2); const f = Math.min(h.w, h.h) * (h.f || 0) / 100; gl.uniform4f(u.uS, h.a == null ? 1 : h.a / 100, h.fs === 'tb' ? 0 : f, h.fs === 'lr' ? 0 : f, f ? 0 : r); gl.disable(gl.DEPTH_TEST); gl.disable(gl.CULL_FACE); gl.enable(gl.BLEND); gl.blendFunc(gl.ZERO, gl.ONE_MINUS_SRC_ALPHA); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); gl.disable(gl.BLEND); gl.enable(gl.DEPTH_TEST);
  },
  /* 整数进、0 到 1 出的随机数，同样的数进去永远一样，所以走过的路倒回来还是那样 */
  rnd(a, b, c) { let h = Math.imul(a | 0, 374761393) ^ Math.imul(b | 0, 668265263) ^ Math.imul(c | 0, 974634533); h = Math.imul(h ^ h >>> 13, 1274126177); return ((h ^ h >>> 16) >>> 0) / 4294967296; },
  noise(x, y, s) { const i = Math.floor(x), j = Math.floor(y), R = World.rnd; let u = x - i, v = y - j; u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v); const a = R(i, j, s), b = R(i, j + 1, s); return (a + (R(i + 1, j, s) - a) * u) * (1 - v) + (b + (R(i + 1, j + 1, s) - b) * u) * v; },
  step: (a, b, x) => { const t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); },
  /* 现在几点，带小数。日出日落按北纬 38 度随季节变。f：白天走了几成（夜里是负数或大于 1）；day 白天有多亮，dusk 早晚的霞光有多浓 */
  hour() {
    const d = new Date(Date.now() + (Live.skew || 0)), h = d.getHours() + d.getMinutes() / 60, n = (d.getMonth() + d.getDate() / 31) / 12, w = Math.cos((n - .47) * 2 * Math.PI), up = 6.15 - 1.25 * w, off = 18.35 + 1.25 * w;
    const f = (h - up) / (off - up), e = Math.min(h - up, off - h); return {h, f, day: World.step(-.7, .8, e), dusk: World.step(-1.1, -.1, e) * (1 - World.step(.3, 1.7, e)), night: f < 0 ? (h + 24 - off) / (24 - off + up) : f > 1 ? (h - off) / (24 - off + up) : 0};
  },
  mix3: (a, b, t) => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t], hex: c => { const n = parseInt(c.slice(1), 16); return [(n >> 16 & 255) / 255, (n >> 8 & 255) / 255, (n & 255) / 255]; }
};
