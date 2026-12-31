/* HUD 的几套画面。黑色在挡风玻璃上就是透明，所以只画线条和字，不铺底。
   三种排法：原厂 HUD 开着时避开它的车速、限速和车道，只用四周；原厂的辅助驾驶显示关了，右半边也能用；原厂整个关掉时整屏都用。 */
'use strict';
(function () {
  const OFF = 'rgba(255,255,255,.16)';
  /* 原厂的字占着的地方（480×240，可见区 x 25–441、y 2–228）：车速 120–220 × 89–137，限速牌 152–191 × 143–185，车道和前车 225–357 × 33–134 */
  const L = {x: 72, w: 80}, R = {x: 401, w: 72};
  const DEF_ZONES = 'heat:28,8,64,22;power:136,8,208,20;nav:28,36,86,156;gear:363,36,76,46;energy:363,86,76,106;status:48,200,386,26';
  let zRaw = null, zList = [];
  function zonesOf(S) {
    const raw = S.set.hudZones == null ? DEF_ZONES : '' + S.set.hudZones;
    if (raw === zRaw) return zList;
    zRaw = raw; zList = [];
    if (!raw) return zList;
    raw.split(';').forEach(p => {
      const i = p.indexOf(':'); if (i <= 0) return;
      const a = p.slice(i + 1).split(','); if (a.length !== 4 && a.length !== 6) return;
      const x = +a[0], y = +a[1], w = +a[2], h = +a[3];
      if (w >= 16 && h >= 12) zList.push({what: p.slice(0, i), x: x, y: y, w: w, h: h, opacity: a.length === 6 ? +a[4] : 100, feather: +a[5] || 0});
    });
    return zList;
  }
  function zoneOf(S, what) { const l = zonesOf(S); for (let i = 0; i < l.length; i++) if (l[i].what === what) return l[i]; return null; }
  /* 坦克 400 原厂 HUD 无独立关闭驾驶辅助的开关，避免半屏模式误入原厂中心区 */
  const half = (D, S) => (S.set.car || 'tank400') !== 'tank400' && D.hudDrv === false;
  function make(id, s) {
    const f = {f: s.f}, big = Object.assign({f: s.f}, s.num || {}), z = s.zh ? {f: s.zh, w: s.zw || 700} : {}, HOT = s.hot, C = s.col, G = s.ok || '#4dffa6', W = s.bad || '#ff4d3d', D0 = s.dim || P2.rgba(C, .62), bars = s.bars || 10;
    const col3 = (g, x, y, D, s2) => { /* 油、电两条 */ const e = D.soc, u = D.fuel, dy = s2 ? 6.2 : 8, bh = s2 ? 4.4 : 5.5, iy = s2 ? -56 : -58, by = s2 ? 18 : 32, py = s2 ? 32 : 52, ky = s2 ? 47 : 70; [[u, 'fuel', u <= 10 ? W : HOT, D.dte], [e, 'batt', e <= 10 ? W : G, D.ev]].forEach((q, i) => { const xx = x - 19 + i * 38; P2.icon(g, q[1], xx, y + iy, s2 ? 15 : 17, q[2]); for (let k = 0; k < bars; k++) { g.fillStyle = (k + .5) / bars <= q[0] / 100 ? q[2] : OFF; g.fillRect(xx - 7.5, y + by - k * dy, 15, bh); } P2.t(g, P2.n(q[0]), xx, y + py, s2 ? 16 : 17, C, f); P2.t(g, P2.n(q[3]), xx, y + ky, 12, D0, f); }); };
    const nav = (g, n, x, y, w, k) => { P2.arrow(g, n.icon, x, y, 54 * k, HOT, s.glow ? {glow: [HOT, 8]} : null); P2.t(g, P2.dist(n.dist), x, y + 46 * k, 24 * k, C, Object.assign({max: w}, f)); P2.t(g, n.road, x, y + 69 * k, 16 * k, C, Object.assign({max: w}, z)); };
    const wide = (g, D, n, y, x0, x1) => { const cx = (x0 + x1) / 2; if (D.warn.length) { P2.icon(g, 'warn', x0 + 14, y, 20, W); P2.t(g, D.warn.slice(0, 2).join('  '), cx + 10, y + 1, 19, W, Object.assign({max: x1 - x0 - 40}, z)); } else if (n && n.left != null) { P2.t(g, '剩 ' + P2.dist(n.left) + '   ' + P2.time(n.time), cx, y + 1, 17, D0, Object.assign({max: x1 - x0}, z)); } else P2.t(g, (D.mode || '') + '  ' + (D.four || '') + '  ' + (D.hyb || '') + '   ' + P2.n(D.range) + ' km', cx, y + 1, 17, D0, Object.assign({max: x1 - x0}, z)); };
    function drawSlowZone(g, D, S, q, zs) {
      const x = q.x, y = q.y, w = q.w, h = q.h, cx = x + w / 2, cy = y + h / 2, n = S.nav(), framed = !!S.set.zoneFrame, glw = s.glow ? {glow: [HOT, 8]} : null;
      g.save(); g.beginPath(); g.rect(x, y, w, h); g.clip();
      if (framed && w >= 40 && h >= 24 && q.what !== 'turn') {
        g.strokeStyle = P2.rgba(C, .62); g.lineWidth = 1.3;
        if (id === 'mecha') {
          const c = Math.min(8, w * .14, h * .22);
          P2.poly(g, [[x + 1 + c, y + 1], [x + w - 1 - c, y + 1], [x + w - 1, y + 1 + c], [x + w - 1, y + h - 1 - c], [x + w - 1 - c, y + h - 1], [x + 1 + c, y + h - 1], [x + 1, y + h - 1 - c], [x + 1, y + 1 + c]]);
        } else P2.rr(g, x + 1, y + 1, w - 2, h - 2, 6);
        g.stroke();
      }
      if (q.what === 'nav') {
        if (n) {
          if (w >= h * 1.65) {
            const as = Math.min(h * .72, 36); P2.arrow(g, n.icon, x + as * .65 + 4, cy, as, HOT, glw);
            const tx = x + as * 1.3 + 8, fs = Math.min(22, h * .46);
            if (h >= 40 && n.road) { P2.t(g, P2.dist(n.dist), tx, cy - h * .18, fs, C, Object.assign({a: 'l', max: w - as * 1.3 - 12}, f)); P2.t(g, n.road, tx, cy + h * .22, Math.min(15, h * .34), D0, Object.assign({a: 'l', max: w - as * 1.3 - 12}, z)); }
            else P2.t(g, P2.dist(n.dist) + (n.road ? ' ' + n.road : ''), tx, cy + 1, fs, C, Object.assign({a: 'l', max: w - as * 1.3 - 12}, z));
          } else {
            const k = Math.max(.55, Math.min(1.4, w / 80, h / 128));
            nav(g, n, cx, y + h * .34, w - 8, k);
          }
        } else if (D.limit) P2.limit(g, D.limit, cx, cy, Math.min(20, w * .36, h * .38), {bg: '#000', fg: '#fff'});
        else if (D.heading != null) P2.t(g, P2.dir(D.heading), cx, cy, Math.min(20, h * .45, w * .32), D0, z);
      } else if (q.what === 'map') {
        if (S.mapped) {
          let hasNav = false; for (let i = 0; i < zs.length; i++) if (zs[i].what === 'nav') hasNav = true;
          if (n && !hasNav && w >= 64 && h >= 44) { P2.arrow(g, n.icon, x + 18, y + 18, 22, HOT); P2.t(g, P2.dist(n.dist), x + 32, y + 19, 16, '#fff', Object.assign({a: 'l', max: w - 38, line: ['#000', 3]}, f)); }
        } else {
          P2.t(g, '未开地图', cx, cy, Math.min(15, h * .35), D0, Object.assign({max: w - 10}, z));
        }
      } else if (q.what === 'gear') {
        const gt = D.gear ? D.gear + (D.gearN || '') : '--', sub = h >= 68 && (D.mode || D.four);
        const fs = Math.max(16, Math.min(sub ? h * .52 : h * .76, w * .62));
        P2.t(g, gt, cx, sub ? y + h * .40 : cy + 1, fs, D.gear === 'R' ? W : C, Object.assign({max: w - 6}, big));
        if (sub) P2.t(g, (D.mode || '') + (D.four ? ' ' + D.four : ''), cx, y + h * .78, Math.min(15, h * .22), D0, Object.assign({max: w - 8}, z));
      } else if (q.what === 'energy') {
        const u = D.fuel, e = D.soc;
        if (w >= h * 1.25) {
          const rh = h / 2, bw = Math.max(24, w - 74);
          [[u, 'fuel', u <= 10 ? W : HOT, D.dte, y + rh * .5], [e, 'batt', e <= 10 ? W : G, D.ev, y + rh * 1.5]].forEach(r => {
            const is = Math.min(15, rh * .7); P2.icon(g, r[1], x + 11, r[4], is, r[2]);
            P2.bar(g, x + 22, r[4] - 3.5, bw, 7, r[0] / 100, r[2], OFF, s.segs || {segs: 10, gap: 1.5});
            P2.t(g, P2.n(r[0]) + '%', x + w - 4, r[4] + .5, Math.min(14, rh * .68), C, Object.assign({a: 'r', max: 46}, f));
          });
        } else {
          const dx = Math.min(20, w * .25), top = y + 14, bot = y + h - (h >= 72 ? 28 : 16), avail = Math.max(16, bot - top), nb = Math.max(4, Math.min(bars, Math.floor(avail / 6)));
          const step = avail / nb, bh = Math.max(2.5, step * .68), bw = Math.min(15, w * .22);
          [[u, 'fuel', u <= 10 ? W : HOT, D.dte, cx - dx], [e, 'batt', e <= 10 ? W : G, D.ev, cx + dx]].forEach(r => {
            P2.icon(g, r[1], r[4], y + 9, Math.min(15, w * .22), r[2]);
            for (let k = 0; k < nb; k++) { g.fillStyle = (k + .5) / nb <= r[0] / 100 ? r[2] : OFF; g.fillRect(r[4] - bw / 2, bot - (k + 1) * step + (step - bh) / 2, bw, bh); }
            P2.t(g, P2.n(r[0]), r[4], bot + 8, Math.min(16, w * .24), C, f);
            if (h >= 72) P2.t(g, P2.n(r[3]), r[4], bot + 21, Math.min(12, w * .18), D0, f);
          });
        }
      } else if (q.what === 'info') {
        const items = [P2.dir(D.heading), P2.n(D.alt) + ' m', D.air, D.clock];
        if (w >= h * 2.2) P2.t(g, items.join('  '), cx, cy + 1, Math.min(17, h * .64), C, Object.assign({max: w - 8}, z));
        else {
          const cnt = Math.max(1, Math.min(4, Math.floor(h / 20))), sh = h / cnt;
          for (let i = 0; i < cnt; i++) P2.t(g, items[i], cx, y + sh * (i + .5), Math.min(17, sh * .72), i === 0 ? HOT : D0, Object.assign({max: w - 6}, i === 0 || i === 2 ? z : f));
        }
      } else if (q.what === 'status') {
        const fs = Math.max(12, Math.min(19, h * .66));
        if (D.warn.length) { P2.icon(g, 'warn', x + 12, cy, Math.min(18, fs), W); P2.t(g, D.warn.slice(0, 2).join('  '), cx + 8, cy + 1, fs, W, Object.assign({max: w - 28}, z)); }
        else if (n && n.left != null) P2.t(g, '剩 ' + P2.dist(n.left) + '   ' + P2.time(n.time), cx, cy + 1, fs * .92, D0, Object.assign({max: w - 8}, z));
        else P2.t(g, (D.mode || '') + '  ' + (D.four || '') + '  ' + (D.hyb || '') + '   ' + P2.n(D.range) + ' km', cx, cy + 1, fs * .92, D0, Object.assign({max: w - 8}, z));
      } else if (q.what === 'heat') {
        const parts = [];
        if (D.steerHeat) parts.push('加热');
        if (D.acOn) parts.push('AC' + (D.acFan > 0 ? ' ' + D.acFan : ''));
        if (D.steerHeat && !D.acOn && w < 54) P2.icon(g, 'steerHeat', cx, cy, Math.min(18, h * .8, w * .8), '#ff9a2e');
        else if (parts.length) {
          let ox = x + 4;
          if (D.steerHeat) { P2.icon(g, 'steerHeat', ox + 9, cy, Math.min(17, h * .75), '#ff9a2e'); ox += 20; }
          P2.t(g, parts.join(' · '), D.steerHeat ? ox : cx, cy + 1, Math.min(15, h * .64), D.steerHeat ? '#ffd29a' : C, Object.assign({a: D.steerHeat ? 'l' : 'c', max: w - (D.steerHeat ? 24 : 6)}, z));
        }
      } else if (q.what === 'tyre') {
        const fs = Math.max(11, Math.min(17, h * .38, w * .24));
        for (let i = 0; i < 4; i++) {
          const t = D.tyre[i], tx = x + w * (i % 2 ? .74 : .26), ty = y + h * (i < 2 ? .30 : .72);
          P2.t(g, t.p == null ? '--' : t.p.toFixed(1), tx, ty, fs, t.bad ? W : C, f);
        }
      } else if (q.what === 'media') {
        if (!(S.set.mediaList && S.set.mediaList.length)) {
          P2.t(g, '未传媒体', cx, cy, Math.min(14, h * .35), D0, Object.assign({max: w - 8}, z));
        }
      }
      g.restore();
    }
    function drawFastZone(g, D, S, q) {
      const x = q.x, y = q.y, w = q.w, h = q.h, cx = x + w / 2, cy = y + h / 2;
      if (q.what !== 'speed' && q.what !== 'power' && q.what !== 'turn' && q.what !== 'offroad') return;
      g.save(); g.beginPath(); g.rect(x, y, w, h); g.clip();
      if (q.what === 'speed') {
        const sub = h >= 54, fs = Math.max(18, Math.min(sub ? h * .68 : h * .84, w * .62));
        P2.t(g, D.kmh, cx, sub ? y + h * .42 : cy + 1, fs, D.over ? W : '#ffffff', Object.assign({max: w - 6}, big, s.glow ? {glow: [C, 8]} : {}));
        if (sub) P2.t(g, 'km/h', cx, y + h * .82, Math.min(14, h * .2), D0, f);
      } else if (q.what === 'power') {
        const k = D.pw.on ? D.pw.k : 0, rpm = D.pw.id === 'rpm', showTxt = h >= 26;
        const by = showTxt ? y + h * .72 : cy, bh = Math.max(4, Math.min(9, h * (showTxt ? .26 : .42))), bx = x + 4, bw = Math.max(16, w - 8);
        g.fillStyle = OFF; g.fillRect(bx, by - 1.5, bw, 3);
        if (rpm) {
          g.fillStyle = k > .8 ? W : HOT; g.fillRect(bx, by - bh / 2, Math.max(0, Math.min(1, k)) * bw, bh);
        } else {
          const z0 = bx + bw * .32;
          g.fillStyle = k < 0 ? G : HOT;
          g.fillRect(k < 0 ? z0 + k * bw * .32 : z0, by - bh / 2, Math.abs(k) * bw * (k < 0 ? .32 : .68), bh);
          g.fillStyle = C; g.fillRect(z0 - 1, by - bh / 2 - 2, 2, bh + 4);
        }
        if (showTxt) P2.t(g, D.pw.name + ' ' + D.pw.text + ' ' + D.pw.u, cx, y + h * .32, Math.min(15, h * .38), C, Object.assign({max: bw}, z));
      } else if (q.what === 'turn') {
        const sz = Math.min(28, h * .82, w * .42);
        if (D.blink && D.turnL) P2.sig(g, w >= sz * 2.3 ? x + w * .28 : cx, cy, sz, -1, G, s.glow ? 8 : 0);
        if (D.blink && D.turnR) P2.sig(g, w >= sz * 2.3 ? x + w * .72 : cx, cy, sz, 1, G, s.glow ? 8 : 0);
      } else if (q.what === 'offroad') {
        const two = h >= 36;
        P2.t(g, '坡 ' + (D.pitch == null ? '--' : Math.round(D.pitchF) + '°') + '  倾 ' + (D.roll == null ? '--' : Math.round(D.rollF) + '°'), cx, two ? y + h * .30 : cy, Math.min(17, (two ? h * .36 : h * .65)), C, {max: w - 6});
        if (two) {
          const r = Math.min(9.5, h * .2, w / 9), sp = Math.min(26, w / 3.4);
          [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((l, i) => {
            const lx = cx + (i - 1) * sp, ly = y + h * .74;
            g.beginPath(); g.arc(lx, ly, r, 0, TAU); g.strokeStyle = l[1] ? HOT : D0; g.lineWidth = l[1] ? 2.2 : 1; g.stroke();
            P2.t(g, l[0], lx, ly + .5, Math.min(12, r * 1.25), l[1] ? HOT : D0);
          });
        }
      }
      g.restore();
    }
    Hud(id, {
      name: s.name, tip: s.tip, color: C, bg: '#000000',
      window: (D, S) => { if (S.set.hudCustom) { const q = zoneOf(S, 'map'); return q || null; } return S.free() ? {x: 252, y: 26, w: 188, h: 168} : half(D, S) ? {x: 236, y: 32, w: 204, h: 150} : {x: 364, y: 40, w: 74, h: 142}; },
      car: {box: (D, S) => S.set.hudCustom ? null : S.nav() && S.set.hudNav === 'turn' ? null : S.free() ? [244, 20, 200, 180] : half(D, S) ? [236, 32, 204, 150] : null, only: s.trail ? 'trail' : null,
        look: Object.assign({style: 'holo', line: C, fill: .9, sky: '#0a2a3a', hor: C, gnd: '#04121a', keyDir: [-.4, .6, .6], g: [1, 0, 1, 0], c0: '#000000', c1: C, fade: [5, 30, .5, 1], shadow: 0, other: '#ffffff', beam: '#000000', glow: .8, box: 1}, s.look || {}),
        cam: {drive: {pitch: .17, dist: 13.5, at: [0, 1, -3], fov: .54, hor: .26}, park: {pitch: .12, hor: .3}}},
      key: (D, S) => P2.key(D) + '|' + P2.dist(D.nav.left) + P2.time(D.nav.time) + S.free() + D.hudNavi + (S.set.car || '') + !!S.set.hudCustom + (S.set.hudZones || '') + !!S.set.zoneFrame + (S.set.mediaVer || '') + ((S.set.mediaList && S.set.mediaList.length) || 0) + D.acOn + D.acFan,
      slow(g, D, S) {
        if (S.set.hudCustom) { const zs = zonesOf(S); for (let i = 0; i < zs.length; i++) { const c = ZoneFX.begin(g, zs[i]); drawSlowZone(c, D, S, zs[i], zs); ZoneFX.end(c, zs[i]); } return; }
        const n = S.nav(), full = S.free(), m = S.mapped; if (s.frame) s.frame(g, D, S, full, {C, HOT, D0});
        if (D.steerHeat) P2.icon(g, 'steerHeat', full ? 28 : 44, 18, 17, '#ff9a2e');
        if (!full) {                                     /* 原厂的开着：只用两边和上下避让区 */
          if (half(D, S)) { col3(g, L.x, 100, D); if (n && !m && !S.box) nav(g, n, 338, 72, 196, 1.25); else if (!m) P2.t(g, D.gear ? D.gear + (D.gearN || '') : '--', 252, 50, 26, HOT, big); wide(g, D, n, 212, 48, 434); return; }
          if (n) nav(g, n, L.x, 78, L.w, 1); else if (!s.min) col3(g, L.x, 100, D); if (!m) { P2.t(g, D.gear ? D.gear + (D.gearN || '') : '--', R.x, n && !s.min ? 52 : 62, n && !s.min ? 32 : 36, D.gear === 'R' ? W : C, big); if (n) { if (!s.min) col3(g, R.x, 134, D, 1); } else { P2.t(g, P2.dir(D.heading), R.x, 100, 19, HOT, z); P2.t(g, P2.n(D.alt) + ' m', R.x, 123, 16, D0, f); P2.t(g, D.air, R.x, 146, 16, D0, f); P2.t(g, D.clock, R.x, 169, 16, D0, f); } }
          wide(g, D, n, 214, 48, 434); return;
        }
        /* 整屏 */
        P2.t(g, D.gear ? D.gear + (D.gearN || '') : '--', 52, 38, 32, D.gear === 'R' ? W : HOT, big); P2.t(g, D.mode || '', 92, 31, 16, D0, Object.assign({a: 'l', max: 74}, z)); P2.t(g, (D.four || '') + ' ' + (D.hyb || ''), 92, 49, 13, D0, Object.assign({a: 'l', max: 74}, z)); if (D.limit) P2.limit(g, D.limit, 206, 42, 21, {bg: '#000', fg: '#fff'}); else P2.t(g, D.clock, 206, 38, 20, D0, f); if (!s.own && id !== 'cat') P2.t(g, 'km/h', 214, 152, 15, D0, Object.assign({a: 'r'}, f));
        const u = D.fuel, e = D.soc, w = 80; if (s.min) { P2.t(g, P2.n(D.range) + ' km', 126, 196, 20, D0, f); } else { P2.icon(g, 'fuel', 40, 186, 15, u <= 10 ? W : HOT); P2.bar(g, 52, 182, w, 8, u / 100, u <= 10 ? W : HOT, OFF, s.segs || {segs: 10, gap: 2}); P2.t(g, P2.n(D.dte), 140, 187, 15, C, Object.assign({a: 'l'}, f)); P2.icon(g, 'batt', 40, 205, 16, e <= 10 ? W : G); P2.bar(g, 52, 201, w, 8, e / 100, e <= 10 ? W : G, OFF, s.segs || {segs: 10, gap: 2}); P2.t(g, P2.n(D.ev), 140, 206, 15, C, Object.assign({a: 'l'}, f)); P2.t(g, 'km', 172, 206, 12, D0, Object.assign({a: 'l'}, f)); }
        if (m) { g.strokeStyle = C; g.lineWidth = 1.5; P2.rr(g, 251, 25, 190, 170, 10); g.stroke(); if (n) { P2.arrow(g, n.icon, 272, 46, 26, HOT); P2.t(g, P2.dist(n.dist), 290, 47, 18, '#fff', Object.assign({a: 'l', line: ['#000', 4]}, f)); } } else if (n && S.set.hudNav !== 'car' && !S.box) nav(g, n, 344, 76, 170, 1.35); else if (n) { P2.arrow(g, n.icon, 272, 34, 30, HOT); P2.t(g, P2.dist(n.dist), 292, 35, 22, C, Object.assign({a: 'l'}, f)); P2.t(g, n.road, 368, 35, 15, C, Object.assign({a: 'l', max: 74}, z)); }
        wide(g, D, n, 212, 236, 444);
      },
      fast(g, D, S) {
        if (S.set.hudCustom) { const zs = zonesOf(S); for (let i = 0; i < zs.length; i++) { const q = zs[i]; if (q.what === 'speed' || q.what === 'power' || q.what === 'turn' || q.what === 'offroad') { const c = ZoneFX.begin(g, q); drawFastZone(c, D, S, q); ZoneFX.end(c, q); } } return; }
        const full = S.free(); if (D.blink && D.turnL) P2.sig(g, full ? 130 : 136, full ? 40 : 54, 28, -1, G, s.glow ? 8 : 0); if (D.blink && D.turnR) P2.sig(g, full ? 170 : 204, full ? 40 : 54, 28, 1, G, s.glow ? 8 : 0);
        if (full) { if (s.speed) s.speed(g, D, S); else P2.big(g, 'h' + id, D.kmh, 126, 108, 96, D.over ? W : '#ffffff', Object.assign({max: 190}, big, s.glow ? {glow: [C, 10]} : {})); const k = D.pw.on ? D.pw.k : 0; if (!s.own) { g.fillStyle = OFF; g.fillRect(36, 166, 180, 3); g.fillStyle = k < 0 ? G : HOT; g.fillRect(k < 0 ? 96 + k * 60 : 96, 164, Math.abs(k) * (k < 0 ? 60 : 120), 7); g.fillStyle = C; g.fillRect(95, 161, 2, 13); } }
        else { /* 功率：顶上一条 */ const k = D.pw.on ? D.pw.k : 0; g.fillStyle = OFF; g.fillRect(136, 16, 208, 3); g.fillStyle = k < 0 ? G : HOT; g.fillRect(k < 0 ? 204 + k * 68 : 204, 13, Math.abs(k) * (k < 0 ? 68 : 140), 9); g.fillStyle = C; g.fillRect(203, 10, 2, 15); }
        if (s.extra) s.extra(g, D, S, full, {C, HOT, G, W, D0});
      }
    });
  }
  make('clean', {name: '清晰', tip: '白字蓝线，信息最全', col: '#dff3ff', hot: '#4fc3ff', f: F.cond, look: {line: '#6fd0ff', c1: '#dff3ff'}});
  make('mini', {name: '极简', min: 1, tip: '只留车速、挡位和转向', col: '#ffffff', hot: '#ffd24a', dim: 'rgba(255,255,255,.55)', f: F.tech, bars: 8, look: {line: '#e8eef2', c1: '#ffffff', fill: .5}});
  make('race', {name: '赛道', tip: '一排功率灯，斜体大字', col: '#ffffff', hot: '#ff4a36', f: F.cond, num: {italic: 1}, segs: {segs: 14, gap: 2, skew: 3}, look: {line: '#ff8a70', c1: '#ffffff', hor: '#ff4a36'}, own: 1, speed(g, D, S) {
    P2.big(g, 'hrace', D.kmh, 122, 116, 104, D.over ? '#ff4d3d' : '#ffffff', {f: F.cond, italic: 1, max: 190}); const p = D.pw.on ? D.pw.k : 0, n = Math.round(Math.abs(p) * 12); for (let i = 0; i < 12; i++) { const c = p < 0 ? '#4dffa6' : i < 5 ? '#4dffa6' : i < 9 ? '#ffd24a' : '#ff4a36'; g.beginPath(); g.arc(41 + i * 15.4, 168, 5, 0, TAU); g.fillStyle = i < n ? c : 'rgba(255,255,255,.14)'; g.fill(); } }});
  make('mecha', {name: '机甲', tip: '六角框、青色线条', col: '#a8f3ff', hot: '#ffb04a', f: F.tech, glow: 1, look: {line: '#5fe6ff', c1: '#5fe6ff', g: [2, 0, 1.6, .4]}, frame(g, D, S, full, k) {
    g.strokeStyle = P2.rgba(k.C, .8); g.lineWidth = 1.6; const q = (x, y, w, h, c) => { P2.poly(g, [[x + c, y], [x + w - c, y], [x + w, y + c], [x + w, y + h - c], [x + w - c, y + h], [x + c, y + h], [x, y + h - c], [x, y + c]]); g.stroke(); }; if (full) { g.beginPath(); g.moveTo(28, 78); g.lineTo(28, 24); g.lineTo(38, 14); g.lineTo(226, 14); g.lineTo(236, 24); g.lineTo(236, 60); g.moveTo(28, 130); g.lineTo(28, 214); g.lineTo(38, 224); g.lineTo(226, 224); g.stroke(); g.fillStyle = k.HOT; g.fillRect(27, 84, 3, 18); g.fillRect(27, 106, 3, 18); } else { q(28, 36, 86, 156, 10); if (!half(D, S)) q(363, 36, 76, 156, 10); } }});
  make('cat', {name: '萌猫', tip: '圆圆的字，旁边有只会看路的猫', col: '#ffe3ea', hot: '#ff9fb6', ok: '#8ff0c4', f: F.cute, zh: F.cat, zw: 400, segs: {r: 4}, look: {style: 'toon', outline: 1.6, outlineColor: '#ff9fb6', sky: '#ffffff', hor: '#fff4ee', gnd: '#e4d3df', key: '#ffffff', c1: '#ffd6e0', other: '#ffb7c9'}, extra(g, D, S, full, k) {
    const x = full ? 216 : 400, y = full ? 143 : 196, r = full ? 16 : 0; if (!r) return; const t = D.t, st = Math.max(-1, Math.min(1, -D.steerF / 120)) * 5, wink = t % 4.3 < .14; g.strokeStyle = g.fillStyle = k.C; g.lineWidth = 2.4; g.lineCap = g.lineJoin = 'round'; g.beginPath(); g.moveTo(x - r, y - 4); g.lineTo(x - r + 2, y - r - 6); g.lineTo(x - 7, y - r + 3); g.lineTo(x + 7, y - r + 3); g.lineTo(x + r - 2, y - r - 6); g.lineTo(x + r, y - 4); g.arc(x, y, r, -.1, Math.PI + .1); g.stroke();
    for (const s of [-1, 1]) { if (wink) { g.beginPath(); g.moveTo(x + s * 8 + st - 4, y); g.lineTo(x + s * 8 + st + 4, y); g.stroke(); } else { g.beginPath(); g.ellipse(x + s * 8 + st, y - 1, 3, 4, 0, 0, TAU); g.fill(); } } g.lineWidth = 1.8; g.beginPath(); g.arc(x - 3 + st * .6, y + 7, 3, 0, Math.PI); g.moveTo(x + 6 + st * .6, y + 7); g.arc(x + 3 + st * .6, y + 7, 3, 0, Math.PI); g.stroke(); }});
  make('jade', {name: '国风', tip: '金字、毛笔挡位', col: '#fff0c2', hot: '#ffcf6a', ok: '#8fe8b8', bad: '#ff6a4a', f: F.rom, zh: F.song, segs: {r: 3}, look: {line: '#ffdf9a', c1: '#ffcf6a', hor: '#ffcf6a'}, frame(g, D, S, full, k) { g.strokeStyle = P2.rgba(k.C, .6); g.lineWidth = 1.4; const c = (x, y, a, b) => { g.beginPath(); g.moveTo(x, y + b * 22); g.lineTo(x, y + b * 6); g.quadraticCurveTo(x + a * 6, y + b * 6, x + a * 6, y); g.lineTo(x + a * 24, y); g.stroke(); }; if (full) { c(28, 12, 1, 1); c(442, 12, -1, 1); c(28, 226, 1, -1); c(442, 226, -1, -1); } }});
  make('trail', {name: '越野', tip: '坡度、侧倾和三把锁', col: '#fff3e0', hot: '#ffa53d', f: F.cond, trail: 1, look: {line: '#ffc27a', c1: '#ffa53d', ground: 0}, extra(g, D, S, full, k) {
    if (S.nav() && S.set.hudNav === 'turn' || S.mapped || D.warn.length && !full) return;
    const x = full ? 344 : 284, y = full ? 100 : 162; if (!full) { P2.t(g, '坡 ' + (D.pitch == null ? '--' : Math.round(D.pitchF) + '°') + '  倾 ' + (D.roll == null ? '--' : Math.round(D.rollF) + '°'), x, y, 17, k.C); } else { P2.t(g, D.pitch == null ? '--' : Math.round(D.pitchF) + '°', 262, 100, 20, k.C); P2.t(g, '坡', 262, 82, 12, k.D0); P2.t(g, D.roll == null ? '--' : Math.round(D.rollF) + '°', 428, 100, 20, k.C); P2.t(g, '倾', 428, 82, 12, k.D0); }
    [['前', D.lockF], ['中', D.lockC], ['后', D.lockR]].forEach((q, i) => { const xx = (full ? 318 : 258) + i * 26, yy = full ? 184 : 184; g.beginPath(); g.arc(xx, yy, 9.5, 0, TAU); g.strokeStyle = q[1] ? k.HOT : k.D0; g.lineWidth = q[1] ? 2.4 : 1; g.stroke(); P2.t(g, q[0], xx, yy + .5, 12, q[1] ? k.HOT : k.D0); }); }});
})();
