/* 越野：铸铝表圈、戈壁黄昏。带坡度、侧倾、三把锁 */
'use strict';
(function () {
  const L = [383, 356], R = [1531, 356], A0 = -135, A1 = 135, OR = '#ff9a2e', GR = '#4fd08a', RD = '#ff4b36', TX = '#eef2f4', DM = '#8f9aa3';
  const spd = v => A0 + Math.min(200, v) / 200 * 270, pw = v => A0 + (Math.max(-60, Math.min(150, v)) + 60) / 210 * 270;
  const needle = (g, id, c, a, col) => P2.needle(g, id, c[0], c[1], a, 178, 60, col, q => { q.shadowColor = col; q.shadowBlur = 16; q.fillStyle = col; P2.poly(q, [[-2.2, -176], [2.2, -176], [4.6, -121], [-4.6, -121]]); q.fill(); q.fill(); q.shadowBlur = 0; q.fillStyle = '#fff'; P2.poly(q, [[-.8, -174], [.8, -174], [1.3, -126], [-1.3, -126]]); q.fill(); });
  const WIN = [[700, 122], [1214, 122], [1312, 214], [1312, 470], [1232, 572], [682, 572], [602, 470], [602, 214]];
  Theme('offroad', {
    name: '越野', tip: '铸铝表圈、戈壁黄昏，带坡度和三把锁', color: '#ff9a2e', frame: 'frame.webp', scene: {x: 507, y: 60, w: 900, h: 560}, window: {x: 602, y: 122, w: 712, h: 450},
    car: {box: [602, 122, 712, 450], look: {sky: '#7b88a8', hor: '#e9cfae', gnd: '#6b4a34', key: '#ffe0bd', keyDir: [-.75, .45, .35], box: .8, g: [5, 0, 1, 0], c0: '#b06d3c', c1: '#6b3d20', c2: '#d79a62', fade: [5, 34, .55, .96], shadow: 1, other: '#8b8378'},
      cam: {drive: {pitch: .15, dist: 15, at: [0, 1.0, -3], fov: .53, hor: .46}, park: {hor: .45}}},
    props: {gap: 6, far: 90, dense: .7, fog: '#e8b487', haze: .8, list: [{u: 0, v: 0, w: 256, h: 256, m: 1.5, x: [4.4, 16], flip: 1}, {u: 256, v: 0, w: 256, h: 256, m: .9, x: [3.6, 14], flip: 1}, {u: 512, v: 0, w: 256, h: 256, m: 2.6, x: [7, 22], flip: 1}, {u: 768, v: 0, w: 256, h: 256, m: .7, x: [3.4, 12], flip: 1}]},
    base(g) {
      P2.segs(g, L[0], L[1], 172, 181, A0, pw(0), 14, .8, () => '#1d4b39'); P2.segs(g, L[0], L[1], 172, 181, pw(0), A1, 34, .8, (i, k) => k > .8 ? '#5a231b' : '#4b3417'); P2.segs(g, R[0], R[1], 172, 181, A0, A1, 50, .8, (i, k) => k > .6 ? '#5a231b' : '#4b3417');
      P2.ticks(g, L[0], L[1], 158, 169, A0, A1, 35, 1.4, 'rgba(255,255,255,.35)', 5); P2.ticks(g, L[0], L[1], 153, 169, A0, A1, 7, 3, TX); P2.ticks(g, R[0], R[1], 158, 169, A0, A1, 40, 1.4, 'rgba(255,255,255,.35)', 4); P2.ticks(g, R[0], R[1], 153, 169, A0, A1, 10, 3, TX);
      P2.nums(g, L[0], L[1], 139, A0, A1, ['60', '30', '0', '30', '60', '90', '120', '150'], 21, i => i < 2 ? GR : i > 5 ? RD : TX); P2.nums(g, R[0], R[1], 139, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200], 21, i => i > 5 ? '#ff8a72' : TX);
      P2.t(g, '充电', 299, 489, 15, GR); P2.t(g, '电功率 kW', 383, 503, 15, DM); P2.t(g, '车速', 1531, 503, 15, DM);
    },
    slow(g, D, S) {
      const dim = D.live ? 1 : .55, m = S.mapped;
      P2.t(g, D.gear ? D.gear + (D.gearN || '') : '--', 383, 330, 70, TX, {max: 150}); P2.t(g, D.mode || '驾驶模式', 383, 384, 22, D.off ? OR : TX, {max: 150}); P2.t(g, (D.four || '--') + ' · ' + (D.hyb || '--'), 383, 411, 18, GR, {max: 160}); if (D.engOn) P2.icon(g, 'eng', 383, 275, 24, OR); else P2.icon(g, 'bolt', 383, 275, 22, GR);
      P2.t(g, 'km/h', 1531, 385, 18, DM); P2.t(g, P2.n(D.odo) + ' km', 1531, 411, 18, TX, {max: 150}); P2.t(g, '本次 ' + P2.n(D.trip, 1), 1531, 432, 15, DM, {max: 130}); if (D.limit) P2.limit(g, D.limit, 1531, 276, 21);
      /* 窗口上沿：导航 */
      const n = S.nav(); g.save(); P2.poly(g, WIN); g.clip(); if (n && !m) { g.fillStyle = P2.lg(g, 0, 122, 0, 208, ['rgba(8,11,14,.82)', 'rgba(8,11,14,.6)', 'rgba(8,11,14,0)']); g.fillRect(602, 122, 712, 86); P2.arrow(g, n.icon, 806, 157, 42, OR); P2.t(g, P2.dist(n.dist), 840, 157, 32, TX, {a: 'l'}); P2.t(g, n.road, 952, 158, 25, TX, {a: 'l', max: 230}); }
      /* 窗口下沿：三把锁和模式，或者胎压 */
      if (!m) { g.fillStyle = P2.lg(g, 0, 490, 0, 572, ['rgba(8,11,14,0)', 'rgba(8,11,14,.55)']); g.fillRect(602, 490, 712, 82); } g.restore();
      const on = (x, t, v) => { P2.rr(g, x, 524, 104, 34, 8); g.fillStyle = 'rgba(9,13,16,.74)'; g.fill(); g.strokeStyle = v ? OR : 'rgba(255,255,255,.18)'; g.lineWidth = 1.4; g.stroke(); P2.t(g, t, x + 34, 542, 17, v ? OR : DM); P2.t(g, v ? '锁止' : '放开', x + 76, 542, 17, v ? OR : TX); };
      if (!m) { if (D.off || D.park || D.four === '4H' || D.four === '4L') { on(730, '前桥', D.lockF); on(842, '中央', D.lockC); on(954, '后桥', D.lockR); P2.rr(g, 1066, 524, 118, 34, 8); g.fillStyle = 'rgba(9,13,16,.74)'; g.fill(); P2.t(g, (D.mode || '--') + ' ' + (D.four || ''), 1125, 542, 18, GR, {max: 108}); } else P2.tyres(g, D, 1206, 512, {col: '#ffffff', size: 18, h: 34, line: 'rgba(255,255,255,.55)'}); }
      /* 下面三格 */
      const f = D.fuel, e = D.soc; g.globalAlpha = dim; P2.icon(g, 'fuel', 338, 617, 24, f != null && f <= 10 ? RD : OR); P2.bar(g, 358, 610, 150, 14, f / 100, f <= 10 ? RD : OR, 'rgba(255,255,255,.12)', {segs: 15, gap: 3, skew: 4}); P2.t(g, P2.n(f) + '%', 548, 617, 20, TX); P2.t(g, P2.n(D.dte) + ' km', 598, 617, 20, TX, {max: 62});
      P2.icon(g, 'batt', 1308, 617, 26, e != null && e <= 10 ? RD : GR); P2.bar(g, 1330, 610, 150, 14, e / 100, e <= 10 ? RD : GR, 'rgba(255,255,255,.12)', {segs: 15, gap: 3, skew: 4}); P2.t(g, P2.n(e) + '%', 1512, 617, 20, TX); P2.t(g, P2.n(D.ev) + ' km', 1562, 617, 20, TX, {max: 62}); g.globalAlpha = 1;
      if (D.warn.length) { P2.icon(g, 'warn', 700, 619, 22, RD); P2.t(g, D.warn.slice(0, 3).join('   '), 957, 620, 22, '#ffd9d2', {max: 470}); }
      else { P2.t(g, D.clock, 726, 620, 23, TX); P2.t(g, D.air, 806, 620, 19, DM, {max: 86}); P2.t(g, '总续航 ' + P2.n(D.range) + ' km', 957, 620, 22, TX); P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : '海拔 ' + P2.n(D.alt) + ' m', 1150, 620, 20, D.acc.on ? GR : DM); }
    },
    fast(g, D, S) {
      const p = D.pwrF, a = pw(p), z = pw(0), v = D.spdF; if (D.pwr != null) { if (p < 0) P2.segs(g, L[0], L[1], 172, 181, A0, z, 14, .8, (i, k) => A0 + (z - A0) * k >= a ? GR : 0); else P2.segs(g, L[0], L[1], 172, 181, z, A1, 34, .8, (i, k) => z + (A1 - z) * k <= a ? k > .8 ? RD : OR : 0); }
      P2.segs(g, R[0], R[1], 172, 181, A0, A1, 50, .8, (i, k) => k * 200 <= v ? k > .6 ? RD : OR : 0); needle(g, 'ofL', L, D.pwr == null ? z : a, p < 0 ? GR : OR); needle(g, 'ofR', R, spd(v), D.over ? RD : OR); P2.big(g, 'ofS', D.kmh, 1531, 340, 78, D.over ? '#ff6a52' : '#ffffff', {max: 150}); if (D.pwr != null) P2.t(g, Math.round(p), 383, 442, 19, p < 0 ? GR : DM);
      if (D.blink && D.turnL) P2.sig(g, 650, 157, 40, -1, GR); if (D.blink && D.turnR) P2.sig(g, 1264, 157, 40, 1, GR); if (S.mapped) return;
      if (S.view !== 'drive') P2.tilt(g, D, {x: 957, y: 340, r: 205, dx: 252, col: '#ffffff', hot: OR}); if (!S.nav()) P2.compass(g, D, 957, 158, 340, '#ffffff', OR, {size: 17});
    }
  });
})();
