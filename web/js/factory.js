/* 原厂的几层，照真车的位置自己画的示意图。
   仪表：底层（被我们盖住）和顶层的安全提示灯（盖住我们）；HUD：原厂那层永远在我们上面。
   位置来自 2026-12-29 的实拍标定，误差两三个像素。没拍到的（转向灯、导航）不画。 */
'use strict';
const Factory = (function () {
  const INK = '#d5dde4', DIM = '#7f8b96', BLUE = '#3d8bd6', o = {f: '"Noto Sans SC"', w: 500};
  /* 真机上看得见的范围 */
  const EDGE = [[126, 393], [127, 289], [143, 231], [183, 191], [240, 147], [297, 104], [360, 64], [405, 49], [474, 42], [715, 40], [957, 40], [1341, 41], [1446, 48], [1517, 65], [1594, 97], [1660, 138], [1714, 185], [1756, 226], [1781, 273], [1791, 326], [1794, 397], [1792, 480], [1775, 545], [1741, 599], [1700, 628], [1664, 641], [1292, 644], [963, 645], [567, 643], [250, 638], [210, 620], [170, 585], [142, 538], [130, 486]];
  const lever = v => ({0: 'P', 5: 'D', 6: 'N', 7: 'R', 8: 'M'})[v] || 'P';
  const MODE = ['标准', '标准四驱', '雪地', '泥地', '沙地', '4L'], HYB = ['混动', '纯电', '智能'];
  function dial(g, x, a, max, big, unit, sub) {
    P2.arc(g, x, 356, 190, -130, 130, 12, '#1d262e'); P2.arc(g, x, 356, 190, -130, -130 + 260 * Math.max(0, Math.min(1, a / max)), 12, BLUE);
    P2.ticks(g, x, 356, 160, 174, -130, 130, 20, 2, '#46525d'); P2.t(g, big, x, 350, 104, INK, {f: F.cond, w: 600}); P2.t(g, unit, x, 418, 24, DIM, o); P2.t(g, sub, x, 470, 24, DIM, o);
  }
  function clusterUnder(g, s) {
    g.fillStyle = P2.lg(g, 0, 0, 0, 720, ['#0a0e12', '#121a21', '#0a0d11']); g.fillRect(0, 0, 1920, 720); if (!s) return; const n = s.in || {};
    dial(g, 383, Math.abs(s.kw), 150, Math.round(s.kw), 'kW', '剩余 ' + Math.round((n.soc || 0) * 1.05) + ' km'); dial(g, 1531, s.shown, 240, s.shown, 'km/h', '总里程 ' + Math.floor(s.odo) + ' km');
    P2.rr(g, 640, 150, 640, 400, 20); g.fillStyle = '#0f151b'; g.fill(); g.strokeStyle = '#26313a'; g.lineWidth = 2; g.stroke(); g.save(); P2.rr(g, 640, 150, 640, 400, 20); g.clip(); g.strokeStyle = '#33414d'; g.lineWidth = 3; for (const q of [-150, -50, 50, 150]) { g.beginPath(); g.moveTo(960 + q * .16, 230); g.lineTo(960 + q * 2.1, 560); g.stroke(); }
    for (const c of s.others || []) { const z = c[1]; if (z < 3 || z > 90) continue; const k = 26 / (z + 14), y = 230 + 330 * k, x = 960 + c[0] * 62 * k; g.fillStyle = '#56636f'; P2.rr(g, x - 46 * k * 1.6, y - 80 * k, 92 * k * 1.6, 80 * k, 10 * k); g.fill(); } g.fillStyle = '#9fb1c0'; P2.rr(g, 924, 470, 72, 62, 10); g.fill(); g.restore();
    P2.t(g, '原厂仪表（示意）', 960, 190, 20, '#53606b', o); P2.t(g, '油 ' + Math.round(n.fuel || 0) + '%', 560, 610, 26, INK, o); P2.bar(g, 620, 604, 200, 12, (n.fuel || 0) / 100, BLUE, '#1d262e', {r: 6}); P2.t(g, '电 ' + Math.round(n.soc || 0) + '%', 1360, 610, 26, INK, o); P2.bar(g, 1100, 604, 200, 12, (n.soc || 0) / 100, '#4fbf83', '#1d262e', {r: 6});
  }
  function clusterOver(g, s) {
    if (!s || !s.on) return; const n = s.in, L = n.lever, G = '#46d07c', R = '#ff4636', A = '#ffb02e';
    P2.t(g, 'READY', 449, 128, 26, G, {f: F.cond, w: 600, max: 88}); if (L === 0) { P2.t(g, '(P)', 597, 85, 34, R, {f: F.cond}); } if (n.belt > 0) P2.icon(g, 'belt', 642, 86, 40, R);
    P2.t(g, lever(L), 957, 77, 38, INK, {f: F.cond});
    P2.t(g, HYB[n.hyb] || '', 1065, 81, 20, '#8fd0ff', o); P2.t(g, n.four === 4 || n.mode === 5 ? '4L' : n.four === 3 ? '4H' : '2H', 1126, 81, 20, INK, {f: F.cond}); if (s.limit > 0) P2.limit(g, s.limit, 1348, 128, 21);
    if (n.pos > 0) { g.strokeStyle = G; g.lineWidth = 4; g.lineCap = 'round'; for (const d of [-1, 1]) { g.beginPath(); g.arc(1744 + d * 5, 268, 8, d < 0 ? Math.PI / 2 : -Math.PI / 2, d < 0 ? -Math.PI / 2 : Math.PI / 2); g.stroke(); for (const y of [-7, 0, 7]) { g.beginPath(); g.moveTo(1744 + d * 17, 268 + y * .7); g.lineTo(1744 + d * 22, 268 + y); g.stroke(); } } }
    if (s.eng !== 2) P2.t(g, 'EV', 216, 568, 26, G, {f: F.cond}); g.fillStyle = DIM; for (const y of [507, 520, 533]) g.fillRect(1682, y, 38, 4); if (n.espOff > 0) P2.t(g, 'ESP 关', 1230, 81, 19, A, o);
  }
  /* 开关：hudSw 总开关，hudDrv 辅助驾驶显示。总开关关了，车上连灯都可能灭掉，这里只把原厂的字拿走 */
  function hudOver(g, s) {
    if (!s || !s.on || !(s.in.hudSw > 0)) return; const n = s.in, C = '#eaf6ff'; P2.t(g, s.shown, 170, 106, 43, C, {f: F.cond, w: 600}); P2.t(g, 'km/h', 171, 131, 15, C, {f: F.cond, w: 500}); if (s.limit > 0) P2.limit(g, s.limit, 171, 164, 20, {bg: '#000', fg: '#fff'});
    if (n.hudDrv > 0) { g.strokeStyle = '#4db8ff'; g.lineWidth = 3; for (const d of [-1, 1]) { g.beginPath(); g.moveTo(309 + d * 26, 95); g.lineTo(309 + d * 48, 134); g.stroke(); } g.strokeStyle = C; g.lineWidth = 2.4; P2.rr(g, 299, 112, 21, 18, 4); g.stroke(); g.beginPath(); g.moveTo(301, 113); g.lineTo(304, 107); g.lineTo(315, 107); g.lineTo(318, 113); g.stroke(); if (n.acc > 0) { g.beginPath(); g.arc(300, 36, 4, 0, TAU); g.fillStyle = '#46d07c'; g.fill(); } }
  }
  /* 挡风玻璃外面的路，给 HUD 垫底：黑色的地方就是透明的 */
  function road(g, w, h, s, t) {
    const y = h * .56; g.fillStyle = P2.lg(g, 0, 0, 0, y, ['#17232f', '#2b3d4c', '#6d6a66']); g.fillRect(0, 0, w, y); g.fillStyle = '#26323a'; g.beginPath(); g.moveTo(0, y); for (let i = 0; i <= 24; i++) g.lineTo(w * i / 24, y - h * (.05 + .06 * Math.abs(Math.sin(i * 1.7) * Math.cos(i * .6)))); g.lineTo(w, y); g.fill();
    g.fillStyle = P2.lg(g, 0, y, 0, h, ['#2b322a', '#1a1f18']); g.fillRect(0, y, w, h - y); const c = w / 2; g.fillStyle = P2.lg(g, 0, y, 0, h, ['#363a3e', '#1b1d20']); g.beginPath(); g.moveTo(c - w * .012, y); g.lineTo(c + w * .012, y); g.lineTo(c + w * .62, h); g.lineTo(c - w * .62, h); g.fill();
    const run = !s ? 0 : s.run != null ? s.run : s.odo * 1000; g.fillStyle = 'rgba(222,222,212,.6)'; for (const q of [-1, 1]) for (let i = 0; i < 16; i++) { const z = 4 + i * 9 - run % 9, z2 = z + 4; if (z < 2.4) continue; const p = d => [c + q * w * .2 * 3 / d, y + (h - y) * 3 / d], a = p(z), b = p(z2), k = w * .004 * 3; g.beginPath(); g.moveTo(a[0] - k / z, a[1]); g.lineTo(a[0] + k / z, a[1]); g.lineTo(b[0] + k / z2, b[1]); g.lineTo(b[0] - k / z2, b[1]); g.fill(); }
  }
  /* 假地图：地图投屏时垫在画面底下 */
  function map(g, x, y, w, h, s) {
    g.save(); g.beginPath(); g.rect(x, y, w, h); g.clip(); g.fillStyle = '#1f2a33'; g.fillRect(x, y, w, h); g.translate(x + w / 2, y + h * .68); const k = Math.max(.5, w / 700); g.scale(k, k); g.rotate(-(s ? s.heading : 0) * RAD); const px = s ? s.x : 0, py = s ? -s.y : 0, B = 260; g.translate(-(px % B), -(py % B)); const N = 6;
    for (let i = -N; i <= N; i++) { g.strokeStyle = i % 2 ? '#33424e' : '#46596a'; g.lineWidth = i % 2 ? 12 : 26; g.beginPath(); g.moveTo(i * B, -N * B); g.lineTo(i * B, N * B); g.moveTo(-N * B, i * B); g.lineTo(N * B, i * B); g.stroke(); } g.fillStyle = '#27343e'; for (let i = -N; i < N; i++) for (let j = -N; j < N; j++) { g.fillRect(i * B + 34, j * B + 34, 90, 80); g.fillRect(i * B + 146, j * B + 60, 70, 130); } g.restore();
    g.save(); g.beginPath(); g.rect(x, y, w, h); g.clip(); g.strokeStyle = '#3d9bff'; g.lineWidth = 16 * k; g.lineCap = 'round'; g.beginPath(); g.moveTo(x + w / 2, y + h * .68); g.lineTo(x + w / 2, y + h * .3); g.lineTo(x + w * .74, y + h * .3); g.stroke(); g.translate(x + w / 2, y + h * .68); g.scale(k, k); P2.poly(g, [[0, -24], [17, 18], [0, 9], [-17, 18]]); g.fillStyle = '#fff'; g.fill(); g.strokeStyle = '#1769c4'; g.lineWidth = 4; g.stroke(); g.restore();
  }
  /* 中控页的预览没有虚拟车，从实时数据里凑出上面几个函数要的数 */
  const LEV = {P: 0, D: 5, N: 6, R: 7, M: 8}, from = D => ({on: true, shown: D.spd || 0, kw: D.pwr || 0, odo: D.odo || 0, run: D.run, x: 0, y: D.run, heading: D.heading || 0, limit: D.limit || 0, eng: D.engOn ? 2 : 0, others: D.cars.map(c => [c.x, c.z]),
    in: {lever: LEV[D.gear] || 0, soc: D.soc || 0, fuel: D.fuel || 0, belt: D.unbelt ? 1 : 0, hyb: Math.max(0, HYB.indexOf(D.hyb)), four: D.four === '4L' ? 4 : D.four === '4H' ? 3 : 2, mode: 0, pos: D.pos ? 1 : 0, espOff: D.espOff ? 1 : 0, hudSw: 1, hudDrv: 1, acc: 0}});
  /* 原厂在哪里写字：编辑时标出来。仪表上这些会盖住我们的画面，HUD 上也是 */
  const KEEP = {cluster: [[400, 56, 262, 70, '灯'], [932, 56, 220, 40, '挡位'], [1318, 98, 60, 60, '限速'], [1716, 240, 54, 58, '示宽灯'], [188, 548, 60, 38, 'EV'], [1670, 494, 62, 54, '菜单']], hud: [[118, 87, 104, 52, '车速'], [150, 141, 43, 46, '限速'], [222, 93, 137, 43, '车道和前车'], [294, 31, 12, 11, '巡航']]};
  return {EDGE, KEEP, clusterUnder, clusterOver, hudOver, road, map, from};
})();
