/* 霓虹：雨夜街道、灯管表圈 */
'use strict';
(function () {
  const L = [383, 356], R = [1531, 356], A0 = -135, A1 = 135, CY = '#35f0ff', PK = '#ff4fd0', VI = '#9d6bff', TX = '#f2f6ff', DM = '#9b93c8', GR = '#4dffb0', RD = '#ff3d5e', O = {f: F.orb}, E = {f: F.tech};
  const spd = v => A0 + Math.min(200, v) / 200 * 270, pw = v => A0 + (Math.max(-60, Math.min(150, v)) + 60) / 210 * 270, gl = (c, b) => ({f: F.orb, glow: [c, b || 12]});
  Theme('neon', {
    name: '霓虹', tip: '雨夜街道，灯管表圈', color: '#ff4fd0', frame: 'frame.webp', scene: {x: 0, y: 0}, window: {x: 640, y: 130, w: 634, h: 440},
    car: {box: [600, 118, 714, 470], look: {sky: '#2a1466', hor: '#ff58c8', gnd: '#0a1430', key: '#7fe9ff', keyDir: [-.6, .6, .5], box: 1.1, exposure: 1.1, g: [1, 0, 1, 0], c0: '#070818', c1: '#4ff2ff', c2: '#33383e', fade: [5, 24, .6, .8], shadow: .8, reflect: .34, other: '#3b3f77', beam: '#bfefff', glow: 1.2},
      cam: {drive: {pitch: .13, dist: 15, at: [0, 1.0, -3], fov: .54, hor: .49}, park: {hor: .48}}},
    props: {gap: 10, far: 90, dense: .7, fog: '#6a2a9a', haze: .7, list: [{u: 0, v: 0, w: 256, h: 256, m: 5.4, x: [6.4, 9], flip: 1}, {u: 256, v: 0, w: 256, h: 256, m: 3.4, x: [7, 11], flip: 1}, {u: 512, v: 0, w: 256, h: 256, m: 3.2, x: [7, 11], flip: 1}, {u: 768, v: 0, w: 256, h: 256, m: 2.4, x: [6.4, 10], flip: 1}]},
    base(g) {
      for (const [a, b] of [[262, 640], [668, 1246], [1274, 1652]]) { P2.rr(g, a + 7, 604, b - a - 14, 30, 8); g.fillStyle = 'rgba(5,4,20,.86)'; g.fill(); }
      P2.segs(g, L[0], L[1], 158, 184, A0, A1, 42, 1.6, () => 'rgba(80,120,255,.16)'); P2.segs(g, R[0], R[1], 158, 184, A0, A1, 40, 1.6, () => 'rgba(255,90,210,.14)');
      P2.nums(g, L[0], L[1], 138, A0, A1, ['60', '30', '0', '30', '60', '90', '120', '150'], 15, i => i < 2 ? GR : TX, O); P2.nums(g, R[0], R[1], 138, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200], 15, i => i > 5 ? '#ff9ad8' : TX, O); P2.t(g, 'kW', 383, 503, 17, DM, O); P2.t(g, 'km/h', 1531, 503, 17, DM, O);
    },
    slow(g, D, S) {
      const m = S.mapped, q = D.gear; P2.t(g, q ? q + (D.gearN || '') : '--', 383, 334, 56, TX, Object.assign({max: 150}, gl(q === 'R' ? RD : CY, 18))); P2.t(g, D.mode || '驾驶模式', 383, 382, 22, CY, {max: 150}); P2.t(g, (D.four || '--') + ' · ' + (D.hyb || '--'), 383, 408, 17, DM, {max: 150});
      if (D.limit) P2.limit(g, D.limit, 1531, 284, 20); P2.t(g, P2.n(D.odo) + ' km', 1531, 396, 15, TX, {f: F.orb, max: 160}); P2.t(g, '本次 ' + P2.n(D.trip, 1), 1531, 420, 16, DM, {max: 150});
      const n = S.nav(); if (n && !m) { P2.pill(g, 957, 158, 470, 54, 'rgba(10,8,34,.78)', PK, 2, 10); P2.arrow(g, n.icon, 762, 158, 38, CY, {glow: [CY, 12]}); P2.t(g, P2.dist(n.dist), 790, 159, 22, TX, {f: F.orb, a: 'l'}); P2.t(g, n.road, 924, 159, 24, TX, {a: 'l', max: 250}); }
      if (!m) { if (D.off || D.four === '4L') [['前桥', D.lockF], ['中央', D.lockC], ['后桥', D.lockR]].forEach((k, i) => { P2.pill(g, 857 + i * 100, 556, 90, 32, 'rgba(10,8,34,.78)', k[1] ? PK : 'rgba(157,107,255,.5)', k[1] ? 2.4 : 1.2, 8); P2.t(g, k[0], 857 + i * 100, 557, 18, k[1] ? PK : DM); }); else P2.tyres(g, D, 1216, 526, {col: '#e8f6ff', size: 18, h: 34, f: F.tech, line: 'rgba(53,240,255,.7)', bad: RD}); }
      const f = D.fuel, e = D.soc; g.globalAlpha = D.live ? 1 : .55; P2.icon(g, 'fuel', 288, 619, 21, f <= 10 ? RD : CY); P2.bar(g, 306, 613, 130, 12, f / 100, f <= 10 ? RD : CY, 'rgba(53,240,255,.14)', {segs: 18, gap: 2}); P2.t(g, P2.n(f) + '%', 474, 620, 17, TX, O); P2.t(g, P2.n(D.dte) + ' km', 572, 620, 17, TX, {f: F.orb, max: 100}); P2.icon(g, 'batt', 1304, 619, 22, e <= 10 ? RD : PK); P2.bar(g, 1322, 613, 130, 12, e / 100, e <= 10 ? RD : PK, 'rgba(255,79,208,.16)', {segs: 18, gap: 2}); P2.t(g, P2.n(e) + '%', 1490, 620, 17, TX, O); P2.t(g, P2.n(D.ev) + ' km', 1588, 620, 17, TX, {f: F.orb, max: 100}); g.globalAlpha = 1;
      if (D.warn.length) { P2.icon(g, 'warn', 716, 619, 21, RD, {glow: [RD, 10]}); P2.t(g, D.warn.slice(0, 3).join('   '), 957, 621, 21, '#ffc4d2', {max: 450}); } else { P2.t(g, D.clock, 724, 620, 19, TX, O); P2.t(g, '总续航 ' + P2.n(D.range) + ' km', 880, 620, 20, TX); P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : P2.dir(D.heading) + ' ' + P2.n(D.heading) + '°', 1050, 620, 19, D.acc.on ? GR : CY); P2.t(g, D.air, 1182, 620, 18, DM); }
    },
    fast(g, D, S) {
      const p = D.pwrF, a = D.pwr == null ? pw(0) : pw(p), z = pw(0), v = D.spdF, fade = (c, d) => (i, k) => P2.mix(c, d, k); if (p < 0) P2.segs(g, L[0], L[1], 158, 184, A0, A1, 42, 1.6, (i, k) => { const b = A0 + 270 * k; return b >= a && b <= z ? GR : 0; }); else P2.segs(g, L[0], L[1], 158, 184, A0, A1, 42, 1.6, (i, k) => { const b = A0 + 270 * k; return b >= z && b <= a ? P2.mix(CY, PK, Math.min(1, (k - .28) * 1.6)) : 0; });
      P2.segs(g, R[0], R[1], 158, 184, A0, A1, 40, 1.6, (i, k) => k * 200 <= v ? D.over ? RD : P2.mix(VI, PK, Math.min(1, k * 2)) : 0); const tip = (c, b, col, id) => P2.needle(g, id, c[0], c[1], b, 190, 60, col, q => { q.shadowColor = col; q.shadowBlur = 16; q.fillStyle = '#fff'; P2.rr(q, -2.4, -188, 4.8, 34, 2.4); q.fill(); q.fill(); }); tip(L, a, p < 0 ? GR : CY, 'neL'); tip(R, spd(v), D.over ? RD : PK, 'neR');
      P2.big(g, 'neS', D.kmh, 1531, 344, 66, '#ffffff', Object.assign({max: 190}, gl(D.over ? RD : PK, 22))); P2.t(g, D.pwr == null ? '--' : Math.round(p), 383, 438, 18, p < 0 ? GR : TX, O); if (D.blink && D.turnL) P2.sig(g, 688, 158, 44, -1, GR, 18); if (D.blink && D.turnR) P2.sig(g, 1226, 158, 44, 1, GR, 18);
      if (!S.mapped && S.view === 'trail') P2.tilt(g, D, {x: 957, y: 356, r: 205, dx: 258, col: '#d9f8ff', hot: PK, f: F.tech});
    }
  });
})();
