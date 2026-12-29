/* 赛道：铝框面板，一排换挡灯，大挡位，胎压胎温、G 值、零百计时 */
'use strict';
(function () {
  const TX = '#f1f4f7', DM = '#7d8894', RD = '#ff3a2c', YE = '#ffd02a', GR = '#38e08a', BL = '#39b6ff', T = {f: F.tech}, K = {f: F.cond}, tr = []; let run = null, best = null, now = null;
  /* 零百计时：静止时准备，动了开始，到 100 停 */
  function timer(D) { const v = D.real; if (D.spd == null) { run = null; return; } if (v < .3) { run = -1; } else if (run === -1) { run = D.t; now = null; } else if (run > 0) { now = D.t - run; if (v >= 100) { best = best == null ? now : Math.min(best, now); run = null; } else if (now > 60) { run = null; now = null; } } }
  const heat = t => t == null ? DM : t < 15 ? BL : t < 60 ? GR : t < 75 ? YE : RD;
  Theme('race', {
    name: '赛道', tip: '一排功率灯、大挡位，带胎温、G 值和零百计时', color: '#ff3a2c', frame: 'frame.webp', scene: {x: 80, y: 140, w: 640, h: 460}, window: {x: 196, y: 168, w: 408, h: 392},
    car: {box: [196, 168, 408, 392], look: {sky: '#22345e', hor: '#b9c8ee', gnd: '#14181f', key: '#eaf1ff', keyDir: [.4, .75, .4], box: 1.3, g: [1, 0, 1, 0], c0: '#101319', c1: '#e9eef6', c2: '#33383e', fade: [6, 30, .55, .95], shadow: .85, reflect: .12, other: '#59616e'},
      cam: {drive: {pitch: .125, dist: 14.4, at: [0, 1.0, -3], fov: .54, hor: .5}, park: {hor: .47}}},
    props: {gap: 9, far: 90, dense: .7, fog: '#25365f', haze: .7, list: [{u: 0, v: 0, w: 256, h: 256, m: 6, x: [9, 12], flip: 1}, {u: 256, v: 0, w: 256, h: 256, m: 2.6, x: [7.6, 9]}, {u: 512, v: 0, w: 256, h: 256, m: 2.6, x: [7.6, 9]}, {u: 768, v: 0, w: 256, h: 256, m: 1.8, x: [6.8, 8], flip: 1}]},
    base(g) {
      P2.t(g, '挡位', 813, 246, 18, DM, {ls: 4}); P2.t(g, 'km/h', 1236, 410, 22, DM, {f: F.tech, a: 'r'}); g.fillStyle = 'rgba(255,255,255,.08)'; g.fillRect(952, 430, 290, 1.4); P2.t(g, '0–100', 956, 458, 19, DM, {f: F.tech, a: 'l'}); P2.t(g, '最快', 956, 492, 17, DM, {a: 'l'}); P2.t(g, '电功率', 956, 528, 17, DM, {a: 'l'});
      P2.t(g, '胎压 bar · 胎温', 1326, 186, 16, DM, {a: 'l'}); P2.t(g, 'G 值', 1326, 392, 16, DM, {a: 'l'}); for (const r of [26, 52, 78]) { g.beginPath(); g.arc(1430, 468, r, 0, TAU); g.strokeStyle = 'rgba(255,255,255,' + (r > 70 ? .26 : .13) + ')'; g.lineWidth = 1.4; g.stroke(); } g.fillStyle = 'rgba(255,255,255,.12)'; g.fillRect(1352, 467.3, 156, 1.4); g.fillRect(1429.3, 390, 1.4, 156);
    },
    slow(g, D, S) {
      const q = D.gear, m = S.mapped; P2.t(g, q ? q === 'D' && D.gearN ? D.gearN : q : '-', 813, 366, 220, q === 'R' ? RD : TX, {f: F.tech, max: 200}); P2.t(g, q === 'D' && D.gearN ? 'D 挡' : q === 'P' ? '驻车' : q === 'R' ? '倒车' : q === 'N' ? '空挡' : '', 813, 486, 22, YE);
      if (D.limit) P2.limit(g, D.limit, 1206, 222, 24); P2.t(g, (D.mode || '--') + ' · ' + (D.four || '--') + ' · ' + (D.hyb || '--'), 956, 204, 20, TX, {a: 'l', max: 210});
      /* 四个胎 */
      [[1326, 208], [1518, 208], [1326, 280], [1518, 280]].forEach((p, i) => { const t = D.tyre[i], c = t.bad ? RD : heat(t.t); P2.rr(g, p[0], p[1], 182, 64, 7); g.fillStyle = 'rgba(255,255,255,.045)'; g.fill(); P2.rr(g, p[0] + 8, p[1] + 9, 20, 46, 6); g.fillStyle = c; g.fill(); P2.t(g, t.p == null ? '--' : t.p.toFixed(2), p[0] + 42, p[1] + 34, 40, t.bad ? RD : TX, {f: F.tech, a: 'l'}); P2.t(g, t.t == null ? '--' : t.t + '°', p[0] + 172, p[1] + 34, 25, c, {f: F.tech, a: 'r'}); });
      const n = S.nav(); if (n) { P2.arrow(g, n.icon, 1572, 424, 46, YE); P2.t(g, P2.dist(n.dist), 1604, 424, 27, TX, {f: F.tech, a: 'l', max: 106}); P2.t(g, n.road, 1626, 468, 22, TX, {max: 160}); } else { P2.t(g, '坡度', 1552, 420, 17, DM, {a: 'l'}); P2.t(g, '侧倾', 1552, 458, 17, DM, {a: 'l'}); P2.t(g, D.pitch == null ? '--' : Math.round(D.pitchF) + '°', 1690, 420, 27, TX, {f: F.tech, a: 'r'}); P2.t(g, D.roll == null ? '--' : Math.round(D.rollF) + '°', 1690, 458, 27, TX, {f: F.tech, a: 'r'}); }
      P2.t(g, '本次 ' + P2.n(D.trip, 1) + ' km', 1552, 506, 19, DM, {a: 'l', max: 120}); P2.t(g, P2.n(D.odo) + ' km', 1552, 534, 18, DM, {f: F.tech, a: 'l', max: 108}); if (!m) P2.t(g, D.engOn ? '发动机运转' : '电驱动', 212, 188, 17, D.engOn ? YE : GR, {a: 'l', line: ['rgba(0,0,0,.5)', 3]});
      const f = D.fuel, e = D.soc; g.globalAlpha = D.live ? 1 : .55; P2.icon(g, 'fuel', 300, 619, 21, f <= 10 ? RD : YE); P2.bar(g, 320, 612, 150, 14, f / 100, f <= 10 ? RD : YE, 'rgba(255,255,255,.11)', {segs: 20, gap: 2.4}); P2.t(g, P2.n(f) + '%', 506, 620, 22, TX, T); P2.t(g, P2.n(D.dte) + ' km', 580, 620, 21, DM, T); P2.t(g, P2.n(e) + '%', 1408, 620, 22, TX, T); P2.t(g, P2.n(D.ev) + ' km', 1334, 620, 21, DM, T); P2.bar(g, 1444, 612, 150, 14, e / 100, e <= 10 ? RD : GR, 'rgba(255,255,255,.11)', {segs: 20, gap: 2.4}); P2.icon(g, 'batt', 1614, 619, 23, e <= 10 ? RD : GR); g.globalAlpha = 1;
      if (D.warn.length) { P2.icon(g, 'warn', 684, 619, 21, RD); P2.t(g, D.warn.slice(0, 3).join('   '), 957, 621, 22, '#ffb8b0', {max: 500}); } else { P2.t(g, D.clock, 690, 620, 23, TX, T); P2.t(g, D.air, 782, 620, 19, DM, {max: 90}); P2.t(g, '总续航 ' + P2.n(D.range) + ' km', 957, 620, 22, TX); P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : '电耗 ' + P2.n(D.cons, 1), 1160, 620, 21, D.acc.on ? GR : DM); }
    },
    fast(g, D, S) {
      timer(D); const p = D.pwr == null ? 0 : D.pwrF, k = p < 0 ? -p / 60 : p / 130, on = Math.round(Math.min(1, k) * 15), fl = D.over && D.t % .3 < .15; for (let i = 0; i < 15; i++) { const j = p < 0 ? 14 - i : i, c = p < 0 ? GR : i < 5 ? GR : i < 10 ? RD : BL; if (fl || j < on) { const x = 634 + i * 46.2, s = P2.spr('rcL' + (fl ? RD : c), 1, 70, 70, q => { q.fillStyle = P2.rg(q, 35, 35, 2, 34, [[0, '#ffffff'], [.25, fl ? RD : c], [.42, P2.rgba(fl ? RD : c, .35)], [1, P2.rgba(fl ? RD : c, 0)]]); q.fillRect(0, 0, 70, 70); }); g.drawImage(s, x - 35, 105); } }
      P2.big(g, 'rcS', D.kmh, 1096, 326, 172, D.over ? RD : '#ffffff', {f: F.tech, max: 290}); P2.t(g, now == null ? '--.--' : now.toFixed(2) + ' s', 1240, 458, 28, run > 0 ? YE : TX, {f: F.tech, a: 'r'}); P2.t(g, best == null ? '--.--' : best.toFixed(2) + ' s', 1240, 492, 24, GR, {f: F.tech, a: 'r'}); P2.t(g, D.pwr == null ? '--' : Math.round(p) + ' kW', 1240, 528, 28, p < 0 ? GR : TX, {f: F.tech, a: 'r'});
      const gx = -D.g[1] * 104, gy = D.g[0] * 104, l = Math.hypot(gx, gy), z = l > 72 ? 72 / l : 1; if (tr.length > 26) tr.shift(); tr.push([1430 + gx * z, 468 + gy * z]); tr.forEach((q, i) => { g.beginPath(); g.arc(q[0], q[1], 1.4 + i * .1, 0, TAU); g.fillStyle = 'rgba(255,58,44,' + i / 50 + ')'; g.fill(); }); const e = tr[tr.length - 1]; g.beginPath(); g.arc(e[0], e[1], 7, 0, TAU); g.fillStyle = RD; g.fill(); P2.t(g, (l / 104).toFixed(2), 1346, 534, 22, TX, {f: F.tech, a: 'l'});
      if (D.blink && D.turnL) P2.sig(g, 664, 206, 40, -1, GR); if (D.blink && D.turnR) P2.sig(g, 1250, 206, 40, 1, GR);
    }
  });
})();
