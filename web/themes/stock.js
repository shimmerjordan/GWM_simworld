/* 原厂加 3D：原厂仪表全部保留，只在中间加一块三维车 */
'use strict';
(function () {
  const TX = '#eef3f7', DM = '#93a0ab', BL = '#4aa8ff', GR = '#4fd08a', RD = '#ff5040', W = {x: 612, y: 128, w: 690, h: 452};
  Theme('stock', {
    name: '原厂加 3D', tip: '原厂仪表全部保留，只在中间加一块三维车或导航', color: '#4aa8ff', window: W, partial: 1,
    car: {box: [W.x, W.y, W.w, W.h], radius: 30, look: {sky: '#4a6078', hor: '#c3d2e0', gnd: '#20262c', key: '#ffffff', keyDir: [-.45, .75, .4], box: 1.3, g: [1, 0, 1, 0], c0: '#1a1f25', c1: '#f3f6f9', c2: '#33383e', fade: [5, 26, .6, .95], shadow: .8, reflect: .10, other: '#6d7883'},
      cam: {drive: {pitch: .15, dist: 14, at: [0, 1.0, -3], fov: .53, hor: .42}, park: {hor: .30, pitch: .14}}},
    under(g) { P2.rr(g, W.x, W.y, W.w, W.h, 30); g.fillStyle = P2.lg(g, 0, W.y, 0, W.y + W.h, ['#0b1016', '#1b2530', '#0d1217']); g.fill(); },
    slow(g, D, S) {
      const m = S.mapped, n = S.nav(); if (m) return; g.strokeStyle = 'rgba(255,255,255,.12)'; g.lineWidth = 2; P2.rr(g, W.x + 1, W.y + 1, W.w - 2, W.h - 2, 30); g.stroke();
      if (n) { P2.arrow(g, n.icon, 806, 168, 42, BL); P2.t(g, P2.dist(n.dist), 838, 168, 32, TX, {a: 'l'}); P2.t(g, n.road, 950, 169, 25, TX, {a: 'l', max: 250}); } else P2.t(g, D.anyOpen ? D.warn[0] : (D.mode || '') + '  ' + (D.four || '') + '  ' + (D.hyb || ''), 957, 166, 24, D.anyOpen ? '#ffb0a6' : DM); if (D.limit) P2.limit(g, D.limit, 1256, 176, 25);
      P2.tyres(g, D, 1206, 520, {col: '#ffffff', size: 18, h: 34, line: 'rgba(255,255,255,.5)', bad: RD, temp: 1, dim: DM}); [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((k, i) => { if (!(D.off || D.four === '4L' || D.lockR)) return; P2.pill(g, 656 + i * 48, 546, 42, 32, k[1] ? 'rgba(74,168,255,.3)' : 'rgba(0,0,0,.4)', k[1] ? BL : 'rgba(255,255,255,.2)', 1.5, 8); P2.t(g, k[0], 656 + i * 48, 547, 19, k[1] ? TX : DM); });
    },
    fast(g, D, S) { if (D.blink && D.turnL) P2.sig(g, 664, 168, 40, -1, GR); if (D.blink && D.turnR) P2.sig(g, D.limit ? 1206 : 1250, 168, 40, 1, GR); if (!S.mapped && S.view === 'trail') P2.tilt(g, D, {x: 957, y: 350, r: 190, dx: 250, col: '#ffffff', hot: BL}); }
  });
})();
