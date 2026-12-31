/* 数据客户端：把车上来的原始数值变成每一帧要画的样子。
   车机里由 Bridge.pull 取，电脑仿真器里由 /live 推过来，没有连上时可以用内置的演示。 */
'use strict';
const Live = (function () {
  /* 实车的值和演示的值分开放，来回切换不会串 */
  const real = {}, fake = {}; let raw = real, linked = 0; const me = {seq: 0, get raw() { return raw; }, link: 0, mode: '', rate: 0};
  /* 这些值断流后多久作废（毫秒）。没列出来的，只要日志还在走就一直有效 */
  const AGE = {rpm: 2000, pedal: 2000, throttle: 2000, torque: 2000, speed: 2000, w0: 2000, w1: 2000, w2: 2000, w3: 2000, shown: 2000, power: 2500, output: 2500, accel: 1500, tgt: 700, lane: 700, turn: 2500, pitch: 1500, roll: 1500, heading: 8000, altitude: 15000, sats: 15000, navIcon: 150000, navDist: 150000, navRoad: 150000, navCur: 150000,
    navLeft: 150000, navTime: 150000, limit: 150000, camDist: 150000, navNext: 150000, navAll: 150000, navExit: 150000, navRound: 150000, navLamps: 150000, cam: 150000, sapa: 150000, lanes: 150000, tmc: 150000, section: 20000, light: 620000, lights: 620000, fuelNow: 8000, title: 1e9, artist: 1e9, mPlay: 1e9, mPos: 1e9, mDur: 1e9, mPic: 1e9, lyrics: 1e9, lyric: 1e9, gear: 4000};
  /* 停车断电后还能照着上次的数显示，画淡一点 */
  const KEEP = {fuel: 1, soc: 1, odo: 1, ev: 1, dte: 1, range: 1, kwh: 1, trip: 1, tripKm: 1, tripMin: 1, tripFuel: 1, tripV: 1, tp0: 1, tp1: 1, tp2: 1, tp3: 1, tt0: 1, tt1: 1, tt2: 1, tt3: 1};
  let off = 0, cnt = 0, cntAt = 0;
  const clock = () => performance.now() + off;
  me.now = clock;
  me.apply = function (m) {
    if (!m) return;
    if (m.run && m.run !== me.run) { for (const k in real) delete real[k]; me.run = m.run; off = 0; }
    /* 时钟差取最小的一次，避免偶尔的延迟把数据算旧 */
    const o = m.now - performance.now(); off = off && Math.abs(o - off) < 400 ? Math.max(off - .02, Math.min(o, off + 5)) : o;
    me.seq = m.seq; if (m.link != null) { linked = m.link; if (!me.demoOn) me.link = linked; } if (m.clear) for (const k in real) delete real[k];
    for (const k in m.v) { real[k] = m.v[k]; cnt++; }
    if (m.set) { me.set = m.set; const s = m.set.demo || ''; if (s ? !me.demoOn || s !== me.scene : me.demoOn) me.demo(!!s, s); }
    const t = performance.now(); if (t - cntAt > 1000) { me.rate = cnt * 1000 / (t - cntAt); cnt = 0; cntAt = t; }
    for (const f of fans.slice()) try { f(m); } catch (e) { fans.splice(fans.indexOf(f), 1); }
  };
  /* 同一页里嵌着的预览跟着外面这份数据走，不另开一条连接 */
  const fans = [];
  me.join = f => { if (me.run) f(Object.assign({run: me.run, now: clock(), seq: me.seq, link: linked, clear: true, v: Object.assign({}, real)}, me.set ? {set: me.set} : null)); fans.push(f); };
  me.leave = f => { const i = fans.indexOf(f); if (i >= 0) fans.splice(i, 1); };
  /* 连接方式 */
  me.connect = function (url) {
    let own = null; try { own = parent !== window && parent.liveData; } catch (e) { own = null; } if (own) { me.mode = own.mode; me.pull = () => {}; own.join(me.apply); addEventListener('pagehide', () => own.leave(me.apply)); return; }
    if (window.Bridge && Bridge.pull) { me.mode = 'car'; me.pull = () => { const s = Bridge.pull(me.seq); if (s) me.apply(JSON.parse(s)); }; return; }
    me.mode = 'web'; me.pull = () => {};
    /* 仿真页面里几块屏共用一条连接：浏览器对同一个地址最多开六条 */
    let up = null; try { up = parent !== window && (parent.Feed || parent.parent.Feed); } catch (e) { up = null; } if (up) { up.join(me.apply, location.pathname + location.search); return; }
    const go = () => { const e = new EventSource((url || '/live') + '?after=' + me.seq); e.onmessage = x => me.apply(JSON.parse(x.data)); e.onerror = () => { e.close(); setTimeout(go, 800); }; }; go();
  };
  me.has = k => !!raw[k];
  me.get = function (k) { const v = raw[k]; if (!v || !v[1]) return null; const age = clock() - v[1], a = AGE[k]; if (a ? age > a : v[2] !== 1 && clock() - me.link > 6000) return null; return v[0]; };
  me.old = function (k) { const v = me.get(k); if (v != null) return v; const r = raw[k]; return KEEP[k] && r ? r[0] : null; };

  /* ---------------------------------------------------------------- 每一帧的状态 */
  const D = me.D = {t: 0, dt: 0, spd: null, spdF: 0, real: 0, pwr: null, pwrF: 0, pw: {on: false, v: 0, p: 0, k: 0}, gear: null, gearN: 0, run: 0, bend: 0, steerF: 0, doors: {doorFL: 0, doorFR: 0, doorRL: 0, doorRR: 0, tail: 0, hood: 0}, open: {doorFL: 0, doorFR: 0, doorRL: 0, doorRR: 0, tail: 0, hood: 0},
    lamp: {drl: 0, low: 0, high: 0, turnL: 0, turnR: 0, tail: 0, brake: 0, back: 0}, tyre: [{}, {}, {}, {}], cars: [], lane: {l: 1, r: 1, curve: 0, w: 3.6}, nav: {}, acc: {}, pitchF: 0, rollF: 0, sway: {p: 0, r: 0}, hill: {p: 0, r: 0}, g: [0, 0], blink: 0, warn: [],
    music: {play: false, pos: null, dur: null, pic: null}, lyric: null, light: null, lights: null, fuelAvg: null, fuelNow: null, fuelIdle: false, speedAvg: null, tripFuel: null, tripV: null, wheel: [null, null, null, null], rpmEst: null, rpmReal: false, pedal: null, pedalF: 0, throttle: null, torque: null, steerHeat: false, acOn: false, acFan: null, acAuto: false, acComp: false, acRearOn: false, acRearFan: null, acKw: null, avmOn: false, avmView: null, evLamp: null};
  const MODES = {std: '标准', '4h': '标准四驱', eco: '经济', sport: '运动', snow: '雪地', mud: '泥地', sand: '沙地', all: '全地形', low: '4L 低速', rock: '岩石', tow: '拖挂'}, HYB = ['混动', '纯电', '智能'], FOUR = {2: '2H', 3: '4H', 4: '4L'};
  let last = 0, est = 0, acc = 0, estAt = 0, seenAt = 0, seenV = 0, hd = null, rpmF = 0, rpmValid = false;
  const near = (a, b, t, dt) => b + (a - b) * Math.exp(-dt / t);
  /* 动力表。output 是原厂动力表的指针，百分数，发动机和电机都算；power 是电池的千瓦；
     rpm 有车上来的真转速就用真的；没有才按 265/65 R18 轮胎和 9AT 齿比推算，主减速比 4.1 是按坦克 500 取的（熄火显 0，算不准时显 --）。
     主题只画一种表盘，刻度从 −60 到 150，这里把三种数都换到这把尺上：D.pw.v 是写出来的数，p 是指针位置，k 是满刻度的几成。 */
  const STEP = [-100, -30, 0, 10, 20, 40, 70, 100], RPM_STEP = [0, 1000, 2000, 3000, 4000, 6000];
  const RPM_RATIO = [0, 5.288, 3.243, 2.252, 1.636, 1.211, 1.000, 0.867, 0.717, 0.598], RPM_TIRE = 2.5186, RPM_FINAL = 4.1;
  const METER = {
    output: {u: '%', name: '动力输出', back: '回收', full: 150, marks: STEP.map(v => '' + Math.abs(v)), pos: v => { let i = 1; while (i < 7 && v > STEP[i]) i++; return 30 * (i - 3 + (v - STEP[i - 1]) / (STEP[i] - STEP[i - 1])); }},
    power: {u: 'kW', name: '电功率', back: '充电', full: 120, marks: ['60', '30', '0', '30', '60', '90', '120', '150'], pos: v => v},
    rpm: {u: 'rpm', name: '估算转速', back: '', full: 150, marks: ['', '', '0', '1k', '2k', '3k', '4k', '6k'], pos: v => { if (!(v > 0)) return 0; let i = 1; while (i < 5 && v > RPM_STEP[i]) i++; return 30 * (i - 1 + (v - RPM_STEP[i - 1]) / (RPM_STEP[i] - RPM_STEP[i - 1])); }}
  };
  let outF = 0, lack = 0, gearWas = 0, shift = 0, turning = false, turnT = 0; Object.assign(D.pw, METER.output, {id: 'output', text: '--'});
  function calcRpm(dt) {
    if (D.rpmReal !== (D.rpm != null)) rpmValid = false;
    D.rpmReal = D.rpm != null;
    if (D.rpmReal) { rpmF = rpmValid ? near(rpmF, D.rpm, .12, dt) : D.rpm; rpmValid = true; D.rpmEst = Math.round(D.rpm); return; }
    if (D.eng === 0) { rpmF = near(rpmF, 0, .14, dt); rpmValid = true; D.rpmEst = 0; return; }
    /* 液力变矩器没锁时算不准：一挡、起步、刚换挡的半秒、算出来不到 1100 转的，都不给数 */
    if (D.gearN !== gearWas) { gearWas = D.gearN; shift = .5; } else if (shift > 0) shift -= dt;
    if (D.eng === 2 && (D.gear === 'D' || D.gear === 'M') && D.gearN >= 2 && D.gearN <= 9 && D.four !== '4L' && shift <= 0) {
      const r = Math.min(6500, (D.real / 3.6) / RPM_TIRE * 60 * RPM_FINAL * RPM_RATIO[D.gearN]);
      if (r >= 1100) { rpmF = rpmValid && rpmF > 100 ? near(rpmF, r, .14, dt) : r; rpmValid = true; D.rpmEst = Math.round(rpmF); return; }
    }
    rpmValid = false; rpmF = near(rpmF, 0, .2, dt); D.rpmEst = null;
  }
  function meter(dt) {
    const M = D.pw, v = me.get('output'); outF = near(outF, v == null ? 0 : v, .12, dt);
    const want = me.meter || (me.set && me.set.meter) || 'auto';
    /* 充电时原厂指针无效，8 秒没有就先改显示电功率 */
    lack = v != null || D.pwr == null ? 0 : lack + dt;
    const electric = me.get('hyb') === 1 || (me.get('hyb') == null && D.evLamp === 1);
    /* 发动机转起来才换成转速表，停了等几秒再换回去，免得一启一停来回跳 */
    const spin = D.rpmReal && D.rpm > 300; turnT = spin === turning ? 0 : turnT + dt; if (turnT > (spin ? 1 : 5)) { turning = spin; turnT = 0; }
    const auto = electric && D.pwr != null ? 'power' : turning && D.rpmReal ? 'rpm' : v == null && D.pwr != null ? 'power' : 'output';
    const id = want === 'auto' ? auto : want === 'rpm' ? 'rpm' : (want === 'power' || lack > 8 ? 'power' : 'output');
    if (id !== M.id) Object.assign(M, METER[id], {id});
    if (id === 'rpm') {
      M.name = D.rpmReal ? '转速' : '估算转速';
      M.u = D.rpmReal ? 'rpm' : 'rpm';
      M.on = D.rpmEst != null; M.v = M.on ? rpmF : 0; M.p = M.on ? M.pos(M.v) : 0;
      M.k = M.on ? Math.max(0, Math.min(1, M.p / M.full)) : 0; M.text = M.on ? '' + D.rpmEst : '--';
      return;
    }
    M.on = (id === 'power' ? D.pwr : v) != null; M.v = id === 'power' ? D.pwrF : outF; M.p = M.pos(M.v); M.k = Math.max(-1, Math.min(1, M.p < 0 ? M.p / 60 : M.p / M.full)); M.text = M.on ? '' + (Math.round(M.v) || 0) : '--';
  }
  /* 本次行程先用原厂行车电脑的，它还没报就用自己按总里程算的。用时只到分，秒从分钟跳的那一刻自己数 */
  const TM = {v: null, at: 0};
  function trip(o, now) {
    const km = o('tripKm'), m = o('tripMin'), pos = v => v == null || v < 0 ? null : v; D.trip = km == null ? o('trip') : km; D.tripFuel = pos(o('tripFuel')); D.tripV = pos(o('tripV'));
    if (m !== TM.v) { TM.v = m; TM.at = now; } D.tripT = m == null ? o('tripT') : m * 60 + (D.live ? Math.min(59, Math.floor((now - TM.at) / 1000)) : 0);
    D.fuelAvg = o('fuelAvg'); D.fuelNow = me.get('fuelNow'); D.fuelIdle = me.get('fuelIdle') > 0; D.speedAvg = o('speedAvg');
  }
  /* 车身怎么歪，单位度，抬头和右侧低为正。sway：加速抬头、刹车点头、转弯往外倒，像弹簧那样晃半下才稳。hill：跑着时的上下坡和左右斜，滤掉颠簸再减半，坡度突然变也不晃眼 */
  const spring = {p: 0, r: 0}, lim = (v, a, b) => Math.max(a, Math.min(b, v));
  function sway(dt) {
    const g = me.fix && me.fix.g || D.g, to = {p: lim(g[0] * 10, -4, 3.2), r: lim(g[1] * 10, -4.5, 4.5)};
    for (let n = Math.ceil(dt / .02), h = dt / n; n > 0; n--) for (const k in to) { spring[k] += ((to[k] - D.sway[k]) * 70 - spring[k] * 9) * h; D.sway[k] += spring[k] * h; }
    D.hill.p = near(D.hill.p, lim(D.pitchF, -12, 12) * .5, .9, dt); D.hill.r = near(D.hill.r, lim(D.rollF, -12, 12) * .5, .9, dt);
  }
  /* 歌放到哪了、唱到哪一句。整首歌词带时间的一次给全，自己跟着进度走；只有当前一句的，就只显示那一句 */
  const LY = {i: -1, now: '', next: '', k: -1, all: null}; let cover = null;
  function song(g) {
    const M = D.music, r = raw.mPos; D.title = g('title'); D.artist = g('artist'); M.play = g('mPlay') > 0; M.dur = g('mDur') > 0 ? g('mDur') / 1000 : null; M.pos = r && r[1] && r[0] != null ? r[0] / 1000 + (M.play ? (clock() - r[1]) / 1000 : 0) : null; if (M.dur && M.pos > M.dur) M.pos = M.dur;
    const c = g('mPic'); if (!c) cover = null; else if (!cover || cover.id !== c) { const q = cover = {id: c, el: null}, i = typeof Image === 'undefined' ? {} : new Image(); i.onload = () => { q.el = i; }; i.src = '/cover?v=' + encodeURIComponent(c); } M.pic = cover;
    const l = g('lyrics'), one = g('lyric'); if (l && l.length && M.pos != null) { if (LY.src !== l) { LY.src = l; LY.all = l.map(q => q[1]); LY.i = -1; } const p = M.pos * 1000 + 150; let i = LY.i >= 0 && l[LY.i] && l[LY.i][0] <= p ? LY.i : -1; while (i + 1 < l.length && l[i + 1][0] <= p) i++; const a = l[i], b = l[i + 1]; LY.i = i; LY.now = a ? a[1] : ''; LY.next = b ? b[1] : ''; LY.k = a ? Math.max(0, Math.min(1, (p - a[0]) / Math.max(600, Math.min(9000, ((b ? b[0] : a[0] + 5000) - a[0]) * .92)))) : 0; D.lyric = LY; }
    else if (one) { LY.src = LY.all = null; LY.i = 0; LY.now = one; LY.next = ''; LY.k = -1; D.lyric = LY; } else { LY.src = null; D.lyric = null; }
  }
  /* 红绿灯：收到时还剩几秒，之后自己往下数 */
  const TL = {c: '', s: null, dir: null};
  const one = (v, r, o) => { if (!v || !v.c) return null; const s = v.s == null ? null : v.s - (clock() - r[1]) / 1000; if (s != null ? s < -3 : clock() - r[1] > 8000) return null; o.c = ['', 'red', 'green', 'yellow'][v.c] || 'red'; o.s = s == null ? null : Math.max(0, Math.ceil(s)); o.dir = v.d == null ? null : v.d; o.wait = v.w || 0; return o; };
  function lamp(g) { D.light = one(g('light'), raw.light, TL); const l = g('lights'); D.lights = l ? l.map(v => one(v, raw.lights, {})).filter(Boolean) : null; }
  me.frame = function () {
    if (me.pull) me.pull(); if (me.demoOn) demo();
    const t = performance.now() / 1000, dt = me.step || Math.min(.1, last ? t - last : .016), g = me.get, o = me.old; last = t; D.t = t; D.dt = dt; const now = clock();
    /* 车速：每来一个新值就校正，两次之间按加速度往前推，最多推 0.25 秒 */
    const s = raw.speed; D.live = now - me.link < 6000 || me.demoOn;
    if (s && now - s[1] <= AGE.speed) {
      if (s[1] !== seenAt) { const h = (s[1] - seenAt) / 1000; if (h > 0 && h < .6) { acc = acc * .6 + (s[0] - seenV) / h * .4; acc = Math.max(-45, Math.min(30, acc)); } else acc = 0; seenAt = s[1]; seenV = s[0]; }
      const go = Math.max(0, seenV + acc * Math.min(.25, (now - seenAt) / 1000) * .8); est = estAt ? near(est, go, .06, dt) : go; if (seenV === 0 && (est < .4 || g('gear') === 'P')) est = 0; estAt = t; D.real = est;
      /* 原厂表显 = 1.03 × 实际 + 1.25；原厂自己算好的数还新鲜就直接用它的整数 */
      const f = est < .3 ? 0 : est * 1.03 + 1.25, sh = g('shown'); D.spdF = f; let n = Math.floor(f + .5);
      if (D.spd != null && Math.abs(f - D.spd) < .62) n = D.spd; if (f > 0 && sh != null && now - raw.shown[1] < 450 && Math.abs(sh - f) < 2.5) n = Math.round(sh); D.spd = n;
    } else { D.spd = null; D.real = 0; est = near(est, 0, .3, dt); D.spdF = est < .3 ? 0 : est * 1.03 + 1.25; estAt = 0; acc = 0; }
    D.run += D.real / 3.6 * dt; const p = g('power'); D.pwr = p; D.pwrF = near(D.pwrF, p == null ? 0 : p, .12, dt);
    /* 纵向加速度由车速算：日志里那一项一秒只有两次 */
    if (s && now - seenAt > 500) acc = 0; D.g[0] = near(D.g[0], acc / 3.6 / 9.81, .18, dt); D.g[1] = near(D.g[1], D.real > 2 ? Math.max(-1, Math.min(1, D.real * D.real / 12.96 * Math.tan(D.steerF / 15.5 * Math.PI / 180) / 2.85 / 9.81)) : 0, .15, dt); D.kmh = D.spd == null ? '--' : '' + D.spd;
    /* 挡位 */
    const q = g('gear'); D.gear = q ? q[0] : null; D.gearN = q && q.length > 1 ? +q.slice(1) : 0; D.park = D.gear === 'P'; D.revs = D.gear === 'R';
    D.soc = o('soc'); D.fuel = o('fuel'); D.ev = o('ev'); D.dte = o('dte'); if (D.dte == null) D.dte = o('range'); D.range = D.ev != null && D.dte != null ? D.ev + D.dte : D.dte != null ? D.dte : D.ev; D.odo = o('odo'); trip(o, now); D.faded = !D.live;
    /* 停着时原厂不再写轮速，车速是零就都是零 */
    for (let i = 0; i < 4; i++) { const w = g('w' + i); D.wheel[i] = w != null ? w : D.spd === 0 ? 0 : null; }
    D.volt = g('volt'); D.amp = g('amp'); D.kwh = g('kwh'); D.out = g('outTemp'); D.cabin = g('cabin'); D.water = g('coolant'); D.rpm = g('rpm'); D.pedal = g('pedal'); D.pedalF = near(D.pedalF, D.pedal || 0, .06, dt); D.throttle = g('throttle'); D.torque = g('torque'); D.eng = g('eng'); D.engOn = D.eng != null ? D.eng > 0 && D.eng < 8 : D.rpm != null ? D.rpm > 300 : null;
    const hy = g('hyb'); D.hyb = hy == null ? null : HYB[hy] || null; const mo = g('mode'); D.modeId = mo; D.mode = mo == null ? null : MODES[mo] || null; D.four = FOUR[g('four')] || null; D.off = mo === 'mud' || mo === 'sand' || mo === 'all' || mo === 'low' || mo === 'rock';
    D.steerHeat = g('steerHeat') > 0; D.acOn = g('acOn') > 0; D.acFan = g('acFan'); D.acAuto = g('acAuto') > 0; D.acComp = g('acComp') > 0; D.acRearOn = g('acRearOn') > 0; D.acRearFan = g('acRearFan'); D.acKw = g('acKw'); D.avmOn = g('avmOn') > 0; D.avmView = g('avmView'); D.evLamp = g('evLamp');
    calcRpm(dt); meter(dt);
    D.lockR = g('lockR') > 0; D.lockF = g('lockF') > 0; D.lockC = D.four === '4L' || D.four === '4H'; D.espOff = g('espOff') > 0; D.epb = g('epb') > 0; D.hold = g('hold') > 0; D.regen = g('regen');
    for (let i = 0; i < 4; i++) { const y = D.tyre[i], kp = o('tp' + i); y.p = kp == null || kp <= 0 ? null : kp / 100; y.t = o('tt' + i); y.bad = y.p != null && (y.p < 1.9 || y.p > 3.2); y.hot = y.t != null && y.t > 75; }
    /* 门：实际状态和动画用的角度分开 */
    const dr = {doorFL: g('dFL'), doorFR: g('dFR'), doorRL: g('dRL'), doorRR: g('dRR'), tail: g('dT'), hood: g('dH')}; D.anyOpen = false; for (const k in dr) { D.doors[k] = dr[k] > 0; if (dr[k] > 0) D.anyOpen = true; D.open[k] = near(D.open[k], dr[k] > 0 ? 1 : 0, .28, dt); }
    const hs = g('hudSw'), hd0 = g('hudDrv'), hn = g('hudNavi'); D.hudOn = hs == null ? null : hs > 0; D.hudDrv = hd0 == null ? null : hd0 > 0; D.hudNavi = hn == null ? null : hn > 0;
    D.unbelt = g('belt') > 0; D.lock = g('lock');
    /* 灯。转向灯跟着日志里的亮灭闪，没有时自己按同样的节拍 */
    const tn = g('turn') || 0; D.turnL = (tn & 2) > 0; D.turnR = (tn & 1) > 0; if (D.turnL || D.turnR) { if (!D.blink0) D.blink0 = t; } else D.blink0 = 0; const bl = raw.blink; D.blink = !D.blink0 ? 0 : bl && now - bl[1] < 600 ? bl[0] : (t - D.blink0) % .71 < .355 ? 1 : 0;
    const L = D.lamp, pos = g('pos') > 0, on = D.live && g('ignition') !== 2, to = {drl: on ? 1 : 0, low: g('low') > 0 ? 1 : 0, high: g('high') > 0 ? 1 : 0, turnL: D.turnL ? D.blink : 0, turnR: D.turnR ? D.blink : 0, tail: pos || g('low') > 0 ? 1 : 0, brake: g('brake') > 0 ? 1 : 0, back: D.revs ? 1 : 0};
    for (const k in to) L[k] = near(L[k], to[k], k[0] === 't' && k[1] === 'u' ? .035 : .06, dt); D.pos = pos; D.braking = g('brake') > 0;
    D.steer = g('steer'); D.steerF = near(D.steerF, D.steer == null ? 0 : D.steer, .10, dt); const pi = g('pitch'), ro = g('roll'); D.pitch = pi; D.roll = ro; D.pitchF = near(D.pitchF, pi || 0, .25, dt); D.rollF = near(D.rollF, ro || 0, .25, dt); D.tilt = pi != null; sway(dt);
    const h = g('heading'); if (h != null) { if (hd == null) hd = h; let e = ((h - hd + 540) % 360) - 180; hd = (hd + e * (1 - Math.exp(-dt / .3)) + 360) % 360; } D.heading = h == null ? null : hd; D.alt = g('altitude');
    /* 辅助驾驶：车道线、周围的车 */
    const la = g('lane'), k = D.lane; if (la) { k.curve = near(k.curve, la.c || 0, .35, dt); k.l = la.l; k.r = la.r; k.live = true; } else { const c = D.real > 3 ? -Math.tan(D.steerF / 15.5 * Math.PI / 180) / 2.85 / 2 : 0; k.curve = near(k.curve, Math.max(-.012, Math.min(.012, c)), .4, dt); k.l = k.r = 1; k.live = false; }
    cars(g('tgt'), dt); const A = D.acc; A.on = g('acc') > 0; A.set = g('accSet'); A.tja = g('tja') > 0; D.bsdL = g('bsdL') > 0; D.bsdR = g('bsdR') > 0; D.rear = D.revs ? g('rear') : null; if (!(D.rear >= 0)) D.rear = null;
    const N = D.nav; N.icon = g('navIcon'); N.dist = g('navDist'); N.road = g('navRoad'); N.cur = g('navCur'); N.left = g('navLeft'); N.time = g('navTime'); N.on = N.icon != null && N.dist != null; D.limit = g('limit'); if (!(D.limit > 0)) D.limit = null; N.cam = g('camDist'); D.over = D.limit && D.spd > D.limit;
    N.lanes = g('lanes'); N.then = N.on ? g('navNext') : null; N.exit = g('navExit'); N.round = g('navRound'); N.all = g('navAll'); N.lamps = g('navLamps'); N.eye = g('cam'); N.sapa = g('sapa'); N.tmc = g('tmc'); N.section = g('section'); lamp(g); song(g);
    const w = new Date(Date.now() + (me.skew || 0)); D.clock = ('0' + w.getHours()).slice(-2) + ':' + ('0' + w.getMinutes()).slice(-2); if (N.time != null) { const e = new Date(w.getTime() + N.time * 1000); N.eta = ('0' + e.getHours()).slice(-2) + ':' + ('0' + e.getMinutes()).slice(-2); } else N.eta = null; D.date = (w.getMonth() + 1) + '月' + w.getDate() + '日'; D.air = D.out != null ? Math.round(D.out) + ' °C' : D.cabin != null ? '车内 ' + Math.round(D.cabin) + '°' : D.date;
    const W = D.warn; W.length = 0; const nm = {doorFL: '左前门', doorFR: '右前门', doorRL: '左后门', doorRR: '右后门', tail: '尾门', hood: '机盖'}; for (const x in nm) if (D.doors[x]) W.push(nm[x] + '未关');
    ['左前', '右前', '左后', '右后'].forEach((x, i) => { if (D.tyre[i].bad && D.live) W.push(x + '胎压 ' + D.tyre[i].p.toFixed(1)); }); if (D.soc != null && D.soc <= 10 && D.live) W.push('电量低'); if (D.fuel != null && D.fuel <= 10 && D.live) W.push('油量低'); if (D.unbelt && D.real > 5) W.push('安全带未系');
    D.demo = !!me.demoOn || g('demo') > 0; return D;
  };
  /* 周围的车：按位置认出同一辆，慢慢移过去，消失时淡出 */
  function cars(l, dt) {
    const c = D.cars; for (const x of c) x.hit = false;
    if (l) for (const q of l) { let b = null, m = 5; for (const x of c) { const e = Math.abs(x.tx - q[0]) * 1.6 + Math.abs(x.tz - q[1]) * .5; if (!x.hit && e < m) { m = e; b = x; } } if (!b) { b = {x: q[0], z: q[1], a: 0, kind: q[2] || 0}; c.push(b); } b.tx = q[0]; b.tz = q[1]; b.hit = true; b.front = !!q[3]; }
    for (let i = c.length - 1; i >= 0; i--) { const x = c[i]; x.a = near(x.a, x.hit ? 1 : 0, x.hit ? .25 : .35, dt); if (x.hit) { x.x = near(x.x, x.tx, .15, dt); x.z = near(x.z, x.tz, .15, dt); } if (!x.hit && x.a < .03) c.splice(i, 1); }
  }

  /* ---------------------------------------------------------------- 演示：一段六十秒的行程，循环 */
  const put = (k, v) => { fake[k] = [v, clock()]; }, SONG = [[1000, '天刚亮 车窗外有雾'], [6500, '沿着河 一直往西开'], [12000, '城市的灯 留在后视镜'], [18000, '山路弯弯 慢一点也好'], [24500, '风从左边来 云往右边走'], [31000, '前面的路 还有很长'], [37500, '停下来 看一会儿日落'], [44000, '再出发 天边有星光'], [51000, '一路向西 不着急到']];
  me.demo = function (on, scene) { me.demoOn = on; me.scene = scene || ''; for (const k in fake) delete fake[k]; raw = on ? fake : real;
    seenAt = estAt = seenV = est = acc = rpmF = outF = lack = turnT = D.pedalF = 0; rpmValid = turning = false;
    D.spd = D.rpmEst = null; D.spdF = D.real = D.pwrF = D.blink0 = D.blink = D.lamp.turnL = D.lamp.turnR = 0;
    D.turnL = D.turnR = false; D.cars.length = 0;
    if (!on) me.link = linked; };
  function demo() {
    const t = me.at != null ? me.at : Date.now() / 1000 % 3600 /* 用钟点，几块屏演示的是同一刻 */, s = me.scene, c = t % 60; me.link = clock();
    let v = s === 'park' ? 0 : s === 'trail' ? 11 + 6 * Math.sin(t / 3) : c < 4 ? 0 : c < 20 ? 86 * (1 - Math.pow(1 - (c - 4) / 16, 2)) : c < 44 ? 86 + 7 * Math.sin(c / 2.4) : 86 * Math.max(0, 1 - (c - 44) / 13); v = Math.max(0, v);
    const cut = s !== 'park' && c >= 44 && c < 57, up = c >= 4 && c < 20; if (me.fix) v = me.fix.speed != null ? me.fix.speed : v;
    put('speed', v); put('gear', s === 'park' || v === 0 && c > 57 ? 'P' : 'D' + Math.max(1, Math.min(9, Math.ceil(v / 13)))); put('power', s === 'park' ? 1.2 : up ? 34 + 88 * Math.sin((c - 4) / 16 * Math.PI) : cut ? -42 * Math.min(1, v / 30) : 16 + 9 * Math.sin(t * 1.3)); put('output', s === 'park' ? 0 : up ? 12 + 46 * Math.sin((c - 4) / 16 * Math.PI) : cut ? -44 * Math.min(1, v / 30) : 7 + 5 * Math.sin(t * 1.3)); put('brake', cut || v === 0 ? 1 : 0);
    put('soc', 71); put('fuel', 63.4); put('ev', 74); put('dte', 533); put('odo', 12681); put('tripKm', Math.floor(426 + (t % 3600) / 9) / 10); put('tripMin', 45 + Math.floor((t % 3600) / 60)); put('tripFuel', 6.8); put('tripV', 52); for (let i = 0; i < 4; i++) put('w' + i, v * (s === 'trail' ? 1 + .07 * Math.sin(t * 1.7 + i * 2) : 1 + (i % 2 ? .004 : -.004) * Math.sin(t / 4))); put('volt', 351); put('amp', 24); put('kwh', 23.8); put('fuelAvg', 5.8); put('fuelNow', v < 1 ? .9 : up ? 14.2 : 6.1); put('fuelIdle', v < 1 ? 1 : 0); put('speedAvg', 44); put('outTemp', s === 'trail' ? -6 : 4); put('cabin', 23);
    put('hyb', 2); put('mode', s === 'trail' ? 'mud' : 'std'); put('four', s === 'trail' ? 3 : 2); put('lockR', s === 'trail' ? 1 : 0); [[238, 24], [236, 25], [241, 22], [240, 23]].forEach((x, i) => { put('tp' + i, x[0]); put('tt' + i, x[1]); });
    const burn = up || s === 'trail'; put('rpm', burn ? Math.max(1150, v / 3.6 / RPM_TIRE * 60 * RPM_FINAL * RPM_RATIO[Math.max(1, Math.min(9, Math.ceil(v / 13)))]) : 0); put('pedal', s === 'park' || cut || v === 0 ? 0 : up ? 18 + 26 * Math.sin((c - 4) / 16 * Math.PI) : 14 + 4 * Math.sin(t * 1.3)); put('throttle', burn ? 22 + 6 * Math.sin(t * 1.3) : 0); put('torque', burn ? 38 + 12 * Math.sin(t * 1.1) : 0);
    put('eng', burn ? 2 : 0); put('pos', 1); put('low', s === 'park' ? 0 : 1); put('high', 0); put('turn', s !== 'park' && c > 31 && c < 36 ? 1 : 0); put('steer', s === 'trail' ? 60 * Math.sin(t / 2) : 10 * Math.sin(t / 4)); put('ignition', 4); put('heading', (312 + 14 * Math.sin(t / 9) + 360) % 360); put('altitude', s === 'trail' ? 2846 : 46);
    put('pitch', s === 'trail' ? 11 * Math.sin(t / 2.6) + 3 : 1.2 * Math.sin(t / 5)); put('roll', s === 'trail' ? 8 * Math.sin(t / 2.1 + 1) : .8 * Math.sin(t / 4)); put('regen', 2);
    if (s !== 'trail' && s !== 'park') { put('lane', {c: .0011 * Math.sin(t / 7), l: 1, r: 1}); put('tgt', [[.1, 26 + 9 * Math.sin(t / 5), 0, 1], [-3.5, 12 + 14 * Math.sin(t / 8), 0], [3.6, 40 + 12 * Math.cos(t / 6), 1]]); put('acc', c > 22 && c < 44 ? 1 : 0); put('accSet', 85);
      put('navIcon', c < 36 ? 3 : 2); put('navDist', Math.max(20, 900 - (c % 36) * 24)); put('navRoad', c < 36 ? '北四环西路' : '学院路'); put('navCur', '中关村大街'); put('navLeft', 12400 - c * 20); put('navTime', 1260 - c); put('limit', 80); put('navAll', 15600); put('navLamps', 7); put('navNext', c < 36 ? {i: 2, d: 620, r: '学院路'} : {i: 8, d: 1500, r: '成府路'}); if (c > 14 && c < 34) put('cam', {d: Math.max(0, (34 - c) * 45), k: 0, v: 80}); else delete fake.cam; put('sapa', {d: 5200 - c * 20, k: 0, n: '清河服务区'}); put('tmc', [[10, 3200 + c * 20], [1, 4200], [2, 900], [3, 700], [1, 5200 - c * 20], [2, 600], [1, 800]]); if (c > 20 && c < 40) put('section', {d: (40 - c) * 60, a: 78, v: 80}); else delete fake.section;
      const m = c % 36, far = 900 - m * 24; if (far < 420) put('lanes', [{d: 'l'}, {d: 's'}, {d: 'sr', ok: true, h: 'r'}, {d: 'r', ok: true}]); else delete fake.lanes; if (c > 38) { const s = 40 - (c - 38) * 1.4; put('light', {c: s > 18 ? 1 : 2, s: s > 18 ? s - 18 : s, d: 1}); } else delete fake.light; }
    if (!fake.lyrics) { fake.title = ['一路向西', clock()]; fake.artist = ['演示歌曲', clock()]; fake.mPlay = [1, clock()]; fake.mDur = [60000, clock()]; fake.lyrics = [SONG, clock()]; } fake.mPos = [c * 1000, clock()];
    if (s === 'park' && me.fix && me.fix.open) for (const k in me.fix.open) put(k, me.fix.open[k]); if (me.fix) for (const k in me.fix) if (k !== 'open' && k !== 'speed') put(k, me.fix[k]);
  }
  return me;
})();
