/* 仪表盘（1920×720）自定义手绘区域渲染引擎。按区域宽高自适应排版，不画 3D 区域时零 WebGL 开销。兼容 Chrome 66。 */
'use strict';
window.CustomCluster = (function () {
  const DEF = 'media:620,136,676,344;status:620,490,676,86';
  const TX = '#eef3f8', DM = 'rgba(220,232,245,.76)', OFF = 'rgba(255,255,255,.16)', GR = '#5fd08e', RD = '#ff5a4a';
  const SH = {line: ['rgba(0,0,0,.78)', 4]};
  let lastRaw = null, cached = [];

  function zones(S) {
    const raw = S && S.set && S.set.clusterZones != null ? '' + S.set.clusterZones : DEF;
    if (raw === lastRaw) return cached;
    lastRaw = raw;
    cached = [];
    if (!raw) return cached;
    raw.split(';').forEach(function (p) {
      const i = p.indexOf(':');
      if (i <= 0 || cached.length >= 10) return;
      const a = p.slice(i + 1).split(',');
      if (a.length !== 4 && a.length !== 6) return;
      const x = Math.round(+a[0] || 0), y = Math.round(+a[1] || 0), w = Math.round(+a[2] || 0), h = Math.round(+a[3] || 0);
      if (w >= 80 && h >= 48) cached.push({what: p.slice(0, i), x: x, y: y, w: w, h: h, opacity: a.length === 6 ? +a[4] : 100, feather: +a[5] || 0});
    });
    return cached;
  }

  function zoneOf(S, what) {
    const zs = zones(S);
    for (let i = 0; i < zs.length; i++) if (zs[i].what === what) return zs[i];
    return null;
  }

  function mediaZones(S) {
    const zs = zones(S), out = [];
    for (let i = 0; i < zs.length; i++) if (zs[i].what === 'media') out.push(zs[i]);
    return out;
  }

  function accent(S) { return (S && S.th && S.th.color) || '#ff9a2e'; }

  function drawBase(g, D, S) {
    /* 始终保持整屏透明，绝不铺满底色遮挡原厂仪表；仅在用户主动开启「显示区域边框」时画极简边框 */
    if (!S || !S.set || !S.set.zoneFrame) return;
    const zs = zones(S), AC = accent(S);
    const hasMap = !!S.mapped, hasMedia = !!(S.set.mediaList && S.set.mediaList.length);
    for (let i = 0; i < zs.length; i++) {
      const q = zs[i], hole = (q.what === 'map' && hasMap) || (q.what === 'media' && hasMedia) || q.what === 'car3d';
      g = ZoneFX.begin(g, q);
      g.save();
      P2.rr(g, q.x + 1, q.y + 1, q.w - 2, q.h - 2, 16);
      if (!hole) {
        g.fillStyle = 'rgba(12,16,22,.52)';
        g.fill();
      }
      g.strokeStyle = q.what === 'media' || q.what === 'car3d' || q.what === 'map' ? P2.rgba(AC, .48) : 'rgba(255,255,255,.22)';
      g.lineWidth = 1.6;
      g.stroke();
      g.restore();
      g = ZoneFX.end(g, q);
    }
  }

  function drawSlow(g, D, S) {
    const zs = zones(S), AC = accent(S), n = S.nav(), framed = !!(S.set && S.set.zoneFrame), hasMedia = !!(S.set && S.set.mediaList && S.set.mediaList.length);
    const sh = o => framed ? (o || {}) : Object.assign({}, SH, o || {});
    for (let i = 0; i < zs.length; i++) {
      const q = zs[i], x = q.x, y = q.y, w = q.w, h = q.h, cx = x + w / 2, cy = y + h / 2;
      if (q.what === 'speed' || q.what === 'power' || q.what === 'turn' || q.what === 'offroad' || q.what === 'car3d') continue;
      g = ZoneFX.begin(g, q);
      g.save();
      if (framed) P2.rr(g, x + 2, y + 2, w - 4, h - 4, 15);
      else { g.beginPath(); g.rect(x, y, w, h); }
      g.clip();
      if (q.what === 'media') {
        if (!hasMedia) {
          P2.t(g, '图片 / 短视频轮播区', cx, cy - 16, Math.min(28, h * .14, w * .07), TX, sh({max: w - 36}));
          P2.t(g, '请在手机「座舱助手」或中控上传图片与短视频', cx, cy + 20, Math.min(18, h * .09, w * .045), DM, sh({max: w - 36}));
        }
      } else if (q.what === 'map') {
        if (!S.mapped) {
          P2.t(g, '地图画面区', cx, cy - 14, Math.min(26, h * .16), TX, sh({max: w - 28}));
          P2.t(g, '请先在车机「导航」页开启「允许地图画面」', cx, cy + 18, Math.min(17, h * .1), DM, sh({max: w - 28}));
        } else if (n) {
          P2.arrow(g, n.icon, x + 36, y + 36, 28, AC);
          P2.t(g, P2.dist(n.dist) + (n.road ? '  ' + n.road : ''), x + 60, y + 37, 22, TX, sh({a: 'l', max: Math.min(w - 78, 280)}));
        }
      } else if (q.what === 'gear') {
        const gt = D.gear ? D.gear + (D.gearN || '') : '--';
        if (w >= h * 1.9) {
          const fs = Math.min(h * .68, w * .24, 96);
          P2.t(g, gt, x + w * .24, cy + 2, fs, D.gear === 'R' ? RD : AC, sh({f: F.cond, max: w * .38}));
          P2.t(g, D.mode || '标准', x + w * .52, cy - h * .17, Math.min(30, h * .24), TX, sh({a: 'l', max: w * .44}));
          P2.t(g, (D.four || '--') + ' · ' + (D.hyb || '--'), x + w * .52, cy + h * .20, Math.min(22, h * .18), DM, sh({a: 'l', max: w * .44}));
        } else {
          const fs = Math.min(h * .48, w * .52, 108);
          P2.t(g, gt, cx, y + h * .38, fs, D.gear === 'R' ? RD : AC, sh({f: F.cond, max: w - 24}));
          P2.t(g, D.mode || '标准', cx, y + h * .70, Math.min(26, h * .15), TX, sh({max: w - 24}));
          P2.t(g, (D.four || '--') + ' · ' + (D.hyb || '--'), cx, y + h * .86, Math.min(19, h * .11), DM, sh({max: w - 24}));
        }
      } else if (q.what === 'energy') {
        const u = D.fuel, e = D.soc, pad = 22, rh = (h - pad * 2) / 2;
        const rows = [[u, 'fuel', u <= 10 ? RD : AC, D.dte, '油量', y + pad + rh * .5], [e, 'batt', e <= 10 ? RD : GR, D.ev, '电量', y + pad + rh * 1.5]];
        for (let r = 0; r < 2; r++) {
          const a = rows[r], ry = a[5], bh = Math.max(10, Math.min(18, rh * .22));
          P2.icon(g, a[1], x + 32, ry - rh * .16, Math.min(28, rh * .34), a[2]);
          P2.t(g, a[4] + ' ' + P2.n(a[0]) + '%', x + 56, ry - rh * .16, Math.min(26, rh * .28), TX, sh({a: 'l', max: w * .46}));
          P2.t(g, P2.n(a[3]) + ' km', x + w - 22, ry - rh * .16, Math.min(24, rh * .26), DM, sh({a: 'r', max: w * .36}));
          P2.bar(g, x + 22, ry + rh * .12, w - 44, bh, a[0] / 100, a[2], OFF, {segs: Math.max(10, Math.min(22, Math.floor((w - 44) / 18))), gap: 3, r: 4});
        }
      } else if (q.what === 'nav') {
        if (n) {
          if (w >= h * 1.6) {
            const as = Math.min(h * .68, 72);
            P2.arrow(g, n.icon, x + as * .7 + 16, cy, as, AC);
            const tx = x + as * 1.45 + 24, mw = w - as * 1.45 - 42;
            P2.t(g, P2.dist(n.dist), tx, cy - h * .18, Math.min(40, h * .38), TX, sh({a: 'l', f: F.cond, max: mw}));
            P2.t(g, n.road || '', tx, cy + h * .22, Math.min(26, h * .24), DM, sh({a: 'l', max: mw}));
          } else {
            const as = Math.min(w * .34, h * .34, 88);
            P2.arrow(g, n.icon, cx, y + h * .30, as, AC);
            P2.t(g, P2.dist(n.dist), cx, y + h * .60, Math.min(42, h * .18), TX, sh({f: F.cond, max: w - 24}));
            P2.t(g, n.road || '', cx, y + h * .80, Math.min(24, h * .11), DM, sh({max: w - 24}));
          }
        } else {
          P2.t(g, D.limit ? '限速 ' + D.limit : P2.dir(D.heading) + ' · ' + P2.n(D.alt) + ' m', cx, cy, Math.min(28, h * .28), DM, sh({max: w - 24}));
        }
      } else if (q.what === 'tyre') {
        const fs = Math.max(17, Math.min(26, h * .14, w * .08));
        P2.tyres(g, D, cx, cy, {col: TX, dim: DM, bad: RD, size: fs, h: Math.min(h * .36, 70), temp: h >= 130, line: P2.rgba(AC, .55)});
      } else if (q.what === 'info') {
        if (w >= 260 && h >= 120) {
          P2.compass(g, D, cx, y + h * .30, Math.min(w - 36, 360), TX, AC, {size: 16});
          P2.t(g, P2.n(D.alt) + ' m　' + D.air + '　' + D.clock, cx, y + h * .62, Math.min(24, h * .16), TX, sh({max: w - 24}));
          P2.t(g, '总里程 ' + P2.n(D.odo) + ' km · 本次 ' + P2.n(D.trip, 1) + ' km', cx, y + h * .84, Math.min(18, h * .12), DM, sh({max: w - 24}));
        } else {
          P2.t(g, P2.dir(D.heading) + '  ' + P2.n(D.alt) + 'm  ' + D.air + '  ' + D.clock, cx, cy, Math.min(24, h * .36), TX, sh({max: w - 20}));
        }
      } else if (q.what === 'status') {
        const fs = Math.max(18, Math.min(28, h * .38));
        if (D.warn.length) {
          P2.icon(g, 'warn', x + 28, cy, Math.min(26, fs), RD);
          P2.t(g, D.warn.slice(0, 3).join('   '), cx + 14, cy + 1, fs, RD, sh({max: w - 64}));
        } else if (n && n.left != null) {
          P2.t(g, '剩余 ' + P2.dist(n.left) + '　预计 ' + P2.time(n.time) + '　·　总续航 ' + P2.n(D.range) + ' km', cx, cy + 1, fs * .92, TX, sh({max: w - 28}));
        } else {
          P2.t(g, (D.mode || '') + '　' + (D.four || '') + '　' + (D.hyb || '') + '　·　总续航 ' + P2.n(D.range) + ' km　·　' + D.clock + '　' + D.air, cx, cy + 1, fs * .92, DM, sh({max: w - 28}));
        }
      } else if (q.what === 'heat') {
        const acTxt = D.acOn || D.acRearOn ? '空调 ' + (D.acOn ? (D.acFan > 0 ? D.acFan + '档' : '开') : '前关') + (D.acRearOn ? ' · 后排' + (D.acRearFan > 0 ? D.acRearFan + '档' : '开') : '') : '空调 关';
        const shTxt = D.steerHeat ? '方向盘加热 开' : '方向盘加热 关';
        if (h >= 120) {
          P2.icon(g, 'steerHeat', cx - Math.min(92, w * .28), y + h * .34, Math.min(30, h * .24), D.steerHeat ? AC : DM);
          P2.t(g, shTxt, cx + 16, y + h * .35, Math.min(26, h * .19), D.steerHeat ? AC : TX, sh({max: w - 56}));
          P2.t(g, acTxt + (D.avmOn ? ' · 360环视' : ''), cx, y + h * .72, Math.min(22, h * .16), DM, sh({max: w - 24}));
        } else {
          P2.t(g, shTxt + '  ·  ' + acTxt, cx, cy, Math.min(22, h * .36), D.steerHeat ? AC : TX, sh({max: w - 20}));
        }
      } else if (q.what === 'clock') {
        P2.t(g, D.clock || '--:--', cx, h >= 130 ? y + h * .42 : cy, Math.min(h * .52, w * .26, 92), TX, sh({f: F.cond, max: w - 24}));
        if (h >= 130) P2.t(g, D.air + '　·　总里程 ' + P2.n(D.odo) + ' km', cx, y + h * .78, Math.min(22, h * .14), DM, sh({max: w - 24}));
      }
      g.restore();
      g = ZoneFX.end(g, q);
    }
  }

  function drawFast(g, D, S) {
    const zs = zones(S), AC = accent(S), framed = !!(S.set && S.set.zoneFrame);
    const sh = o => framed ? (o || {}) : Object.assign({}, SH, o || {});
    for (let i = 0; i < zs.length; i++) {
      const q = zs[i];
      if (q.what !== 'speed' && q.what !== 'power' && q.what !== 'turn' && q.what !== 'offroad') continue;
      const x = q.x, y = q.y, w = q.w, h = q.h, cx = x + w / 2, cy = y + h / 2;
      g = ZoneFX.begin(g, q);
      g.save();
      if (framed) P2.rr(g, x + 2, y + 2, w - 4, h - 4, 15);
      else { g.beginPath(); g.rect(x, y, w, h); }
      g.clip();
      if (q.what === 'speed') {
        const dial = Math.min(w, h) >= 220;
        if (dial) {
          const r = Math.min(w, h) * .42, v = D.spdF, a0 = -135, a1 = 135, av = a0 + Math.min(200, Math.max(0, v)) / 200 * 270;
          P2.arc(g, cx, cy + h * .04, r, a0, a1, Math.max(8, r * .09), OFF, 'round');
          if (v > .5) P2.arc(g, cx, cy + h * .04, r, a0, av, Math.max(8, r * .09), D.over ? RD : AC, 'round');
          P2.big(g, 'czSpd_' + i + (framed ? 'f' : ''), D.kmh, cx, cy + h * .02, Math.min(r * .88, 128), D.over ? RD : '#ffffff', sh({f: F.cond, max: r * 1.6}));
          P2.t(g, 'km/h', cx, cy + r * .56, Math.min(22, r * .17), DM, sh({f: F.cond}));
          if (D.limit) P2.limit(g, D.limit, cx + r * .72, cy - r * .72, Math.min(24, r * .19));
        } else {
          P2.big(g, 'czSpd_' + i + (framed ? 'f' : ''), D.kmh, cx, y + h * .44, Math.min(h * .58, w * .34, 100), D.over ? RD : '#ffffff', sh({f: F.cond, max: w - 32}));
          P2.t(g, 'km/h', cx, y + h * .80, Math.min(20, h * .18), DM, sh({f: F.cond}));
        }
      } else if (q.what === 'power') {
        const k = D.pw.on ? D.pw.k : 0, rpm = D.pw.id === 'rpm', dial = Math.min(w, h) >= 220;
        if (dial) {
          const r = Math.min(w, h) * .42, a0 = -135, a1 = 135;
          P2.arc(g, cx, cy + h * .04, r, a0, a1, Math.max(8, r * .09), OFF, 'round');
          if (rpm) {
            if (k > .01) P2.arc(g, cx, cy + h * .04, r, a0, a0 + Math.min(1, k) * 270, Math.max(8, r * .09), k > .8 ? RD : AC, 'round');
          } else {
            const z0 = a0 + 270 * .32, av = z0 + (k < 0 ? k * 270 * .32 : k * 270 * .68);
            if (Math.abs(av - z0) > .5) P2.arc(g, cx, cy + h * .04, r, z0, av, Math.max(8, r * .09), k < 0 ? GR : AC, 'round');
          }
          P2.t(g, D.pw.text, cx, cy + h * .02, Math.min(r * .64, 82), k < 0 ? GR : '#ffffff', sh({f: F.cond, max: r * 1.55}));
          P2.t(g, D.pw.name + ' ' + D.pw.u, cx, cy + r * .52, Math.min(20, r * .16), DM, sh({max: r * 1.5}));
        } else {
          const bx = x + 22, bw = w - 44, by = y + h * .70, bh = Math.max(10, Math.min(18, h * .14));
          P2.t(g, D.pw.name, bx, y + h * .28, Math.min(22, h * .18), DM, sh({a: 'l', max: bw * .5}));
          P2.t(g, D.pw.text + ' ' + D.pw.u, x + w - 22, y + h * .28, Math.min(34, h * .28), k < 0 ? GR : TX, sh({a: 'r', f: F.cond, max: bw * .55}));
          g.fillStyle = OFF; P2.rr(g, bx, by - bh / 2, bw, bh, bh / 2); g.fill();
          if (rpm) {
            g.fillStyle = k > .8 ? RD : AC; P2.rr(g, bx, by - bh / 2, Math.max(0, Math.min(1, k)) * bw, bh, bh / 2); g.fill();
          } else {
            const z0 = bx + bw * .32;
            g.fillStyle = k < 0 ? GR : AC;
            g.fillRect(k < 0 ? z0 + k * bw * .32 : z0, by - bh / 2, Math.abs(k) * bw * (k < 0 ? .32 : .68), bh);
            g.fillStyle = TX; g.fillRect(z0 - 1.5, by - bh / 2 - 4, 3, bh + 8);
          }
        }
      } else if (q.what === 'turn') {
        const sz = Math.min(54, h * .64, w * .28);
        if (D.blink && D.turnL) P2.sig(g, w >= sz * 3 ? x + w * .26 : cx, cy, sz, -1, GR, 10);
        if (D.blink && D.turnR) P2.sig(g, w >= sz * 3 ? x + w * .74 : cx, cy, sz, 1, GR, 10);
      } else if (q.what === 'offroad') {
        const sAx = Math.min(w * .0045, h * .0085, 1.55);
        if (w >= 280 && h >= 140) {
          P2.axle(g, cx, cy, sAx, D, AC, '#151a20', 'rgba(255,255,255,.35)');
          P2.t(g, '坡度', x + w * .20, cy - 22, 18, DM, sh());
          P2.t(g, D.pitch == null ? '--' : Math.round(D.pitchF) + '°', x + w * .20, cy + 12, Math.min(36, h * .22), TX, sh({f: F.cond}));
          P2.t(g, '侧倾', x + w * .80, cy - 22, 18, DM, sh());
          P2.t(g, D.roll == null ? '--' : Math.round(D.rollF) + '°', x + w * .80, cy + 12, Math.min(36, h * .22), TX, sh({f: F.cond}));
        } else {
          P2.t(g, '坡 ' + (D.pitch == null ? '--' : Math.round(D.pitchF) + '°') + '  倾 ' + (D.roll == null ? '--' : Math.round(D.rollF) + '°'), cx, y + h * .34, Math.min(26, h * .28), TX, sh({max: w - 20}));
          P2.t(g, (D.lockF ? '前锁 ' : '') + (D.lockC ? '中锁 ' : '') + (D.lockR ? '后锁' : '') || (D.four || '--'), cx, y + h * .72, Math.min(20, h * .22), (D.lockF || D.lockC || D.lockR) ? AC : DM, sh({max: w - 20}));
        }
      }
      g.restore();
      g = ZoneFX.end(g, q);
    }
  }

  function key(D, S) {
    return P2.key(D) + '|' + (S.set.clusterZones || '') + '|' + !!S.set.zoneFrame + '|' + (S.set.mediaVer || '') + '|' + ((S.set.mediaList && S.set.mediaList.length) || 0) + '|' + D.acOn + D.acFan + D.acRearOn + D.avmOn;
  }

  return {DEFAULT: DEF, zones: zones, zoneOf: zoneOf, mediaZones: mediaZones, drawBase: drawBase, drawSlow: drawSlow, drawFast: drawFast, key: key};
})();
