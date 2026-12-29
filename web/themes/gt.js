/* 跑车：碳纤维面板，中间一只黄色大表 */
'use strict';
(function () {
  const C = [957, 350], PW = [404, 254], GG = [404, 468], A0 = -130, A1 = 130, YE = '#ffd21f', RD = '#ff3b2a', TX = '#f2f4f6', DM = '#8b939c', GR = '#48d597', I = {italic: 1};
  const spd = v => A0 + Math.min(220, v) / 220 * 260, pw = v => -125 + (Math.max(-60, Math.min(150, v)) + 60) / 210 * 250, tr = [];
  Theme('gt', {
    name: '跑车', tip: '碳纤维面板，中间一只黄色大表', color: '#ffd21f', frame: 'frame.webp', scene: {x: 1320, y: 112, w: 420, h: 420}, window: {x: 1352, y: 144, w: 356, h: 356, round: 1},
    car: {box: [1352, 144, 356, 356], look: {sky: '#2a3242', hor: '#c9b088', gnd: '#23201c', key: '#fff0d0', keyDir: [-.3, .8, .4], box: 1.4, g: [1, 0, 1, 0], c0: '#0d0f12', c1: '#f4f0e4', c2: '#33383e', fade: [6, 30, .55, .9], shadow: .8, reflect: .22, other: '#4a4f57'},
      cam: {drive: {pitch: .115, dist: 14, at: [0, 1.0, -3], fov: .52, hor: .5}, park: {hor: .46}}},
    base(g) {
      /* 黄表：黑刻度、黑字，180 以上红区 */
      P2.arc(g, C[0], C[1], 191, spd(180), A1, 16, '#c81e14'); P2.ticks(g, C[0], C[1], 184, 200, A0, A1, 44, 2, '#15130a', 4); P2.ticks(g, C[0], C[1], 178, 200, A0, A1, 11, 5, '#15130a'); P2.nums(g, C[0], C[1], 156, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200, 220], 31, i => i > 8 ? '#b0170e' : '#15130a', I); P2.t(g, 'km/h', 957, 508, 22, '#15130a', I);
      P2.arc(g, PW[0], PW[1], 84, -125, 125, 9, 'rgba(255,255,255,.10)'); P2.ticks(g, PW[0], PW[1], 71, 78, -125, 125, 7, 2, 'rgba(255,255,255,.6)'); P2.t(g, '充', 336, 306, 14, GR); P2.t(g, '150', 470, 306, 14, DM);
      for (const r of [28, 56, 82]) { g.beginPath(); g.arc(GG[0], GG[1], r, 0, TAU); g.strokeStyle = 'rgba(255,255,255,' + (r > 80 ? .28 : .14) + ')'; g.lineWidth = 1.5; g.stroke(); } g.fillStyle = 'rgba(255,255,255,.12)'; g.fillRect(GG[0] - 82, GG[1] - .7, 164, 1.4); g.fillRect(GG[0] - .7, GG[1] - 82, 1.4, 164); P2.t(g, '0.5', GG[0] + 44, GG[1] - 46, 13, DM);
    },
    slow(g, D, S) {
      const m = S.mapped, q = D.gear; P2.t(g, q ? q + (D.gearN || '') : '--', 957, 276, 46, q === 'R' ? RD : YE, I); if (D.limit) P2.limit(g, D.limit, 1012, 283, 17); P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : D.mode || '', 957, 414, 20, D.acc.on ? GR : TX, {max: 120}); P2.t(g, D.over ? '超速' : (D.four || '--') + ' · ' + (D.hyb || '--'), 957, 438, 16, D.over ? RD : DM, {max: 110});
      /* 左边文字栏 */
      const rows = [['时间', D.clock], D.out != null ? ['车外', D.air] : D.cabin != null ? ['车内', Math.round(D.cabin) + ' °C'] : ['日期', D.date], ['本次', P2.n(D.trip, 1) + ' km'], ['里程', P2.n(D.odo) + ' km'], ['海拔', P2.n(D.alt) + ' m'], ['方向', P2.dir(D.heading)]]; rows.forEach((r, i) => { const y = 204 + i * 37; P2.t(g, r[0], 532, y, 16, DM, {a: 'l'}); P2.t(g, r[1], 582, y, 22, TX, {a: 'l', max: 98 - (i > 1 && i < 4 ? 10 : 0)}); }); g.fillStyle = 'rgba(255,255,255,.10)'; for (let i = 0; i < 6; i++) g.fillRect(532, 222 + i * 37, 118, 1);
      P2.t(g, '胎压', 532, 432, 16, DM, {a: 'l'}); D.tyre.forEach((t, i) => P2.t(g, t.p == null ? '--' : t.p.toFixed(1), 584 + (i % 2) * 42, 431 + (i > 1 ? 26 : 0), 21, t.bad ? RD : TX, {a: 'l'})); P2.t(g, '电耗', 532, 488, 16, DM, {a: 'l'}); P2.t(g, P2.n(D.cons, 1), 584, 488, 21, TX, {a: 'l'});
      /* 右下：导航 */
      const n = S.nav(); if (n) { P2.arrow(g, n.icon, 1424, 561, 44, YE); P2.t(g, P2.dist(n.dist), 1458, 550, 28, TX, {a: 'l'}); P2.t(g, n.road, 1458, 578, 19, DM, {a: 'l', max: 210}); } else if (D.off || D.four === '4L') { [['前锁', D.lockF], ['中锁', D.lockC], ['后锁', D.lockR]].forEach((k, i) => { P2.pill(g, 1440 + i * 92, 561, 82, 34, k[1] ? RD : 'rgba(255,255,255,.08)', 'rgba(255,255,255,.2)', 1, 6); P2.t(g, k[0], 1440 + i * 92, 562, 19, TX); }); } else { P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) + ' km/h' : '总续航 ' + P2.n(D.range) + ' km', 1532, 562, 27, TX); }
      /* 底部：油、电 */
      const f = D.fuel, e = D.soc; g.globalAlpha = D.live ? 1 : .55; if (D.warn.length) { P2.icon(g, 'warn', 700, 621, 22, RD); P2.t(g, D.warn.slice(0, 3).join('   '), 957, 622, 22, '#ffb3aa', {max: 460}); } else { P2.icon(g, 'fuel', 606, 621, 22, f <= 10 ? RD : YE); P2.bar(g, 626, 614, 130, 14, f / 100, f <= 10 ? RD : YE, 'rgba(255,255,255,.12)', {segs: 13, gap: 3, skew: 5}); P2.t(g, P2.n(f) + '%', 792, 622, 21, TX); P2.t(g, P2.n(D.dte) + ' km', 860, 622, 19, DM); P2.icon(g, 'batt', 994, 621, 24, e <= 10 ? RD : GR); P2.bar(g, 1016, 614, 130, 14, e / 100, e <= 10 ? RD : GR, 'rgba(255,255,255,.12)', {segs: 13, gap: 3, skew: 5}); P2.t(g, P2.n(e) + '%', 1182, 622, 21, TX); P2.t(g, P2.n(D.ev) + ' km', 1250, 622, 19, DM); } g.globalAlpha = 1;
    },
    fast(g, D, S) {
      const v = D.spdF, p = D.pwrF, a = D.pwr == null ? pw(0) : pw(p); P2.needle(g, 'gtN', C[0], C[1], spd(v), 196, 60, 'n', q => { q.shadowColor = 'rgba(0,0,0,.55)'; q.shadowBlur = 8; q.shadowOffsetX = 5; q.shadowOffsetY = 6; q.fillStyle = '#d9150c'; P2.poly(q, [[-2, -194], [2, -194], [6.5, -112], [-6.5, -112]]); q.fill(); q.shadowColor = 'transparent'; q.fillStyle = 'rgba(255,255,255,.55)'; P2.poly(q, [[-.6, -190], [.6, -190], [1, -114], [-2, -114]]); q.fill(); });
      P2.big(g, 'gtS', D.kmh, 957, 350, 92, D.over ? RD : '#ffffff', {italic: 1, max: 190}); P2.arc(g, PW[0], PW[1], 84, pw(0), a, 9, p < 0 ? GR : p > 110 ? RD : YE); P2.t(g, D.pwr == null ? '--' : Math.round(p), PW[0], PW[1] - 2, 50, p < 0 ? GR : TX, I); P2.t(g, 'kW', PW[0], PW[1] + 34, 17, DM);
      const gx = -D.g[1] * 112, gy = D.g[0] * 112, l = Math.hypot(gx, gy), k = l > 76 ? 76 / l : 1; if (tr.length > 26) tr.shift(); tr.push([GG[0] + gx * k, GG[1] + gy * k]); tr.forEach((q, i) => { g.beginPath(); g.arc(q[0], q[1], 1.5 + i * .12, 0, TAU); g.fillStyle = 'rgba(255,210,31,' + i / 60 + ')'; g.fill(); }); const e = tr[tr.length - 1]; g.beginPath(); g.arc(e[0], e[1], 7.5, 0, TAU); g.fillStyle = YE; g.fill(); P2.t(g, (l / 112).toFixed(2) + ' g', GG[0], GG[1] + 62, 19, TX);
      if (D.blink && D.turnL) P2.sig(g, 770, 170, 44, -1, GR); if (D.blink && D.turnR) P2.sig(g, 1144, 170, 44, 1, GR); if (S.view === 'trail') { P2.t(g, '坡度 ' + Math.round(D.pitchF) + '°   侧倾 ' + Math.round(D.rollF) + '°', 1530, 176, 18, TX, {line: ['rgba(0,0,0,.6)', 4]}); }
    }
  });
})();
