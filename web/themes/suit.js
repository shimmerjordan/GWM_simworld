/* 机甲舱：坐在大机器人的驾驶舱里往外看。四周是一块块拼起来的全景屏，屏里是傍晚架在半空的路，下面是亮着灯的街，两边的楼照真的车速往后退；
   雷达看见的车被一个个框住，写着多远。给油，推进器把舱里照亮；有提醒，屏缝变红，警报灯跟着闪 */
'use strict';
(function () {
  const MT = '#dcfff4', M2 = 'rgba(196,255,236,.78)', M3 = 'rgba(196,255,236,.30)', AM = '#ffb640', RD = '#ff4a3a', BL = '#74d2ff', K = 'rgba(3,9,16,.86)', H = {f: F.hex}, T = {line: [K, 4]}, L = o => Object.assign({}, T, o), N = o => Object.assign({}, H, T, o);
  const V = {f: 912, h: 6, x: 960, y: 290}, cam = {x: 960, y: 290, c: 1, s: 0, b: 0}; let ghost = 0;
  /* 路面上一点（右边几米，前面几米，离地几米）在屏上哪里：和着色器、楼房用同一个镜头 */
  const at = (x, z, up) => { const a = (x + cam.b * z * z) * V.f / z, b = (V.h - (up || 0)) * V.f / z; return [cam.x + cam.c * a - cam.s * b, cam.y + cam.s * a + cam.c * b]; };
  /* 全景屏的接缝：竖的在 195、640、1280、1725，横的两条是弧线，画在 cabin.webp 里。中间那块正好是地图窗。这里算的只给报警发红和开机逐块点亮用 */
  const ARCH = 'float u=(s.x-960.)/880.,k=sqrt(1.+u*u),ya=290.-160.*k,yb=290.+280.*k;', PANE = ARCH + 'float id=step(195.,s.x)+step(640.,s.x)+step(1280.,s.x)+step(1725.,s.x)+5.*(step(ya,s.y)+step(yb,s.y));', SEAM = ARCH + 'float sd=min(min(min(abs(s.x-195.),abs(s.x-640.)),min(abs(s.x-1280.),abs(s.x-1725.))),min(abs(s.y-ya),abs(s.y-yb)));';
  const arch = (x, k) => 290 + k * Math.sqrt(1 + Math.pow((x - 960) / 880, 2)), pane = (g, a, b, d) => { g.beginPath(); for (let i = 0; i < 18; i++) { const j = i < 9 ? i : 17 - i, x = a + (b - a) * j / 8; g[i ? 'lineTo' : 'moveTo'](x, i < 9 ? arch(x, -160) + d : arch(x, 280) - d); } g.closePath(); };
  /* 雾色：正前方太阳落下去的地方暖，往两边发紫 */
  const MIST = 'mix(vec3(.34,.30,.47),vec3(1.,.67,.48),1./(1.+(p.x-.610)*(p.x-.610)*34.))';
  Theme('suit', {
    name: '机甲舱', tip: '全景驾驶舱，锁定前车', color: '#7fe8d0', window: {x: 640, y: 130, w: 640, h: 440},
    wall: {
      pic: 'wall.webp', far: 'sky.webp', top: 'cabin.webp', map: 'light.webp', tile: 'streets.webp', own: true, over: 0, yaw: 0, tip: 0, lean: 0, push: 0, bad: 0,
      set(D, t, dt) {
        const n = (a, b, s) => b + (a - b) * Math.exp(-dt / s), lim = (v, a) => Math.max(-a, Math.min(a, v)), m = this.move, go = Math.min(1, D.real / 60), st = lim(D.steerF / 130, 1) * (D.real > 1 ? 1 : .2);
        this.yaw = n(this.yaw, st, .8); this.tip = n(this.tip, lim(-D.hill.p * 6, 34), .7); this.lean = n(this.lean, lim(-D.hill.r * 1.3 - st * 3.2, 7) * RAD, .7); this.push = n(this.push, D.pw.on ? Math.max(0, D.pw.k) : 0, .2); this.bad = D.warn.length ? .5 + .5 * Math.sin(t * 5) : 0;
        const x = -this.yaw * 130, y = this.tip + go * 1.6 * Math.sin(t * 7.3); m.x = cam.x = V.x + x; m.y = cam.y = V.y + y; m.roll = this.lean; cam.c = Math.cos(this.lean); cam.s = Math.sin(this.lean); m.bend = cam.b = D.lane.curve; return [x, D.lane.curve, this.lean, y, this.bad, this.push, cam.c, cam.s];
      },
      fx: `float ln(float x,float a,float w,float e){return smoothstep(w+e,w,abs(x-a))*min(1.,w*2.4/e+.10);}
vec3 lit(vec3 c,vec3 a){return 1.-(1.-c)*(1.-min(a,vec3(.98)));}
vec3 fx(vec2 p){vec4 h=texture2D(uTop,p);vec3 g=texture2D(uMap,p).rgb,t=h.rgb,c=vec3(0.);vec2 s=p*vec2(1920.,720.),o=s-vec2(960.+uC.x,290.+uC.w);o=vec2(uE.z*o.x+uE.w*o.y,uE.z*o.y-uE.w*o.x);
if(h.a<.99){float d=o.y,z=5472./max(d,.7),Z=z*12.667;vec3 mi=${MIST};vec2 q=vec2(.4577+(o.x-212.)/2050.,1.+d/302.),gx=vec2(o.x*Z/912.-uC.y*Z*Z,Z+uRun);vec3 st=texture2D(uGlow,vec2(gx.x,-gx.y)/256.).rgb;
if(d<0.){q.x+=.0016*sin(uT*.07+q.y*6.);c=texture2D(uPic,vec2(1.-abs(1.-abs(q.x)),max(.004,abs(q.y)))).rgb*1.08;c=mix(c,mi,.55*exp(d/26.));
float e=abs(o.x-212.);c+=vec3(1.,.86,.74)*(exp(-e*.9)*.30+exp(-e*.13)*.10)+vec3(.70,.95,1.)*exp(-e*.55)*(smoothstep(.955,1.,fract(d*.0085+uT*.10))+smoothstep(.97,1.,fract(-d*.0062+uT*.07)))*1.3;}
else{float x=o.x*z/912.-uC.y*z*z;if(abs(x)>10.4){float n=n2(vec2(gx.x*.011+uT*.03,gx.y*.006));c=st*st*.55+st*.62;c=mix(c,mi*vec3(.86,.90,1.),(1.-exp(-Z/760.))*.94);c=mix(c,mi*.92+.05,smoothstep(.50,.95,n)*.55);}
else{float v=z+uRun,e=z/912.*1.5,gz=exp(-z/70.),r=n2(vec2(x*2.6,v*.55)),w=n2(vec2(x*.35,v*.05));
vec3 m=texture2D(uPic,vec2(1.-abs(1.-abs(q.x+(r-.5)*.012)),clamp(1.-d/(330.+260.*r),.02,.99))).rgb;c=vec3(.040,.048,.074)*(.62+.76*r)+m*(.10+.42*exp(-d/90.)+.30*smoothstep(.52,.80,w));
float k2=fract(v/12.),da=smoothstep(.02,.07,k2)*smoothstep(.52,.46,k2),l=(ln(x,1.8,.07,e)+ln(x,-1.8,.07,e)+ln(x,5.4,.07,e)+ln(x,-5.4,.07,e))*da+ln(x,8.9,.09,e)+ln(x,-8.9,.09,e);
c=mix(c,vec3(.80,1.,.94),min(l,1.)*.72);c*=1.-.40*ln(k2,.5,.004,e*.35)*gz;
vec2 b=vec2(abs(abs(x)-3.6)-1.8,(k2-.75)*12.);c+=vec3(.35,1.,.86)*exp(-dot(b,b)*5.)*(.35+.65*gz);c+=vec3(.30,.95,.80)*.30*exp(-pow((abs(x)-9.3)*1.1,2.))*gz;
c+=vec3(.85,.95,1.)*uB.z*exp(-x*x*.05)*exp(-abs(z-24.)/18.)*.22;c+=vec3(1.,.52,.08)*(uB.x*exp(-pow((x+4.4)*.42,2.))+uB.y*exp(-pow((x-4.4)*.42,2.)))*exp(-abs(z-16.)/11.)*.75;}c=mix(c,mi*.95,exp(-d/13.)*.80);}
float sp=max(0.,uE.y-.12)*.62+max(0.,uA.x-.75)*.5;if(sp+uA.z*uA.x>.01){float R=length(o),a=atan(o.y,o.x);c+=vec3(.62,.86,1.)*smoothstep(.60,1.,n2(vec2(a*17.,R*.0045-uT*7.)))*smoothstep(260.,1000.,R)*sp;if(uA.z*uA.x>.01){float f=fog(vec2(a*5.,R*.006+uT*3.4));c=mix(c,vec3(.86,.93,1.),f*f*uA.z*min(1.,uA.x*6.)*smoothstep(230.,620.,R)*smoothstep(-60.,180.,d)*1.1);}}
if(uIn<1.){${PANE}float on=smoothstep(.0,.12,uIn*1.35-.075*mod(id*7.,15.)-.05);c=mix(vec3(.05,.12,.12)*(.5+h1(floor(s*.5)+floor(uT*30.)))+vec3(.2,.6,.5)*smoothstep(3.,0.,abs(fract(uT*1.3+id*.37)*720.-s.y))*.6,c,on);}
}
t=lit(t,h.a*g.r*vec3(.48,1.06,.92)*(.90+.10*sin(uT*2.1)));t=lit(t,h.a*g.g*uE.x*vec3(1.5,.22,.14));t=lit(t,h.a*g.b*(uE.y*.95+uA.z*.25)*vec3(.80,.98,1.3));
float sc=smoothstep(.86,.97,g.r)*step(605.,s.y)*step(200.,abs(s.x-960.)-150.);t=mix(t,vec3(.03,.13,.12)+vec3(.45,1.,.86)*step(.42,fract(s.y*.10+floor(uT*3.)*.31))*step(h1(floor(vec2(s.x*.05,s.y*.10+floor(uT*3.)*.31))),.6)*.8,sc);
c=c*(1.-h.a)+t;if(uE.x>.01){${SEAM}c+=vec3(1.,.09,.05)*uE.x*(smoothstep(34.,0.,sd)*.50+smoothstep(5.,2.,sd)*.6)*smoothstep(1.,.84,h.a);}return c;}`,
      move: {
        src: 'city.webp', f: V.f, h: V.h, x: V.x, y: V.y, far: 1300, near: 4, thick: 520, haze: .92, mist: 'mi',
        tint: 'vec3 mi=' + MIST + ';highp vec2 s=p*vec2(1920.,720.),o=s-vec2(960.+uC.x,290.+uC.w);if(vT.x<.75){highp float y=uE.z*o.y-uE.w*o.x,x=(uE.z*o.x+uE.w*o.y)*6.-uC.y*29942784./max(y,.7);c*=1.-step(abs(x),10.3*y);c.rgb*=vec3(.88,.97,1.14)*(.80+.42*c.g);c.rgb=mix(c.rgb,mi*c.a*.72,clamp((s.y-310.)*.0028,0.,.62));}c.rgb*=vT.w;if(uE.x>.01){' + SEAM + 'c.rgb+=vec3(1.,.09,.05)*uE.x*smoothstep(26.,0.,sd)*.45*c.a;}if(uIn<1.){' + PANE + 'c*=smoothstep(.0,.12,uIn*1.35-.075*mod(id*7.,15.)-.05);}', rows: []
      }
    },
    key: D => P2.key(D) + '|' + D.pw.id + '|' + D.title + '|' + D.nav.cur + '|' + JSON.stringify(D.doors) + '|' + (D.warn.length ? Math.floor(D.t * 1.6) % 2 : 0) + '|' + (D.nav.on ? Math.floor(D.t / 6) % 2 : 0),
    /* 左右两块屏压暗一点，字才看得清；往下淡掉，不盖住操纵杆 */
    base(g, D, S) {
      for (const q of [[199, 636], [1721, 1284]]) { const c = P2.spr('suB' + q[0], 1, 460, 620, c => { c.translate(-Math.min(q[0], q[1]) + 4, 0); pane(c, q[0], q[1], 4); c.fillStyle = P2.lg(c, q[0], 0, q[1], 0, ['rgba(3,8,20,.62)', [.7, 'rgba(3,8,20,.60)'], 'rgba(3,8,20,.46)']); c.fill(); pane(c, q[0] + (q[1] > q[0] ? 9 : -9), q[1] + (q[1] > q[0] ? -9 : 9), 13); c.strokeStyle = 'rgba(196,255,236,.26)'; c.lineWidth = 1.5; c.stroke(); c.globalCompositeOperation = 'destination-in'; c.fillStyle = P2.lg(c, 0, 0, 0, 620, ['#000', [.75, '#000'], [.84, 'rgba(0,0,0,0)'], 'rgba(0,0,0,0)']); c.fillRect(0, 0, 2000, 620); }); g.drawImage(c, Math.min(q[0], q[1]) - 4, 0); }
      g.fillStyle = M3; g.fillRect(402, 238, 202, 1.5); g.fillRect(1304, 238, 280, 1.5);
    },
    slow(g, D, S) {
      const n = S.nav(), m = S.mapped, w = D.warn, e = D.soc, f = D.fuel, low = v => v != null && v <= 10, on = w.length && Math.floor(D.t * 1.6) % 2;
      /* 左屏：里程、自己的车、挡位灯 */
      P2.t(g, '总里程', 402, 188, 18, M2, L({a: 'l'})); P2.t(g, P2.n(D.odo) + ' km', 604, 188, 23, MT, N({a: 'r', max: 134})); P2.t(g, '本次', 402, 218, 18, M2, L({a: 'l'})); P2.t(g, P2.n(D.trip, 1) + ' km', 604, 218, 23, MT, N({a: 'r', max: 134}));
      P2.t(g, D.acc.on ? '巡航 ' + P2.n(D.acc.set) : '车速', 402, 257, 18, D.acc.on ? BL : M2, L({a: 'l'})); P2.t(g, 'km/h', 604, 257, 19, M2, N({a: 'r'})); suv(g, 286, 352, D);
      ['P', 'R', 'N', 'D', 'M'].forEach((q, i) => { const x = 402 + i * 41, h = q === D.gear, c = q === 'R' ? RD : AM; P2.poly(g, [[x + 5, 416], [x + 38, 416], [x + 33, 454], [x, 454]]); g.fillStyle = h ? c : 'rgba(6,20,26,.62)'; g.fill(); g.strokeStyle = h ? c : M3; g.lineWidth = 1.4; g.stroke(); P2.t(g, q + (h && D.gearN ? D.gearN : ''), x + 19, 436, 26, h ? '#1c1000' : M2, H); });
      /* 右屏：钟、电和油两排弹夹、模式 */
      const cw = P2.t(g, D.clock, 1304, 204, 46, MT, N({a: 'l'})); P2.t(g, D.air, 1304 + cw + 18, 208, 24, M2, N({a: 'l', max: 110}));
      [['电', e, D.ev, '#7dffb8', 420], ['油', f, D.dte, '#ffc65c', 452]].forEach(q => { const b = low(q[1]) ? RD : q[3]; P2.t(g, q[0], 1304, q[4], 21, b, L({a: 'l'})); P2.bar(g, 1332, q[4] - 9, 106, 17, (q[1] || 0) / 100, b, 'rgba(196,255,236,.16)', {segs: 14, gap: 2.4, skew: 5}); P2.t(g, P2.n(q[1]) + '%', 1502, q[4], 22, low(q[1]) ? RD : MT, N({a: 'r', max: 56})); P2.t(g, P2.n(q[2]) + ' km', 1584, q[4], 20, M2, N({a: 'r', max: 78})); });
      [['模式', D.mode], ['驱动', D.four], ['动力', D.hyb]].forEach((q, i) => { const y = 350 + i * 36; g.fillStyle = 'rgba(6,20,26,.55)'; g.fillRect(1598, y - 15, 112, 30); g.fillStyle = q[1] ? BL : M3; g.fillRect(1598, y - 15, 3, 30); P2.t(g, q[0], 1607, y, 17, M2, {a: 'l'}); P2.t(g, q[1] || '--', 1705, y, 20, MT, N({a: 'r', max: 58, line: null})); });
      /* 仪表罩上的横屏：先提醒，再怎么走 */
      const Y = 617, box = c => { g.fillStyle = c; g.fillRect(699, 598, 522, 38); }; if (w.length && m) { box(on ? RD : 'rgba(255,74,58,.28)'); P2.icon(g, 'warn', 724, Y, 28, on ? '#fff' : RD); P2.t(g, w.slice(0, 3).join('  '), 966, Y, 26, '#fff', {max: 450}); }
      else if (n) { P2.arrow(g, n.icon, 724, Y, 36, AM); const x = 752 + P2.t(g, n.icon === 'rear' ? n.dist.toFixed(1) + ' m' : P2.dist(n.dist), 752, Y, 31, AM, Object.assign({a: 'l', max: 130}, H)) + 14; P2.t(g, n.road, x, Y, 25, MT, {a: 'l', max: 1060 - x}); if (n.icon !== 'rear') { const alt = D.title && Math.floor(D.t / 6) % 2; P2.t(g, alt ? D.title : D.nav.left != null ? '剩余 ' + P2.dist(D.nav.left) : D.nav.cur, 1212, Y, 20, M2, {a: 'r', max: 136}); } }
      else { P2.t(g, '总续航 ' + P2.n(D.range) + ' km', 712, Y, 26, MT, {a: 'l', max: 250}); if (D.title) { P2.icon(g, 'note', 1000, Y, 22, M2); P2.t(g, D.title, 1212, Y, 21, M2, {a: 'r', max: 190}); } }
      if (m) return;
      /* 提醒：中间一块红牌 */
      w.slice(0, 3).forEach((q, i) => { const y = 214 + i * 44; P2.poly(g, [[838, y - 19], [1094, y - 19], [1082, y + 19], [826, y + 19]]); g.fillStyle = on ? 'rgba(255,52,38,.92)' : 'rgba(120,16,12,.88)'; g.fill(); g.strokeStyle = '#ff8a7c'; g.lineWidth = 1.6; g.stroke(); P2.icon(g, 'warn', 854, y, 26, '#fff'); P2.t(g, q, 972, y + 1, 26, '#fff', {max: 200}); });
    },
    fast(g, D, S) {
      if (!S.mapped) { ladder(g, D); aim(g, D); }
      P2.big(g, 'suS', D.kmh, 504, 334, 126, D.over ? RD : MT, N({max: 212, line: [K, 8]}));
      /* 推力：往右推，往左收；一下子松开，后面拖一条残影 */
      const p = D.pw, k = S.sweep > 0 ? S.sweep : p.on ? p.k : 0, X = 1304, W = 280, z = X + W * .3, x = v => z + (v < 0 ? v * W * .3 : v * W * .7); ghost = Math.abs(k) >= Math.abs(ghost) && k * ghost >= 0 ? k : ghost + (k - ghost) * Math.min(1, D.dt / .55);
      P2.big(g, 'suW', p.text, 1494, 300, 68, k < -.02 ? BL : MT, N({max: 170, line: [K, 6]})); g.fillStyle = 'rgba(4,14,20,.66)'; g.fillRect(X, 350, W, 26); const bar = (a, b, c) => { g.fillStyle = c; g.fillRect(Math.min(a, b), 353, Math.abs(b - a), 20); }; bar(z, x(ghost), k < 0 || ghost < 0 ? 'rgba(116,210,255,.26)' : 'rgba(255,182,64,.26)'); for (let i = 1; i < 4; i++) { const q = x(ghost + (k - ghost) * i / 4); g.fillStyle = 'rgba(255,240,214,' + .16 * i + ')'; g.fillRect(q - 1.5, 353, 3, 20); }
      bar(z, x(k), k < 0 ? BL : k > .8 ? RD : AM); g.fillStyle = '#fff'; g.fillRect(x(k) - 2, 348, 4, 30); g.fillStyle = 'rgba(3,9,16,.8)'; for (let i = 1; i < 20; i++) g.fillRect(X + W * i / 20 - 1, 353, 2, 20); g.fillStyle = M2; g.fillRect(z - 1, 346, 2, 34);
      P2.big(g, 'suU', p.name, 1350, 284, 19, M2, L({max: 100})); P2.big(g, 'suV', p.u, 1350, 312, 24, M2, N({max: 100}));
      if (S.boot < 1) { g.fillStyle = '#04100f'; g.fillRect(699, 598, 522, 38); g.fillStyle = 'rgba(125,255,216,.34)'; g.fillRect(699, 598, 522 * S.boot, 38); P2.t(g, '自检 ' + Math.round(S.boot * 100) + '%', 960, 617, 25, MT); }
    }
  });
  /* 图里每样东西的位置。楼从七十米下面立上来，矮的只露个楼顶；被桥面挡住的那截在 tint 里去掉 */
  const tw = (i, m, h, len) => ({u: i * 384, v: 0, w: 384, h, m, y: -70, len, deep: 34, dark: .6, lit: 1, end: [i * 384, 0, 384, h], top: [(i + (m % 3)) % 4 * 256, 768, 256, 256]}), lampp = {u: 1544, v: 0, w: 112, h: 432, m: 8.4, flip: 2}, gl = (i, y, m) => ({u: 1664 + i * 128, v: 0, w: 128, h: 128, m, y, add: 1}), rail = {u: 1536, v: 448, w: 512, h: 64, m: 1.25, len: 15.04, deep: .02, dark: 1, end: [1536, 448, 4, 64]}, ship = i => ({u: 1536, v: 784 + i * 112, w: 256, h: 104, m: 7 + i * 3, y: 30, flip: 1});
  const two = o => [Object.assign({side: 1}, o), Object.assign({side: -1}, o)];
  THEMES.suit.wall.move.rows = [].concat(two({x: 270, wide: 170, gap: 128, jit: .5, vary: .5, back: 60, list: [tw(1, 150, 768, 60), tw(0, 128, 768, 60), tw(3, 180, 768, 54)]}), two({x: 122, wide: 70, gap: 92, jit: .4, vary: .5, dense: .8, back: 60, list: [tw(2, 92, 640, 46), tw(1, 84, 560, 44), tw(0, 104, 700, 44)]}),
    two({x: 58, wide: 26, gap: 82, jit: .35, vary: .42, dense: .74, back: 60, list: [tw(0, 56, 420, 40), tw(3, 66, 480, 42), tw(2, 50, 380, 46)]}), [{side: 1, x: 24, wide: 150, gap: 330, jit: .9, high: 46, drift: 26, far: 900, list: [ship(0), ship(1)]}, {side: -1, x: 24, wide: 150, gap: 370, jit: .9, high: 46, drift: -34, far: 900, list: [ship(1), ship(0)]}],
    two({x: 27, wide: 8, gap: 122, jit: .4, vary: .07, dense: .66, back: 60, list: [tw(3, 63, 480, 44), tw(1, 64, 480, 40), tw(0, 65, 480, 46), tw(2, 62, 480, 42)]}), two({x: 9.6, gap: 15, far: 330, back: 30, list: [rail]}), [{side: 1, x: 0, gap: 310, far: 700, list: [{u: 1536, v: 520, w: 512, h: 256, m: 10.6, lit: 1.6}]}], two({x: 10.3, gap: 45, far: 420, list: [lampp]}), two({x: 9.0, gap: 45, far: 420, a: .75, list: [gl(0, 6.5, 3.4)]}));

  /* 俯仰梯：中间一把细尺，跟着真的坡度和侧倾动；上面一条是朝哪边开 */
  function ladder(g, D) {
    if (D.heading != null) { g.drawImage(P2.spr('suH', 1, 380, 52, c => { P2.poly(c, [[14, 2], [366, 2], [350, 50], [30, 50]]); c.fillStyle = 'rgba(3,8,20,.62)'; c.fill(); c.strokeStyle = M3; c.lineWidth = 1.5; c.stroke(); }), 770, 138); P2.compass(g, D, 960, 163, 300, MT, AM, N({size: 20, line: null})); } if (D.warn.length) return;
    const ln = f => { for (const q of [[K, 4.5], ['rgba(220,255,244,.80)', 1.8]]) { g.strokeStyle = q[0]; g.lineWidth = q[1]; g.beginPath(); f(); g.stroke(); } };
    g.save(); g.translate(960, 290); ln(() => { g.moveTo(-14, 0); g.lineTo(-5, 0); g.moveTo(5, 0); g.lineTo(14, 0); g.moveTo(0, -14); g.lineTo(0, -5); g.moveTo(0, 5); g.lineTo(0, 14); });
    if (D.tilt) { g.rotate(-D.rollF * RAD); const y0 = D.pitchF * 9; ln(() => { for (let a = -10; a <= 10; a += 10) { const y = y0 - a * 9, w = a ? 34 : 74; if (y < -110 || y > 130) continue; for (const s of [-1, 1]) { g.moveTo(s * 92, y + (a > 0 ? 7 : a < 0 ? -7 : 0)); g.lineTo(s * 92, y); g.lineTo(s * (92 + w), y); } } }); P2.big(g, 'suP', (D.pitch > 0 ? '+' : '') + Math.round(D.pitchF || 0) + '°', 196, y0, 21, MT, N({max: 60})); }
    g.restore();
  }
  /* 框住雷达看见的车：前面那辆用黄框，太近变红。座舱在车头后面高处，所以往前挪七米；贴得很近的也留半个身子在仪表罩上面 */
  function aim(g, D) {
    const l = D.cars.slice().sort((a, b) => b.z - a.z); g.save(); g.beginPath(); g.rect(0, 112, 1920, 445); g.clip(); l.forEach((q, i) => {
      if (q.z < 2) return; const tr = q.kind === 1, z = Math.max(18, q.z + 7), w = tr ? 2.6 : 1.95, h = tr ? 3.3 : 1.5, a = at(q.x, z), k = V.f / z, x = a[0], y = a[1]; if (x < 210 || x > 1710) return; g.globalAlpha = q.a; g.drawImage(P2.spr(tr ? 'suT' : 'suC', 1, tr ? 208 : 234, tr ? 264 : 180, c => back(c, tr)), x - w * k / 2, y - h * k, w * k, h * k);
      const c = q.front ? q.z < 12 ? RD : AM : MT, hw = Math.max(24, w * k * .62) * (1.9 - .9 * q.a), hh = Math.max(20, h * k * .62) * (1.9 - .9 * q.a), cy = y - h * k / 2, b = Math.min(18, hw * .5), t = q.front ? 3 : 1.7; for (const pass of [0, 1]) { g.strokeStyle = pass ? c : K; g.lineWidth = pass ? t : t + 3; g.beginPath(); for (const sx of [-1, 1]) for (const sy of [-1, 1]) { g.moveTo(x + sx * hw, cy + sy * (hh - b)); g.lineTo(x + sx * hw, cy + sy * hh); g.lineTo(x + sx * (hw - b), cy + sy * hh); } if (q.front) { const r = hw + 13 + 3 * Math.sin(D.t * 5); g.moveTo(x - r, cy - 7); g.lineTo(x - r + 8, cy); g.lineTo(x - r, cy + 7); g.moveTo(x + r, cy - 7); g.lineTo(x + r - 8, cy); g.lineTo(x + r, cy + 7); } g.stroke(); }
      P2.big(g, 'suL' + i, Math.round(q.z) + ' m', x, cy - hh - (q.front ? 17 : 14), q.front ? 27 : 20, c, N({max: 90})); g.globalAlpha = 1;
    }); g.restore();
  }
  /* 前车的背影：屏里补画出来的，暗身子、亮边、红尾灯 */
  function back(c, tr) {
    const m = 'rgba(190,240,240,.9)', w = c.canvas.width, h = c.canvas.height; c.lineJoin = 'round'; c.fillStyle = 'rgba(0,0,0,.55)'; c.beginPath(); c.ellipse(w / 2, h - 7, w * .48, 7, 0, 0, TAU); c.fill();
    if (tr) { P2.rr(c, 10, 8, w - 20, h - 62, 7); c.fillStyle = P2.lg(c, 0, 0, 0, h, ['#4a5568', '#232a38']); c.fill(); c.strokeStyle = m; c.lineWidth = 4; c.stroke(); c.strokeStyle = 'rgba(190,240,240,.35)'; c.lineWidth = 3; c.beginPath(); c.moveTo(w / 2, 10); c.lineTo(w / 2, h - 56); c.stroke(); c.fillStyle = '#12161f'; c.fillRect(18, h - 54, w - 36, 20); [24, w - 54].forEach(x => { P2.rr(c, x, h - 40, 30, 36, 6); c.fillStyle = '#0a0d13'; c.fill(); }); }
    else { P2.poly(c, [[52, 14], [182, 14], [206, 70], [222, 84], [222, 146], [12, 146], [12, 84], [28, 70]]); c.fillStyle = P2.lg(c, 0, 10, 0, 150, ['#556178', '#2b3345', '#1b202c']); c.fill(); c.strokeStyle = m; c.lineWidth = 4; c.stroke(); P2.poly(c, [[62, 24], [172, 24], [190, 66], [44, 66]]); c.fillStyle = '#0d1420'; c.fill(); P2.rr(c, 86, 104, 62, 20, 3); c.fillStyle = '#8ea2b0'; c.fill(); [20, 176].forEach(x => { P2.rr(c, x, 140, 38, 34, 6); c.fillStyle = '#0a0d13'; c.fill(); }); }
    c.shadowColor = '#ff3020'; c.shadowBlur = 14; c.fillStyle = '#ff5a48'; const y = tr ? h - 52 : 84, q = tr ? 22 : 46; c.fillRect(tr ? 20 : 18, y, q, tr ? 14 : 13); c.fillRect(w - (tr ? 20 : 18) - q, y, q, tr ? 14 : 13); c.shadowBlur = 0;
  }
  /* 自己这辆车，从上往下看：胎压、开着的门、三把锁 */
  function suv(g, x, y, D) {
    const o = D.doors, off = D.lockF || D.lockR || D.four === '4L'; g.save(); g.translate(x, y); g.lineJoin = 'round'; D.tyre.forEach((q, i) => { const s = i % 2 ? 1 : -1, v = i < 2 ? -42 : 42; P2.rr(g, s * 33 - 5, v - 13, 10, 26, 3); g.fillStyle = q.bad ? RD : M2; g.fill(); P2.t(g, q.p == null ? '--' : q.p.toFixed(1), s * 45, v, 23, q.bad ? RD : MT, N({a: s > 0 ? 'l' : 'r'})); });
    P2.poly(g, [[-22, -78], [22, -78], [29, -68], [31, -30], [31, 58], [27, 72], [-27, 72], [-31, 58], [-31, -30], [-29, -68]]); g.fillStyle = 'rgba(10,30,36,.80)'; g.fill(); g.strokeStyle = M2; g.lineWidth = 2; g.stroke(); g.strokeStyle = M3; g.lineWidth = 1.5; g.beginPath(); g.moveTo(-16, -72); g.lineTo(-14, -40); g.moveTo(16, -72); g.lineTo(14, -40); g.moveTo(-23, -14); g.lineTo(-23, 50); g.moveTo(23, -14); g.lineTo(23, 50); g.stroke(); P2.poly(g, [[-25, -38], [25, -38], [21, -18], [-21, -18]]); g.fillStyle = 'rgba(125,255,216,.26)'; g.fill(); P2.poly(g, [[-21, 54], [21, 54], [24, 64], [-24, 64]]); g.fill();
    P2.rr(g, -15, 73, 30, 11, 4); g.fillStyle = o.tail ? RD : 'rgba(125,255,216,.30)'; g.fill(); if (o.hood) { P2.poly(g, [[-21, -76], [21, -76], [25, -42], [-25, -42]]); g.fillStyle = 'rgba(255,74,58,.75)'; g.fill(); } if (o.tail) { P2.poly(g, [[-26, 70], [26, 70], [30, 92], [-30, 92]]); g.strokeStyle = RD; g.lineWidth = 3; g.stroke(); }
    [['doorFL', -1, -16], ['doorFR', 1, -16], ['doorRL', -1, 18], ['doorRR', 1, 18]].forEach(q => { if (!o[q[0]]) return; g.strokeStyle = RD; g.lineWidth = 5; g.lineCap = 'round'; g.beginPath(); g.moveTo(q[1] * 31, q[2]); g.lineTo(q[1] * 54, q[2] + 20); g.stroke(); });
    if (off || D.off) [[-42, D.lockF], [8, D.lockC], [42, D.lockR]].forEach(q => { g.beginPath(); g.arc(0, q[0], 7, 0, TAU); g.fillStyle = q[1] ? AM : 'rgba(3,9,16,.8)'; g.fill(); g.strokeStyle = q[1] ? AM : M2; g.lineWidth = 1.8; g.stroke(); }); g.restore();
  }
})();
