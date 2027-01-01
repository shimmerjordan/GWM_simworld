/* 压在整屏背景上的三套表：armor 机甲框，ring 红圈表，arc 大弧表。自选背景也能换着用。
   base 画不变的底子，slow 画慢变的字，fast(c) 交回会动的几小块（见 stage.js）；c 是颜色。位置都避开原厂的指示灯。 */
'use strict';
const SKINS = {};
const K2 = {
  tech: (o) => Object.assign({f: F.tech}, o), orb: (o) => Object.assign({f: F.orb}, o),
  /* 切角的框，四个角各切多少：左上、右上、右下、左下 */
  cut(g, x, y, w, h, a, b, c, d) { P2.poly(g, [[x + a, y], [x + w - b, y], [x + w, y + b], [x + w, y + h - c], [x + w - c, y + h], [x + d, y + h], [x, y + h - d], [x, y + a]]); },
  /* 斜条：从 k0 到 k1（都是 0 到 1）那几格，一笔画完 */
  hatch(g, x, y, w, h, n, sk, k0, k1, col, gap) { const s = w / n, t = s * (gap == null ? .42 : gap); let any = false; g.beginPath(); for (let i = 0; i < n; i++) { const m = (i + .5) / n; if (m < k0 || m > k1) continue; const a = x + s * i; g.moveTo(a + sk, y); g.lineTo(a + s - t + sk, y); g.lineTo(a + s - t, y + h); g.lineTo(a, y + h); g.closePath(); any = true; } if (any) { g.fillStyle = col; g.fill(); } },
  /* 三道斜杠 */
  slash(g, x, y, w, h, col, n) { g.fillStyle = col; for (let i = 0; i < (n || 3); i++) { const a = x + i * w * 1.55; P2.poly(g, [[a + h * .42, y], [a + h * .42 + w, y], [a + w, y + h], [a, y + h]]); g.fill(); } },
  /* 动力表上 −60 到 150 的位置换成 0 到 1 */
  pos: p => (Math.max(-60, Math.min(150, p)) + 60) / 210,
  air: D => D.out != null ? '车外 ' + Math.round(D.out) + '°' : D.cabin != null ? '车内 ' + Math.round(D.cabin) + '°' : D.date,
  /* 开机时表走一个来回，数字不跟着走 */
  sweep: (k, S) => S.sweep > 0 ? Math.max(k, S.sweep) : k,
  rpm: D => D.rpmEst == null ? '--' : '' + D.rpmEst,
  /* 小格子里放转速。大表已经是转速时放油门，没有油门就放电功率 */
  side(D) {
    if (D.pw.id !== 'rpm') return {name: D.rpmReal ? '转速' : '估算转速', u: 'rpm', text: K2.rpm(D), k: Math.min(1, (D.rpmEst || 0) / 6000)};
    return D.pedal != null ? {name: '油门', u: '%', text: P2.n(D.pedalF), k: D.pedalF / 100} : {name: '电功率', u: 'kW', text: D.pwr == null ? '--' : P2.n(D.pwrF), k: Math.min(1, Math.abs(D.pwrF) / 150)};
  },
  /* 小格子里会动的那块：一个数，底下一条斜格 */
  little(id, x, y, w, n, ty, tx, col, o) { const q = Object.assign({x: 1010, size: 30, max: 100}, o), lit = k => Math.round(k * n); return {box: [x - 4, ty - 22, w + 10, y + 10 - ty + 22], key: D => { const s = K2.side(D); return s.text + '|' + (s.k > .01 ? lit(s.k) : 0); }, draw(g, D, S) { const s = K2.side(D), k = K2.sweep(s.k, S); P2.big(g, id, s.text, q.x, ty, q.size, tx, K2.tech({max: q.max, italic: q.italic})); if (k > .01) K2.hatch(g, x, y, w, 7, n, 2, 0, k, col); }}; },
  /* 最下面一排：电、油、挡位、总里程。f 是字体 */
  foot(g, D, c, f) {
    const o = {f, a: 'l', line: ['rgba(0,0,0,.55)', 4]}, one = (x, ic, v, km, col) => { const hot = v != null && v <= 10; P2.icon(g, ic, x, 612, 27, hot ? c.rd : c.tx, {lw: 2}); const w = P2.t(g, P2.n(v) + '%', x + 22, 612, 23, hot ? c.rd : col, o); P2.t(g, P2.n(km) + ' km', x + 32 + w, 612, 21, c.tx, Object.assign({}, o, {max: 104})); P2.rr(g, x + 22, 629, 168, 5, 2.5); g.fillStyle = 'rgba(255,255,255,.22)'; g.fill(); if (v > 0) { P2.rr(g, x + 22, 629, Math.max(5, 168 * Math.min(1, v / 100)), 5, 2.5); g.fillStyle = hot ? c.rd : col; g.fill(); } };
    g.globalAlpha = D.live ? 1 : .6; one(286, 'batt', D.soc, D.ev, c.ok); one(508, 'fuel', D.fuel, D.dte, c.fu); g.globalAlpha = 1;
    ['P', 'R', 'N', 'D'].forEach((q, i) => { const on = D.gear === q || q === 'D' && D.gear === 'M', x = 1194 + i * 50; P2.t(g, on && D.gear === 'M' ? 'M' : q, x, on ? 611 : 614, on ? 46 : 27, on ? q === 'R' ? c.rd : c.tx : 'rgba(255,255,255,.55)', {f, line: ['rgba(0,0,0,.55)', on ? 5 : 3]}); if (on && D.gearN) P2.t(g, D.gearN, x + 27, 622, 24, c.ac, {f: F.tech, line: ['rgba(0,0,0,.6)', 3]}); });
    P2.t(g, '总里程', 1412, 614, 21, c.tx, {a: 'l', line: ['rgba(0,0,0,.55)', 4]}); P2.t(g, P2.n(D.odo) + ' km', 1650, 614, 24, c.tx, {f, a: 'r', max: 166, line: ['rgba(0,0,0,.55)', 4]});
  },
  /* 上面中间：时间、温度，有导航时中间是转向。x0、x1 是时间和温度的位置 */
  head(g, D, S, c, f, x0, x1, xn) {
    const o = {f, line: ['rgba(0,0,0,.55)', 4]}; if (S.mapped) return; P2.t(g, D.clock, x0, 170, 31, c.tx, o); if (x1) P2.t(g, K2.air(D), x1, 170, 25, c.tx, {line: ['rgba(0,0,0,.55)', 4], max: 150});
    const n = S.nav(); if (n) { const x = xn || 960; P2.pill(g, x, 172, 268, 62, c.bg, P2.rgba(c.ac, .75), 2, 12); P2.arrow(g, n.icon, x - 100, 172, 44, c.ac); P2.t(g, P2.dist(n.dist), x - 66, n.road ? 159 : 172, 28, c.tx, {f: F.tech, a: 'l'}); if (n.road) P2.t(g, n.road, x - 66, 187, 20, c.tx, {a: 'l', max: 184}); }
  },
  warn(g, D, S, c, x, y) { if (!D.warn.length) return; const t = D.warn.slice(0, 3).join('   '), w = Math.min(560, P2.w(g, t, 23) + 86); P2.pill(g, x, y, w, 42, 'rgba(150,16,8,.86)', '#ffb0a4', 1.5, 8); P2.icon(g, 'warn', x - w / 2 + 28, y - 1, 24, '#fff'); P2.t(g, t, x + 14, y + 1, 23, '#fff', {max: w - 70}); },
  /* 越野时：坡度、侧倾、三把锁 */
  trail(g, D, S, c, x, y) { if (S.mapped || !(D.off || D.four === '4L')) return; P2.pill(g, x, y, 470, 44, c.bg, P2.rgba(c.ac, .5), 1.5, 10); P2.t(g, '坡度 ' + (D.pitch == null ? '--' : Math.round(D.pitchF) + '°'), x - 172, y + 1, 21, c.tx, {max: 100}); P2.t(g, '侧倾 ' + (D.roll == null ? '--' : Math.round(D.rollF) + '°'), x - 64, y + 1, 21, c.tx, {max: 100}); [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((k, i) => { P2.pill(g, x + 40 + i * 66, y, 58, 30, k[1] ? P2.rgba(c.ac, .32) : 'rgba(255,255,255,.08)', k[1] ? c.ac : 'rgba(255,255,255,.3)', 1.5, 6); P2.t(g, k[0] + (k[1] ? '锁' : ''), x + 40 + i * 66, y + 1, 19, k[1] ? c.tx : c.dm); }); }
};

/* ---------------------------------------------------------------- 机甲框 */
SKINS.armor = {
  name: '机甲框', need: ['rpm', 'pedal', 'tilt'], window: {x: 622, y: 132, w: 676, h: 440}, pal: {tx: '#f3fbff', dm: '#93b6c8', ac: '#7fe9ff', a2: '#ffab2e', ok: '#5cf0b0', fu: '#5cc8ff', rd: '#ff5442', bg: 'rgba(5,14,24,.78)'},
  L: [206, 262, 398, 206], R: [1316, 262, 398, 206],
  box(g, c, x, y, w, h, k) { K2.cut(g, x, y, w, h, k, k * .5, k, k * .5); g.fillStyle = P2.lg(g, x, y, x, y + h, ['rgba(4,12,22,.86)', 'rgba(9,26,42,.72)']); g.fill(); g.lineWidth = 2; g.strokeStyle = P2.rgba(c.ac, .55); g.stroke(); g.beginPath(); g.moveTo(x, y + k + 16); g.lineTo(x, y + k); g.lineTo(x + k, y); g.lineTo(x + k + 40, y); g.lineWidth = 4; g.strokeStyle = c.tx; g.stroke(); },
  base(g, D, S, c) {
    const A = this; g.fillStyle = P2.lg(g, 0, 0, 0, 200, ['rgba(2,8,16,.72)', 'rgba(2,8,16,.28)', 'rgba(2,8,16,0)']); g.fillRect(0, 0, 1920, 200); g.fillStyle = P2.lg(g, 0, 545, 0, 720, ['rgba(2,8,16,0)', 'rgba(2,8,16,.74)', 'rgba(2,8,16,.92)']); g.fillRect(0, 545, 1920, 175);
    for (const [x, y, w] of [[256, 152, 304], [226, 203, 334], [1360, 152, 304], [1360, 203, 334]]) A.box(g, c, x, y, w, 43, 11); for (const x of [252, 1316]) { K2.cut(g, x, 476, 352, 42, 0, 0, 12, 12); g.fillStyle = 'rgba(4,12,22,.82)'; g.fill(); g.lineWidth = 1.5; g.strokeStyle = P2.rgba(c.ac, .4); g.stroke(); g.fillStyle = P2.rgba(c.ac, .35); g.fillRect(x + 175, 485, 1.5, 24); }
    for (const [b, a, e] of [[A.L, '车速', 'SPEED'], [A.R, D.pw.name, 'POWER']]) { const [x, y, w, h] = b; A.box(g, c, x, y, w, h, 20); P2.t(g, a, x + 34, y + 26, 25, c.tx, {a: 'l'}); P2.t(g, e, x + w - 74, y + 27, 22, c.ok, K2.tech({a: 'r', ls: 1})); K2.slash(g, x + w - 62, y + 13, 7, 22, c.a2, 4); g.fillStyle = P2.rgba(c.ac, .35); g.fillRect(x + 22, y + 46, w - 44, 1.5); K2.hatch(g, x + 24, y + 162, w - 50, 20, 46, 6, 0, 1, 'rgba(150,190,210,.26)'); }
    P2.t(g, 'km/h', A.L[0] + 338, A.L[1] + 116, 30, c.ok, K2.tech()); [0, 60, 120, 180, 240].forEach((v, i) => P2.t(g, v, A.L[0] + 27 + 344 * i / 4, A.L[1] + 194, 17, i > 2 ? c.a2 : c.tx, K2.tech())); D.pw.marks.forEach((v, i) => P2.t(g, v, A.R[0] + 27 + 344 * i / 7, A.R[1] + 194, 17, i < 2 ? c.ok : i > 5 ? c.a2 : c.tx, K2.tech())); P2.t(g, D.pw.u, A.R[0] + 338, A.R[1] + 116, 30, c.ok, K2.tech({max: 60}));
    if (!S.mapped) for (const x of [674, 1120]) A.box(g, c, x, 149, 132, 42, 10); A.box(g, c, 772, 588, 376, 50, 12); P2.t(g, K2.side(D).name, 806, 607, 21, c.tx, {a: 'l'}); P2.t(g, K2.side(D).u, 1096, 608, 21, c.a2, K2.tech()); K2.hatch(g, 806, 624, 310, 7, 50, 2, 0, 1, 'rgba(150,190,210,.28)');
    P2.t(g, '电池电压', 280, 175, 21, c.tx, {a: 'l'}); P2.t(g, '驾驶模式', 252, 226, 21, c.tx, {a: 'l'}); P2.t(g, '电池电流', 1384, 175, 21, c.tx, {a: 'l'}); P2.t(g, '混动', 1384, 226, 21, c.tx, {a: 'l'}); for (const x of [384, 1488]) K2.hatch(g, x, 165, 56, 17, 8, 3, 0, 1, P2.rgba(c.ok, .55)); [['左前', 274], ['左后', 448], ['右前', 1338], ['右后', 1512]].forEach(q => P2.t(g, q[0], q[1], 498, 20, c.dm, {a: 'l'}));
  },
  slow(g, D, S, c) {
    const v = K2.tech({a: 'r'}); P2.t(g, P2.n(D.volt) + ' V', 536, 175, 27, c.tx, v); P2.t(g, (D.mode || '--') + ' · ' + (D.four || '--'), 536, 226, 23, c.ac, {a: 'r', max: 180}); P2.t(g, P2.n(D.amp) + ' A', 1640, 175, 27, c.tx, v); P2.t(g, (D.hyb || '--') + ' · ' + (D.engOn ? '发动机在转' : '电驱动'), 1668, 226, 22, D.engOn ? c.a2 : c.ok, {a: 'r', max: 210});
    [[0, 420], [2, 594], [1, 1484], [3, 1658]].forEach(q => { const t = D.tyre[q[0]]; P2.t(g, t.p == null ? '--' : t.p.toFixed(1), q[1] - 42, 498, 26, t.bad ? c.rd : c.tx, v); P2.t(g, 'bar', q[1] - 6, 500, 16, c.ok, K2.tech({a: 'r'})); });
    K2.head(g, D, S, c, F.orb, 740, 1186); K2.foot(g, D, c, F.orb); K2.trail(g, D, S, c, 960, 556); K2.warn(g, D, S, c, 960, D.off ? 506 : 552);
  },
  fast(c) {
    const {L, R} = this, z = K2.pos(0), n = k => Math.round(k * 46), val = D => D.pw.on ? D.pw.p : 0, bar = (g, b, k0, k1, col) => K2.hatch(g, b[0] + 24, b[1] + 162, 348, 20, 46, 6, k0, k1, col);
    return [
      {box: [226, 306, 366, 142], key: D => [D.kmh, D.over, n(D.spdF / 240)].join(), draw(g, D, S) { bar(g, L, 0, K2.sweep(Math.min(1, D.spdF / 240), S), D.over ? c.rd : c.tx); P2.big(g, 'arS', D.kmh, L[0] + 172, L[1] + 104, 118, D.over ? c.rd : c.tx, K2.tech({max: 220})); }},
      {box: [1336, 306, 366, 142], key: D => [D.pw.text, n(K2.pos(val(D)))].join(), draw(g, D, S) { const p = val(D), k = K2.pos(p); if (S.sweep > 0) bar(g, R, 0, S.sweep, c.tx); else if (p < 0) bar(g, R, k - .005, z, c.ok); else if (p > .5) bar(g, R, z, k, p > 90 ? c.a2 : c.tx); P2.big(g, 'arP', D.pw.text, R[0] + 172, R[1] + 104, 106, p < 0 ? c.ok : c.tx, K2.tech({max: 220})); }},
      K2.little('arR', 806, 624, 310, 50, 607, c.tx, c.a2)
    ];
  }
};

/* ---------------------------------------------------------------- 红圈表 */
SKINS.ring = {
  name: '红圈表', need: ['rpm', 'pedal', 'tilt'], window: {x: 612, y: 132, w: 696, h: 440}, pal: {tx: '#ffffff', dm: 'rgba(255,255,255,.72)', ac: '#ff3b5c', a2: '#ff8a9c', ok: '#35e0a0', fu: '#58c4ff', rd: '#ff3a3a', bg: 'rgba(14,8,16,.80)'},
  C: [[383, 392], [1531, 392]], A0: -135, A1: 135,
  base(g, D, S, c) {
    const A = this; g.fillStyle = P2.lg(g, 0, 0, 0, 200, ['rgba(8,2,8,.74)', 'rgba(8,2,8,.30)', 'rgba(8,2,8,0)']); g.fillRect(0, 0, 1920, 200); g.fillStyle = P2.lg(g, 0, 555, 0, 720, ['rgba(8,2,8,0)', 'rgba(8,2,8,.78)', 'rgba(8,2,8,.94)']); g.fillRect(0, 555, 1920, 165);
    /* 两块斜的小牌子 */
    for (const x of [262, 1344]) { P2.poly(g, [[x + 22, 150], [x + 318, 150], [x + 296, 216], [x, 216]]); g.fillStyle = P2.lg(g, x, 0, x + 318, 0, ['rgba(12,6,14,.88)', 'rgba(38,10,24,.72)']); g.fill(); K2.slash(g, x + 2, 153, 9, 26, c.ac); g.fillStyle = c.ac; g.fillRect(x + 50, 183, 252, 2); }
    A.C.forEach((q, s) => { const [x, y] = q; g.beginPath(); g.arc(x, y, 168, 0, TAU); g.fillStyle = P2.rg(g, x, y - 20, 20, 170, ['rgba(26,12,22,.90)', 'rgba(12,6,14,.88)']); g.fill(); g.lineWidth = 3.5; g.strokeStyle = 'rgba(255,255,255,.92)'; g.stroke(); P2.arc(g, x, y, 156, A.A0, A.A1, 12, 'rgba(255,59,92,.24)');
      if (s) { const z = A.A0 + 270 * K2.pos(0); P2.arc(g, x, y, 156, A.A0, z, 12, 'rgba(53,224,160,.30)'); P2.ticks(g, x, y, 138, 148, A.A0, A.A1, 35, 1.6, 'rgba(255,255,255,.7)', 5); P2.ticks(g, x, y, 132, 148, A.A0, A.A1, 7, 3, '#fff'); P2.nums(g, x, y, 112, A.A0, A.A1, D.pw.marks, 20, i => i < 2 ? c.ok : i > 5 ? c.ac : c.tx, K2.tech()); }
      else { P2.ticks(g, x, y, 138, 148, A.A0, A.A1, 48, 1.6, 'rgba(255,255,255,.7)', 6); P2.ticks(g, x, y, 132, 148, A.A0, A.A1, 8, 3, '#fff'); P2.nums(g, x, y, 112, A.A0, A.A1, [0, 30, 60, 90, 120, 150, 180, 210, 240], 20, i => i > 5 ? c.ac : c.tx, K2.tech()); }
      P2.t(g, s ? D.pw.name : '车速', x, y - 56, 20, c.tx); P2.t(g, s ? D.pw.u : 'km/h', x, y + 56, 22, c.tx, K2.tech()); K2.slash(g, x - 27, y + 80, 10, 15, c.ac); P2.t(g, s ? 'POWER' : 'SPEED', x, y + 112, 17, c.tx, K2.tech({ls: 1})); });
    P2.poly(g, [[790, 588], [1140, 588], [1124, 638], [774, 638]]); g.fillStyle = 'rgba(14,8,16,.86)'; g.fill(); g.fillStyle = c.ac; g.fillRect(790, 587, 120, 3); P2.t(g, K2.side(D).name, 806, 608, 21, c.tx, {a: 'l'}); P2.t(g, K2.side(D).u, 1096, 609, 21, c.ac, K2.tech()); K2.hatch(g, 800, 625, 318, 7, 54, 2, 0, 1, 'rgba(255,255,255,.24)');
  },
  slow(g, D, S, c) {
    const L = {a: 'l'}, v = {a: 'r', f: F.tech}; P2.t(g, '驾驶模式', 324, 167, 20, c.dm, L); P2.t(g, (D.mode || '--') + ' · ' + (D.four || '--'), 552, 167, 22, c.tx, {a: 'r', max: 140}); P2.t(g, '电池', 306, 201, 20, c.dm, L); P2.t(g, P2.n(D.volt) + ' V   ' + P2.n(D.amp) + ' A', 548, 201, 23, c.tx, v);
    P2.t(g, '本次行程', 1406, 167, 20, c.dm, L); P2.t(g, P2.n(D.trip, 1) + ' km', 1634, 167, 23, c.tx, v); P2.t(g, '混动', 1388, 201, 20, c.dm, L); P2.t(g, (D.hyb || '--') + ' · ' + (D.engOn ? '发动机在转' : '电驱动'), 1630, 201, 20, D.engOn ? c.a2 : c.ok, {a: 'r', max: 180});
    K2.head(g, D, S, c, F.orb, 740, 1186); K2.foot(g, D, c, F.orb); const off = D.off || D.four === '4L', y = off ? 496 : 544; if (!S.mapped) { P2.poly(g, [[790, y], [1140, y], [1128, y + 36], [778, y + 36]]); g.fillStyle = 'rgba(14,8,16,.80)'; g.fill(); ['左前', '右前', '左后', '右后'].forEach((n, i) => { const t = D.tyre[i], x = 800 + i * 84; P2.t(g, n, x, y + 19, 17, c.dm, {a: 'l'}); P2.t(g, t.p == null ? '--' : t.p.toFixed(1), x + 40, y + 19, 21, t.bad ? c.rd : c.tx, {a: 'l', f: F.tech}); }); } K2.trail(g, D, S, c, 960, 556); K2.warn(g, D, S, c, 960, off ? 462 : 512);
  },
  fast(c) {
    const {C, A0} = this, z = K2.pos(0), dg = x => A0 + 270 * x, pin = (g, q, a) => P2.needle(g, 'rgN', q[0], q[1], a, 166, 40, c.ac, x => { x.shadowColor = '#ff3b5c'; x.shadowBlur = 10; x.fillStyle = '#fff'; P2.poly(x, [[0, -128], [-9, -164], [9, -164]]); x.fill(); });
    return [
      {box: [203, 212, 360, 360], key: D => [D.kmh, D.over, P2.step(dg(Math.min(1, D.spdF / 240)), .25)].join(), draw(g, D, S) { const k = K2.sweep(Math.min(1, D.spdF / 240), S), [x, y] = C[0]; if (k > .003) P2.arc(g, x, y, 156, A0, dg(k), 12, D.over ? '#ffd0c8' : c.ac); pin(g, C[0], dg(k)); P2.big(g, 'rgS', D.kmh, x, y + 4, 88, D.over ? '#ff8a7a' : c.tx, K2.tech({max: 170})); }},
      {box: [1351, 212, 360, 360], key: D => [D.pw.text, D.pw.on && P2.step(dg(K2.pos(D.pw.p)), .25)].join(), draw(g, D, S) { const p = D.pw.on ? D.pw.p : 0, q = S.sweep > 0 ? S.sweep : K2.pos(p), [x, y] = C[1]; if (Math.abs(q - z) > .004) P2.arc(g, x, y, 156, dg(z), dg(q), 12, q < z ? c.ok : c.ac); pin(g, C[1], dg(q)); P2.big(g, 'rgP', D.pw.text, x, y + 4, 82, p < 0 ? c.ok : c.tx, K2.tech({max: 170})); }},
      K2.little('rgR', 800, 625, 318, 54, 608, c.tx, c.ac)
    ];
  }
};

/* ---------------------------------------------------------------- 大弧表 */
SKINS.arc = {
  name: '大弧表', need: ['rpm', 'pedal', 'tilt'], window: {x: 1024, y: 150, w: 646, h: 420}, pal: {tx: '#f4fbff', dm: '#9db4d8', ac: '#25d8ff', a2: '#ff4f9a', a3: '#e8f03c', ok: '#5dff9a', fu: '#ffd84a', rd: '#ff4a5e', bg: 'rgba(6,8,26,.82)', tag: '#8dff3a'},
  N: 96, P: [[222, 524], [238, 346], [470, 296], [1000, 274]], pts: null,
  /* 弧上第 t 处的点和朝外的方向 */
  on(t) { const P = this.P, u = 1 - t, b = [u * u * u, 3 * u * u * t, 3 * u * t * t, t * t * t], d = [-3 * u * u, 3 * u * u - 6 * u * t, 6 * u * t - 3 * t * t, 3 * t * t]; let x = 0, y = 0, a = 0, e = 0; for (let i = 0; i < 4; i++) { x += b[i] * P[i][0]; y += b[i] * P[i][1]; a += d[i] * P[i][0]; e += d[i] * P[i][1]; } const l = Math.sqrt(a * a + e * e); return [x, y, e / l, -a / l]; },
  /* 按弧长等分，格子才一样宽 */
  walk() { if (this.pts) return this.pts; const M = 400, s = [0], q = []; let o = this.on(0); for (let i = 1; i <= M; i++) { const n = this.on(i / M); s.push(s[i - 1] + Math.sqrt((n[0] - o[0]) * (n[0] - o[0]) + (n[1] - o[1]) * (n[1] - o[1]))); o = n; } const cut = k => { const w = k * s[M]; let i = 1; while (i < M && s[i] < w) i++; return this.on((i - 1 + (w - s[i - 1]) / (s[i] - s[i - 1] || 1)) / M); }; for (let i = 0; i <= this.N * 2; i++) q.push(cut(i / this.N / 2)); return this.pts = q; },
  spot(k) { const q = this.walk(), i = Math.max(0, Math.min(this.N * 2, Math.round(k * this.N * 2))); return q[i]; },
  band(g, k0, k1, w0, w1, col) { const q = this.walk(); let any = false; g.beginPath(); for (let i = 0; i < this.N; i++) { const m = (i + .5) / this.N; if (m < k0 || m > k1) continue; const a = q[i * 2], b = q[i * 2 + 1]; g.moveTo(a[0] + a[2] * w0, a[1] + a[3] * w0); g.lineTo(a[0] + a[2] * w1, a[1] + a[3] * w1); g.lineTo(b[0] + b[2] * w1, b[1] + b[3] * w1); g.lineTo(b[0] + b[2] * w0, b[1] + b[3] * w0); g.closePath(); any = true; } if (any) { g.fillStyle = col; g.fill(); } },
  base(g, D, S, c) {
    const A = this; g.fillStyle = P2.lg(g, 0, 0, 1240, 0, ['rgba(5,6,24,.90)', [.45, 'rgba(5,6,24,.72)'], [.78, 'rgba(5,6,24,.34)'], 'rgba(5,6,24,0)']); g.fillRect(0, 0, 1240, 720); g.fillStyle = P2.lg(g, 0, 0, 0, 190, ['rgba(4,4,18,.78)', 'rgba(4,4,18,.26)', 'rgba(4,4,18,0)']); g.fillRect(0, 0, 1920, 190); g.fillStyle = P2.lg(g, 0, 550, 0, 720, ['rgba(4,4,18,0)', 'rgba(4,4,18,.76)', 'rgba(4,4,18,.94)']); g.fillRect(0, 550, 1920, 170);
    const z = K2.pos(0); A.band(g, 0, z, -22, 16, 'rgba(60,140,255,.42)'); A.band(g, z, K2.pos(90), -22, 16, 'rgba(90,150,230,.28)'); A.band(g, K2.pos(90), 1, -22, 16, 'rgba(255,79,154,.36)'); const q = A.walk(); g.beginPath(); q.forEach((a, i) => { const x = a[0] + a[2] * 21, y = a[1] + a[3] * 21; i ? g.lineTo(x, y) : g.moveTo(x, y); }); g.lineWidth = 3; g.strokeStyle = P2.lg(g, 222, 0, 1000, 0, [c.ac, '#8fd8ff', c.a2]); g.stroke();
    D.pw.marks.forEach((v, i) => { const a = A.spot(i / 7), x = a[0] + a[2] * 46, y = a[1] + a[3] * 46; P2.t(g, v, x, y, 28, i < 2 ? c.ac : i > 5 ? c.a2 : c.tx, K2.tech({italic: 1})); });
    P2.poly(g, [[284, 150], [664, 150], [646, 188], [262, 188]]); g.fillStyle = P2.lg(g, 262, 0, 664, 0, [c.tag, [.8, '#c8ff3a'], '#ff4fa8']); g.fill(); g.fillStyle = 'rgba(5,6,24,.9)'; for (const x of [618, 632]) { P2.poly(g, [[x + 16, 150], [x + 20, 150], [x + 2, 188], [x - 2, 188]]); g.fill(); }
    for (const [x, t, u, k] of [[266, K2.side(D).name, K2.side(D).u, c.a2], [602, '电池', 'V · A', c.ac]]) { P2.poly(g, [[x + 14, 500], [x + 312, 500], [x + 298, 566], [x, 566]]); g.fillStyle = 'rgba(8,12,38,.78)'; g.fill(); g.fillStyle = k; g.fillRect(x + 14, 499, 96, 3); P2.t(g, t, x + 28, 520, 20, c.dm, {a: 'l'}); P2.t(g, u, x + 288, 521, 18, k, K2.tech({a: 'r'})); K2.hatch(g, x + 16, 553, 278, 7, 48, 2, 0, 1, 'rgba(150,180,255,.24)'); }
    P2.t(g, 'km/h', 690, 446, 38, c.ac, K2.tech({italic: 1, a: 'l'})); P2.poly(g, [[704, 330], [962, 330], [946, 374], [688, 374]]); g.fillStyle = 'rgba(8,12,38,.78)'; g.fill(); g.lineWidth = 2; g.strokeStyle = P2.rgba(c.ac, .7); g.stroke(); P2.icon(g, 'bolt', 722, 352, 25, c.ac); P2.t(g, D.pw.name, 740, 353, 21, c.tx, {a: 'l'}); P2.t(g, D.pw.u, 932, 354, 20, c.ac, K2.tech({a: 'r'}));
  },
  slow(g, D, S, c) {
    P2.t(g, [D.mode || '--', D.four || '--', D.hyb || '--', K2.air(D)].join(' / '), 296, 170, 24, '#0b1410', {a: 'l', italic: 1, max: 316}); const v = K2.tech({a: 'r', italic: 1}); P2.t(g, P2.n(D.volt) + '  ' + P2.n(D.amp), 842, 536, 31, c.tx, v); if (D.soc != null) K2.hatch(g, 618, 553, 278, 7, 48, 2, 0, D.soc / 100, c.ac);
    K2.head(g, D, S, c, F.orb, 738, 0, 962); K2.foot(g, D, c, F.orb); if (!S.mapped) { P2.pill(g, 1160, 536, 252, 62, 'rgba(6,8,26,.70)', P2.rgba(c.ac, .35), 1.5, 10); const w = K2.tech({a: 'r'}); [[0, 1146, 522], [1, 1268, 522], [2, 1146, 550], [3, 1268, 550]].forEach(q => { const t = D.tyre[q[0]]; P2.t(g, ['左前', '右前', '左后', '右后'][q[0]], q[1] - 92, q[2], 19, c.dm, {a: 'l'}); P2.t(g, t.p == null ? '--' : t.p.toFixed(1), q[1], q[2], 22, t.bad ? c.rd : c.tx, w); }); }
    K2.trail(g, D, S, c, 1240, 478); K2.warn(g, D, S, c, 1330, D.off ? 426 : 478);
  },
  fast(c) {
    const A = this, z = K2.pos(0), h = K2.pos(90), at = D => K2.pos(D.pw.on ? D.pw.p : 0);
    return [
      {box: [186, 240, 824, 300], key: D => '' + Math.round(at(D) * this.N * 2), draw(g, D, S) { const k = S.sweep > 0 ? S.sweep : at(D); if (k < z - .004) A.band(g, k, z, -22, 16, c.ok); else if (k > z + .004) { A.band(g, z, Math.min(k, h), -22, 16, c.a3); if (k > h) A.band(g, h, k, -22, 16, c.a2); } const a = A.spot(k); g.beginPath(); g.moveTo(a[0] - a[2] * 28, a[1] - a[3] * 28); g.lineTo(a[0] + a[2] * 24, a[1] + a[3] * 24); g.lineWidth = 5; g.strokeStyle = '#fff'; g.stroke(); }},
      {box: [350, 318, 360, 180], key: D => D.kmh + D.over, draw(g, D) { P2.big(g, 'acS', D.kmh, 530, 408, 196, D.over ? c.rd : c.tx, K2.tech({max: 330, italic: 1})); }},
      {box: [828, 330, 88, 46], key: D => D.pw.text + (D.pw.p < 0), draw(g, D) { P2.big(g, 'acP', D.pw.text, 872, 353, 30, D.pw.p < 0 ? c.ok : c.tx, K2.tech({max: 70, italic: 1})); }},
      K2.little('acR', 282, 553, 278, 48, 535, c.tx, c.a2, {x: 484, size: 32, max: 120, italic: 1})
    ];
  }
};
/* 主题里用：把一套表和颜色拼成主题要的几个函数 */
const skinned = (id, col) => { const k = SKINS[id], c = Object.assign({}, k.pal, col || {}); return {window: k.window, need: k.need, base: (g, D, S) => k.base(g, D, S, c), slow: (g, D, S) => k.slow(g, D, S, c), fast: k.fast(c)}; };
