/* 平面：大字、色块，没有一张底图，最省性能 */
'use strict';
(function () {
  const RD = '#e63022', INK = '#101214', PA = '#ece6d8', DM = '#8a867c', GR = '#1f8f63', T = {f: F.cond}, S5 = {f: F.cond, w: 500};
  Theme('swiss', {
    name: '平面', tip: '大字和色块，最清楚，也最省性能', color: '#e63022', window: {x: 700, y: 128, w: 560, h: 392},
    car: {box: [700, 128, 560, 392], look: {style: 'toon', outline: 0, sky: '#ffffff', hor: '#f7f2e6', gnd: '#c9c2b2', key: '#ffffff', keyDir: [-.5, .8, .35], g: [1, 0, 1, 0], c0: '#ece6d8', c1: '#101214', c2: '#33383e', fade: [5, 24, .6, 1], shadow: .45, other: '#e63022', beam: '#000000', glow: .4},
      cam: {drive: {pitch: .20, dist: 15, at: [0, 1.0, -3.6], fov: .53, hor: .24}, park: {hor: .30, pitch: .14}}},
    under(g) { g.fillStyle = '#ece6d8'; g.fillRect(690, 120, 580, 410); },
    base(g) {
      const a = (c, p) => { P2.poly(g, p); g.fillStyle = c; g.fill(); }; g.fillStyle = INK; g.fillRect(0, 0, 1920, 720);
      /* 车窗口留空，露出下面的三维画面 */
      a(PA, [[684, 118], [1276, 118], [1276, 580], [684, 580]]); g.clearRect(700, 128, 560, 392); a(RD, [[1292, 176], [1716, 176], [1716, 250], [1716, 500], [1660, 556], [1292, 556]]); g.fillStyle = PA; g.fillRect(300, 556, 368, 4); g.fillStyle = 'rgba(16,18,20,.18)'; g.fillRect(1316, 372, 376, 2);
      P2.t(g, 'km/h', 664, 520, 30, DM, {f: F.cond, a: 'r'}); P2.t(g, '油', 1316, 214, 28, PA, {a: 'l', w: 700}); P2.t(g, '电', 1316, 408, 28, PA, {a: 'l', w: 700});
    },
    slow(g, D, S) {
      const m = S.mapped, q = D.gear; P2.t(g, q ? q + (D.gearN || '') : '--', 300, 520, 64, q === 'R' ? RD : PA, {f: F.cond, a: 'l'}); P2.t(g, D.mode || '--', 388, 508, 24, PA, {a: 'l'}); P2.t(g, (D.four || '--') + ' · ' + (D.hyb || '--'), 388, 536, 18, DM, {a: 'l'}); if (D.limit) P2.limit(g, D.limit, 622, 196, 28);
      const big = (v, y, u, k, low) => { P2.t(g, P2.n(v), 1316, y + 70, 110, low ? '#ffe04a' : '#fff', {f: F.cond, a: 'l'}); const w = P2.w(g, P2.n(v), 110, T); P2.t(g, '%', 1322 + w, y + 88, 40, '#fff', {f: F.cond, a: 'l'}); P2.t(g, P2.n(u), 1692, y + 62, 54, '#fff', {f: F.cond, a: 'r'}); P2.t(g, 'km', 1692, y + 100, 22, 'rgba(255,255,255,.75)', {f: F.cond, a: 'r'}); P2.bar(g, 1316, y + 128, 376 - (y > 300 ? 34 : 0), 10, k, '#fff', 'rgba(16,18,20,.28)'); };
      g.globalAlpha = D.live ? 1 : .6; big(D.fuel, 212, D.dte, D.fuel / 100, D.fuel <= 10); big(D.soc, 404, D.ev, D.soc / 100, D.soc <= 10); g.globalAlpha = 1;
      const n = S.nav(); if (n) { P2.arrow(g, n.icon, 734, 549, 42, RD); P2.t(g, P2.dist(n.dist), 766, 550, 36, INK, {f: F.cond, a: 'l'}); P2.t(g, n.road, 900, 550, 28, INK, {a: 'l', max: 350}); } else { P2.t(g, D.clock, 716, 550, 36, INK, {f: F.cond, a: 'l'}); P2.t(g, D.air, 820, 551, 25, DM, {a: 'l'}); P2.t(g, D.off || D.four === '4L' ? '前锁 ' + (D.lockF ? '开' : '关') + '　后锁 ' + (D.lockR ? '开' : '关') : P2.dir(D.heading) + '　海拔 ' + P2.n(D.alt) + ' m', 1244, 550, 24, INK, {a: 'r'}); }
      if (D.warn.length) { g.fillStyle = RD; g.fillRect(684, 596, 592, 40); P2.t(g, D.warn.slice(0, 3).join('   '), 980, 617, 24, '#fff', {max: 560}); } else { P2.t(g, '总续航 ' + P2.n(D.range) + ' km', 684, 616, 22, PA, {a: 'l'}); P2.t(g, '本次 ' + P2.n(D.trip, 1), 980, 616, 20, DM); P2.t(g, P2.n(D.odo) + ' km', 1276, 616, 22, PA, {f: F.cond, a: 'r'}); }
      const w = D.tyre; P2.t(g, '胎压', 300, 588, 18, DM, {a: 'l'}); w.forEach((t, i) => P2.t(g, t.p == null ? '--' : t.p.toFixed(1), 360 + i * 62, 588, 24, t.bad ? RD : PA, {f: F.cond, a: 'l'}));
    },
    fast(g, D, S) {
      P2.big(g, 'swS', D.kmh, 478, 344, 268, D.over ? '#ff5a48' : '#fbf7ec', {f: F.cond, max: 380}); const p = D.pw.on ? Math.max(-60, Math.min(150, D.pw.p)) : 0; g.fillStyle = 'rgba(236,230,216,.18)'; g.fillRect(300, 210, 368 - 80, 10); g.fillStyle = p < 0 ? GR : RD; const w = p / 210 * 288, z = 300 + 288 * 60 / 210; g.fillRect(Math.min(z, z + w), 210, Math.abs(w), 10); g.fillStyle = PA; g.fillRect(z - 1, 204, 2, 22); P2.t(g, D.pw.name + ' ' + D.pw.text + ' ' + D.pw.u, 300, 188, 24, PA, {f: F.cond, a: 'l', max: 270});
      if (D.blink && D.turnL) P2.sig(g, 330, 470 - 100, 60, -1, GR, 0); if (D.blink && D.turnR) P2.sig(g, 636, 370, 60, 1, GR, 0); if (S.view === 'trail') P2.t(g, '坡度 ' + Math.round(D.pitchF) + '°   侧倾 ' + Math.round(D.rollF) + '°', 980, 152, 24, INK, T);
    }
  });
})();
