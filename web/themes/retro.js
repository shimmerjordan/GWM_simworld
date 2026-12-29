/* 复古：胡桃木、镀铬表圈、奶油色表盘，滚轮里程表，窗外是傍晚的海边 */
'use strict';
(function () {
  const L = [383, 356], R = [1531, 356], A0 = -135, A1 = 135, BR = '#33210f', RD = '#b3241a', CR = '#f6e9c9', DM = '#b9a27a', GR = '#5b7a34', C = {f: F.rom}, Q = {f: F.cond, w: 700}, S7 = {f: F.song};
  const spd = v => A0 + Math.min(200, v) / 200 * 270, pw = v => A0 + (Math.max(-60, Math.min(150, v)) + 60) / 210 * 270;
  const needle = (g, id, c, a) => P2.needle(g, id, c[0], c[1], a, 182, 70, 'n', q => { q.shadowColor = 'rgba(40,20,5,.55)'; q.shadowBlur = 7; q.shadowOffsetX = 5; q.shadowOffsetY = 6; q.fillStyle = RD; P2.poly(q, [[-1.1, -180], [1.1, -180], [3.6, -112], [-3.6, -112]]); q.fill(); q.fill(); });
  Theme('retro', {
    name: '复古', tip: '胡桃木、镀铬表圈、奶油表盘，滚轮里程表', color: '#c79a4a', frame: 'frame.webp', scene: {x: 457, y: 120, w: 1000, h: 470}, window: {x: 600, y: 146, w: 714, h: 420},
    car: {box: [600, 146, 714, 420], look: {sky: '#8a86ad', hor: '#ffd2a0', gnd: '#8a6444', key: '#ffdcae', keyDir: [.6, .45, .5], box: .7, g: [1, 0, 1, 0], c0: '#6f6257', c1: '#fbf0d8', c2: '#33383e', fade: [8, 38, .5, .96], shadow: .9, other: '#7d8f8a', beam: '#ffe6b8'},
      cam: {drive: {pitch: .125, dist: 15, at: [0, 1.0, -3], fov: .54, hor: .5}, park: {hor: .49}}},
    props: {gap: 9, far: 90, dense: .7, fog: '#ffcf9c', haze: .55, list: [{u: 0, v: 0, w: 256, h: 256, m: 5.6, x: [7, 11], side: -1}, {u: 256, v: 0, w: 256, h: 256, m: 5.6, x: [7, 11], side: 1}, {u: 768, v: 0, w: 256, h: 256, m: 1.2, x: [6.6, 12], flip: 1}]},
    base(g) {
      for (const [c, n, k, b] of [[L, 35, 5, 7], [R, 40, 4, 10]]) { P2.arc(g, c[0], c[1], 176, A0, A1, 1.4, BR); P2.ticks(g, c[0], c[1], 167, 176, A0, A1, n, 1.4, BR, k); P2.ticks(g, c[0], c[1], 160, 176, A0, A1, b, 3, BR); } P2.arc(g, L[0], L[1], 179, A0, pw(0), 4, GR); P2.arc(g, R[0], R[1], 179, spd(120), A1, 4, RD); P2.arc(g, L[0], L[1], 179, pw(110), A1, 4, RD);
      P2.nums(g, L[0], L[1], 142, A0, A1, ['60', '30', '0', '30', '60', '90', '120', '150'], 21, i => i < 2 ? GR : BR, C); P2.nums(g, R[0], R[1], 142, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200], 20, i => i > 5 ? RD : BR, C); P2.t(g, '充', 300, 488, 15, GR, S7); P2.t(g, 'kW', 383, 494, 18, BR, C); P2.t(g, 'km/h', 1531, 494, 18, BR, C);
    },
    slow(g, D, S) {
      const m = S.mapped, q = D.gear; P2.t(g, q ? q + (D.gearN || '') : '--', 383, 328, 60, CR, {f: F.rom, max: 150}); P2.t(g, D.mode || '驾驶模式', 383, 378, 20, CR, {f: F.song, max: 140}); P2.t(g, (D.four || '--') + ' · ' + (D.hyb || '--'), 383, 404, 16, DM, {f: F.song, max: 150}); if (D.limit) P2.limit(g, D.limit, 1531, 277, 18);
      P2.drum(g, D.odo, 1531, 396, 6, 21, 27, {col: CR, f: F.cond}); P2.t(g, '总里程 km', 1531, 424, 13, DM, S7);
      const n = S.nav(); if (n && !m) { P2.pill(g, 957, 178, 440, 46, 'rgba(38,22,12,.80)', '#d8b57e', 1.6, 8); P2.arrow(g, n.icon, 770, 177, 34, '#ffcf7a'); P2.t(g, P2.dist(n.dist), 798, 178, 26, CR, {f: F.cond, a: 'l'}); P2.t(g, n.road, 912, 179, 23, CR, {f: F.song, a: 'l', max: 240}); }
      if (!m && (D.off || D.four === '4L')) [['前桥', D.lockF], ['中央', D.lockC], ['后桥', D.lockR]].forEach((k, i) => { P2.pill(g, 860 + i * 98, 538, 88, 32, 'rgba(38,22,12,.80)', k[1] ? '#ffcf7a' : 'rgba(216,181,126,.4)', k[1] ? 2.4 : 1, 7); P2.t(g, k[0], 860 + i * 98, 538, 17, k[1] ? '#ffcf7a' : DM, S7); }); else if (!m) P2.tyres(g, D, 1226, 512, {col: '#ffffff', size: 18, h: 33, line: 'rgba(255,255,255,.7)', f: F.cond});
      const f = D.fuel, e = D.soc, bar = (x, k, c) => { P2.rr(g, x - 2, 610, 144, 18, 3); g.fillStyle = '#e9d9b4'; g.fill(); g.fillStyle = BR; for (let i = 0; i <= 8; i++) g.fillRect(x + 4 + i * 16.5, 611, 1.4, i % 4 ? 5 : 9); if (k != null) { g.fillStyle = c; g.fillRect(x + 2.6 + Math.max(0, Math.min(1, k)) * 132, 609, 4, 20); } };
      g.globalAlpha = D.live ? 1 : .65; P2.icon(g, 'fuel', 308, 619, 21, f <= 10 ? '#ff6a4a' : '#ffcf7a'); bar(328, f == null ? null : f / 100, RD); P2.t(g, P2.n(f) + '%', 504, 620, 21, CR, Q); P2.t(g, P2.n(D.dte) + ' km', 582, 620, 21, CR, Q); P2.icon(g, 'batt', 1302, 619, 23, e <= 10 ? '#ff6a4a' : '#b6d47e'); bar(1322, e == null ? null : e / 100, RD); P2.t(g, P2.n(e) + '%', 1498, 620, 21, CR, Q); P2.t(g, P2.n(D.ev) + ' km', 1576, 620, 21, CR, Q); g.globalAlpha = 1;
      if (D.warn.length) { P2.icon(g, 'warn', 710, 618, 21, '#ff8a5a'); P2.t(g, D.warn.slice(0, 3).join('  '), 957, 620, 20, '#ffd2b0', {f: F.song, max: 470}); } else { P2.t(g, D.clock, 724, 620, 21, CR, C); P2.t(g, '总续航 ' + P2.n(D.range) + ' km', 880, 620, 19, CR, S7); P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : '本次 ' + P2.n(D.trip, 1) + ' km', 1050, 620, 18, DM, S7); P2.t(g, D.air, 1184, 620, 18, CR, S7); }
    },
    fast(g, D, S) {
      const p = D.pwrF, a = D.pwr == null ? pw(0) : pw(p); needle(g, 'reN', L, a); needle(g, 'reN', R, spd(D.spdF)); P2.big(g, 'reS', D.kmh, 1531, 338, 70, D.over ? '#ff7a5a' : '#fff4d8', {f: F.rom, max: 160}); P2.t(g, D.pwr == null ? '--' : Math.round(p), 383, 434, 20, p < 0 ? '#b6d47e' : CR, C);
      if (D.blink && D.turnL) P2.sig(g, 662, 178, 40, -1, '#7fd05a', 8); if (D.blink && D.turnR) P2.sig(g, 1252, 178, 40, 1, '#7fd05a', 8); if (!S.mapped && S.view === 'trail') P2.tilt(g, D, {x: 957, y: 350, r: 200, dx: 256, col: '#fff4d8', hot: '#ffb347', f: F.song, size: 26});
    }
  });
})();
