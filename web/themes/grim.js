/* 黑堂：战争机器里的一座圣堂。窗外是烧着的战场，残塔照真的车速往后退；烛火一直在晃。
   给油，炉火亮、火星多；回收，两根玻璃柱泛冷光；踩刹车，管风琴喷汽；打转向灯，那一侧的炉口跟着闪 */
'use strict';
(function () {
  const L = {x: 395, y: 372}, R = {x: 1525, y: 372}, A0 = -138, A1 = 138, INK = '#241509', RD = '#a01c10', GR = '#6dffa4', DIM = 'rgba(109,255,164,.62)', AM = '#ffb23a', C = {f: F.crt, w: 400}, CR = o => Object.assign({}, C, o), IV = {f: F.rom, w: 700};
  /* 辉光管里的数字，自己画的笔画，56×100 一格 */
  const DIG = {0: 'M28 4C47 4 52 26 52 50S47 96 28 96 4 74 4 50 9 4 28 4Z', 1: 'M13 21L31 5V96', 2: 'M6 27C6 12 15 4 28 4S51 13 51 27C51 46 28 62 5 95H52', 3: 'M6 13C12 7 20 4 28 4 42 4 50 13 50 26S40 47 25 48C42 48 52 57 52 72S42 96 27 96C17 96 9 92 4 84', 4: 'M40 96V5L4 68H54', 5: 'M48 5H13L9 46C14 40 21 37 29 37 43 37 52 49 52 66S43 96 27 96C17 96 9 92 4 84', 6: 'M46 11C41 6 36 4 30 4 13 4 4 26 4 56 4 80 13 96 29 96S52 84 52 68 43 41 30 41C18 41 8 50 5 62', 7: 'M4 5H52C36 34 25 62 21 96', 8: 'M28 48C16 46 7 38 7 25S15 4 28 4 49 13 49 25 40 46 28 48C14 50 4 59 4 73S14 96 28 96 52 87 52 73 42 50 28 48Z', 9: 'M10 89C15 94 20 96 26 96 43 96 52 74 52 45 52 20 43 4 27 4S4 16 4 32 13 59 26 59C38 59 48 50 51 38', '-': 'M10 50H46'};
  const pos = p => A0 + (A1 - A0) * (p + 60) / 210, sp = v => A0 + (A1 - A0) * Math.min(1, v / 240), up = z => 128 * (1 - Math.exp(-Math.max(0, z) / 52));
  let lever = 0, gearAt = 0, papers = [], heat = 0;
  /* 火光一明一暗，每帧算一次交给显卡，省得每个点都算 */
  const nz = t => { const i = Math.floor(t), f = t - i, r = n => { const x = Math.sin(n * 127.1) * 43758.5453; return x - Math.floor(x); }; return r(i) + (r(i + 1) - r(i)) * f * f * (3 - 2 * f); };
  Theme('grim', {
    name: '黑堂', tip: '黄铜仪表和烛光圣堂', color: '#e0912f', window: {x: 640, y: 130, w: 640, h: 440}, frame: 'frame.webp',
    wall: {
      pic: 'wall.webp', far: 'sky.webp', top: 'hall.webp', map: 'light.webp', own: true, over: 0, fur: .2, cold: 0, vent: 0, yaw: 0,
      set(D, t, dt) {
        const n = (a, b, s) => b + (a - b) * Math.exp(-dt / s), k = D.pw.on ? D.pw.k : 0, m = this.move, step = Math.min(1, D.real / 40);
        this.fur = n(this.fur, D.live ? .16 + (D.engOn ? .10 : 0) + 1.15 * Math.max(0, k) : .08, .22); this.cold = n(this.cold, k < -.02 ? Math.min(1, .25 - k * 1.1) : 0, .3); this.vent = n(this.vent, D.braking && D.real > 1 ? 1 : 0, D.braking ? .25 : 1.1); this.yaw = n(this.yaw, Math.max(-1, Math.min(1, D.steerF / 120)) * (D.real > 1 ? 1 : .2), .8);
        const bob = step * (Math.abs(Math.sin(D.run * .16)) * 5 - 2.5) - D.hill.p * 4, x = -this.yaw * 74; m.x = 960 + x; m.y = 452 + bob; m.bend = D.lane.curve * .10; heat = this.fur; return [this.fur, this.cold, this.vent, bob, x, .74 + .34 * nz(t * 5.2) + .12 * nz(t * 13 + 40), .74 + .34 * nz(t * 5.2 + 71) + .12 * nz(t * 13 + 90), .8 + .4 * nz(t * 6 + 33)];
      },
      /* 最后一行：顶上那一条压暗，原厂的挡位和灯落在彩窗上也看得清 */
      fx: `float fl(vec2 d,float id){float b=.80+.42*n2(vec2(id*3.3+9.,uT*7.5)),h=26.*b,y=d.y/h;d.x+=(n2(vec2(id*7.1,uT*4.3))-.5)*max(0.,d.y)*.44;return smoothstep(1.2,.3,abs(d.x)/(5.8*sqrt(max(0.,y+.16))*(1.08-y)+.2))*step(-.16,y)*step(y,1.08);}
vec3 lit(vec3 c,vec3 a){return 1.-(1.-c)*(1.-min(a,vec3(.97)));}
vec3 fx(vec2 p){vec2 s=p*vec2(1920.,720.);vec4 h=texture2D(uTop,p);vec3 l=texture2D(uMap,p).rgb,c=h.rgb;float side=p.x<.5?uB.x:uB.y,b=floor(uT*.55),ft=fract(uT*.55),boom=exp(-ft*6.)*step(.30,h1(vec2(b,3.1)));
if(h.a<.99){vec2 o=vec2(s.x-960.-uE.x,s.y-452.-uC.w),q=vec2(.4991+o.x/819.,.9464+o.y/459.);float sm=smoothstep(4.,-120.,o.y);
q+=(vec2(n2(vec2(o.x*.011+uT*.10,o.y*.017+uT*.34)),n2(vec2(o.x*.012-7.,o.y*.016+uT*.42)))-.5)*mix(vec2(.012,.050),vec2(.018,.022),sm);q+=(vec2(.4991,.55)-q)*.035*sin(uT*.11);
vec3 k=texture2D(uPic,clamp(q,.002,.998)).rgb;k*=1.+.75*(n2(vec2(o.x*.018,uT*3.4))-.42)*smoothstep(-90.,-4.,o.y);
vec2 at=vec2((h1(vec2(b,7.7))-.5)*560.,-40.-90.*h1(vec2(b,1.9)));k+=vec3(1.,.60,.28)*boom*(exp(-length((o-at)*vec2(1.,1.4))/85.)*1.1+.10);
for(int j=0;j<2;j++){float g=float(j)*2.-1.;vec2 a=o-vec2(g*236.,2.),e=normalize(vec2(-g*.80,-.62-.12*sin(uT*.23+g)));float u=dot(a,e),w=abs(dot(a,vec2(-e.y,e.x)));k+=vec3(1.,.80,.42)*step(0.,u)*smoothstep(1.7,.5,w)*smoothstep(.80,.88,fract(u*.013-uT*1.9))*exp(-u/300.)*step(.45,n2(vec2(uT*.7,g*9.)));}
c=k*(1.-h.a)+c*(1.+.55*boom);}
float fk=mix(uE.y,uE.z,p.x)+.05*sin(s.x*.017+uT*11.);
c=lit(c,l.r*fk*vec3(1.,.67,.36));c=lit(c,l.g*(uC.x*uE.w+side*.85)*vec3(1.12,.44,.13));c=lit(c,l.b*uC.y*(.82+.18*sin(s.y*.06+uT*9.))*vec3(.26,1.05,.88));
float m=s.x<960.?s.x:1920.-s.x;if(m>636.&&m<872.&&s.y>440.&&s.y<570.){float n0=floor((m-651.5)/25.),wd=s.x<960.?0.:20.,dr=s.x<960.?1.:-1.;
for(int j=-1;j<2;j++){float n=n0+float(j);if(n<0.||n>7.)continue;vec2 d=vec2((m-664.-25.*n)*dr,538.-40.*fract(n*.618+.2)-s.y);float f=fl(d,n+wd);c+=vec3(1.,.52,.18)*exp(-length(d-vec2(0.,9.))/19.)*.26*fk;c=mix(c,mix(vec3(1.,.50,.10),vec3(1.,.95,.74),smoothstep(.15,.95,f)),f);}}
if(uC.z>.01){float t=524.-s.y,x=s.x-960.;float g=fog(vec2(x*.020/(1.+max(t,0.)*.004),s.y*.017+uT*3.2)),j=smoothstep(124.,20.,abs(x)-max(0.,t)*.36)*smoothstep(-14.,20.,t)*exp(-max(t,0.)/330.);x=m-628.;t=566.-s.y;g=g*j+fog(vec2(x*.024,s.y*.019+uT*3.6))*smoothstep(40.,6.,abs(x)-max(0.,t)*.26)*smoothstep(-8.,20.,t)*exp(-max(t,0.)/210.);c=mix(c,vec3(.86,.78,.72)*(.62+.5*g),clamp(g*(.55+g)*2.9*uC.z,0.,.90));}
float f=n2(vec2(s.x*.0026-uT*.035,s.y*.0066+uT*.055))*.66+n2(vec2(s.x*.0062-uT*.05,s.y*.0150+uT*.12))*.34;c+=vec3(.42,.27,.20)*f*f*(.12+.34*smoothstep(.25,1.,p.y))*(.55+.45*fk);
float k=dots(p*AS,7.,vec2(uT*.05+.3*sin(uT*.2),uT*.42),.050)*.9+dots(p*AS+4.1,15.,vec2(-uT*.09,uT*.95),.082)*(.55+.6*uC.x);c+=vec3(1.,.52,.16)*k*(.32+.95*uC.x);
return c*mix(.30,1.,smoothstep(56.,158.,s.y));}`,
      move: {src: 'ruins.webp', clip: [644, 150, 632, 336], f: 1144, h: 16, x: 960, y: 452, far: 1500, near: 60, thick: 900, haze: .72, fog: () => { const k = .9 + .1 * Math.sin(performance.now() / 700); return [.62 * k, .25 * k, .12 * k]; }, tint: 'c*=1.-.85*uC.z*smoothstep(.15,.02,abs(p.x-.5)-(.72-p.y)*.13)*smoothstep(.16,.5,p.y);c.rgb*=vT.w*.66;c.rgb+=c.rgb*smoothstep(.55,.9,c.r)*.6;', rows: []}
    },
    key: D => P2.key(D) + '|' + D.pw.id + '|' + D.title + '|' + D.artist + '|' + D.nav.cur + '|' + Math.floor(D.t / 6) % 2,
    /* 刻度、字都是刻在象牙盘上的，画一次 */
    base(g, D) {
      for (const [c, lab] of [[L, 'km/h'], [R, '']]) { P2.ticks(g, c.x, c.y, 175, 185, A0, A1, c === L ? 48 : 42, 1.6, 'rgba(36,21,9,.78)'); P2.arc(g, c.x, c.y, 185, A0, A1, 1.6, 'rgba(36,21,9,.7)'); if (lab) P2.t(g, lab, c.x, c.y + 157, 23, INK, IV); }
      P2.ticks(g, L.x, L.y, 169, 185, A0, A1, 12, 3.4, INK); P2.nums(g, L.x, L.y, 152, A0, A1, [0, 20, 40, 60, 80, 100, 120, 140, 160, 180, 200, 220, 240].map(v => v % 40 ? '' : v), 23, INK, IV); P2.arc(g, L.x, L.y, 181, sp(120), A1, 8, 'rgba(160,28,16,.55)');
      P2.ticks(g, R.x, R.y, 169, 185, A0, A1, 7, 3.4, INK); P2.arc(g, R.x, R.y, 181, A0, pos(0), 8, 'rgba(24,120,104,.60)'); P2.arc(g, R.x, R.y, 181, pos(90), A1, 8, 'rgba(160,28,16,.60)');
      for (const x of [331, 395, 459]) { g.save(); g.translate(x - 21, 326); g.scale(.75, .92); g.lineWidth = 2.2; g.strokeStyle = 'rgba(255,170,90,.085)'; for (const d of ['8', '0', '4', '7']) g.stroke(new Path2D(DIG[d])); g.restore(); }
      /* 荧光屏上的圈和刻度 */
      g.save(); g.beginPath(); g.arc(R.x, R.y, 111, 0, TAU); g.clip(); g.fillStyle = P2.rg(g, R.x, R.y + 30, 10, 140, ['rgba(24,120,66,.55)', 'rgba(8,56,30,.45)', 'rgba(2,20,10,.5)']); g.fillRect(R.x - 112, R.y - 112, 224, 224); g.strokeStyle = 'rgba(109,255,164,.34)'; g.lineWidth = 1.3; for (const z of [20, 50, 100]) { g.beginPath(); g.arc(R.x, R.y + 42, up(z), 0, TAU); g.stroke(); } g.beginPath(); for (let a = -60; a <= 60; a += 30) { const e = P2.xy(R.x, R.y + 42, 170, a); g.moveTo(R.x, R.y + 42); g.lineTo(e[0], e[1]); } g.stroke(); g.fillStyle = 'rgba(0,10,4,.20)'; for (let y = -112; y < 112; y += 3) g.fillRect(R.x - 112, R.y + y, 224, 1); g.restore();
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
      const Y = 611, bad = S.mapped && w.length; let x = 702; if (bad) { g.fillStyle = Math.floor(D.t) % 2 ? GR : '#38c878'; g.fillRect(692, 594, 316, 34); P2.t(g, w.slice(0, 3).join(' '), 850, Y, 23, '#03180b', {max: 304}); }
      else if (n) { P2.arrow(g, n.icon, x + 16, Y, 34, GR, {glow: [GR, 8]}); x += 42; x += P2.t(g, n.icon === 'rear' ? n.dist.toFixed(1) + ' m' : P2.dist(n.dist), x, Y, 34, GR, CR({a: 'l', glow: [GR, 8], max: 116})) + 12; P2.t(g, n.road, x, Y, 22, GR, {a: 'l', max: 1012 - x}); }
      else if (D.title) { P2.icon(g, 'note', x + 10, Y, 24, GR); P2.t(g, D.title, x + 32, 601, 21, GR, {a: 'l', max: 276, glow: [GR, 6]}); P2.t(g, D.artist, x + 32, 623, 17, DIM, {a: 'l', max: 276}); }
      else P2.t(g, '总续航 ' + P2.n(D.range) + ' km', x, Y, 23, GR, {a: 'l', max: 300, glow: [GR, 6]});
      P2.t(g, D.clock, 1222, Y, 40, GR, CR({a: 'r', glow: [GR, 8], max: 92})); if (n && D.title && Math.floor(D.t / 6) % 2) { P2.t(g, D.title, 1120, 601, 19, GR, {a: 'r', max: 200}); P2.t(g, D.artist, 1120, 623, 17, DIM, {a: 'r', max: 200}); } else { P2.t(g, (D.mode || '--') + ' ' + (D.hyb || '--'), 1120, 601, 21, GR, {a: 'r', max: 200}); P2.t(g, '本次 ' + P2.n(D.trip, 1) + '  ' + D.air, 1120, 623, 17, DIM, {a: 'r', max: 210}); }
      g.fillStyle = 'rgba(0,14,6,.30)'; for (let y = 588; y < 634; y += 3) g.fillRect(687, y, 546, 1);
      papers = S.mapped ? [] : w.slice(0, 3);
    },
    fast(g, D, S) {
      const T = D.t, sw = S.sweep > 0 ? S.sweep : 0, hot = D.over;
      /* 炉火照在铜上 */
      const gl = Math.min(1, heat * .62); if (gl > .05) { const q = P2.spr('grF', 1, 400, 220, c => { c.fillStyle = P2.rg(c, 200, 160, 4, 158, ['rgba(255,110,24,.55)', 'rgba(255,70,10,.18)', 'rgba(255,60,0,0)']); c.fillRect(0, 0, 400, 220); }); g.globalCompositeOperation = 'lighter'; g.globalAlpha = gl * (.86 + .14 * Math.sin(T * 9 + Math.sin(T * 5))); g.drawImage(q, 195, 500); g.drawImage(q, 1325, 500); g.globalAlpha = 1; g.globalCompositeOperation = 'source-over'; }
      /* 辉光管 */
      const s = D.kmh.length > 2 ? D.kmh.slice(-3) : (' ' + D.kmh).slice(-3).padStart(3), c = hot ? '#ff4028' : '#ff7e22', d2 = hot ? '#ffd0c0' : '#ffe9c4'; for (let i = 0; i < 3; i++) if (s[i] !== ' ') g.drawImage(P2.spr('grN' + s[i] + (hot ? 'h' : ''), 1, 84, 144, q => { q.translate(21, 26); q.scale(.75, .92); q.lineCap = q.lineJoin = 'round'; const p = new Path2D(DIG[s[i]]); q.shadowColor = c; q.shadowBlur = 24; q.strokeStyle = c; q.lineWidth = 11; q.stroke(p); q.stroke(p); q.shadowBlur = 0; q.strokeStyle = d2; q.lineWidth = 5.4; q.stroke(p); }), 289 + i * 64, 300);
      /* 两根短指针走在象牙圈上 */
      const pin = q => { P2.poly(q, [[-6, -120], [6, -120], [2, -181], [-2, -181]]); q.fillStyle = 'rgba(0,0,0,.38)'; q.save(); q.translate(4, 4); q.fill(); q.restore(); q.fillStyle = '#160c07'; q.fill(); P2.poly(q, [[-3.2, -146], [3.2, -146], [1.4, -181], [-1.4, -181]]); q.fillStyle = '#d0260f'; q.fill(); };
      P2.needle(g, 'grP', L.x, L.y, sw ? A0 + (A1 - A0) * sw : sp(D.spdF), 184, 40, 1, pin); P2.needle(g, 'grP', R.x, R.y, sw ? A0 + (A1 - A0) * sw : pos(D.pw.on ? D.pw.p : 0), 184, 40, 1, pin);
      auspex(g, D, T); P2.big(g, 'grW', D.pw.text + ' ' + D.pw.u, R.x, R.y + 82, 29, GR, CR({max: 130, glow: [GR, 8]}));
      /* 挡杆：黑铁牌滑到那一格，字是亮的 */
      const i = 'PRNDM'.indexOf(D.gear || '?'); if (i >= 0) { gearAt = gearAt ? i + (lever - i) * Math.exp(-D.dt / .09) : i; lever = gearAt; g.drawImage(P2.spr('grG', D.gear + D.gearN, 60, 74, q => { P2.rr(q, 9, 10, 42, 54, 6); q.fillStyle = P2.lg(q, 0, 10, 0, 64, ['#3a2414', '#140a05', '#2a190d']); q.fill(); q.strokeStyle = '#d99a3c'; q.lineWidth = 2; q.stroke(); const m = D.gear === 'R' ? '#ff5a3a' : '#ffbe50'; P2.t(q, D.gear, D.gearN ? 24 : 30, 38, 34, m, {f: F.cond, glow: [m, 12]}); if (D.gearN) P2.t(q, D.gearN, 41, 45, 21, m); }), 589, 227 + lever * 54.5); }
      papers.forEach((w, k) => paper(g, w, 684 + k * 74, 122, Math.sin(T * 1.1 + k * 1.7) * .022));
    }
  });
  const m = (c, h, y) => ({u: (c % 4) * 512, v: (c >> 2) * 512, w: 512, h: 512, m: h, y: y || 0, flip: 1}), hall = m(0, 104), keep = m(1, 122), mill = m(2, 118), nave = m(3, 66), hive = m(4, 150), crane = m(5, 98), ship = m(6, 62, 78), junk = m(7, 34);
  THEMES.grim.wall.move.rows = [
    {side: 1, x: 150, wide: 190, gap: 150, jit: .6, v: 2.2, list: [hive, hall, hive, mill]}, {side: -1, x: 150, wide: 190, gap: 150, jit: .6, v: 2.2, list: [hive, keep, hive, hall]},
    {side: 1, x: 60, wide: 260, gap: 520, jit: .8, v: 1.3, drift: 9, high: 60, list: [ship]}, {side: -1, x: 80, wide: 260, gap: 610, jit: .8, v: 1.3, drift: 7, high: 60, list: [ship]},
    {side: 1, x: 74, wide: 70, gap: 118, jit: .5, v: 2.2, fade: 60, list: [keep, nave, mill, crane, hall]}, {side: -1, x: 74, wide: 70, gap: 118, jit: .5, v: 2.2, fade: 60, list: [mill, crane, nave, keep]},
    {side: 1, x: 30, wide: 34, gap: 90, jit: .5, v: 2.2, far: 620, fade: 50, list: [junk]}, {side: -1, x: 30, wide: 34, gap: 90, jit: .5, v: 2.2, far: 620, fade: 50, list: [junk]}
  ];

  /* 圆荧光屏：绿光一圈圈扫，扫过的车亮一下再慢慢暗 */
  function auspex(g, D, T) {
    const x = R.x, y = R.y + 42, a = T * 1.9 % TAU; g.save(); g.beginPath(); g.arc(R.x, R.y, 111, 0, TAU); g.clip();
    g.translate(x, y); g.rotate(a); g.drawImage(P2.spr('grS', 1, 320, 320, q => { q.translate(160, 160); for (let i = 0; i < 40; i++) { q.beginPath(); q.moveTo(0, 0); q.arc(0, 0, 158, -Math.PI / 2 - (i + 1) * .032, -Math.PI / 2 - i * .032 + .004); q.closePath(); q.fillStyle = 'rgba(109,255,164,' + (.34 * Math.pow(1 - i / 40, 1.7)).toFixed(3) + ')'; q.fill(); } q.strokeStyle = 'rgba(190,255,214,.85)'; q.lineWidth = 1.8; q.beginPath(); q.moveTo(0, 0); q.lineTo(0, -158); q.stroke(); }), -160, -160); g.rotate(-a);
    for (const c of D.cars) { const u = up(c.z), k = Math.atan2(c.x * 7, Math.max(1, u)), px = Math.sin(k) * Math.min(150, Math.hypot(c.x * 7, u)), py = -u, old = ((a - k) % TAU + TAU) % TAU / TAU; g.globalAlpha = c.a * (.42 + .58 * Math.pow(1 - old, 2)); g.drawImage(P2.spr(c.kind === 1 ? 'grT' : 'grC', 1, 36, 36, q => { q.fillStyle = P2.rg(q, 18, 18, 1, 17, ['#e6ffee', 'rgba(109,255,164,.75)', 'rgba(109,255,164,0)']); if (c.kind === 1) { q.save(); q.translate(0, -7); q.fillRect(0, 0, 36, 36); q.restore(); q.translate(0, 5); } q.fillRect(0, 0, 36, 36); }), px - 18, py - 18); if (c.front) { g.strokeStyle = '#d8ffe6'; g.lineWidth = 1.6; g.strokeRect(px - 11, py - 11, 22, 22); g.globalAlpha = 1; P2.big(g, 'grZ', '' + Math.round(c.z), px + 27, py, 22, '#d8ffe6', CR({max: 40})); } }
    g.globalAlpha = 1; P2.poly(g, [[0, -10], [7, 8], [0, 4], [-7, 8]]); g.fillStyle = '#d8ffe6'; g.fill(); g.restore();
  }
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
