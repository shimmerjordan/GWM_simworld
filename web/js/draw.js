/* 画表盘用的零件：文字、弧、刻度、指针、图标、转向箭头、限速牌、小地图。所有主题共用。 */
'use strict';
const TAU = Math.PI * 2, RAD = Math.PI / 180;
const F = {tech: 'Rajdhani', orb: 'Orbitron', cond: '"Barlow Condensed"', cute: '"Baloo 2"', rom: 'Cinzel', cat: '"ZCOOL KuaiLe"', song: '"Noto Serif SC"', brush: '"Ma Shan Zheng"', sys: '"Noto Sans SC","Noto Sans CJK SC","Microsoft YaHei",sans-serif'};
const P2 = {
  /* 角度：0 朝上，顺时针，单位度 */
  xy: (cx, cy, r, a) => [cx + r * Math.sin(a * RAD), cy - r * Math.cos(a * RAD)],
  font(g, size, o) { o = o || {}; g.font = (o.italic ? 'italic ' : '') + (o.w || 700) + ' ' + size + 'px ' + (o.f || F.cond) + ',' + F.sys; },
  /* 写字。o: a 对齐 l/c/r，f 字体，w 粗细，max 最大宽度（超了就缩），ls 字距，glow [颜色, 大小]，line [颜色, 粗]，base 基线 */
  t(g, s, x, y, size, col, o) {
    if (s == null || s === '') return 0; s = '' + s; o = o || {}; P2.font(g, size, o); g.textAlign = 'left'; g.textBaseline = o.base || 'middle'; const ls = o.ls || 0; let w = 0;
    if (ls) { for (const c of s) w += g.measureText(c).width + ls; w -= ls; } else w = g.measureText(s).width; let k = 1; if (o.max && w > o.max) { k = o.max / w; if (k < .55 && s.length > 4) { const n = Math.max(2, Math.floor(s.length * k / .62) - 1); return P2.t(g, s.slice(0, n) + '…', x, y, size, col, o); } }
    const a = o.a || 'c', x0 = a === 'l' ? x : a === 'r' ? x - w * k : x - w * k / 2; const put = f => { if (!ls) { g[f](s, 0, 0); return; } let q = 0; for (const c of s) { g[f](c, q, 0); q += g.measureText(c).width + ls; } };
    g.save(); g.translate(x0, y); if (k !== 1) g.scale(k, 1); if (o.glow) { g.shadowColor = o.glow[0]; g.shadowBlur = o.glow[1]; } if (o.line) { g.strokeStyle = o.line[0]; g.lineWidth = o.line[1]; g.lineJoin = 'round'; put('strokeText'); g.shadowBlur = 0; } g.fillStyle = col; put('fillText'); g.restore(); return w * k;
  },
  w(g, s, size, o) { P2.font(g, size, o); return g.measureText(s).width; },
  rr(g, x, y, w, h, r) { r = Math.min(r, w / 2, h / 2); g.beginPath(); g.moveTo(x + r, y); g.arcTo(x + w, y, x + w, y + h, r); g.arcTo(x + w, y + h, x, y + h, r); g.arcTo(x, y + h, x, y, r); g.arcTo(x, y, x + w, y, r); g.closePath(); },
  poly(g, p, open) { g.beginPath(); p.forEach((q, i) => i ? g.lineTo(q[0], q[1]) : g.moveTo(q[0], q[1])); if (!open) g.closePath(); },
  arc(g, cx, cy, r, a0, a1, w, col, cap) { if (a1 < a0) { const t = a0; a0 = a1; a1 = t; } g.beginPath(); g.arc(cx, cy, r, (a0 - 90) * RAD, (a1 - 90) * RAD); g.lineWidth = w; g.lineCap = cap || 'butt'; g.strokeStyle = col; g.stroke(); },
  /* 一圈小格。fill(i, 0..1) 返回颜色 */
  segs(g, cx, cy, r0, r1, a0, a1, n, gap, fill) { const s = (a1 - a0) / n; for (let i = 0; i < n; i++) { const c = fill(i, (i + .5) / n); if (!c) continue; const b = a0 + s * i + gap / 2, e = a0 + s * (i + 1) - gap / 2; g.beginPath(); g.arc(cx, cy, r1, (b - 90) * RAD, (e - 90) * RAD); g.arc(cx, cy, r0, (e - 90) * RAD, (b - 90) * RAD, true); g.closePath(); g.fillStyle = c; g.fill(); } },
  ticks(g, cx, cy, r0, r1, a0, a1, n, w, col, skip) { g.strokeStyle = col; g.lineWidth = w; g.lineCap = 'butt'; g.beginPath(); for (let i = 0; i <= n; i++) { if (skip && i % skip === 0) continue; const a = a0 + (a1 - a0) * i / n, p = P2.xy(cx, cy, r0, a), q = P2.xy(cx, cy, r1, a); g.moveTo(p[0], p[1]); g.lineTo(q[0], q[1]); } g.stroke(); },
  nums(g, cx, cy, r, a0, a1, list, size, col, o) { list.forEach((s, i) => { const p = P2.xy(cx, cy, r, a0 + (a1 - a0) * i / (list.length - 1)); P2.t(g, s, p[0], p[1], size, typeof col === 'function' ? col(i, s) : col, o); }); },
  turn(g, cx, cy, a, f) { g.save(); g.translate(cx, cy); g.rotate(a * RAD); f(g); g.restore(); },
  lg(g, x0, y0, x1, y1, st) { const q = g.createLinearGradient(x0, y0, x1, y1); st.forEach((c, i) => Array.isArray(c) ? q.addColorStop(c[0], c[1]) : q.addColorStop(i / (st.length - 1), c)); return q; },
  rg(g, x, y, r0, r1, st) { const q = g.createRadialGradient(x, y, r0, x, y, r1); st.forEach((c, i) => Array.isArray(c) ? q.addColorStop(c[0], c[1]) : q.addColorStop(i / (st.length - 1), c)); return q; },
  rgba(c, a) { const n = parseInt(c.slice(1), 16); return 'rgba(' + (n >> 16 & 255) + ',' + (n >> 8 & 255) + ',' + (n & 255) + ',' + a + ')'; },
  mix(a, b, t) { const p = parseInt(a.slice(1), 16), q = parseInt(b.slice(1), 16), f = s => Math.round((p >> s & 255) + ((q >> s & 255) - (p >> s & 255)) * t); return '#' + (1 << 24 | f(16) << 16 | f(8) << 8 | f(0)).toString(16).slice(1); },
  /* 横条。segs>0 时分格；skew 是斜切 */
  bar(g, x, y, w, h, k, col, bg, o) {
    o = o || {}; k = k == null ? 0 : Math.max(0, Math.min(1, k)); const n = o.segs || 0, sk = o.skew || 0, r = o.r || 0;
    if (!n) { P2.rr(g, x, y, w, h, r); g.fillStyle = bg; g.fill(); if (k > 0) { g.save(); P2.rr(g, x, y, w, h, r); g.clip(); g.fillStyle = col; if (o.rtl) g.fillRect(x + w * (1 - k), y, w * k, h); else g.fillRect(x, y, w * k, h); g.restore(); } return; }
    const gp = o.gap || 3, s = (w + gp) / n; for (let i = 0; i < n; i++) { const j = o.rtl ? n - 1 - i : i, x0 = x + s * j; g.beginPath(); g.moveTo(x0 + sk, y); g.lineTo(x0 + s - gp + sk, y); g.lineTo(x0 + s - gp, y + h); g.lineTo(x0, y + h); g.closePath(); g.fillStyle = (i + .5) / n <= k ? (typeof col === 'function' ? col(i / n) : col) : bg; g.fill(); }
  },
  /* ---- 图标，画在以 (x,y) 为中心、边长 s 的方格里 */
  icon(g, n, x, y, s, col, o) {
    o = o || {}; g.save(); g.translate(x, y); g.scale(s / 24, s / 24); g.translate(-12, -12); g.strokeStyle = g.fillStyle = col; g.lineWidth = o.lw || 1.9; g.lineCap = g.lineJoin = 'round'; if (o.glow) { g.shadowColor = o.glow[0]; g.shadowBlur = o.glow[1]; }
    const L = (...p) => { g.beginPath(); for (let i = 0; i < p.length; i += 2) i ? g.lineTo(p[i], p[i + 1]) : g.moveTo(p[i], p[i + 1]); g.stroke(); }, C = (a, b, r, f) => { g.beginPath(); g.arc(a, b, r, 0, TAU); f ? g.fill() : g.stroke(); }, R = (a, b, w, h, r, f) => { P2.rr(g, a, b, w, h, r); f ? g.fill() : g.stroke(); };
    switch (n) {
      case 'fuel': R(4, 3, 10, 18, 1.6); L(6.5, 6.5, 11.5, 6.5); L(6.5, 10, 11.5, 10); L(2.5, 21, 15.5, 21); g.beginPath(); g.moveTo(14, 11); g.lineTo(16, 11); g.arc(16, 13, 2, -Math.PI / 2, 0); g.lineTo(18, 17); g.arc(19.5, 17, 1.5, Math.PI, 0, true); g.lineTo(21, 9); g.lineTo(17.5, 5.5); g.stroke(); break;
      case 'batt': R(2, 6, 18, 12, 2); R(21, 10, 1.6, 4, .6, 1); g.beginPath(); g.moveTo(12, 7.5); g.lineTo(7.5, 12.8); g.lineTo(11, 12.8); g.lineTo(10, 16.5); g.lineTo(14.5, 11.2); g.lineTo(11, 11.2); g.closePath(); g.fill(); break;
      case 'bolt': g.beginPath(); g.moveTo(13.5, 2); g.lineTo(5, 13.5); g.lineTo(11, 13.5); g.lineTo(9.5, 22); g.lineTo(19, 9.8); g.lineTo(12.6, 9.8); g.closePath(); g.fill(); break;
      case 'temp': g.beginPath(); g.arc(12, 17, 4, -.9, Math.PI + .9); g.lineTo(9.5, 5); g.arc(12, 5, 2.5, Math.PI, 0); g.closePath(); g.stroke(); C(12, 17, 1.7, 1); L(12, 9, 12, 16); break;
      case 'tyre': g.beginPath(); g.arc(12, 11, 8, .78, Math.PI - .78, true); g.stroke(); L(6.3, 16.7, 6.3, 20, 17.7, 20, 17.7, 16.7); L(12, 7, 12, 12.5); C(12, 15.5, .9, 1); break;
      case 'road': L(8, 3, 4, 21); L(16, 3, 20, 21); L(12, 4, 12, 7); L(12, 10.5, 12, 13.5); L(12, 17, 12, 20); break;
      case 'door': g.beginPath(); g.moveTo(5, 20); g.lineTo(5, 11); g.lineTo(11, 4); g.lineTo(19, 4); g.lineTo(19, 20); g.closePath(); g.stroke(); L(5, 11, 19, 11); L(14, 14, 16.5, 14); break;
      case 'belt': C(12, 5.4, 2.6); g.beginPath(); g.moveTo(6, 20); g.quadraticCurveTo(6, 10, 12, 10); g.quadraticCurveTo(18, 10, 18, 20); g.stroke(); L(8.5, 11.5, 16.5, 20); break;
      case 'wheel': C(12, 12, 9); C(12, 12, 2.4); L(3.2, 11, 9.7, 12); L(20.8, 11, 14.3, 12); L(12, 14.5, 12, 21); break;
      case 'steerHeat': C(12, 14, 7.2); C(12, 14, 1.8); L(5.2, 13.2, 10.2, 14); L(18.8, 13.2, 13.8, 14); L(12, 15.8, 12, 21); for (const wx of [7.5, 12, 16.5]) { g.beginPath(); g.moveTo(wx, 6.2); g.quadraticCurveTo(wx - 1.4, 4.4, wx, 2.6); g.stroke(); } break;
      case 'clock': C(12, 12, 9); L(12, 7, 12, 12, 15.6, 14); break;
      case 'flag': L(6, 21, 6, 3.5); g.beginPath(); g.moveTo(6, 4); g.lineTo(19, 4); g.lineTo(16, 8.5); g.lineTo(19, 13); g.lineTo(6, 13); g.closePath(); g.fill(); break;
      case 'mount': g.beginPath(); g.moveTo(2, 20); g.lineTo(9, 7); g.lineTo(13, 14); g.lineTo(15.5, 10.5); g.lineTo(22, 20); g.closePath(); g.stroke(); break;
      case 'note': C(7, 18, 2.8, 1); C(18, 16, 2.8, 1); L(9.6, 18, 9.6, 5.5, 20.6, 3.5, 20.6, 16); break;
      case 'warn': g.beginPath(); g.moveTo(12, 3); g.lineTo(22, 20.5); g.lineTo(2, 20.5); g.closePath(); g.stroke(); L(12, 9.5, 12, 14.5); C(12, 17.4, .9, 1); break;
      case 'paw': g.beginPath(); g.ellipse(12, 16, 5.4, 4.4, 0, 0, TAU); g.fill(); [[5, 10.5, 2, 2.7, -.4], [9.4, 6.4, 2, 2.9, -.1], [14.6, 6.4, 2, 2.9, .1], [19, 10.5, 2, 2.7, .4]].forEach(q => { g.beginPath(); g.ellipse(q[0], q[1], q[2], q[3], q[4], 0, TAU); g.fill(); }); break;
      case 'heart': g.beginPath(); g.moveTo(12, 20.5); g.bezierCurveTo(-3, 11, 4, 1, 12, 7.6); g.bezierCurveTo(20, 1, 27, 11, 12, 20.5); g.closePath(); g.fill(); break;
      case 'star': g.beginPath(); for (let i = 0; i < 10; i++) { const r = i % 2 ? 4.6 : 10.5, a = i * Math.PI / 5; g.lineTo(12 + r * Math.sin(a), 12.6 - r * Math.cos(a)); } g.closePath(); g.lineWidth = 1.6; g.fill(); g.stroke(); break;
      case 'fish': g.beginPath(); g.moveTo(2, 12); g.quadraticCurveTo(9, 3, 16.5, 11); g.lineTo(22, 6.5); g.lineTo(22, 17.5); g.lineTo(16.5, 13); g.quadraticCurveTo(9, 21, 2, 12); g.closePath(); g.fill(); break;
      case 'plug': L(9, 3, 9, 8); L(15, 3, 15, 8); g.beginPath(); g.moveTo(6, 8); g.lineTo(18, 8); g.lineTo(18, 11); g.arc(12, 11, 6, 0, Math.PI); g.closePath(); g.stroke(); L(12, 17, 12, 21); break;
      case 'lock': R(5, 10.5, 14, 10, 2); g.beginPath(); g.moveTo(8, 10.5); g.lineTo(8, 7.5); g.arc(12, 7.5, 4, Math.PI, 0); g.lineTo(16, 10.5); g.stroke(); break;
      case 'gauge': g.beginPath(); g.arc(12, 13.5, 9, .85 * Math.PI, 2.15 * Math.PI); g.stroke(); L(12, 13.5, 16.5, 8.5); C(12, 13.5, 1.6, 1); break;
      case 'leaf': g.beginPath(); g.moveTo(4, 20); g.bezierCurveTo(2, 8, 10, 3, 21, 3); g.bezierCurveTo(21, 14, 15, 20, 6, 18); g.stroke(); L(4, 20, 14, 10); break;
      case 'eng': g.beginPath(); g.moveTo(5, 9); g.lineTo(8, 9); g.lineTo(10, 6.5); g.lineTo(15, 6.5); g.lineTo(17, 9); g.lineTo(19, 9); g.lineTo(19, 17); g.lineTo(16, 17); g.lineTo(14, 19); g.lineTo(8, 19); g.lineTo(5, 16); g.closePath(); g.stroke(); L(2, 10, 2, 16); L(2, 13, 5, 13); L(22, 10, 22, 16); L(10, 3.5, 15, 3.5); L(12.5, 3.5, 12.5, 6.5); break;
    }
    g.restore();
  },
  /* 车轴图：三把锁的状态 */
  axle(g, x, y, s, D, on, off, line) {
    g.save(); g.translate(x, y); g.scale(s, s); g.lineCap = 'round'; const W = (a, b, c) => { P2.rr(g, a - 5, b - 9, 10, 18, 3); g.fillStyle = c || line; g.fill(); }; g.strokeStyle = line; g.lineWidth = 3; g.beginPath(); g.moveTo(-22, -26); g.lineTo(22, -26); g.moveTo(-22, 26); g.lineTo(22, 26); g.moveTo(0, -26); g.lineTo(0, 26); g.stroke();
    const f = D.four && D.four !== '2H'; [[-26, -26], [26, -26]].forEach(q => W(q[0], q[1], f ? on : line)); [[-26, 26], [26, 26]].forEach(q => W(q[0], q[1], on)); [[0, -26, D.lockF], [0, 0, D.lockC], [0, 26, D.lockR]].forEach(q => { g.beginPath(); g.arc(q[0], q[1], 6.5, 0, TAU); g.fillStyle = q[2] ? on : off; g.fill(); g.strokeStyle = q[2] ? on : line; g.lineWidth = 2; g.stroke(); }); g.restore();
  },
  /* 转向箭头，编号用高德的 */
  arrow(g, icon, x, y, s, col, o) {
    o = o || {}; g.save(); g.translate(x, y); g.scale(s / 48, s / 48); g.strokeStyle = g.fillStyle = col; g.lineWidth = o.lw || 7; g.lineCap = 'butt'; g.lineJoin = 'round'; if (o.glow) { g.shadowColor = o.glow[0]; g.shadowBlur = o.glow[1]; }
    const head = (a, b, r) => { g.save(); g.translate(a, b); g.rotate(r * RAD); g.beginPath(); g.moveTo(0, -13); g.lineTo(12, 5); g.lineTo(-12, 5); g.closePath(); g.fill(); g.restore(); }, path = f => { g.beginPath(); f(); g.stroke(); };
    let k = icon; if (k === 'rear') { path(() => { g.moveTo(0, -22); g.lineTo(0, 2); }); head(0, 4, 180); g.lineWidth = 5; path(() => { g.moveTo(-19, 20); g.quadraticCurveTo(0, 26, 19, 20); }); g.restore(); return; } const flip = k === 2 || k === 4 || k === 6 || k === 8 ? -1 : 1; if (k === 2 || k === 3) { g.scale(flip, 1); path(() => { g.moveTo(-9, 21); g.lineTo(-9, -1); g.quadraticCurveTo(-9, -9, -1, -9); g.lineTo(9, -9); }); head(12, -9, 90); }
    else if (k === 4 || k === 5) { g.scale(flip, 1); path(() => { g.moveTo(-6, 21); g.lineTo(-6, 5); g.lineTo(6, -9); }); head(8, -11, 40); } else if (k === 6 || k === 7) { g.scale(flip, 1); path(() => { g.moveTo(-8, 21); g.lineTo(-8, -13); g.lineTo(8, 5); }); head(9, 7, 138); }
    else if (k === 8 || k === 19) { path(() => { g.moveTo(10, 21); g.lineTo(10, -4); g.arc(0, -4, 10, 0, Math.PI, true); g.lineTo(-10, 6); }); head(-10, 9, 180); } else if (k === 11 || k === 12 || k === 17 || k === 18) { path(() => { g.arc(0, -4, 10, .5 * Math.PI, 2.2 * Math.PI); }); path(() => { g.moveTo(0, 6); g.lineTo(0, 22); }); head(12, -6, 60); }
    else if (k === 15) P2.icon(g, 'flag', 0, 0, 42, col, {lw: 2}); else if (k === 14) { path(() => { g.moveTo(-18, 18); g.lineTo(-18, -12); g.lineTo(18, -12); g.lineTo(18, 18); }); P2.t(g, '¥', 0, 5, 26, col); } else if (k === 16) { path(() => { g.arc(0, 4, 17, Math.PI, 0); g.lineTo(17, 18); g.moveTo(-17, 4); g.lineTo(-17, 18); }); } else if (k === 13) P2.t(g, 'P', 0, 0, 40, col); else { path(() => { g.moveTo(0, 21); g.lineTo(0, -8); }); head(0, -10, 0); }
    g.restore();
  },
  limit(g, v, x, y, r, o) { o = o || {}; g.beginPath(); g.arc(x, y, r, 0, TAU); g.fillStyle = o.bg || '#fff'; g.fill(); g.lineWidth = r * .24; g.strokeStyle = o.ring || '#d8232a'; g.beginPath(); g.arc(x, y, r * .86, 0, TAU); g.stroke(); P2.t(g, v, x, y + r * .06, r * (v > 99 ? .92 : 1.12), o.fg || '#15181c', {f: F.cond}); },
  dist: m => m == null ? '--' : m >= 10000 ? Math.round(m / 1000) + ' km' : m >= 1000 ? (m / 1000).toFixed(1) + ' km' : m >= 100 ? Math.round(m / 10) * 10 + ' m' : Math.round(m) + ' m',
  time: s => s == null ? '--' : s >= 3600 ? Math.floor(s / 3600) + ' 小时 ' + Math.floor(s % 3600 / 60) + ' 分' : Math.max(1, Math.round(s / 60)) + ' 分钟',
  n: (v, d) => v == null || isNaN(v) ? '--' : v.toFixed(d || 0),
  dir: h => h == null ? '--' : ['北', '东北', '东', '东南', '南', '西南', '西', '西北'][Math.round(h / 45) % 8],
  /* 横着的罗盘带 */
  compass(g, D, x, y, w, col, hot, o) { o = o || {}; const h = D.heading; if (h == null) return; g.save(); g.beginPath(); g.rect(x - w / 2, y - 30, w, 60); g.clip(); const k = w / 110; for (let a = Math.floor((h - 60) / 5) * 5; a <= h + 60; a += 5) { const q = x + (a - h) * k, big = a % 45 === 0, al = Math.max(0, 1 - Math.pow(Math.abs(q - x) / (w / 2), 2)); g.globalAlpha = al; g.fillStyle = col; g.fillRect(q - .7, y + (big ? 2 : 6), 1.4, big ? 10 : 6); if (big) P2.t(g, P2.dir((a + 360) % 360), q, y - 8, o.size || 15, col, o); } g.restore(); g.fillStyle = hot; g.beginPath(); g.moveTo(x, y + 13); g.lineTo(x + 5, y + 21); g.lineTo(x - 5, y + 21); g.closePath(); g.fill(); },
  /* 慢变的数，变了才重画文字层 */
  key: D => [D.demo, D.gear, D.gearN, D.mode, D.hyb, D.four, D.soc, D.fuel, D.ev, D.dte, D.odo, D.trip && D.trip.toFixed(1), D.air, D.clock, D.revs ? D.rear : '', D.limit, D.over, D.nav.icon, P2.dist(D.nav.dist), D.nav.road, D.warn.join(), D.lockF, D.lockC, D.lockR, D.acc.on, D.acc.set, D.live, D.engOn, D.steerHeat, D.cons, D.volt, D.regen, D.epb, D.tyre.map(t => (t.p || 0).toFixed(1) + t.t).join()].join('|'),
  /* 转向灯箭头，d = -1 左，1 右 */
  sig(g, x, y, s, d, col, glow) { g.save(); g.translate(x, y); g.scale(d * s / 40, s / 40); P2.poly(g, [[20, 0], [1, -17], [1, -7.5], [-18, -7.5], [-18, 7.5], [1, 7.5], [1, 17]]); g.fillStyle = col; if (glow !== 0) { g.shadowColor = col; g.shadowBlur = glow || 14; } g.fill(); g.restore(); },
  pill(g, x, y, w, h, bg, line, lw, r) { P2.rr(g, x - w / 2, y - h / 2, w, h, r == null ? h / 2 : r); if (bg) { g.fillStyle = bg; g.fill(); } if (line) { g.strokeStyle = line; g.lineWidth = lw || 1.5; g.stroke(); } },
  /* 画一次存成小图，以后每帧只贴图：指针、带光晕的大数字都这样，省时间 */
  spr(id, k, w, h, f) { let c = P2.box[id]; if (!c) { c = P2.box[id] = document.createElement('canvas'); c.k = null; } if (c.k !== k) { c.width = Math.ceil(w); c.height = Math.ceil(h); c.k = k; const g = c.getContext('2d'); f(g); } return c; },
  box: {}, flush() { P2.box = {}; },
  big(g, id, s, x, y, size, col, o) { const w = (o && o.max || size * 2.2) + 70, h = size * 1.35 + 50, c = P2.spr(id, s + col, w, h, q => P2.t(q, s, w / 2, h / 2, size, col, Object.assign({}, o, {a: 'c'}))); g.drawImage(c, Math.round(x - c.width / 2), Math.round(y - c.height / 2)); },
  /* 指针：f 在一张小图上画一根朝上的针，圆心在 (w/2, len+20) */
  needle(g, id, cx, cy, a, len, w, k, f) { const c = P2.spr(id, k, w, len + 40, q => { q.translate(w / 2, len + 20); f(q); }); g.save(); g.translate(cx, cy); g.rotate(a * RAD); g.drawImage(c, -w / 2, -len - 20); g.restore(); },
  /* 坡度、侧倾：窗口两边的弧形刻度 */
  tilt(g, D, o) {
    const cx = o.x, cy = o.y, r = o.r, c = o.col, dx = o.dx; g.lineWidth = 2; for (const s of [-1, 1]) { g.strokeStyle = P2.rgba(c, .5); g.beginPath(); for (let i = -4; i <= 4; i++) { const b = 90 * s + i * 7, u = P2.xy(cx, cy, r, b), w = P2.xy(cx, cy, r + (i % 2 ? 8 : 15), b); g.moveTo(u[0], u[1]); g.lineTo(w[0], w[1]); } g.stroke(); const k = Math.max(-40, Math.min(40, s < 0 ? D.pitchF : D.rollF)); P2.turn(g, cx, cy, 90 * s + k * .7, () => { g.fillStyle = o.hot; P2.poly(g, [[0, -r + 2], [-7, -r + 15], [7, -r + 15]]); g.fill(); }); }
    [['坡度', D.pitch, D.pitchF, cx - dx], ['侧倾', D.roll, D.rollF, cx + dx]].forEach(q => { P2.t(g, q[0], q[3], cy - 22, o.small || 16, P2.rgba(c, .8), o); P2.t(g, q[1] == null ? '--' : (Math.round(q[2]) > 0 ? '+' : '') + Math.round(q[2]) + '°', q[3], cy + 4, o.size || 30, c, o); });
  },
  /* 机械里程表那样的滚轮数字 */
  drum(g, v, x, y, n, w, h, o) {
    const x0 = x - n * w / 2, f = v == null ? 0 : Math.max(0, v); g.save(); P2.rr(g, x0 - 3, y - h / 2 - 3, n * w + 6, h + 6, 4); g.fillStyle = o.edge || '#050505'; g.fill(); g.beginPath(); g.rect(x0, y - h / 2, n * w, h); g.clip();
    for (let i = 0; i < n; i++) { const p = Math.pow(10, n - 1 - i), q = f / p, d = Math.floor(q) % 10, lo = f % p / p, k = i === n - 1 ? (o.roll ? q - Math.floor(q) : 0) : o.roll && lo > 1 - 1 / p ? (lo - (1 - 1 / p)) * p : 0, xx = x0 + i * w; g.fillStyle = P2.lg(g, 0, y - h / 2, 0, y + h / 2, o.bg || ['#0c0c0c', '#2b2b2b', '#0c0c0c']); g.fillRect(xx + .6, y - h / 2, w - 1.2, h); if (v == null) { P2.t(g, '-', xx + w / 2, y, h * .7, o.col, o); continue; } P2.t(g, d, xx + w / 2, y + 1 - k * h, h * .82, o.col, o); if (k > 0) P2.t(g, (d + 1) % 10, xx + w / 2, y + 1 + (1 - k) * h, h * .82, o.col, o); } g.restore();
  },
  /* 四个胎：车在中间，压力在两边 */
  tyres(g, D, x, y, o) { const c = o.col, W = o.w || 74, H = o.h || 40; P2.rr(g, x - 15, y - H * .92, 30, H * 1.84, 11); g.strokeStyle = o.line || P2.rgba(c, .5); g.lineWidth = 2; g.stroke(); g.beginPath(); g.moveTo(x - 10, y - H * .35); g.quadraticCurveTo(x, y - H * .5, x + 10, y - H * .35); g.moveTo(x - 10, y + H * .45); g.lineTo(x + 10, y + H * .45); g.stroke();
    D.tyre.forEach((q, i) => { const s = i % 2 ? 1 : -1, yy = y + (i < 2 ? -1 : 1) * H * .55, k = q.bad ? o.bad || '#ff5a4a' : c; P2.rr(g, x + s * 18 - 4, yy - 10, 8, 20, 3); g.fillStyle = q.bad ? k : o.wheel || P2.rgba(c, .7); g.fill(); P2.t(g, q.p == null ? '--' : q.p.toFixed(1), x + s * 29, yy - (o.temp ? 6 : 0), o.size || 21, k, {a: s > 0 ? 'l' : 'r', f: o.f, w: o.fw}); if (o.temp) P2.t(g, q.t == null ? '' : q.t + '°', x + s * 29, yy + 12, (o.size || 21) * .68, o.dim || P2.rgba(c, .6), {a: s > 0 ? 'l' : 'r', f: o.f}); }); }
};

