/* 三维车：读模型、摆姿态、开关灯和门、画地面。所有主题共用，主题只改风格参数。 */
'use strict';
const LOOKS = {
  /* 材质：颜色、金属、清漆、粗糙、两面都画 */
  paint: ['#e9ebee', 0, 1, .32, 0], glass: ['#06080a', 0, 1, .02, 1], black: ['#121416', 0, .25, .55, 0], chrome: ['#c9ced4', 1, 0, .16, 0], rubber: ['#0c0d0e', 0, 0, .95, 0],
  rim: ['#2a2d31', .8, .4, .34, 0], inside: ['#1b1d20', 0, 0, .9, 1], lamp: ['#0b0c0e', .3, 1, .1, 1], drl: ['#cfd6dc', 0, 1, .2, 0], low: ['#aab4bd', .3, 1, .08, 0], high: ['#aab4bd', .3, 1, .08, 0],
  turnL: ['#8a5a1c', 0, 1, .2, 0], turnR: ['#8a5a1c', 0, 1, .2, 0], tail: ['#5a0a0c', 0, 1, .2, 0], brake: ['#6a0b0d', 0, 1, .2, 0], back: ['#b9bfc4', 0, 1, .2, 0], plate: ['#d9e6dd', 0, .3, .5, 0],
  chassis: ['#34383d', .6, 0, .55, 0], drive: ['#8d949b', .9, 0, .3, 0], battery: ['#1f7a5a', .2, .5, .4, 0], caliper: ['#b3261e', .2, .6, .4, 0], seat: ['#3a2f28', 0, 0, .8, 0],
  lockF: ['#5b6168', .8, 0, .4, 0], lockC: ['#5b6168', .8, 0, .4, 0], lockR: ['#5b6168', .8, 0, .4, 0], engine: ['#7b828a', .8, 0, .4, 0], motor: ['#3f7fb0', .7, .3, .35, 0], trim: ['#17191b', 0, .15, .62, 0]
};
const EMIT = {drl: ['#eaf6ff', 2.6], low: ['#fff4e0', 3.4], high: ['#f2f8ff', 3.6], turnL: ['#ff8a10', 2.8], turnR: ['#ff8a10', 2.8], tail: ['#ff1410', 1.5], brake: ['#ff1812', 3.2], back: ['#ffffff', 2.6]};
/* 显存被系统收走，画布里的东西全没了：重新打开这一页最省事。十分钟里最多三次，免得一直闪 */
function glAgain() { const l = (window.name.match(/^gl (.*)$/) || ['', ''])[1].split(' ').filter(t => t && Date.now() - t < 6e5); if (l.length > 2) return; window.name = 'gl ' + l.concat(Date.now()).join(' '); location.reload(); }
function Car3D(canvas, opt) {
  opt = opt || {};
  const G = Gl(canvas, opt.gl); if (!G) return null;
  const gl = G.gl, P = {};
  const me = {
    G, ready: false, tris: 0, calls: 0,
    open: {doorFL: 0, doorFR: 0, doorRL: 0, doorRR: 0, tail: 0, hood: 0},
    lamp: {drl: 0, low: 0, high: 0, turnL: 0, turnR: 0, tail: 0, brake: 0, back: 0},
    lock: {F: 0, C: 0, R: 0}, drive: {F: 0, R: 0, engine: 0, motor: 0}, wheelTint: {}, partGlow: {},
    steer: 0, spin: 0, run: 0, pitch: 0, roll: 0, heave: 0, tiltX: 0, tiltZ: 0, steep: 0, lift: 0, xray: 0, curve: 0, laneL: 1, laneR: 1, laneW: 3.6, others: [],
    cam: {yaw: .6, pitch: .16, dist: 7.6, at: [0, .85, 0], fov: .5, sx: 0, sy: 0},
    look: {style: 'real', sky: '#8fa6bd', hor: '#d9e2ea', gnd: '#4a4d50', key: '#ffffff', keyDir: [-.45, .75, .35], box: 1.5, exposure: 1, ground: 1, g: [0, 0, 1, 0], c0: '#22262b', c1: '#ffffff', c2: '#33383e', fade: [6, 16, 1, 1], shadow: 1, reflect: 0, line: '#58e0ff', fill: 1, stripe: null, paint: null, mats: {}, outline: 0, glow: 1, beam: '#fff1da', bg: null},
    view: null
  };
  function compile() {
    const w = dress ? ['WRAP'] : [], car = (n, d) => G.prog(n + w, GLSL.carV, GLSL.env + GLSL.carF, d.concat(w)), holo = G.deriv ? ['HOLO', 'EDGE'] : ['HOLO'];
    P.real = car('real', []); P.realT = car('realT', ['SKIN', 'INNER']); P.toon = car('toon', ['TOON']); P.toonT = car('toonT', ['SKIN', 'TOON']); P.holo = car('holo', holo); P.holoT = car('holoT', ['SKIN'].concat(holo)); P.glass = G.prog('glass', GLSL.carV, GLSL.env + GLSL.carF, ['GLASS']);
    P.gnd = G.prog('gnd', GLSL.gndV, GLSL.gndF); P.glow = G.prog('glow', GLSL.glowV, GLSL.glowF); P.prop = G.prog('prop', GLSL.propV, GLSL.propF);
  }
  let meshes = [], jam = [], jamAt = {}, meta = null, data = null, skin = null, attrMask = -1, dress = null;
  let buckets = {op0: [], op1: [], op0NoIn: [], op1NoIn: [], gl0: [], gl1: [], ch0: [], ch1: []};
  function setMask(want) {
    if (want === attrMask) return;
    for (let l = 0; l < 4; l++) {
      const bit = 1 << l, on = (want & bit) !== 0;
      if (attrMask < 0 || on !== ((attrMask & bit) !== 0)) {
        if (on) gl.enableVertexAttribArray(l); else gl.disableVertexAttribArray(l);
      }
    }
    attrMask = want;
  }
  function buildBuckets() {
    const b = {op0: [], op1: [], op0NoIn: [], op1NoIn: [], gl0: [], gl1: [], ch0: [], ch1: []};
    const two = m => (m.col ? m.col[4] : (LOOKS[m.mat === 'skin' ? 'paint' : m.mat] || LOOKS.paint)[4]) || (m.uv && meta && meta.inner && m.part !== 'wheel' ? 1 : 0);
    for (const m of meshes) {
      m.two = two(m);
      m.lit = m.mat === 'tail' || m.mat === 'brake' ? 1 : 0;
      m.wheel = m.part === 'wheel';
      m.wheelGlow = m.mat === 'rubber' || m.mat === 'rim' || m.mat === 'skin';
      m.stripeOk = m.mat === 'paint' && (m.part === 'body' || m.part === 'hood' || m.part === 'tail');
      if (m.part === 'other') continue;
      if (m.part === 'chassis') (m.uv ? b.ch1 : b.ch0).push(m);
      else if (m.mat === 'glass') (m.uv ? b.gl1 : b.gl0).push(m);
      else {
        (m.uv ? b.op1 : b.op0).push(m);
        if (m.mat !== 'inside' && m.mat !== 'seat') (m.uv ? b.op1NoIn : b.op0NoIn).push(m);
      }
    }
    for (const k in b) b[k].sort((x, y) => x.two - y.two);
    buckets = b;
  }
  /* 拆开模型文件，把点和序号交给显卡 */
  function unpack(ab) {
    const dv = new DataView(ab), n = dv.getUint32(4, true), h = JSON.parse(new TextDecoder().decode(new Uint8Array(ab, 8, n))), list = []; let v = 8 + n, i = v; h.mesh.forEach(m => { i += m.v * (m.uv ? 16 : 12); });
    h.mesh.forEach(m => { const st = m.uv ? 16 : 12; list.push({part: m.part, mat: m.mat, col: m.col || null, uv: !!m.uv, st, n: m.i, vb: G.buf(gl.ARRAY_BUFFER, new Uint8Array(ab, v, m.v * st)), ib: G.buf(gl.ELEMENT_ARRAY_BUFFER, new Uint8Array(ab, i, m.i * 2))}); v += m.v * st; i += m.i * 2 + (m.i % 2 ? 2 : 0); });
    return {h, list, end: i};
  }
  const drop = l => { for (const m of l) { gl.deleteBuffer(m.vb); gl.deleteBuffer(m.ib); } };
  /* 周围的车，单独一个文件，所有车型共用 */
  me.traffic = ab => { const r = unpack(ab); drop(jam); jam = r.list; jamAt = r.h.scale || {}; };
  me.load = function (ab, tpl) {
    data = ab; const r = unpack(ab), i = r.end; meta = me.meta = r.h; me.tpl = Object.assign({}, meta.template, tpl); drop(meshes); meshes = r.list; buildBuckets(); me.tris = meshes.reduce((q, m) => q + m.n / 3, 0);
    const done = () => { me.ready = true; if (me.onready) me.onready(); }; if (skin) gl.deleteTexture(skin); skin = null;
    if (!(meta.tex || []).length) return done();
    const t = meta.tex[0], im = new Image(), u = URL.createObjectURL(new Blob([new Uint8Array(ab, i, t.size)], {type: 'image/webp'}));
    im.onload = () => {
      skin = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, skin); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, im); gl.generateMipmap(gl.TEXTURE_2D);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR); sharp(); URL.revokeObjectURL(u); done();
    };
    im.src = u;
  };
  /* 车漆占的范围，单位米：左右各多宽、上下、前后。车衣照它铺 */
  me.extent = function () {
    if (meta.extent) return meta.extent; const e = {x: 0, y0: 0, y1: 0, z0: 9, z1: -9}, k = 3.2767 / 32767; let v = 8 + new DataView(data).getUint32(4, true);
    for (const m of meta.mesh) { const st = m.uv ? 16 : 12, p = meta.pivot[m.part] || [0, 0, 0]; if (m.part !== 'wheel' && (m.mat === 'paint' || m.mat === 'skin')) { const a = new Int16Array(data.slice(v, v + m.v * st)); for (let i = 0; i < a.length; i += st / 2) { const z = a[i + 2] * k + p[2]; e.x = Math.max(e.x, Math.abs(a[i] * k + p[0])); e.y1 = Math.max(e.y1, a[i + 1] * k + p[1]); e.z0 = Math.min(e.z0, z); e.z1 = Math.max(e.z1, z); } } v += m.v * st; }
    e.y0 = e.y1 * .1; return meta.extent = e;
  };
  /* 车衣：一张拼好的展开图，见 wrap.js。传 null 就揭掉 */
  me.wrap = function (sheet, e) {
    if (!sheet && !dress) return; if (dress) gl.deleteTexture(dress.tex); dress = null;
    if (sheet) {
      const tex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, tex); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, sheet); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
      gl.generateMipmap(gl.TEXTURE_2D); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE); sharp();
      dress = {tex, a: [e.x, .5 / e.x, 1 / (e.y1 - e.y0), e.y1], b: [e.z0, 1 / (e.z1 - e.z0), 0, 0]};
    }
    compile();
  };
  function sharp() { const an = gl.getExtension('EXT_texture_filter_anisotropic'); if (an) gl.texParameterf(gl.TEXTURE_2D, an.TEXTURE_MAX_ANISOTROPY_EXT, Math.min(8, gl.getParameter(an.MAX_TEXTURE_MAX_ANISOTROPY_EXT) || 4)); }
  canvas.addEventListener('webglcontextlost', e => { e.preventDefault(); me.ready = false; me.lost = true; setTimeout(() => { if (me.lost && data) glAgain(); }, 4000); });
  canvas.addEventListener('webglcontextrestored', () => { me.lost = false; if (data) glAgain(); });
  compile();

  const I = M4.id();
  function parts(base) {
    const D = Math.PI / 180, o = me.open, s = .34 * 0;
    const body = M4.all(base, M4.move(0, me.heave, 0), M4.move(0, .5, 0), M4.rz(me.roll), M4.rx(me.pitch), M4.move(0, -.5, 0));
    const at = (k, r) => M4.all(body, M4.move(meta.pivot[k][0], meta.pivot[k][1], meta.pivot[k][2]), r);
    const A = Object.assign({doorFL: -64, doorFR: 64, doorRL: -66, doorRR: 66, hood: 48, tail: 88}, me.tpl.open || {}), R = k => k === 'hood' || (me.tpl.lift && k === 'tail') ? M4.rx(A[k] * D * o[k]) : M4.ry(A[k] * D * o[k]);
    const m = {body, chassis: body, steer: meta.pivot.steer ? at('steer', M4.all(M4.rx(-.42), M4.rz(me.steer * 9), M4.rx(.42))) : body}; for (const k in A) m[k] = meta.pivot[k] ? at(k, R(k)) : body;
    const ax = z => Array.isArray(meta.axle) ? meta.axle[z < 0 ? 0 : 1] : z * meta.axle, w = (x, z, st) => M4.all(base, M4.move(x * meta.track, meta.radius, ax(z)), M4.ry(st), x < 0 ? M4.ry(Math.PI) : I, M4.rx(x < 0 ? me.spin : -me.spin));
    m.wheels = [w(-1, -1, -me.steer), w(1, -1, -me.steer), w(-1, 1, 0), w(1, 1, 0)];
    return m;
  }
  function attr(p, m) {
    gl.bindBuffer(gl.ARRAY_BUFFER, m.vb); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, m.ib);
    let want = 0; const a = p.a;
    if (a.aP >= 0) { want |= 1 << a.aP; gl.vertexAttribPointer(a.aP, 3, gl.SHORT, true, m.st, 0); }
    if (a.aA >= 0) { want |= 1 << a.aA; gl.vertexAttribPointer(a.aA, 1, gl.UNSIGNED_SHORT, true, m.st, 6); }
    if (a.aN >= 0) { want |= 1 << a.aN; gl.vertexAttribPointer(a.aN, 3, gl.BYTE, true, m.st, 8); }
    if (a.aT >= 0) { want |= 1 << a.aT; gl.vertexAttribPointer(a.aT, 2, gl.UNSIGNED_SHORT, true, m.st, 12); }
    setMask(want);
  }
  function common(p, L, V, eye, t) {
    gl.useProgram(p.p); const u = p.u;
    gl.uniformMatrix4fv(u.uVP, false, V); gl.uniform3fv(u.uEye, eye);
    if (u.uSky) { gl.uniform3fv(u.uSky, lin(L.sky)); gl.uniform3fv(u.uHor, lin(L.hor)); gl.uniform3fv(u.uGnd, lin(L.gnd)); gl.uniform3fv(u.uKeyC, lin(L.key).map(x => x * L.exposure)); }
    if (u.uKey) gl.uniform3fv(u.uKey, V3.unit(L.keyDir)); if (u.uBox) gl.uniform4f(u.uBox, L.box, 0, 0, 0); if (u.uTime) gl.uniform1f(u.uTime, t % 1000); if (u.uXc) gl.uniform3fv(u.uXc, lin(L.line));
    if (u.uGrow) gl.uniform2f(u.uGrow, 0, 0);
    if (u.uWrap) { gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, dress.tex); gl.activeTexture(gl.TEXTURE0); gl.uniform1i(u.uWrap, 1); gl.uniform4fv(u.uWa, dress.a); gl.uniform4fv(u.uWb, dress.b); gl.uniform1f(u.uWon, 0); }
    if (u.uStripe) { const s = L.stripe; gl.uniform4f(u.uStripe, s ? s.x || 0 : 0, s ? s.w : 0, s ? s.gap : 0, 0); if (s && u.uStripeC) gl.uniform3fv(u.uStripeC, lin(s.color)); }
  }
  function mat(L, k) { const b = LOOKS[k], o = L.mats[k]; return o ? [o[0] || b[0], o[1] == null ? b[1] : o[1], o[2] == null ? b[2] : o[2], o[3] == null ? b[3] : o[3], b[4]] : b; }
  const ZERO3 = [0, 0, 0], EBUF = [0, 0, 0];
  function emit(k, part) {
    const l = me.lamp, e = EMIT[k]; let v = 0;
    if (e) { v = l[k]; if (k === 'tail') v = Math.max(l.tail * .55, l.brake * 1.5); }
    if (v > 0) { const c = lin(e[0]), s = e[1] * v; EBUF[0] = c[0] * s; EBUF[1] = c[1] * s; EBUF[2] = c[2] * s; return EBUF; }
    if (k === 'lockF' || k === 'lockC' || k === 'lockR') { const q = me.lock[k[4]]; if (q > 0) { EBUF[0] = 2.2 * q; EBUF[1] = .55 * q; EBUF[2] = .04 * q; return EBUF; } }
    if (k === 'engine' && me.drive.engine > 0) { EBUF[0] = .7 * me.drive.engine; EBUF[1] = .22 * me.drive.engine; EBUF[2] = .02; return EBUF; }
    if (k === 'motor' && me.drive.motor > 0) { EBUF[0] = .02; EBUF[1] = .35 * me.drive.motor; EBUF[2] = .8 * me.drive.motor; return EBUF; }
    const g = me.partGlow[part]; if (g) return g;
    return ZERO3;
  }
  function meshesOf(p, L, ms, plain, textured, X, alpha) {
    if (plain.length) pass(p, L, ms, plain, X, alpha);
    if (!skin || !textured.length) return;
    const q = p === P.real ? P.realT : p === P.toon ? P.toonT : p === P.holo ? P.holoT : null; if (!q) return;
    common(q, L, me.view.vp, me.view.eye, me.now); gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, skin); gl.uniform1i(q.u.uTex, 0); gl.uniform3fv(q.u.uPaint, lin(L.paint || me.tpl.paint || '#eef0f2')); pass(q, L, ms, textured, X, alpha); gl.useProgram(p.p);
  }
  function pass(p, L, ms, list, X, alpha) {
    const u = p.u, aVal = alpha == null ? 1 : alpha, xVal = X || 0, st = L.stripe; let last = -1;
    if (u.uAlpha) gl.uniform1f(u.uAlpha, aVal);
    if (u.uX) gl.uniform1f(u.uX, xVal);
    for (let idx = 0; idx < list.length; idx++) {
      const m = list[idx], q = m.col || mat(L, m.mat === 'skin' ? 'paint' : m.mat), e = emit(m.mat, m.part);
      if (u.uLit) gl.uniform1f(u.uLit, m.lit);
      attr(p, m);
      if (u.uBase) gl.uniform3fv(u.uBase, lin(m.mat === 'paint' && L.paint ? L.paint : q[0]));
      if (u.uMat) gl.uniform4f(u.uMat, q[1], q[2], q[3], q[4]);
      if (u.uEmit) gl.uniform3fv(u.uEmit, e);
      if (u.uWon) { const v = meta.pivot[m.part]; gl.uniform1f(u.uWon, !m.wheel && (m.mat === 'paint' || m.mat === 'skin') ? 1 : 0); gl.uniform3f(u.uPv, v ? v[0] : 0, v ? v[1] : 0, v ? v[2] : 0); }
      if (u.uStripe && st) gl.uniform4f(u.uStripe, st.x || 0, st.w, st.gap, m.stripeOk && (m.part !== 'tail' || st.tail) ? 1 : 0);
      const two = q[4] || m.two; if (two !== last) { last = two; if (last) gl.disable(gl.CULL_FACE); else gl.enable(gl.CULL_FACE); }
      if (m.wheel) {
        for (let i = 0; i < 4; i++) {
          if (u.uEmit) { const w = me.wheelTint[i]; gl.uniform3fv(u.uEmit, w && m.wheelGlow ? w : e); }
          gl.uniformMatrix4fv(u.uM, false, ms.wheels[i]); gl.drawElements(gl.TRIANGLES, m.n, gl.UNSIGNED_SHORT, 0); me.calls++;
        }
      } else {
        gl.uniformMatrix4fv(u.uM, false, ms[m.part]); gl.drawElements(gl.TRIANGLES, m.n, gl.UNSIGNED_SHORT, 0); me.calls++;
      }
    }
  }
  /* 车身姿态。车身在轮子上面歪，坡连地面一起歪。go：跑着，路照样铺到远处；停下来看车时地面只留车边一圈，坡再陡也不挡住背景，车再抬一点，低的那头不出画面 */
  me.pose = function (D, go) {
    const k = Math.PI / 180, p = (go ? D.hill.p : D.pitchF) * k, r = (go ? D.hill.r : D.rollF) * k; me.pitch = D.sway.p * k; me.roll = -D.sway.r * k; me.tiltX = p; me.tiltZ = -r;
    me.steep = go ? 0 : Math.sqrt(p * p + r * r); me.lift = go ? 0 : Math.abs(Math.sin(p)) * 1.4 + Math.abs(Math.sin(r)) * .8;
  };
  me.camera = function (flat) {
    /* 坡朝镜头这边高起来时，镜头跟着抬，不然会钻到地面下面。flat：当坡不存在 */
    const c = me.cam, asp = canvas.width / canvas.height, up = Math.asin(Math.cos(me.tiltX) * Math.sin(me.tiltZ) * Math.sin(c.yaw) - Math.sin(me.tiltX) * Math.cos(c.yaw)), pt = c.pitch + (flat ? 0 : Math.max(0, up)), cp = Math.cos(pt);
    const eye = [c.at[0] + c.dist * cp * Math.sin(c.yaw), c.at[1] + c.dist * Math.sin(pt), c.at[2] + c.dist * cp * Math.cos(c.yaw)];
    const sy = c.hor == null ? c.sy : 1 - 2 * c.hor - Math.tan(c.pitch) / Math.tan(c.fov / 2), p = M4.persp(c.fov, asp, .3, 160); p[8] = -c.sx; p[9] = -sy;
    return {eye, vp: M4.mul(p, M4.look(eye, c.at))};
  };
  me.project = function (q) {
    if (!me.view) return null; const p = M4.at(me.view.vp, M4.at(me.view.tilt, q)); if (p[3] <= 0) return null;
    return [(p[0] / p[3] * .5 + .5) * (canvas.clientWidth || canvas.width), (.5 - p[1] / p[3] * .5) * (canvas.clientHeight || canvas.height), p[3]];
  };
  me.draw = function (t) {
    if (!me.ready || me.lost) return;
    const L = me.look, cam = me.view = me.camera(), eye = cam.eye, vp = cam.vp; me.calls = 0; me.now = t;
    gl.viewport(0, 0, canvas.width, canvas.height);
    const bg = L.bg ? lin(L.bg).map(x => Math.pow(x, 1 / 2.2)) : null; gl.clearColor(bg ? bg[0] : 0, bg ? bg[1] : 0, bg ? bg[2] : 0, bg ? 1 : 0); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT | gl.STENCIL_BUFFER_BIT);
    gl.enable(gl.DEPTH_TEST); gl.enable(gl.CULL_FACE); gl.cullFace(gl.BACK); gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(true);
    const tilt = cam.tilt = M4.all(M4.move(0, me.lift, 0), M4.rx(me.tiltX), M4.rz(me.tiltZ)), ms = parts(tilt), main = L.style === 'toon' ? P.toon : L.style === 'holo' ? P.holo : P.real;
    /* 倒影 */
    if (L.reflect > 0 && L.style === 'real') {
      const rm = parts(M4.mul(tilt, M4.scale(1, -1, 1))); gl.cullFace(gl.FRONT); common(P.real, L, vp, eye, t); meshesOf(P.real, L, rm, buckets.op0NoIn, buckets.op1NoIn, 0, L.reflect); gl.cullFace(gl.BACK); gl.enable(gl.CULL_FACE); gl.clear(gl.DEPTH_BUFFER_BIT);
    }
    if (L.ground) ground(L, M4.mul(vp, tilt), t);
    /* 停着看坡时，远处的景物是背景的一部分，不跟着坡走，不然会飘在天上 */
    if (props) { const f = me.steep > 0 ? me.camera(true) : cam; scenery(L, f.vp, f.eye, me.steep > 0 ? I : tilt); }
    if (me.others.length) others(L, vp, eye, t, main, tilt);
    if (me.xray > .01 || L.style === 'holo' && L.fill < 1) {
      common(P.real, L, vp, eye, t); if (me.xray > .01) meshesOf(P.real, L, ms, buckets.ch0, buckets.ch1, 0);
      gl.depthMask(false); const p = L.style === 'holo' ? P.holo : P.real; common(p, L, vp, eye, t);
      if (L.style === 'holo') { gl.depthMask(true); gl.colorMask(false, false, false, false); meshesOf(p, L, ms, buckets.op0, buckets.op1, L.fill); gl.colorMask(true, true, true, true); gl.depthFunc(gl.LEQUAL); }
      meshesOf(p, L, ms, buckets.op0NoIn, buckets.op1NoIn, L.style === 'holo' ? L.fill : me.xray, 1);
      gl.depthFunc(gl.LESS); gl.depthMask(true);
    } else {
      /* 卡通描边：先记下车占的像素，再把放大一圈的车画在这些像素之外，只留外轮廓 */
      const ol = L.style === 'toon' && L.outline > 0; if (ol) { gl.enable(gl.STENCIL_TEST); gl.stencilFunc(gl.ALWAYS, 1, 255); gl.stencilOp(gl.KEEP, gl.KEEP, gl.REPLACE); }
      common(main, L, vp, eye, t); meshesOf(main, L, ms, buckets.op0, buckets.op1, L.style === 'holo' ? L.fill : 0);
      const g = L.style === 'real' ? P.glass : main; common(g, L, vp, eye, t); gl.depthMask(false); meshesOf(g, L, ms, buckets.gl0, buckets.gl1, L.style === 'holo' ? L.fill * .5 : 0, L.style === 'real' ? .80 : L.style === 'toon' ? .92 : 1); gl.depthMask(true);
      if (ol) { gl.stencilFunc(gl.NOTEQUAL, 1, 255); gl.stencilOp(gl.KEEP, gl.KEEP, gl.KEEP); common(main, L, vp, eye, t); for (const o of [[1, 1], [-1, 1], [1, -1], [-1, -1]]) { gl.uniform2f(main.u.uGrow, o[0] * L.outline * 2 / canvas.width, o[1] * L.outline * 2 / canvas.height); outlineMeshes(main, L, ms); } gl.disable(gl.STENCIL_TEST); }
    }
    if (L.glow > 0) glows(L, vp, eye, ms.body);
    gl.disable(gl.CULL_FACE); if (me.after) me.after(vp, ms);
  };
  function outlineMeshes(p, L, ms) {
    const u = p.u; gl.disable(gl.CULL_FACE); gl.uniform3fv(u.uBase, ZERO3); gl.uniform3fv(u.uEmit, lin(L.outlineColor || '#2b2140')); gl.uniform4f(u.uMat, 0, 0, 1, 0); gl.uniform1f(u.uAlpha, 1); gl.uniform1f(u.uX, 0); if (u.uHor) gl.uniform3fv(u.uHor, ZERO3);
    for (const grp of [buckets.op0NoIn, buckets.op1NoIn]) for (const m of grp) { attr(p, m); if (m.wheel) for (let i = 0; i < 4; i++) { gl.uniformMatrix4fv(u.uM, false, ms.wheels[i]); gl.drawElements(gl.TRIANGLES, m.n, gl.UNSIGNED_SHORT, 0); me.calls++; } else { gl.uniformMatrix4fv(u.uM, false, ms[m.part]); gl.drawElements(gl.TRIANGLES, m.n, gl.UNSIGNED_SHORT, 0); me.calls++; } } gl.enable(gl.CULL_FACE);
  }
  function others(L, vp, eye, t, p, tilt) {
    const u = p.u; common(p, L, vp, eye, t);
    for (const c of me.others) {
      const part = c.truck ? 'truck' : 'other', k = (c.s || 1) * (jamAt[part] || 1), M = M4.all(tilt, M4.move(c.x, 0, c.z), M4.ry(c.yaw || 0), M4.scale(k, k, k));
      for (const m of jam) {
        if (m.part !== part) continue; const q = mat(L, m.mat); attr(p, m);
        gl.uniform3fv(u.uBase, lin(m.mat === 'paint' ? c.color || L.other || '#8a9199' : q[0])); if (u.uMat) gl.uniform4f(u.uMat, q[1], q[2] * .5, Math.max(q[3], .3), 0);
        const e = m.mat === 'tail' || m.mat === 'brake' ? lin('#ff1410').map(x => x * (m.mat === 'brake' ? (c.brake ? 2.6 : .3) : .8)) : [0, 0, 0]; gl.uniform3fv(u.uEmit, e); gl.uniform1f(u.uAlpha, c.a == null ? 1 : c.a); gl.uniform1f(u.uX, L.style === 'holo' ? L.fill : 0);
        gl.uniformMatrix4fv(u.uM, false, M); gl.drawElements(gl.TRIANGLES, m.n, gl.UNSIGNED_SHORT, 0); me.calls++;
      }
    }
  }
  /* 景物。cfg = {list: [{u, v, w, h（图里的像素）, m（实际高，米）, x: [最近, 最远], side}], gap, far, size: [图宽, 图高], fog, fade} */
  let props = null;
  /* 给网页底下的原生画面让位：这几块擦成透明。每块是 [左, 上, 右, 下]，0 到 1 */
  me.dig = function (l) { const w = canvas.width, h = canvas.height; gl.enable(gl.SCISSOR_TEST); gl.clearColor(0, 0, 0, 0); for (const r of l) { const x = Math.max(0, Math.round(r[0] * w)), y = Math.max(0, Math.round((1 - r[3]) * h)), a = Math.min(w, Math.round(r[2] * w)) - x, b = Math.min(h, Math.round((1 - r[1]) * h)) - y; if (a > 0 && b > 0) { gl.scissor(x, y, a, b); gl.clear(gl.COLOR_BUFFER_BIT); } } gl.disable(gl.SCISSOR_TEST); };
  me.props = function (cfg, img) {
    if (props) gl.deleteTexture(props.tex); props = null; if (!cfg) return;
    const tex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, tex); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); props = {cfg, tex, W: img.width, H: img.height};
  };
  const rnd = n => { const x = Math.sin(n * 127.1 + 11.7) * 43758.5453; return x - Math.floor(x); };
  function scenery(L, vp, eye, tilt) {
    const p = P.prop, u = p.u, c = props.cfg, gap = c.gap || 7, far = c.far || 90, n0 = Math.floor((me.run - 8) / gap), f = V3.unit(V3.sub(me.cam.at, eye)), rt = V3.unit(V3.cross(f, [0, 1, 0]));
    gl.useProgram(p.p); gl.bindBuffer(gl.ARRAY_BUFFER, G.quad); setMask(1 << p.a.aQ); gl.vertexAttribPointer(p.a.aQ, 2, gl.FLOAT, false, 0, 0);
    gl.uniformMatrix4fv(u.uVP, false, vp); gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, props.tex); gl.uniform1i(u.uTex, 0); gl.disable(gl.CULL_FACE); gl.depthMask(false); const fog = lin(c.fog || L.hor).map(x => Math.pow(x, 1 / 2.2));
    for (let i = n0 + Math.ceil(far / gap); i > n0; i--) for (const sd of [-1, 1]) {
      const id = i * 2 + (sd > 0 ? 1 : 0), it = c.list[Math.floor(rnd(id) * c.list.length)]; if (rnd(id + .37) > (c.dense || .8) || it.side && it.side !== sd) continue;
      const z = i * gap + rnd(id + .5) * gap * .6 - me.run, x = sd * (it.x[0] + (it.x[1] - it.x[0]) * rnd(id + .71)) + me.curve * z * z, a = Math.min(1, Math.max(0, (far - z) / (far * .35))) * Math.min(1, Math.max(0, (z + 7) / 4)); if (a <= 0) continue;
      if (me.clear) { const dx = x - eye[0], dz = -z - eye[2], dd = dx * f[0] + dz * f[2]; if (dd < me.cam.dist + 6 && Math.abs(dx * rt[0] + dz * rt[2]) < dd * .7 + 5) continue; }
      const sc = it.m * (.85 + .3 * rnd(id + .13)), fl = it.flip && rnd(id + .9) > .5 ? -1 : 1, fo = Math.min(.92, Math.max(0, z - 10) / far * (c.haze == null ? 1 : c.haze));
      const at = M4.at(tilt, [x, -.02, -z]); gl.uniform4f(u.uAt, at[0], at[1], at[2], sc * it.w / it.h * fl); gl.uniform4f(u.uRt, rt[0], rt[1], rt[2], sc); gl.uniform4f(u.uUv, it.u / props.W, (it.v + it.h) / props.H, it.w / props.W, -it.h / props.H); gl.uniform4f(u.uFog, fog[0], fog[1], fog[2], fo); gl.uniform1f(u.uTexA, a); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); me.calls++;
    }
    gl.depthMask(true); gl.enable(gl.CULL_FACE);
  }
  const CARS = new Float32Array(24);
  function ground(L, vp, t) {
    const p = P.gnd, u = p.u, l = me.lamp; gl.useProgram(p.p); gl.bindBuffer(gl.ARRAY_BUFFER, G.quad); setMask(1 << p.a.aQ); gl.vertexAttribPointer(p.a.aQ, 2, gl.FLOAT, false, 0, 0);
    gl.uniformMatrix4fv(u.uVP, false, vp); const F = L.fade.slice(); if (me.steep > .02) { F[1] = Math.max(Math.min(F[1], 9), F[1] / (1 + me.steep * 7)); F[0] = Math.min(F[0], F[1] * .45); F[2] = 1; } const R = F[1] * 1.05; gl.uniform4f(u.uRect, 0, F[1] > 30 ? -R * .35 : 0, F[1] > 30 ? R * .5 : R, R);
    gl.uniform4fv(u.uG, L.g); gl.uniform4fv(u.uFade, F); gl.uniform3fv(u.uC0, lin(L.c0)); gl.uniform3fv(u.uC1, lin(L.c1)); gl.uniform3fv(u.uC2, lin(L.c2));
    gl.uniform1f(u.uCurve, me.curve); gl.uniform1f(u.uRun, me.run % 9000); if (u.uTime) gl.uniform1f(u.uTime, t % 1000); gl.uniform1f(u.uShadow, L.shadow); gl.uniform4f(u.uLane, me.laneL, me.laneR, me.laneW, me.laneW * 1.62);
    gl.uniform4f(u.uLamp, l.low, l.high, l.brake, l.tail); gl.uniform4f(u.uTurn, l.turnL, l.turnR, 0, 0); gl.uniform3fv(u.uBeam, lin(L.beam)); gl.uniform1f(u.uYaw, 0);
    CARS.fill(0); me.others.slice(0, 6).forEach((c, i) => { CARS[i * 4] = c.x; CARS[i * 4 + 1] = c.z; CARS[i * 4 + 3] = c.a == null ? 1 : c.a; }); gl.uniform4fv(u.uCars, CARS);
    gl.disable(gl.CULL_FACE); gl.depthMask(false); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); gl.depthMask(true); gl.enable(gl.CULL_FACE); me.calls++;
  }
  function glows(L, vp, eye, body) {
    const p = P.glow, u = p.u, l = me.lamp; gl.useProgram(p.p); gl.bindBuffer(gl.ARRAY_BUFFER, G.quad); setMask(1 << p.a.aQ); gl.vertexAttribPointer(p.a.aQ, 2, gl.FLOAT, false, 0, 0);
    gl.uniformMatrix4fv(u.uVP, false, vp); gl.depthMask(false); gl.disable(gl.CULL_FACE); if (G.keep) gl.blendFunc(gl.ONE, gl.ONE);
    const f = V3.unit(V3.sub(me.cam.at, eye)), rt = V3.unit(V3.cross(f, [0, 1, 0])), up = V3.cross(rt, f);
    for (const g of meta.glow || []) {
      const v = l[g[0]]; if (!(v > .02)) continue;
      const at = M4.at(body, [g[1], g[2], g[3]]).slice(0, 3), d = V3.unit(V3.sub(eye, at)), face = V3.dot(d, V3.unit([Math.sign(g[1]) * .35, .05, g[4]])); if (face <= 0) continue;
      const c = lin(EMIT[g[0]][0]), q = v * Math.pow(face, .7) * L.glow * (g[0] === 'drl' ? .42 : g[0] === 'tail' ? .45 : .85);
      gl.uniform3fv(u.uAt, at); gl.uniform3fv(u.uRt, rt); gl.uniform3fv(u.uUp, up); gl.uniform2f(u.uSz, g[5] * 1.3, g[6] * 1.3); gl.uniform3f(u.uCol, Math.pow(c[0], .6) * q, Math.pow(c[1], .6) * q, Math.pow(c[2], .6) * q); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); me.calls++;
    }
    gl.depthMask(true); if (G.keep) gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
  }
  return me;
}
/* 读车型文件。自己导入的只在车机里，手机没连着时先用坦克 400 顶着，过几秒再去要。
   CarFile(前缀, 车, 好了(车型的文字), 不行(原因)) 返回 load(编号)，每一帧都可以叫 */
function CarFile(base, car, done, bad) {
  let want = '', have = '', t = 0; const mine = id => id.slice(0, 3) === 'my.';
  const read = id => { const at = base + (mine(id) ? 'cars/' + id.slice(3) : 'web/models/' + id) + '/'; return Promise.all([fetch(at + 'model.bin').then(r => { if (!r.ok) throw new Error(r.status); return r.arrayBuffer(); }), mine(id) ? {} : fetch(at + 'template.json').then(r => r.json()).catch(() => ({}))]); };
  const put = (id, r) => { have = id; car.load(r[0], r[1]); done(r[1]); };
  const go = id => read(id).then(r => { if (want === id) put(id, r); }, e => {
    if (want !== id) return; if (!mine(id)) return bad(id, e); t = setTimeout(() => { if (want === id) go(id); }, 8000);
    if (have !== 'tank400') return read('tank400').then(r => { if (want === id && have !== id) put('tank400', r); });
  }).catch(e => bad(id, e));
  return id => { if (want === id) return; want = id; clearTimeout(t); go(id); };
}
