/* 黑堂：战争机器里的一座圣堂，烛火前面是黄铜仪表。左边辉光管报车速，右边荧光屏报动力；提醒写在羊皮纸条上，贴在窗前 */
'use strict';
(function () {
  const L = {x: 395, y: 372}, R = {x: 1525, y: 372}, A0 = -138, A1 = 138, INK = '#241509', RD = '#a01c10', GR = '#6dffa4', DIM = 'rgba(109,255,164,.62)', AM = '#ffb23a', C = {f: F.crt, w: 400}, CR = o => Object.assign({}, C, o), IV = {f: F.rom, w: 700};
  /* 辉光管里的数字，自己画的笔画，56×100 一格 */
  const DIG = {0: 'M28 4C47 4 52 26 52 50S47 96 28 96 4 74 4 50 9 4 28 4Z', 1: 'M13 21L31 5V96', 2: 'M6 27C6 12 15 4 28 4S51 13 51 27C51 46 28 62 5 95H52', 3: 'M6 13C12 7 20 4 28 4 42 4 50 13 50 26S40 47 25 48C42 48 52 57 52 72S42 96 27 96C17 96 9 92 4 84', 4: 'M40 96V5L4 68H54', 5: 'M48 5H13L9 46C14 40 21 37 29 37 43 37 52 49 52 66S43 96 27 96C17 96 9 92 4 84', 6: 'M46 11C41 6 36 4 30 4 13 4 4 26 4 56 4 80 13 96 29 96S52 84 52 68 43 41 30 41C18 41 8 50 5 62', 7: 'M4 5H52C36 34 25 62 21 96', 8: 'M28 48C16 46 7 38 7 25S15 4 28 4 49 13 49 25 40 46 28 48C14 50 4 59 4 73S14 96 28 96 52 87 52 73 42 50 28 48Z', 9: 'M10 89C15 94 20 96 26 96 43 96 52 74 52 45 52 20 43 4 27 4S4 16 4 32 13 59 26 59C38 59 48 50 51 38', '-': 'M10 50H46'};
  const pos = p => A0 + (A1 - A0) * (p + 60) / 210, sp = v => A0 + (A1 - A0) * Math.min(1, v / 240);
  let lever = -1;
  /* 又有导航又有歌时，同一个位置六秒换一次；停着不换 */
  const other = (D, n) => n && D.title && D.real > 1 ? Math.floor(D.t / 6) % 2 : 0;
  Theme('grim', {
    name: '黑堂', tip: '黄铜仪表和烛光圣堂', color: '#e0912f', window: {x: 640, y: 130, w: 640, h: 440}, frame: 'frame.webp',
    wall: {pic: 'wall.webp', over: 0},
    key: (D, S) => P2.key(D) + '|' + D.pw.id + '|' + D.title + '|' + D.artist + '|' + D.nav.cur + '|' + P2.flash('grim', D.warn.join(), D.t) + '|' + other(D, S.nav()),
    /* 刻度、字都是刻在象牙盘上的，画一次 */
    base(g, D) {
      /* 炉火照在铜上 */
      g.globalCompositeOperation = 'lighter'; for (const x of [395, 1525]) { g.fillStyle = P2.rg(g, x, 660, 4, 158, ['rgba(255,110,24,.24)', 'rgba(255,70,10,.08)', 'rgba(255,60,0,0)']); g.fillRect(x - 200, 500, 400, 220); } g.globalCompositeOperation = 'source-over';
      for (const [c, lab] of [[L, 'km/h'], [R, '']]) { P2.ticks(g, c.x, c.y, 175, 185, A0, A1, c === L ? 48 : 42, 1.6, 'rgba(36,21,9,.78)'); P2.arc(g, c.x, c.y, 185, A0, A1, 1.6, 'rgba(36,21,9,.7)'); if (lab) P2.t(g, lab, c.x, c.y + 157, 23, INK, IV); }
      P2.ticks(g, L.x, L.y, 169, 185, A0, A1, 12, 3.4, INK); P2.nums(g, L.x, L.y, 152, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200, 220, 240].map(v => v % 40 ? '' : v), 23, INK, IV); P2.arc(g, L.x, L.y, 181, sp(120), A1, 8, 'rgba(160,28,16,.55)');
      P2.ticks(g, R.x, R.y, 169, 185, A0, A1, 7, 3.4, INK); P2.arc(g, R.x, R.y, 181, A0, pos(0), 8, 'rgba(24,120,104,.60)'); P2.arc(g, R.x, R.y, 181, pos(90), A1, 8, 'rgba(160,28,16,.60)');
      for (const x of [331, 395, 459]) { g.save(); g.translate(x - 21, 326); g.scale(.75, .92); g.lineWidth = 2.2; g.strokeStyle = 'rgba(255,170,90,.085)'; for (const d of ['8', '0', '4', '7']) g.stroke(new Path2D(DIG[d])); g.restore(); }
      /* 荧光屏 */
      g.save(); g.beginPath(); g.arc(R.x, R.y, 111, 0, TAU); g.clip(); g.fillStyle = P2.rg(g, R.x, R.y, 10, 130, ['rgba(24,120,66,.60)', 'rgba(8,56,30,.45)', 'rgba(2,20,10,.5)']); g.fillRect(R.x - 112, R.y - 112, 224, 224); g.strokeStyle = 'rgba(109,255,164,.20)'; g.lineWidth = 1.3; for (const r of [98, 72]) { g.beginPath(); g.arc(R.x, R.y, r, 0, TAU); g.stroke(); } P2.ticks(g, R.x, R.y, 92, 98, 0, 360, 60, 1.3, 'rgba(109,255,164,.34)'); P2.ticks(g, R.x, R.y, 84, 98, 0, 360, 12, 1.8, 'rgba(109,255,164,.45)'); g.fillStyle = 'rgba(0,10,4,.20)'; for (let y = -112; y < 112; y += 3) g.fillRect(R.x - 112, R.y + y, 224, 1); g.restore();
      ['P', 'R', 'N', 'D', 'M'].forEach((s, i) => P2.t(g, s, 619, 264 + i * 54.5, 26, 'rgba(36,21,9,.86)', IV)); ['2H', '4H', '4L'].forEach((s, i) => P2.t(g, s, 1301, 262 + i * 46, 22, 'rgba(36,21,9,.86)')); ['前', '中', '后'].forEach((s, i) => P2.t(g, s, 1301, 408 + i * 42, 18, 'rgba(36,21,9,.86)'));
      P2.icon(g, 'batt', 272, 612, 23, '#e8c98a'); P2.icon(g, 'fuel', 1648, 612, 23, '#e8c98a');
    },
    slow(g, D, S) {
      const n = S.nav(), e = D.soc, f = D.fuel, low = v => v != null && v <= 10, w = D.warn;
      /* 动力表的数随单位换 */
      P2.nums(g, R.x, R.y, 152, A0, A1, D.pw.marks, D.pw.id === 'rpm' ? 20 : 22, i => i < 2 ? '#0d5a4c' : i > 5 ? RD : INK, IV); P2.t(g, D.pw.name, R.x, R.y + 157, 20, INK, {max: 150});
      if (D.limit) { const p = P2.xy(L.x, L.y, 177, sp(D.limit)); g.beginPath(); g.arc(p[0], p[1], 8, 0, TAU); g.fillStyle = '#b01c12'; g.fill(); g.strokeStyle = 'rgba(255,190,170,.6)'; g.lineWidth = 1.5; g.stroke(); }
      P2.drum(g, D.odo, L.x, 457, 6, 17, 20, {col: '#efe0bd', edge: '#120a05', f: F.cond});
      /* 液柱：左边电，右边油 */
      const tube = (x, k, c, r) => { const W = 172, q = Math.max(0, Math.min(1, (k || 0) / 100)) * W; if (q > 2) { P2.rr(g, r ? x + W - q : x, 603, q, 18, 8); g.fillStyle = P2.lg(g, 0, 603, 0, 621, [P2.mix(c, '#000000', .35), c, P2.mix(c, '#ffffff', .45), c, P2.mix(c, '#000000', .45)]); g.shadowColor = c; g.shadowBlur = 12; g.fill(); g.shadowBlur = 0; } g.fillStyle = 'rgba(255,255,255,.16)'; g.fillRect(x, 605, W, 2); g.fillStyle = 'rgba(0,0,0,.4)'; for (let i = 1; i < 4; i++) g.fillRect(x + W * i / 4 - .7, 603, 1.4, 18); };
      tube(326, e, low(e) ? '#ff3a26' : '#34e6a0'); tube(1422, f, low(f) ? '#ff3a26' : '#ff9a2c', 1); P2.t(g, P2.n(e) + '%', 587, 602, 22, low(e) ? RD : INK); P2.t(g, P2.n(D.ev) + ' km', 587, 621, 18, INK); 
      /* 方向盘加热的小牌子盖住油量牌的上半截，开着时两行并成一行 */
      if (D.steerHeat) P2.t(g, P2.n(f) + '%  ' + P2.n(D.dte) + ' km', 1333, 618, 19, low(f) ? RD : INK, {max: 122}); else { P2.t(g, P2.n(f) + '%', 1333, 602, 22, low(f) ? RD : INK); P2.t(g, P2.n(D.dte) + ' km', 1333, 621, 18, INK); }
      /* 四驱和三把锁 */
      const on = (y, h) => { P2.rr(g, 1285, y - h / 2, 32, h, 4); g.fillStyle = '#1a0d05'; g.fill(); g.strokeStyle = AM; g.lineWidth = 1.6; g.stroke(); }; const i4 = ['2H', '4H', '4L'].indexOf(D.four); if (i4 >= 0) { on(262 + i4 * 46, 32); P2.t(g, D.four, 1301, 263 + i4 * 46, 23, AM, {glow: ['#ff7a10', 10]}); } [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((q, i) => { if (q[1]) { on(408 + i * 42, 28); P2.t(g, q[0], 1301, 409 + i * 42, 19, AM, {glow: ['#ff7a10', 10]}); } });
      /* 底下的荧光屏：左边怎么走（没有就写歌），右边模式和钟 */
      const Y = 611, bad = S.mapped && w.length; let x = 702; if (bad) { g.fillStyle = P2.flash('grim', w.join(), D.t) ? GR : '#38c878'; g.fillRect(692, 594, 316, 34); P2.t(g, w.slice(0, 3).join(' '), 850, Y, 23, '#03180b', {max: 304}); }
      else if (n) { P2.arrow(g, n.icon, x + 16, Y, 34, GR, {glow: [GR, 8]}); x += 42; x += P2.t(g, n.icon === 'rear' ? n.dist.toFixed(1) + ' m' : P2.dist(n.dist), x, Y, 34, GR, CR({a: 'l', glow: [GR, 8], max: 116})) + 12; P2.t(g, n.road, x, Y, 22, GR, {a: 'l', max: 1012 - x}); }
      else if (D.title) { P2.icon(g, 'note', x + 10, Y, 24, GR); P2.t(g, D.title, x + 32, 601, 21, GR, {a: 'l', max: 276, glow: [GR, 6]}); P2.t(g, D.artist, x + 32, 623, 17, DIM, {a: 'l', max: 276}); }
      else P2.t(g, '总续航 ' + P2.n(D.range) + ' km', x, Y, 23, GR, {a: 'l', max: 300, glow: [GR, 6]});
      P2.t(g, D.clock, 1222, Y, 40, GR, CR({a: 'r', glow: [GR, 8], max: 92})); if (other(D, n)) { P2.t(g, D.title, 1120, 601, 19, GR, {a: 'r', max: 200}); P2.t(g, D.artist, 1120, 623, 17, DIM, {a: 'r', max: 200}); } else { P2.t(g, (D.mode || '--') + ' ' + (D.hyb || '--'), 1120, 601, 21, GR, {a: 'r', max: 200}); P2.t(g, '本次 ' + P2.n(D.trip, 1) + '  ' + D.air, 1120, 623, 17, DIM, {a: 'r', max: 210}); }
      g.fillStyle = 'rgba(0,14,6,.30)'; for (let y = 588; y < 634; y += 3) g.fillRect(687, y, 546, 1);
      if (!S.mapped) w.slice(0, 3).forEach((q, k) => paper(g, q, 684 + k * 74, 122, [-.018, .014, -.006][k]));
    },
    fast: [
      {box: [203, 180, 384, 384], key: D => D.kmh + (D.over ? '!' : '') + P2.step(sp(D.spdF), .25), draw(g, D, S) { tubes(g, D.kmh.length > 2 ? D.kmh.slice(-3) : (' ' + D.kmh).slice(-3).padStart(3), D.over); pin(g, L, S.sweep > 0 ? A0 + (A1 - A0) * S.sweep : sp(D.spdF)); }},
      {box: [1333, 180, 384, 384], key: D => D.pw.text + D.pw.u + P2.step(pos(D.pw.on ? D.pw.p : 0), .25), draw(g, D, S) { P2.big(g, 'grW', D.pw.text, R.x, R.y - 6, 84, GR, CR({max: 150, glow: [GR, 10]})); P2.big(g, 'grU', D.pw.u, R.x, R.y + 46, 30, GR, CR({max: 120, glow: [GR, 6]})); pin(g, R, S.sweep > 0 ? A0 + (A1 - A0) * S.sweep : pos(D.pw.on ? D.pw.p : 0)); }},
      /* 挡杆：黑铁牌滑到那一格，字是亮的 */
      {box: [589, 227, 60, 292], key: D => { const i = 'PRNDM'.indexOf(D.gear || '?'); if (i < 0) { lever = -1; return ''; } lever = lever < 0 || Math.abs(lever - i) < .02 ? i : i + (lever - i) * Math.exp(-D.dt / .09); return D.gear + D.gearN + lever.toFixed(2); }, draw(g, D) {
        g.translate(589, 227 + lever * 54.5); P2.rr(g, 9, 10, 42, 54, 6); g.fillStyle = P2.lg(g, 0, 10, 0, 64, ['#3a2414', '#140a05', '#2a190d']); g.fill(); g.strokeStyle = '#d99a3c'; g.lineWidth = 2; g.stroke(); const m = D.gear === 'R' ? '#ff5a3a' : '#ffbe50'; P2.t(g, D.gear, D.gearN ? 24 : 30, 38, 34, m, {f: F.cond, glow: [m, 12]}); if (D.gearN) P2.t(g, D.gearN, 41, 45, 21, m);
      }}
    ]
  });
  /* 辉光管。光晕费时间，每个数字存一张小图 */
  function tubes(g, s, hot) {
    const c = hot ? '#ff4028' : '#ff7e22', d = hot ? '#ffd0c0' : '#ffe9c4'; for (let i = 0; i < 3; i++) if (s[i] !== ' ') g.drawImage(P2.spr('grN' + s[i] + (hot ? 'h' : ''), 1, 84, 144, q => { q.translate(21, 26); q.scale(.75, .92); q.lineCap = q.lineJoin = 'round'; const p = new Path2D(DIG[s[i]]); q.shadowColor = c; q.shadowBlur = 24; q.strokeStyle = c; q.lineWidth = 11; q.stroke(p); q.stroke(p); q.shadowBlur = 0; q.strokeStyle = d; q.lineWidth = 5.4; q.stroke(p); }), 289 + i * 64, 300);
  }
  /* 短指针，走在象牙圈上 */
  const pin = (g, c, a) => P2.needle(g, 'grP', c.x, c.y, a, 184, 40, 1, q => {
    P2.poly(q, [[-6, -120], [6, -120], [2, -181], [-2, -181]]); q.fillStyle = 'rgba(0,0,0,.38)'; q.save(); q.translate(4, 4); q.fill(); q.restore(); q.fillStyle = '#160c07'; q.fill(); P2.poly(q, [[-3.2, -146], [3.2, -146], [1.4, -181], [-1.4, -181]]); q.fillStyle = '#d0260f'; q.fill();
  });
  /* 羊皮纸条，火漆封口，竖着写提醒 */
  function paper(g, s, x, y, a) {
    const n = Math.min(11, s.length), h = 74 + n * 29, c = P2.spr('grO' + s, 1, 90, h + 20, q => {
      const r = i => { const v = Math.sin(i * 91.7 + s.length * 7) * 437.5; return v - Math.floor(v); }; q.translate(45, 6); q.beginPath(); q.moveTo(-27, 22); q.lineTo(27, 22); for (let i = 0; i <= 12; i++) q.lineTo(27 + (r(i) - .6) * 4, 22 + (h - 34) * i / 12); for (let i = 0; i <= 7; i++) q.lineTo(27 - 54 * i / 7, h - 12 + (r(i + 20) - .3) * 14); for (let i = 12; i >= 0; i--) q.lineTo(-27 + (r(i + 40) - .4) * 4, 22 + (h - 34) * i / 12); q.closePath();
      q.shadowColor = 'rgba(0,0,0,.7)'; q.shadowBlur = 9; q.shadowOffsetY = 4; q.fillStyle = P2.lg(q, -27, 0, 27, h, ['#e9d5a4', '#dcc28a', '#c9a866', '#a87d42']); q.fill(); q.shadowColor = 'transparent'; q.strokeStyle = 'rgba(92,52,16,.55)'; q.lineWidth = 1.6; q.stroke();
      for (let i = 0; i < n; i++) P2.t(q, s[i], 0, 66 + i * 29, 27, '#7c0f08', {f: F.song});
      q.fillStyle = P2.rg(q, -5, 16, 2, 26, ['#ff6a4e', '#c01e10', '#6a0a06']); q.beginPath(); for (let i = 0; i <= 18; i++) { const b = i / 18 * TAU, u = 20 + 3 * Math.sin(b * 5 + 1) + 1.6 * Math.sin(b * 8); q.lineTo(u * Math.cos(b), 22 + u * Math.sin(b)); } q.closePath(); q.fill(); q.strokeStyle = 'rgba(60,4,2,.65)'; q.lineWidth = 2; q.beginPath(); q.arc(0, 22, 12.5, 0, TAU); q.stroke(); P2.t(q, '!', 0, 23, 21, '#ffd9c6');
    });
    g.save(); g.translate(x, y); g.rotate(a); g.drawImage(c, -45, -6); g.restore();
  }
})();
