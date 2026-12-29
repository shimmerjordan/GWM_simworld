/* 国风：玉盘鎏金、水墨远山，挡位用毛笔字 */
'use strict';
(function () {
  const L = [383, 356], R = [1531, 356], A0 = -135, A1 = 135, GD = '#e8c46a', GL = '#fff0c2', IV = '#f3ead2', DM = '#a9b8a6', RD = '#d8452f', S7 = {f: F.song, w: 700}, B = {f: F.brush, w: 400}, C = {f: F.rom};
  const spd = v => A0 + Math.min(200, v) / 200 * 270, pw = v => A0 + (Math.max(-60, Math.min(150, v)) + 60) / 210 * 270, WORD = {P: '驻', R: '退', N: '空', D: '行', M: '手'};
  const needle = (g, id, c, a) => P2.needle(g, id, c[0], c[1], a, 180, 60, 'n', q => { q.shadowColor = 'rgba(0,0,0,.6)'; q.shadowBlur = 9; q.shadowOffsetX = 4; q.shadowOffsetY = 5; q.fillStyle = P2.lg(q, -6, 0, 6, 0, ['#8a5f1e', '#fff3c4', '#b9852e']); q.beginPath(); q.moveTo(0, -178); q.lineTo(4.5, -150); q.quadraticCurveTo(11, -140, 4, -130); q.lineTo(5, -114); q.lineTo(-5, -114); q.lineTo(-4, -130); q.quadraticCurveTo(-11, -140, -4.5, -150); q.closePath(); q.fill(); q.shadowColor = 'transparent'; q.fillStyle = RD; q.beginPath(); q.arc(0, -140, 3.4, 0, TAU); q.fill(); });
  const seal = (g, t, x, y) => { P2.rr(g, x - 13, y - 13, 26, 26, 4); g.fillStyle = '#b5301f'; g.fill(); g.strokeStyle = 'rgba(255,220,190,.7)'; g.lineWidth = 1; P2.rr(g, x - 10.5, y - 10.5, 21, 21, 2.5); g.stroke(); P2.t(g, t, x, y + .5, 17, '#ffe9d2', S7); };
  Theme('jade', {
    name: '国风', tip: '玉盘鎏金、水墨远山，挡位用毛笔字', color: '#3f9c78', frame: 'frame.webp', scene: {x: 457, y: 120, w: 1000, h: 470}, window: {x: 606, y: 138, w: 702, h: 430},
    car: {box: [606, 138, 702, 430], look: {sky: '#54708c', hor: '#c9d6d6', gnd: '#2a3a3e', key: '#fff2d2', keyDir: [.45, .6, .5], box: .8, g: [1, 0, 1, 0], c0: '#16242a', c1: '#d9b45c', c2: '#33383e', fade: [6, 36, .5, .9], shadow: .9, other: '#71838a', beam: '#ffe9c0'},
      cam: {drive: {pitch: .10, dist: 15, at: [0, 1.0, -3], fov: .53, hor: .58}, park: {hor: .56}}},
    props: {gap: 8, far: 90, dense: .62, fog: '#b9c8ca', haze: .75, list: [{u: 0, v: 0, w: 256, h: 256, m: 4.4, x: [8, 22], flip: 1}, {u: 256, v: 0, w: 256, h: 256, m: 2.6, x: [6.4, 9], flip: 1}, {u: 512, v: 0, w: 256, h: 256, m: 1.3, x: [7, 18], flip: 1}, {u: 768, v: 0, w: 256, h: 256, m: 3.2, x: [8, 20], flip: 1}]},
    base(g, D) {
      for (const [c, n, k] of [[L, 35, 5], [R, 40, 4]]) { P2.ticks(g, c[0], c[1], 170, 178, A0, A1, n, 1.4, 'rgba(255,240,194,.55)', k); P2.arc(g, c[0], c[1], 180, A0, A1, 1.4, 'rgba(255,240,194,.6)'); } P2.ticks(g, L[0], L[1], 165, 180, A0, A1, 7, 2.6, GL); P2.ticks(g, R[0], R[1], 165, 180, A0, A1, 10, 2.6, GL);
      const o = {f: F.rom, glow: ['rgba(0,30,20,.9)', 5]}; P2.nums(g, L[0], L[1], 145, A0, A1, D.pw.marks, 20, i => i < 2 ? '#b9f0cf' : i > 5 ? '#ffb39a' : GL, o); P2.nums(g, R[0], R[1], 145, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200], 20, i => i > 5 ? '#ffb39a' : GL, o);
      P2.t(g, D.pw.name, 383, 492, 17, GL, S7); P2.t(g, '公里每时', 1531, 492, 17, GL, S7); g.fillStyle = 'rgba(5,24,20,.55)'; for (const c of [L, R]) { g.beginPath(); g.arc(c[0], c[1], 106, 0, TAU); g.fill(); }
    },
    slow(g, D, S) {
      const m = S.mapped, q = D.gear; P2.t(g, q ? WORD[q] || q : '--', 383, 336, 84, q === 'R' ? '#ffb39a' : IV, B); P2.t(g, q ? q + (D.gearN || '') : '', 447, 300, 24, GD, C); P2.t(g, D.mode || '驾驶模式', 383, 395, 20, IV, {f: F.song, max: 130}); P2.t(g, (D.four || '--') + ' · ' + (D.hyb || '--'), 383, 420, 16, '#9fdcbc', {f: F.song, max: 140});
      if (D.limit) P2.limit(g, D.limit, 1531, 281, 19); P2.t(g, '总程 ' + P2.n(D.odo), 1531, 402, 16, IV, {f: F.song, max: 150}); P2.t(g, '此行 ' + P2.n(D.trip, 1), 1531, 425, 15, '#9fdcbc', {f: F.song, max: 130});
      const n = S.nav(); if (!m) { if (n) { g.fillStyle = P2.lg(g, 646, 0, 1268, 0, ['rgba(10,22,26,0)', [.2, 'rgba(10,22,26,.74)'], [.8, 'rgba(10,22,26,.74)'], 'rgba(10,22,26,0)']); g.fillRect(646, 150, 622, 50); g.fillStyle = P2.lg(g, 646, 0, 1268, 0, ['rgba(232,196,106,0)', GD, 'rgba(232,196,106,0)']); g.fillRect(646, 200, 622, 1.4); g.fillRect(646, 149, 622, 1.4); P2.arrow(g, n.icon, 802, 174, 36, GD); P2.t(g, P2.dist(n.dist), 830, 175, 27, IV, {f: F.song, a: 'l'}); P2.t(g, n.road, 944, 175, 25, IV, {f: F.song, a: 'l', max: 230}); }
        const o = {f: F.song, w: 700}; if (D.off || D.four === '4L') { [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((k, i) => { g.beginPath(); g.arc(656 + i * 44, 532, 17, 0, TAU); g.fillStyle = k[1] ? '#b5301f' : 'rgba(10,22,26,.6)'; g.fill(); g.strokeStyle = GD; g.lineWidth = 1.4; g.stroke(); P2.t(g, k[0], 656 + i * 44, 532, 18, IV, o); }); P2.t(g, '海拔 ' + P2.n(D.alt), 1280, 532, 18, IV, {f: F.song, a: 'r'}); } else P2.tyres(g, D, 1222, 508, {col: '#f3ead2', size: 17, h: 32, f: F.rom, line: 'rgba(243,234,210,.55)'}); }
      g.globalAlpha = D.live ? 1 : .6; const f = D.fuel, e = D.soc, bar = (x, k, c) => { P2.bar(g, x, 613, 128, 9, k, P2.lg(g, x, 0, x + 128, 0, c), 'rgba(255,240,194,.16)', {r: 4}); g.strokeStyle = 'rgba(232,196,106,.6)'; g.lineWidth = 1; P2.rr(g, x - 1.5, 611.5, 131, 12, 5); g.stroke(); };
      seal(g, '油', 312, 618); bar(338, f / 100, f <= 10 ? [RD, '#ff8a6a'] : ['#8a5f1e', '#ffe29a']); P2.t(g, P2.n(f) + '%', 506, 619, 18, IV, C); P2.t(g, P2.n(D.dte) + ' km', 582, 619, 18, IV, {f: F.rom, max: 84}); seal(g, '电', 1300, 618); bar(1326, e / 100, e <= 10 ? [RD, '#ff8a6a'] : ['#1f7a5a', '#a8f0cc']); P2.t(g, P2.n(e) + '%', 1494, 619, 18, IV, C); P2.t(g, P2.n(D.ev) + ' km', 1570, 619, 18, IV, {f: F.rom, max: 84}); g.globalAlpha = 1;
      if (D.warn.length) P2.t(g, '注意  ' + D.warn.slice(0, 3).join('  '), 957, 619, 20, '#ffc2a8', {f: F.song, max: 520}); else { P2.t(g, D.clock, 720, 619, 20, IV, C); P2.t(g, '余程 ' + P2.n(D.range) + ' 公里', 880, 619, 19, IV, S7); P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : P2.dir(D.heading) + '向', 1050, 619, 18, GD, S7); P2.t(g, D.air, 1180, 619, 18, DM, S7); }
    },
    fast(g, D, S) {
      const p = D.pw.p, a = pw(D.pw.on ? p : 0), z = pw(0), v = D.spdF; if (Math.abs(a - z) > .5) P2.arc(g, L[0], L[1], 183, z, a, 5, p < 0 ? '#a8f0cc' : '#ffd98a'); if (v > .5) P2.arc(g, R[0], R[1], 183, A0, spd(v), 5, D.over ? '#ff7a5a' : '#ffd98a'); needle(g, 'jdN', L, a); needle(g, 'jdN', R, spd(v));
      P2.big(g, 'jdS', D.kmh, 1531, 346, 72, D.over ? '#ff9a80' : '#fff6dc', {f: F.rom, max: 160, glow: ['rgba(255,220,140,.45)', 14]}); P2.t(g, D.pw.text + ' ' + D.pw.u, 383, 448, 16, p < 0 ? '#a8f0cc' : GD, C); if (D.blink && D.turnL) P2.sig(g, 668, 175, 36, -1, '#8fe8b8'); if (D.blink && D.turnR) P2.sig(g, 1246, 175, 36, 1, '#8fe8b8');
      if (!S.mapped && S.view === 'trail') P2.tilt(g, D, {x: 957, y: 356, r: 196, dx: 250, col: '#f3ead2', hot: GD, f: F.song, size: 26});
    }
  });
})();