/* 淡化单个区域。普通区域直接画，只对带效果的区域复用一张临时画布，
   以免 destination-in 同时擦掉相邻区域。视频和车模不进这张画布。 */
const ZoneFX = (function () {
  let buf = null, dest = null;
  const alpha = z => z && z.opacity != null ? Math.min(100, Math.max(0, z.opacity)) / 100 : 1;
  const edge = z => Math.min(z.w, z.h) * Math.max(0, Math.min(50, z.feather || 0)) / 100;
  function begin(g, z) {
    if (!z.feather && alpha(z) === 1) return g;
    if (!buf) buf = document.createElement('canvas');
    if (buf.width !== z.w) buf.width = z.w;
    if (buf.height !== z.h) buf.height = z.h;
    const c = buf.getContext('2d');
    c.clearRect(0, 0, z.w, z.h);
    c.save(); c.translate(-z.x, -z.y);
    dest = g;
    return c;
  }
  function end(c, z) {
    if (!dest || c.canvas !== buf) return c;
    const g = dest, f = edge(z);
    dest = null;
    c.restore();
    if (f > 0) {
      c.save(); c.globalCompositeOperation = 'destination-in';
      for (let i = 0; i < 2; i++) {
        const k = f / (i ? z.h : z.w);
        const grad = c.createLinearGradient(0, 0, i ? 0 : z.w, i ? z.h : 0);
        grad.addColorStop(0, 'transparent'); grad.addColorStop(k, '#000');
        grad.addColorStop(1 - k, '#000'); grad.addColorStop(1, 'transparent');
        c.fillStyle = grad; c.fillRect(0, 0, z.w, z.h);
      }
      c.restore();
    }
    g.save(); g.globalAlpha *= alpha(z); g.drawImage(buf, z.x, z.y); g.restore();
    return g;
  }
  function style(el, z) {
    const f = z ? edge(z) : 0;
    el.style.opacity = '' + alpha(z);
    const grad = (dir, n) => 'linear-gradient(to ' + dir + ',transparent,#000 ' + n + '%,#000 ' + (100 - n) + '%,transparent)';
    el.style.webkitMaskImage = f ? grad('right', 100 * f / z.w) + ',' + grad('bottom', 100 * f / z.h) : 'none';
    el.style.webkitMaskComposite = f ? 'source-in' : '';
  }
  return {begin, end, style};
})();
