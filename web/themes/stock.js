/* 原厂加 3D：原厂仪表全部保留，只在中间加一块三维车。原厂没有的写在车旁边：电功率、转速，停着时是用电 */
'use strict';
(function () {
  const TX = '#eef3f7', LT = '#c3ced8', DM = '#93a0ab', BL = '#4aa8ff', GR = '#4fd08a', RD = '#ff5040', W = {x: 612, y: 128, w: 690, h: 452};
  /* 左下两行，各占各的位置：第一行电功率，第二行转速；停着时是用电和空调 */
  const rows = D => { const e = P2.el(D), q = P2.pw(D), f = P2.facts(D); return D.pw.id === 'use' ? [[q[1], q[0], 'kW', q[2]], f[0]] : [[e[1], e[0], 'kW', e[2]], D.split || D.rp.real && D.engOn ? ['转速', D.rp.text, 'rpm'] : null]; }, locks = D => D.off || D.four === '4L' || D.lockR;
  const row = i => { const y = 474 + i * 36; return {box: [630, y - 18, 184, 36], key: (D, S) => { const q = rows(D)[i]; return S.mapped || !q ? '' : q.join(); }, draw(g, D) { const q = rows(D)[i]; P2.t(g, q[0], 635, y + 1, 21, q[3] ? GR : LT, {a: 'l', line: ['rgba(0,0,0,.6)', 4]}); P2.rich(g, (q[1] + ' ' + q[2]).trim(), 808, y, 33, q[3] ? GR : TX, {a: 'r', max: 126, dm: q[3] ? GR : LT, small: 19, line: ['rgba(0,0,0,.6)', 4]}); }}; };
  Theme('stock', {
    name: '原厂加 3D', tip: '原厂仪表全部保留，只在中间加一块三维车或导航', color: '#4aa8ff', window: W, partial: 1,
    scene: {x: W.x, y: W.y, w: W.w, h: W.h, r: 30}, need: ['tilt'],
    car: {box: [713, 212, 488, 368], look: {sky: '#4a6078', hor: '#c3d2e0', gnd: '#20262c', key: '#ffffff', keyDir: [-.45, .75, .4], box: 1.3, shadow: .8}, cam: {yaw: .42, pitch: .14, fov: .352, hor: .2139}},
    slow(g, D, S) {
      const m = S.mapped, n = S.nav(); if (m) return; g.strokeStyle = 'rgba(255,255,255,.12)'; g.lineWidth = 2; P2.rr(g, W.x + 1, W.y + 1, W.w - 2, W.h - 2, 30); g.stroke();
      if (n) { P2.arrow(g, n.icon, 806, 168, 42, BL); P2.t(g, P2.dist(n.dist), 838, 168, 32, TX, {a: 'l'}); P2.t(g, n.road, 950, 169, 25, TX, {a: 'l', max: 250}); } else P2.t(g, D.anyOpen ? D.warn[0] : (D.mode || '') + '  ' + (D.four || '') + '  ' + (D.hyb || ''), 957, 166, 24, D.anyOpen ? '#ffb0a6' : DM); if (D.limit) P2.limit(g, D.limit, 1256, 176, 25);
      P2.tyres(g, D, 1206, 520, {col: '#ffffff', size: 18, h: 34, line: 'rgba(255,255,255,.5)', bad: RD, temp: 1, dim: DM}); [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((k, i) => { if (!locks(D)) return; P2.pill(g, 656 + i * 48, 546, 42, 32, k[1] ? 'rgba(74,168,255,.3)' : 'rgba(0,0,0,.4)', k[1] ? BL : 'rgba(255,255,255,.2)', 1.5, 8); P2.t(g, k[0], 656 + i * 48, 547, 19, k[1] ? TX : DM); });
    },
    fast: [row(0), row(1), P2.strip({box: [636, 536, 500, 36], col: TX, dm: LT, size: 25, small: 18, line: ['rgba(0,0,0,.6)', 4], on: (D, S) => !S.mapped && !locks(D)})].concat(P2.tilts({x: 957, y: 350, r: 190, dx: 250, col: '#ffffff', hot: BL}, (D, S) => !S.mapped && S.view === 'trail'))
  });
})();
