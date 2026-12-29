/* 机甲：装甲板、六角仪表，窗口里是全息投影的车 */
'use strict';
(function () {
  const CY = '#5fe6ff', AM = '#ffab45', RD = '#ff4b38', TX = '#e6f7ff', DM = '#7f9aa8', GR = '#5cf0b0', T = {f: F.tech}, X = x => 1914 - x;
  const LU = [[560, 132], [516, 132], [424, 340], [470, 340]], LD = [[470, 372], [424, 372], [516, 580], [560, 580]], mir = q => [[X(q[1][0]), q[1][1]], [X(q[0][0]), q[0][1]], [X(q[3][0]), q[3][1]], [X(q[2][0]), q[2][1]]], RU = mir(LU), RL = mir(LD);
  /* 斜着的分段槽：从 from 端开始亮 k */
  const chan = (g, q, k, n, col, bg, top) => { const at = (a, b, t) => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t], sh = 5; for (let i = 0; i < n; i++) { const t0 = (i + .12) / n, t1 = (i + .88) / n, u = top ? [t0, t1] : [1 - t1, 1 - t0], l0 = at(q[1], q[2], u[0]), l1 = at(q[1], q[2], u[1]), r0 = at(q[0], q[3], u[0]), r1 = at(q[0], q[3], u[1]); g.beginPath(); g.moveTo(l0[0] + sh, l0[1]); g.lineTo(r0[0] - sh, r0[1]); g.lineTo(r1[0] - sh, r1[1]); g.lineTo(l1[0] + sh, l1[1]); g.closePath(); g.fillStyle = (i + .5) / n <= k ? typeof col === 'function' ? col(i / n) : col : bg; g.fill(); } };
  const hex = (x, y, r) => { const p = []; for (let i = 0; i < 6; i++) p.push([x + r * Math.cos(i * Math.PI / 3), y + r * Math.sin(i * Math.PI / 3)]); return p; }, OFF = 'rgba(95,230,255,.10)';
  Theme('mecha', {
    name: '机甲', tip: '装甲板和六角仪表，窗口里是全息投影的车', color: '#5fe6ff', frame: 'frame.webp', scene: {x: 507, y: 110, w: 900, h: 480}, window: {x: 532, y: 128, w: 850, h: 446},
    car: {box: [532, 128, 850, 446], look: {style: 'holo', line: '#62e6ff', fill: .9, sky: '#0a2a3a', hor: '#5fe6ff', gnd: '#04121a', g: [2, 0, 1.6, .55], c0: '#04141c', c1: '#3fc8ea', fade: [4, 26, .6, .75], shadow: .6, other: '#8ff0ff', beam: '#9ff2ff', glow: .9},
      cam: {drive: {pitch: .135, dist: 14.6, at: [0, 1.0, -3], fov: .53, hor: .43}, park: {hor: .42}}},
    base(g) {
      g.strokeStyle = 'rgba(95,230,255,.28)'; g.lineWidth = 1; for (const [x, y] of [[330, 208], [262, 356], [330, 504]]) for (const s of [0, 1]) { P2.poly(g, hex(s ? X(x) : x, y, 57)); g.stroke(); }
      P2.t(g, '驱动', 408, 262, 15, DM, T); P2.t(g, '回收', 408, 450, 15, DM, T); P2.t(g, '电量', X(408), 262, 15, DM, T); P2.t(g, '油量', X(408), 450, 15, DM, T);
    },
    slow(g, D, S) {
      const m = S.mapped, q = D.gear; g.save(); g.globalAlpha = D.live ? 1 : .6; chan(g, RU, D.soc / 100, 14, D.soc <= 10 ? RD : GR, OFF); chan(g, RL, D.fuel / 100, 14, D.fuel <= 10 ? RD : AM, OFF, true); g.restore();
      /* 六个格子 */
      P2.t(g, q ? q + (D.gearN || '') : '--', 330, 200, 58, q === 'R' ? RD : TX, {f: F.tech, glow: [CY, 12], max: 96}); P2.t(g, D.engOn ? '发动机运转' : '电驱动', 330, 240, 13, D.engOn ? AM : GR, {max: 90}); P2.t(g, D.mode || '--', 262, 342, 27, CY, {max: 98}); P2.t(g, D.hyb || '--', 262, 374, 19, TX, {max: 90}); P2.axle(g, 330, 497, .95, D, AM, '#0b1a22', '#4d6673'); P2.t(g, D.four || '--', 330, 545, 17, CY, T);
      if (D.limit) P2.limit(g, D.limit, X(330), 208, 38); else { P2.t(g, D.clock, X(330), 200, 32, TX, T); P2.t(g, D.date, X(330), 230, 15, DM); } P2.tyres(g, D, X(262), 356, {col: TX, size: 19, h: 36, f: F.tech, line: 'rgba(95,230,255,.6)', wheel: 'rgba(95,230,255,.8)', bad: RD}); const air = D.out != null ? D.out : D.cabin; if (air != null) { P2.t(g, Math.round(air) + '°', X(330), 490, 38, TX, T); P2.t(g, D.out != null ? '车外' : '车内', X(330), 522, 14, DM); } else { P2.t(g, P2.n(D.alt), X(330), 490, 32, TX, T); P2.t(g, '海拔 m', X(330), 522, 14, DM); }
      P2.t(g, P2.n(D.soc) + '%', X(378), 344, 30, GR, T); P2.t(g, P2.n(D.fuel) + '%', X(378), 374, 30, AM, T);
      /* 导航：窗口下沿 */
      const n = S.nav(); if (n && !m) { g.fillStyle = P2.lg(g, 700, 0, 1214, 0, ['rgba(3,14,20,0)', [.18, 'rgba(3,14,20,.78)'], [.82, 'rgba(3,14,20,.78)'], 'rgba(3,14,20,0)']); g.fillRect(700, 520, 514, 46); P2.arrow(g, n.icon, 818, 543, 36, AM); P2.t(g, P2.dist(n.dist), 846, 543, 30, TX, {f: F.tech, a: 'l'}); P2.t(g, n.road, 952, 543, 23, TX, {a: 'l', max: 210}); } else if (!m && D.off) { [['前桥', D.lockF], ['中央', D.lockC], ['后桥', D.lockR]].forEach((k, i) => { P2.pill(g, 847 + i * 110, 545, 100, 32, k[1] ? 'rgba(255,171,69,.25)' : 'rgba(3,14,20,.7)', k[1] ? AM : 'rgba(95,230,255,.35)', 1.5, 4); P2.t(g, k[0] + (k[1] ? ' 锁' : ' 开'), 847 + i * 110, 546, 18, k[1] ? AM : TX); }); }
      /* 底部三格 */
      const o = {f: F.tech, a: 'l'}; P2.icon(g, 'fuel', 286, 619, 20, AM); P2.t(g, '油续航', 304, 620, 16, DM, {a: 'l'}); P2.t(g, P2.n(D.dte) + ' km', 360, 620, 24, TX, o); P2.t(g, '本次 ' + P2.n(D.trip, 1), 536, 620, 18, DM, {max: 110}); P2.icon(g, 'batt', 1300, 619, 22, GR); P2.t(g, '电续航', 1320, 620, 16, DM, {a: 'l'}); P2.t(g, P2.n(D.ev) + ' km', 1376, 620, 24, TX, o); P2.t(g, P2.n(D.volt) + ' V', 1560, 620, 20, DM, T);
      if (D.warn.length) { P2.icon(g, 'warn', 742, 619, 20, RD); P2.t(g, D.warn.slice(0, 3).join('   '), 957, 620, 21, '#ffc0b6', {max: 400}); } else { P2.t(g, '总续航', 752, 620, 17, DM); P2.t(g, P2.n(D.range) + ' km', 830, 620, 25, TX, T); P2.t(g, 'ODO', 926, 620, 16, DM, T); P2.t(g, P2.n(D.odo), 992, 620, 23, TX, T); P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : D.clock, 1130, 620, 22, D.acc.on ? GR : TX, T); }
    },
    fast(g, D, S) {
      const p = D.pwr == null ? 0 : D.pwrF; chan(g, LU, Math.max(0, p) / 150, 20, k => k > .75 ? RD : k > .5 ? AM : CY, OFF); chan(g, LD, Math.max(0, -p) / 60, 20, GR, OFF, true); P2.t(g, D.pwr == null ? '--' : Math.round(p), 378, 348, 36, p < 0 ? GR : TX, T); P2.t(g, 'kW', 378, 376, 15, DM, T);
      P2.big(g, 'mcS', D.kmh, 957, 196, 104, D.over ? '#ff6a55' : '#eafcff', {f: F.tech, max: 230, glow: [D.over ? RD : CY, 22]}); if (!S.mapped) P2.t(g, 'km/h', 1096, 222, 20, CY, T);
      if (D.blink && D.turnL) P2.sig(g, 716, 190, 50, -1, GR); if (D.blink && D.turnR) P2.sig(g, 1198, 190, 50, 1, GR); if (S.mapped) return;
      /* 扫描线和框角 */
      const y = 150 + D.t * 60 % 400; g.fillStyle = P2.lg(g, 0, y - 40, 0, y, ['rgba(95,230,255,0)', 'rgba(95,230,255,.10)']); g.fillRect(600, y - 40, 714, 40); if (S.view === 'trail') P2.tilt(g, D, {x: 957, y: 370, r: 220, dx: 286, col: '#bff4ff', hot: AM, f: F.tech});
    }
  });
})();
