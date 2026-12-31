/* 海岸：傍晚的海滨大道。路、海、晚霞是显卡算的，棕榈、路灯、饭店和树影照着真的车速往后退；左下小地图里是雷达看见的车，右上星级是超速 */
'use strict';
(function () {
  const WH = '#ffffff', GN = '#9af08c', BL = '#6fbcff', YE = '#ffd84a', PK = '#ff7cc6', RD = '#ff4b4b', OR = '#ffab4a', K = 'rgba(10,6,20,.92)';
  const I = {f: F.out, italic: true, line: [K, 7]}, T = {line: [K, 5]}, L = o => Object.assign({}, T, o), N = o => Object.assign({}, I, o);
  const M = {x: 252, y: 398, w: 306, h: 184, cx: 405, cy: 540}, V = {f: 912, h: 2.68, x: 960, y: 290};
  const WAY = {2: '左转', 3: '右转', 4: '靠左前方', 5: '靠右前方', 6: '左后方转弯', 7: '右后方转弯', 8: '掉头', 19: '掉头', 9: '直行', 11: '进环岛', 12: '出环岛', 13: '到服务区', 14: '到收费站', 15: '到目的地', 16: '进隧道'};
  /* 前方 z 米在小地图上往上多少像素：近处疏、远处密，百米外的车也放得下 */
  const up = z => z >= 0 ? 132 * (1 - Math.exp(-z / 48)) : Math.max(-36, z * 2.4), stars = D => !D.over ? 0 : Math.min(5, 1 + Math.floor((D.spd - D.limit) / 10));
  /* 一句话里几种颜色，居中，太长就整句压窄 */
  function say(g, parts, x, y, size, max) { const w = parts.map(p => P2.w(g, p[0], size, T)), all = w.reduce((a, b) => a + b, 0), k = Math.min(1, max / all); g.save(); g.translate(x - all * k / 2, y); g.scale(k, 1); let q = 0; parts.forEach((p, i) => { P2.t(g, p[0], q, 0, size, p[1], L({a: 'l', line: [K, 7]})); q += w[i]; }); g.restore(); }
  const cut = (s, n) => s && s.length > n ? s.slice(0, n - 1) + '…' : s || '';
  let song = '', songAt = -99;
  Theme('coast', {
    name: '海岸', tip: '日落海滨大道，小地图加星级', color: '#ff8a5c', window: {x: 640, y: 130, w: 640, h: 440},
    car: {box: [590, 118, 740, 602], look: {sky: '#6a4a9a', hor: '#ffb48a', gnd: '#2a1a30', key: '#ffc79a', keyDir: [-.5, .42, -.62], box: 1.1, exposure: 1.15, g: [0, 0, 1, 0], c0: '#000000', c2: '#000000', fade: [9, 17, .6, 0], shadow: .92, other: '#a08aa8', beam: '#ffe2b8', glow: 1.1},
      cam: {drive: {pitch: .135, dist: 12.4, at: [0, 1, -3], fov: .637, hor: .2857}, park: {pitch: .11, dist: 13.5, fov: .449, hor: .2857}},
      /* 路是朝前的，停着时车只在路上摆个斜角，不整圈转；开了门才转到那一边。旁边车道的车快到身边时淡掉，不然会被画框切掉半个 */
      each(c, D, S) { if (S.view !== 'drive' && !D.anyOpen) c.cam.yaw = .56 + .16 * Math.sin(D.t * .11); for (const q of c.others) if (Math.abs(q.x) > 1.7) q.a *= Math.max(0, Math.min(1, (-q.z - 3) / 3.5)); }},
    wall: {
      pic: 'wall.webp', far: 'sky.webp', own: true, over: 0, yaw: 0, tip: 0,
      set(D, t, dt) {
        const e = 1 - Math.exp(-dt / .9), m = this.move; this.yaw += (Math.max(-1, Math.min(1, D.steerF / 140)) * (D.real > 1 ? 1 : .2) - this.yaw) * e; this.tip += (Math.max(-26, Math.min(26, -D.hill.p * 5)) - this.tip) * e;
        const dusk = .30 + .26 * Math.sin(t * .023) + .16 * Math.max(D.lamp.low, D.lamp.high); m.bend = D.lane.curve; m.y = V.y + this.tip; this.c = [-this.yaw * 120, D.lane.curve, dusk, this.tip]; return this.c;
      },
      /* hi：路面留一点余量，三维车的大灯还要往上加光，加过头的话用处理器合成的浏览器会串色 */
      fx: `float ln(float x,float a,float w,float e){return smoothstep(w+e,w,abs(x-a))*min(1.,w*2.4/e+.10);}
vec3 fx(vec2 p){vec2 s=p*vec2(1920.,720.);float d=s.y-290.-uC.w,dk=uC.z,sx=560.+uC.x;
if(abs(d)<80.){vec2 ht=(vec2(n2(vec2(s.x*.020,s.y*.11-uT*2.9)),n2(vec2(s.x*.028+9.,s.y*.09-uT*2.3)))-.5)*exp(-abs(d)/24.)*smoothstep(80.,60.,abs(d));s+=ht*vec2(9.,4.);d+=ht.y*4.;}
vec3 hz=mix(vec3(1.,.70,.52),vec3(.74,.36,.50),dk),c;float hi=9.,su=length(vec2((s.x-sx)*.72,d+13.));
if(d<0.){vec2 q=vec2(.482+(s.x-sx)/2250.,1.+d/404.);q.x+=.0045*sin(uT*.05+q.y*7.);q.x=1.-abs(1.-q.x);c=texture2D(uPic,q).rgb;
c=mix(c,c*vec3(.60,.44,.70),dk);c+=hz*.20*exp(d/46.);}
else{float z=2.68*912./max(d,.7),x=(s.x-960.)*z/912.-uC.y*z*z,v=z+uRun,e=z/912.*1.5,gz=exp(-z/60.),sp=min(uA.x,1.);
float col=exp(-pow((s.x-sx)/(30.+d*1.25),2.)),sh=-19.+.8*sin(v*.21)+.5*sin(v*.083+uT*.45);
if(x<sh){float w=n2(vec2(s.x*.040+v*.02,log(d+4.)*15.-uT*.85)),r=n2(vec2(s.x*.11,log(d+4.)*31.-uT*1.6));
c=mix(vec3(.13,.13,.30),hz*vec3(.86,.62,.72),exp(-d/40.)*.85);c*=1.-.32*dk;c+=vec3(1.,.72,.45)*smoothstep(.50,.86,w)*(.16+.9*col)*(.6+.4*r);c+=vec3(1.,.86,.62)*step(.78,r)*col*.9;
c=mix(c,vec3(1.,.88,.86),smoothstep(1.5,.2,sh-x)*(.45+.3*w)*gz);}
else if(x<-12.9){float g=n2(vec2(x*2.2,v*.8))*.6+n2(vec2(x*7.,v*3.))*.4;c=mix(vec3(.62,.42,.42),vec3(.86,.62,.52),g)*(.62+.2*g);c=mix(c,vec3(.46,.33,.42),smoothstep(3.4,.3,x-sh));}
else if(x>5.7||x<-9.3){float a=abs(x),k=ln(fract(x*.5)-.5,0.,.012,e*.5)+ln(fract(v*.5)-.5,0.,.014,e*2.6);c=mix(vec3(.42,.28,.36),vec3(.56,.38,.42),n2(vec2(x*.9,v*.5)));c*=1.-.32*clamp(k,0.,1.)*gz;
c+=(x>0.?1.:0.)*smoothstep(5.,14.,x)*(.10+.42*dk)*mix(vec3(1.,.22,.62),vec3(.10,.72,.95),step(.5,fract(v/56.)))*(.55+.45*n2(vec2(v*.13,2.)));
c=mix(c,vec3(.86,.72,.70),smoothstep(.26,.18,min(abs(x-5.9),abs(x+9.5))));}
else{float gr=n2(vec2(x*8.,v*mix(3.4,.7,sp)))*.6+n2(vec2(x*2.3,v*.3))*.4;c=vec3(.165,.125,.185)*(.72+.56*gr);
c*=1.-.20*smoothstep(.55,.15,abs(abs(x-.1)-.9))*gz;
float da=smoothstep(.0,.06,fract(v/8.)-.02)*smoothstep(.46,.40,fract(v/8.)),l=ln(x,1.85,.065,e)*da+ln(x,-5.6,.065,e)*da+ln(x,5.45,.06,e)+ln(x,-9.05,.06,e),y=ln(x,-1.78,.055,e)+ln(x,-2.02,.055,e);
c=mix(c,vec3(.94,.86,.86),min(l,1.)*.86);c=mix(c,vec3(1.,.72,.26),min(y,1.)*.9);
c+=hz*(.42*exp(-d/62.)+.13*exp(-d/210.))*(.75+.5*gr);c+=vec3(1.,.58,.32)*exp(-pow((s.x-mix(sx,960.,.42))/(26.+d*.62),2.))*(.10+.5*exp(-d/90.))*(.7+.6*gr);
c+=vec3(1.,.22,.60)*.22*dk*smoothstep(1.,5.4,x)*exp(-d/260.)*step(.5,fract(v/56.))+vec3(.1,.7,.95)*.16*dk*smoothstep(1.,5.4,x)*exp(-d/260.)*step(fract(v/56.),.5);}
c*=1.-.26*dk;c=mix(c,hz,exp(-d/15.)*.80);
c+=vec3(1.,.55,.10)*.55*(uB.x*exp(-dot(vec2(x+3.4,(z-11.)*.5),vec2(x+3.4,(z-11.)*.5))*.16)+uB.y*exp(-dot(vec2(x-3.4,(z-11.)*.5),vec2(x-3.4,(z-11.)*.5))*.16));if(x>sh)hi=mix(1.05,.84,smoothstep(40.,80.,d));}
c+=vec3(1.,.80,.52)*(exp(-su/15.)*1.15+exp(-su/90.)*.34+exp(-su/330.)*.20)*(1.-.35*dk);
float pl=mod(uT*11.,2500.)-200.;c+=vec3(1.,.95,.9)*exp(-dot(s-vec2(pl,70.+pl*.02),s-vec2(pl,70.+pl*.02))*.25)*(.25+step(.86,fract(uT*.7)));
c*=min(1.,hi/max(c.r,.01));return min(c,vec3(1.,.97,.89));}`,
      move: {
        src: 'props.webp', f: V.f, h: V.h, x: V.x, y: V.y, far: 250, near: 1.4, thick: 135, haze: .94,
        tint: 'float e=smoothstep(.66,.95,max(c.r,max(c.g,c.b))/max(c.a,.01));c.rgb*=vT.w*mix(vec3(1.04,.90,.88),vec3(.56,.42,.66),uC.z);c.rgb+=c.rgb*e*vK.y*(.16+1.5*uC.z);',
        rows: []
      }
    },
    /* 字底下压一层很淡的暗，天多亮都看得清 */
    base(g) { const p = (x0, x1, y0, h, a) => { const q = P2.lg(g, x0, 0, x1, 0, ['rgba(16,8,34,0)', [.45, 'rgba(16,8,34,' + a * .72 + ')'], 'rgba(16,8,34,' + a + ')']); g.fillStyle = q; g.fillRect(Math.min(x0, x1), y0, Math.abs(x1 - x0), h); }; p(1180, 1920, 0, 720, .58); p(720, 0, 0, 720, .34); },
    key: D => P2.key(D) + '|' + D.title + '|' + D.artist + '|' + D.nav.cur + '|' + stars(D) + '|' + (D.over ? Math.floor(D.t * 2.5) % 2 : 0),
    slow(g, D, S) {
      const q = D.gear, n = S.nav(), m = S.mapped, w = D.warn, st = stars(D), on = D.over && Math.floor(D.t * 2.5) % 2;
      /* 小地图下面两条：绿的是电，蓝的是油 */
      const e = D.soc, f = D.fuel, hw = M.w / 2 - 3; g.fillStyle = K; g.fillRect(M.x - 3, M.y + M.h + 4, M.w + 6, 15); P2.bar(g, M.x, M.y + M.h + 7, hw, 9, e / 100, e != null && e <= 10 ? RD : '#66c56a', 'rgba(102,197,106,.28)'); P2.bar(g, M.x + hw + 6, M.y + M.h + 7, hw, 9, f / 100, f != null && f <= 10 ? RD : '#4f9fe6', 'rgba(79,159,230,.28)');
      P2.t(g, P2.n(e) + '%', M.x + 2, 620, 21, e != null && e <= 10 ? RD : GN, L({a: 'l'})); P2.t(g, P2.n(D.ev) + ' km', M.x + hw - 2, 620, 21, WH, L({a: 'r'})); P2.t(g, P2.n(f) + '%', M.x + hw + 10, 620, 21, f != null && f <= 10 ? RD : BL, L({a: 'l'})); P2.t(g, P2.n(D.dte) + ' km', M.x + M.w - 2, 620, 21, WH, L({a: 'r'}));
      /* 小地图上面：下一个路口；越野时是三把锁 */
      if (n) { P2.rr(g, M.x, M.y - 62, M.w, 56, 8); g.fillStyle = 'rgba(12,10,26,.72)'; g.fill(); P2.arrow(g, n.icon, M.x + 34, M.y - 34, 42, YE); P2.t(g, P2.dist(n.dist), M.x + 66, M.y - 46, 24, YE, N({a: 'l', line: null})); P2.t(g, n.road, M.x + 66, M.y - 20, 20, WH, {a: 'l', max: M.w - 78}); }
      else if (D.off || D.four === '4L') [['前桥', D.lockF], ['中央', D.lockC], ['后桥', D.lockR]].forEach((k, i) => { P2.rr(g, M.x + i * 104, M.y - 42, 98, 34, 6); g.fillStyle = k[1] ? YE : 'rgba(12,10,26,.72)'; g.fill(); P2.t(g, k[0], M.x + 49 + i * 104, M.y - 24, 20, k[1] ? '#231500' : '#d9cfe6'); });
      /* 右上：星级、钟、绿色的总里程 */
      for (let i = 0; i < 5; i++) star(g, 1444 + i * 45, 152, i < st, on); P2.t(g, D.clock, 1682, 204, 44, WH, N({a: 'r', max: 200})); P2.t(g, (D.odo == null ? '-------' : ('0000000' + Math.round(D.odo)).slice(-7)) + ' km', 1708, 250, 36, GN, N({a: 'r', max: 270})); P2.t(g, '本次 ' + P2.n(D.trip, 1), 1708, 288, 21, WH, L({a: 'r'})); P2.t(g, D.air, 1572, 288, 21, '#ffd9c2', L({a: 'r'}));
      /* 右下：现在的路、挡位、模式。中间夹着方向盘加热的小牌子，开着时上下让开一点 */
      if (D.nav.cur) P2.t(g, D.nav.cur, 1654, 436, 24, '#ffe2c4', L({a: 'r', max: 300})); P2.t(g, D.pw.name, 1336, 470, 19, '#f3dcea', L({a: 'l'})); P2.t(g, q ? q + (D.gearN || '') : '--', 1336, D.steerHeat ? 545 : 552, 62, q === 'R' ? RD : YE, N({a: 'l', max: 92})); P2.t(g, (D.mode || '--') + ' · ' + (D.four || '--') + ' · ' + (D.hyb || '--'), 1336, D.steerHeat ? 615 : 610, 21, WH, L({a: 'l', max: 196})); P2.t(g, 'km/h', 1652, 612, 24, WH, N({a: 'r', line: [K, 5]}));
      /* 底下一句话：提醒最先，其次怎么走 */
      const Y = 618; if (w.length) { P2.icon(g, 'warn', 960 - Math.min(330, P2.w(g, w.slice(0, 3).join('，'), 27, T) / 2) - 26, Y - 1, 28, YE); say(g, [[w.slice(0, 3).join('，'), YE]], 960, Y, 27, 640); }
      else if (q === 'R') say(g, n && n.icon === 'rear' ? [['倒车，后方 ', WH], [n.dist.toFixed(1) + ' m', n.dist < .5 ? RD : YE]] : [['倒车', WH]], 960, Y, 27, 640);
      else if (n) say(g, [[P2.dist(n.dist) + '后', WH], [WAY[n.icon] || '继续走', YE], [n.road ? '，进入 ' : '', WH], [cut(n.road, 14), '#8fe0ff']], 960, Y, 27, 660);
      else if (D.acc.on) say(g, [['巡航 ', WH], [P2.n(D.acc.set) + ' km/h', GN]], 960, Y, 27, 640); else if (D.range != null) say(g, [['总续航 ', WH], [P2.n(D.range) + ' km', GN]], 960, Y, 27, 640);
    },
    fast(g, D, S) {
      map(g, D, S);
      /* 动力：左边绿的是回收，右边往粉里走 */
      const k = D.pw.on ? D.pw.k : 0, x0 = 1336, w = 316, z = x0 + w * .3; g.fillStyle = K; g.fillRect(x0 - 3, 486, w + 6, 16); g.fillStyle = 'rgba(255,255,255,.18)'; g.fillRect(x0, 489, w, 10); if (k < 0) { g.fillStyle = GN; g.fillRect(z + k * w * .3, 489, -k * w * .3, 10); } else { g.fillStyle = k > .7 ? PK : OR; g.fillRect(z, 489, k * w * .7, 10); } g.fillStyle = WH; g.fillRect(z - 1.5, 485, 3, 18);
      P2.t(g, D.pw.text + ' ' + D.pw.u, 1652, 470, 21, WH, L({a: 'r', max: 200}));
      P2.big(g, 'coS', D.kmh, 1562, 552, 104, D.over ? RD : WH, N({max: 190, line: [K, 11]}));
      radio(g, D);
    }
  });
  const TH = THEMES.coast;
  /* 图里每样东西的位置。棕榈脚下另有一片趴在路上的影子：太阳在左前方，影子朝我们这边倒 */
  const A = {palm: [{u: 8, v: 8, w: 480, h: 1000, m: 12.4}, {u: 504, v: 8, w: 480, h: 1000, m: 11.2}], inn: [[1000, 8, 14], [1520, 8, 16.5], [1000, 384, 15]], lamp: {u: 1520, v: 384, w: 104, h: 400, m: 6.4, flip: 2}, glow: {u: 1632, v: 384, w: 128, h: 128, m: 3.4}, rail: {u: 1520, v: 800, w: 512, h: 80, m: 1.15}, sign: {u: 1000, v: 760, w: 504, h: 256, m: 3.6, y: 8.5, lit: 1.4}, post: {u: 1544, v: 470, w: 12, h: 300, m: 8.6}, hut: {u: 1640, v: 520, w: 324, h: 272, m: 6.2, y: -1.1, lit: 0}};
  const palm = A.palm.map(p => Object.assign({flip: 1, sway: .34, lit: 0}, p)), shade = A.palm.map(p => Object.assign({}, p, {flat: [5.6, 15], lit: 0})), inn = A.inn.map(q => ({u: q[0], v: q[1], w: 504, h: 368, m: q[2], len: 21, deep: 13, dark: .62, end: [q[0], q[1], 312, 368]}));
  const rail = Object.assign({len: 8.02, deep: .02, end: [A.rail.u, A.rail.v, 4, 80]}, A.rail), glow = Object.assign({add: 1, y: 4.2}, A.glow);
  TH.wall.move.rows = [
    {side: 1, x: 18, gap: 25, list: inn}, {side: -1, x: 17.4, gap: 83, list: [A.hut], far: 200}, {side: -1, x: 13.1, gap: 8, list: [rail], far: 130, back: 16, lum: .9},
    {side: -1, x: 10.9, gap: 13, list: shade, lum: 0, a: .34, far: 130, back: 1}, {side: 1, x: 9.2, gap: 13, list: shade, lum: 0, a: .28, far: 130, back: 1},
    {side: 1, x: 15.6, gap: 104, list: [A.post]}, {side: 1, x: 15.6, gap: 104, list: [A.sign]},
    {side: 1, x: 13.8, gap: 26, list: [A.lamp]}, {side: 1, x: 13.29, gap: 26, list: [glow], a: .8},
    {side: -1, x: 11.2, gap: 13, jit: .22, vary: .22, list: palm}, {side: 1, x: 9.4, gap: 13, jit: .22, vary: .22, list: palm},
    {side: -1, x: 9.9, gap: 39, list: [A.lamp]}, {side: -1, x: 9.39, gap: 39, list: [glow], a: .8}
  ];
  TH.wall.move.fog = () => { const k = TH.wall.c ? TH.wall.c[2] : .3; return [1 - .24 * k, .70 - .32 * k, .53 - .02 * k]; };

  function star(g, x, y, on, hot) {
    g.beginPath(); for (let i = 0; i < 10; i++) { const r = i % 2 ? 7.6 : 18, a = i * Math.PI / 5; g.lineTo(x + r * Math.sin(a), y + 1 - r * Math.cos(a)); } g.closePath(); g.lineJoin = 'round'; g.strokeStyle = K; g.lineWidth = 6; g.stroke(); g.fillStyle = on ? hot ? YE : WH : 'rgba(18,14,34,.55)'; g.fill(); g.strokeStyle = on ? '#fff' : 'rgba(255,255,255,.62)'; g.lineWidth = 1.8; g.stroke();
  }
  /* 小地图：我们在下面朝上，雷达看见的车照真的位置画；网格和“北”跟着车头转；黄线照导航走 */
  function map(g, D, S) {
    const c = D.lane.curve, X = (x, z) => M.cx + x * 4.6 + 44 * Math.tanh(c * z * Math.abs(z) / 34), Y = z => M.cy - up(z), n = D.nav.on && S.set.clusterNav !== 'off' ? D.nav : null, h = (D.heading || 0) * RAD;
    g.save(); g.beginPath(); g.rect(M.x, M.y, M.w, M.h); g.fillStyle = 'rgba(20,18,38,.78)'; g.fill(); g.clip();
    g.save(); g.translate(M.cx, M.cy); g.rotate(-h); g.strokeStyle = 'rgba(150,140,190,.20)'; g.lineWidth = 9; g.beginPath(); const s = 74, ox = (D.run * 1.6 * Math.sin(h)) % s, oy = (-D.run * 1.6 * Math.cos(h)) % s; for (let i = -4; i <= 4; i++) { const a = i * s - ox, b = i * s - oy; g.moveTo(a, -330); g.lineTo(a, 330); g.moveTo(-330, b); g.lineTo(330, b); } g.stroke(); g.restore();
    const Z = [-16, 0, 8, 16, 24, 32, 42, 54, 68, 85, 106, 135, 180, 260], way = (x, to) => { g.beginPath(); for (const z of Z) { if (to != null && z > to) { g.lineTo(X(x, to), Y(to)); break; } g.lineTo(X(x, z), Y(z)); } };
    g.lineCap = 'butt'; g.lineJoin = 'round'; way(-1.8); g.strokeStyle = '#0c0a1a'; g.lineWidth = 74; g.stroke(); g.strokeStyle = '#6d6788'; g.lineWidth = 68; g.stroke(); way(-1.9); g.strokeStyle = 'rgba(255,216,74,.55)'; g.lineWidth = 1.6; g.stroke();
    if (n) { const to = Math.min(n.dist, 260), t = n.icon, sd = t === 2 || t === 4 || t === 6 || t === 8 ? -1 : t === 3 || t === 5 || t === 7 || t === 19 ? 1 : 0; way(0, to); if (n.dist < 260 && sd) g.lineTo(X(0, to) + sd * 260, Y(to) - (t === 4 || t === 5 ? 150 : 0)); g.strokeStyle = 'rgba(0,0,0,.55)'; g.lineWidth = 12; g.stroke(); g.strokeStyle = YE; g.lineWidth = 7; g.stroke(); }
    for (const q of D.cars) { const y = Y(q.z), x = X(q.x, q.z), t = q.kind === 1 ? 12 : 8; g.globalAlpha = q.a; g.fillStyle = '#0c0a1a'; g.fillRect(x - 7, y - t - 2, 14, t * 2 + 4); g.fillStyle = q.front ? RD : '#8fd0ff'; g.fillRect(x - 5, y - t, 10, t * 2); } g.globalAlpha = 1;
    g.drawImage(P2.spr('coMe', 1, 40, 44, q => { P2.poly(q, [[20, 4], [34, 38], [20, 30], [6, 38]]); q.strokeStyle = K; q.lineWidth = 6; q.lineJoin = 'round'; q.stroke(); q.fillStyle = WH; q.fill(); }), M.cx - 20, M.cy - 22); g.restore();
    g.strokeStyle = 'rgba(255,255,255,.42)'; g.lineWidth = 2; g.strokeRect(M.x + 1, M.y + 1, M.w - 2, M.h - 2);
    if (D.heading != null) { const u = -Math.sin(h), v = -Math.cos(h), hw = M.w / 2 - 15, k = Math.min(hw / Math.max(.001, Math.abs(u)), (v < 0 ? M.cy - M.y - 15 : M.y + M.h - M.cy - 15) / Math.max(.001, Math.abs(v))); g.drawImage(P2.spr('coN', 1, 30, 30, q => { q.beginPath(); q.arc(15, 15, 12, 0, TAU); q.fillStyle = '#0c0a1a'; q.fill(); P2.t(q, '北', 15, 16, 17, WH); }), M.cx + u * k - 15, M.cy + v * k - 15); }
  }
  /* 换歌时从左边滑进来，旁边几根小柱子一直跳 */
  function radio(g, D) {
    const s = (D.title || '') + '|' + (D.artist || ''); if (s !== song) { song = s; songAt = D.t; } if (!D.title) return; const k = Math.min(1, (D.t - songAt) / .55), x = 250 - 440 * Math.pow(1 - k, 3);
    g.drawImage(P2.spr('coR', s, 400, 66, q => { q.fillStyle = P2.lg(q, 0, 0, 380, 0, ['rgba(12,10,26,.72)', 'rgba(12,10,26,.5)', 'rgba(12,10,26,0)']); q.fillRect(0, 0, 380, 62); q.fillStyle = PK; q.fillRect(0, 0, 5, 62); P2.t(q, cut(D.title, 26), 54, 22, 25, WH, L({a: 'l', max: 326})); P2.t(q, cut(D.artist, 26), 54, 47, 18, '#ffb4dc', {a: 'l', max: 320}); }), x, 176);
    g.fillStyle = PK; for (let i = 0; i < 4; i++) { const h = 8 + 26 * Math.abs(Math.sin(D.t * (3.1 + i * .7) + i * 1.9)); g.fillRect(x + 15 + i * 8, 222 - h, 5, h); }
  }
})();
