/* 萌猫：软陶表盘，左边的猫脸会眨眼、看路，用电越多脸越红 */
'use strict';
(function () {
  const L = [383, 356], R = [1531, 356], A0 = -135, A1 = 135, PK = '#ff7f9f', MT = '#3fb98d', PL = '#5a3550', CR = '#fff6ee', DM = '#a5859c', RD = '#e8434f', B = {f: F.cute}, K = {f: F.cat, w: 400};
  const spd = v => A0 + Math.min(200, v) / 200 * 270, pw = v => A0 + (Math.max(-60, Math.min(150, v)) + 60) / 210 * 270;
  const row = (g, n, x, y, k, on, off) => { for (let i = 0; i < 10; i++) P2.icon(g, n, x + i * 17.5, y, 17, (i + .5) / 10 <= k ? on : off); };
  function face(g, D) {
    const x = L[0], y = 340, t = D.t, off = !D.live, st = Math.max(-1, Math.min(1, -D.steerF / 120)), gx = st * 9, gy = D.revs ? -5 : D.braking && D.real > 2 ? 3 : 0, wink = t % 4.3 < .14 || t % 11 > 10.8 && t % 11 < 10.93, hot = D.pwr == null ? 0 : Math.max(0, Math.min(1, D.pwrF / 110)), wow = hot > .8, slow = D.g[0] < -.22;
    g.fillStyle = 'rgba(255,127,159,' + (.28 + hot * .5) + ')'; for (const s of [-1, 1]) { g.beginPath(); g.ellipse(x + s * 62, y + 26, 17, 10, 0, 0, TAU); g.fill(); }
    g.strokeStyle = g.fillStyle = PL; g.lineWidth = 5; g.lineCap = g.lineJoin = 'round';
    for (const s of [-1, 1]) { const ex = x + s * 38 + gx, ey = y - 6 + gy;
      if (off || wink) { g.beginPath(); g.arc(ex, ey - 3, 13, .18 * Math.PI, .82 * Math.PI); g.stroke(); } else if (slow) { g.beginPath(); g.moveTo(ex - s * -10, ey - 11); g.lineTo(ex - s * 9, ey); g.lineTo(ex - s * -10, ey + 11); g.stroke(); } else if (wow) P2.icon(g, 'star', ex, ey, 38, '#ffb52e');
      else { g.beginPath(); g.ellipse(ex, ey, 14.5, 18, 0, 0, TAU); g.fill(); g.fillStyle = '#fff'; g.beginPath(); g.arc(ex - 4 + gx * .2, ey - 7, 5.4, 0, TAU); g.arc(ex + 5, ey + 6, 2.6, 0, TAU); g.fill(); g.fillStyle = PL; } }
    g.fillStyle = PK; g.beginPath(); g.ellipse(x + gx * .6, y + 18, 6, 4.4, 0, 0, TAU); g.fill(); g.lineWidth = 3.6; g.beginPath(); g.arc(x + gx * .6 - 7.5, y + 24, 7.5, .05 * Math.PI, .9 * Math.PI); g.stroke(); g.beginPath(); g.arc(x + gx * .6 + 7.5, y + 24, 7.5, .1 * Math.PI, .95 * Math.PI); g.stroke();
    g.lineWidth = 2.6; g.strokeStyle = 'rgba(90,53,80,.55)'; for (const s of [-1, 1]) for (let i = -1; i < 2; i++) { g.beginPath(); g.moveTo(x + s * 80, y + 16 + i * 9); g.lineTo(x + s * 100, y + 14 + i * 13 + Math.sin(t * 2 + i) * 1.4); g.stroke(); }
    if (off) { P2.t(g, 'z', x + 62, y - 44 - t % 2 * 5, 22, DM, B); P2.t(g, 'Z', x + 78, y - 60 - t % 2 * 7, 28, DM, B); }
  }
  Theme('cat', {
    name: '萌猫', tip: '软陶表盘，猫脸会眨眼、看路，用电越多脸越红', color: '#ff9fb6', frame: 'frame.webp', scene: {x: 457, y: 142, w: 1000, h: 470}, window: {x: 598, y: 160, w: 718, h: 400},
    car: {box: [598, 160, 718, 400], look: {style: 'toon', outline: 2.4, outlineColor: '#6b3f5c', sky: '#ffffff', hor: '#fff4ee', gnd: '#e4d3df', key: '#fff6e6', keyDir: [-.5, .7, .45], g: [1, 0, 1, 0], c0: '#b9a9c6', c1: '#ffffff', c2: '#e9b7c6', fade: [7, 40, .5, .92], shadow: .55, other: '#ffb7c9', beam: '#fff0b8', glow: .8},
      cam: {drive: {pitch: .125, dist: 15, at: [0, 1.0, -3], fov: .53, hor: .53}, park: {hor: .53}}},
    props: {gap: 7, far: 90, dense: .8, fog: '#eaf4ff', haze: .6, list: [{u: 0, v: 0, w: 256, h: 256, m: 4, x: [8, 22], flip: 1}, {u: 256, v: 0, w: 256, h: 256, m: 3.6, x: [8, 22], flip: 1}, {u: 512, v: 0, w: 256, h: 256, m: 1.2, x: [6.2, 12], flip: 1}, {u: 768, v: 0, w: 256, h: 256, m: 1.6, x: [6.2, 9], flip: 1}]},
    base(g) {
      P2.arc(g, L[0], L[1], 173, A0, A1, 13, '#f6dfe4', 'round'); P2.arc(g, R[0], R[1], 173, A0, A1, 13, '#f6dfe4', 'round'); for (const [c, n, k] of [[L, 21, 3], [R, 20, 2]]) for (let i = 0; i <= n; i++) if (i % k) { const p = P2.xy(c[0], c[1], 158, A0 + 270 * i / n); g.beginPath(); g.arc(p[0], p[1], 2.4, 0, TAU); g.fillStyle = '#d9b8c8'; g.fill(); }
      P2.nums(g, L[0], L[1], 147, A0, A1, ['60', '30', '0', '30', '60', '90', '120', '150'], 21, i => i < 2 ? MT : i > 5 ? PK : PL, B); P2.nums(g, R[0], R[1], 147, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200], 21, i => i > 5 ? PK : PL, B);
    },
    slow(g, D, S) {
      const m = S.mapped, dim = D.live ? 1 : .6, pill = (x, y, w, t, bg, fg) => { P2.pill(g, x, y, w, 36, bg, '#ffffff', 3); P2.t(g, t, x, y + 1, 20, fg || '#fff', Object.assign({max: w - 18}, K)); };
      P2.pill(g, 383, 502, 92, 46, PK, '#fff', 4); P2.t(g, D.gear ? D.gear + (D.gearN || '') : '--', 383, 505, 34, '#fff', B);
      P2.t(g, 'km/h', 1531, 402, 20, DM, B); P2.t(g, P2.n(D.odo) + ' km', 1531, 430, 17, DM, {f: F.cute, max: 130}); if (D.limit) P2.limit(g, D.limit, 1531, 279, 20); P2.pill(g, 1531, 502, 120, 38, D.over ? RD : MT, '#fff', 4); P2.t(g, D.over ? '超速啦' : D.acc.on ? '巡航 ' + P2.n(D.acc.set) : D.clock, 1531, 503, 21, '#fff', K);
      const n = S.nav(); if (n && !m) { P2.pill(g, 957, 194, 430, 52, 'rgba(255,255,255,.94)', PK, 3.5); P2.arrow(g, n.icon, 776, 193, 36, PK); P2.t(g, P2.dist(n.dist), 802, 196, 28, PL, {f: F.cute, a: 'l'}); P2.t(g, n.road, 912, 195, 24, PL, {f: F.cat, w: 400, a: 'l', max: 236}); }
      else if (!m) { P2.pill(g, 957, 192, 300, 42, 'rgba(255,255,255,.9)', PK, 3); P2.t(g, D.clock + '   ' + D.air + '   ' + P2.dir(D.heading), 957, 194, 21, PL, K); }
      if (!m) { if (D.off || D.four === '4L') { [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((q, i) => pill(648 + i * 46, 526, 40, q[0], q[1] ? PK : 'rgba(90,53,80,.42)')); pill(1212, 526, 150, (D.mode || '--') + ' ' + (D.four || ''), MT); } else { pill(676, 526, 100, D.mode || '--', PK); pill(772, 526, 76, D.four || '--', '#9a86d6'); pill(1234, 526, 104, D.hyb || '--', MT); } }
      g.globalAlpha = dim; const f = D.fuel, e = D.soc; P2.icon(g, 'fuel', 296, 617, 22, '#ffc48a'); row(g, 'paw', 323, 617, f / 100, f <= 10 ? '#ff5c66' : '#ffc48a', 'rgba(255,255,255,.16)'); P2.t(g, P2.n(f) + '%', 528, 619, 20, CR, B); P2.t(g, P2.n(D.dte) + ' km', 594, 619, 19, CR, {f: F.cute, max: 72});
      P2.icon(g, 'batt', 1300, 617, 24, '#8fe3c0'); row(g, 'heart', 1328, 617, e / 100, e <= 10 ? '#ff5c66' : '#8fe3c0', 'rgba(255,255,255,.16)'); P2.t(g, P2.n(e) + '%', 1533, 619, 20, CR, B); P2.t(g, P2.n(D.ev) + ' km', 1598, 619, 19, CR, {f: F.cute, max: 72}); g.globalAlpha = 1;
      if (D.warn.length) { P2.icon(g, 'warn', 700, 616, 22, '#ff8f9c'); P2.t(g, D.warn.slice(0, 3).join('  '), 957, 618, 21, '#ffd3da', {f: F.cat, w: 400, max: 470}); } else { P2.t(g, '还能跑 ' + P2.n(D.range) + ' km', 800, 618, 21, CR, K); P2.t(g, '这趟 ' + P2.n(D.trip, 1) + ' km', 1000, 618, 20, '#e6cbd9', K); const w = D.tyre.map(q => q.p).filter(q => q); P2.t(g, '胎压 ' + (w.length ? Math.min(...w).toFixed(1) + '–' + Math.max(...w).toFixed(1) : '--'), 1158, 618, 20, '#e6cbd9', {f: F.cat, w: 400, max: 150}); }
    },
    fast(g, D, S) {
      const p = D.pwrF, a = D.pwr == null ? pw(0) : pw(p), z = pw(0), v = D.spdF, c = p < 0 ? MT : PK; if (Math.abs(a - z) > .5) P2.arc(g, L[0], L[1], 173, z, a, 13, c, 'round'); if (v > .5) P2.arc(g, R[0], R[1], 173, A0, spd(v), 13, D.over ? RD : PK, 'round');
      const knob = (o, b, id, n, k) => { const q = P2.xy(o[0], o[1], 173, b), s = P2.spr(id, k, 60, 60, h => { h.shadowColor = 'rgba(90,53,80,.45)'; h.shadowBlur = 8; h.shadowOffsetY = 3; h.beginPath(); h.arc(30, 28, 19, 0, TAU); h.fillStyle = '#fff'; h.fill(); h.shadowColor = 'transparent'; P2.icon(h, n, 30, 28.5, 25, k); }); g.drawImage(s, q[0] - 30, q[1] - 28); }; knob(L, a, 'ctL', 'paw', c); knob(R, spd(v), 'ctR', 'heart', D.over ? RD : PK);
      face(g, D); P2.t(g, D.pwr == null ? '--' : Math.round(p) + ' kW', 383, 424, 21, p < 0 ? MT : DM, B); P2.big(g, 'ctS', D.kmh, 1531, 350, 84, D.over ? RD : PL, {f: F.cute, max: 170});
      if (D.blink && D.turnL) P2.sig(g, 700, 194, 40, -1, MT, 6); if (D.blink && D.turnR) P2.sig(g, 1214, 194, 40, 1, MT, 6); if (!S.mapped && S.view === 'trail') P2.tilt(g, D, {x: 957, y: 370, r: 200, dx: 262, col: '#5a3550', hot: PK, f: F.cute});
    }
  });
})();
