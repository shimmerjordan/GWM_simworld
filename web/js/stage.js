/* 一块屏的画面：底图 → 会动的背景 → 图片视频 → 三维车 → 前景框 → 文字 → 指针，一层一层叠。仪表和 HUD 都用它。 */
'use strict';
const THEMES = {}, HUDS = {};
function Theme(id, d) { d.id = id; THEMES[id] = d; }
function Hud(id, d) { d.id = id; HUDS[id] = d; }
const ART = 'web/art/';
function Stage(host, which, opt) {
  opt = opt || {}; const W = which === 'hud' ? 480 : 1920, H = which === 'hud' ? 240 : 720, base = opt.base || '/', D = Live.D, me = {which, W, H, fps: 0, host, D, set: {}, view: 'drive', orbit: 0};
  const el = (t, c) => { const e = document.createElement(t); e.className = c; e.style.position = 'absolute'; e.style.left = e.style.top = '0'; host.appendChild(e); return e; }, cv = (c, w, h) => { const e = el('canvas', c); e.width = w || W; e.height = h || H; return e; };
  host.style.cssText += ';position:relative;width:' + W + 'px;height:' + H + 'px;overflow:hidden';
  const underEl = cv('under', 16, 16), wallEl = cv('wall', 16, 16), mediaEl = el('div', 'media-layer'), glEl = cv('gl', 16, 16), baseEl = cv('base'), slowEl = cv('slow'), fastEl = cv('fast');
  mediaEl.style.cssText = 'position:absolute;left:0;top:0;width:' + W + 'px;height:' + H + 'px;pointer-events:none;overflow:hidden;display:none';
  const underV = Soft.view(underEl, false, true), wallV = Soft.view(wallEl, true, true), glV = Soft.view(glEl, true), baseV = Soft.view(baseEl), slowV = Soft.view(slowEl), fastV = Soft.view(fastEl), put = v => { if (v.push) v.push(); };
  wallV.style.width = W + 'px'; wallV.style.height = H + 'px'; wallV.style.display = 'none';
  const deck = window.MediaDeck ? MediaDeck(mediaEl, which, base) : null;
  if (deck && document.addEventListener) document.addEventListener('visibilitychange', () => deck.pause(document.hidden || !!window.held));
  const gb = baseEl.getContext('2d'), gs = slowEl.getContext('2d'), gf = fastEl.getContext('2d'); let car = null, dress = null, th = null, slowKey = '', slowAt = 0, unit = '', ok = false, model = '', q = 1, frames = 0, ft = 0, busy = 0, cam = null, propsOk = false; const imgs = {};
  me.canvas = {base: baseEl, slow: slowEl, fast: fastEl, gl: glEl};
  const img = (src, f) => { if (imgs[src]) { if (imgs[src].ok) f(imgs[src]); else imgs[src].wait.push(f); return; } const i = new Image(); i.wait = [f]; imgs[src] = i; i.onload = () => { i.ok = true; i.wait.forEach(g => g(i)); }; i.onerror = () => { if (window.Bridge && Bridge.log) Bridge.log('图片打不开 ' + src); i.wait.forEach(g => g(null)); }; i.src = base + src; };

  const customCluster = () => which === 'cluster' && !!me.set.clusterCustom && !!window.CustomCluster;
  function hudMediaZones() {
    if (!me.set.hudCustom) return [];
    const raw = me.set.hudZones == null ? '' : '' + me.set.hudZones, out = [];
    if (!raw) return out;
    raw.split(';').forEach(p => {
      const i = p.indexOf(':'); if (i <= 0 || p.slice(0, i) !== 'media') return;
      const a = p.slice(i + 1).split(','); if (a.length !== 4 && a.length !== 6) return;
      const x = Math.round(+a[0] || 0), y = Math.round(+a[1] || 0), w = Math.round(+a[2] || 0), h = Math.round(+a[3] || 0);
      if (w >= 16 && h >= 12) out.push({x: x, y: y, w: w, h: h, opacity: a.length === 6 ? +a[4] : 100, feather: +a[5] || 0});
    });
    return out;
  }
  /* 自选背景里选了“图片视频轮播”，就铺满整块屏 */
  const reel = () => which === 'cluster' && !customCluster() && !!th && !!th.photo && me.set.photoSrc === 'list' && (me.set.mediaList || []).length > 0;
  function syncMedia() {
    if (!deck) return;
    const slots = customCluster() ? CustomCluster.mediaZones(me) : which === 'hud' ? hudMediaZones() : reel() ? [{x: 0, y: 0, w: W, h: H}] : [];
    deck.sync(slots.filter(z => z.opacity !== 0), me.set.mediaList || [], {dim: which === 'hud' ? me.set.hudDim : 1, sec: me.set.mediaSec || 8, fit: me.set.mediaFit || 'cover', ver: me.set.mediaVer || '', frame: !!me.set.zoneFrame, zoom: which === 'hud' ? me.set.hudZoom : 1, dx: which === 'hud' ? me.set.hudX : 0, dy: which === 'hud' ? me.set.hudY : 0, paused: document.hidden || !!window.held});
  }

  /* ---- 会动的背景。关了动效或者打不开时，底下那张不动的画还在 */
  let wall = null, wallOn = false, wallAt = 0, bootAt = 0, noWall = '', lag = 0, tired = false; const wallDef = () => !th || !th.wall || which !== 'cluster' || customCluster() || reel() ? null : typeof th.wall === 'function' ? th.wall(D, me) : th.wall;
  const wallSize = () => { const k = Soft.three ? .5 : q < .8 ? .75 : 1; wall.size(W * k, H * k); }, log = t => { if (window.Bridge && Bridge.log) Bridge.log(t); };
  function wallSet() {
    const d = wallDef(), move = me.set.motion !== false && !tired; wallOn = false; lag = 0; me.wallError = tired ? '车机带不动。关掉再打开，可以重试' : noWall; if (d && move && !wall && !noWall) try { wall = Wall(wallEl, opt.gl); wall.back = wallSet; } catch (e) { me.wallError = noWall = e.message; log('背景动不了：' + e.message); }
    if (!d || !wall || !move) { wallV.style.display = 'none'; if (wall) wall.drop(); return; }
    wallSize(); wall.use(d, d.at != null ? base + d.at : base + ART + th.id + '/', bad => { if (bad) { wallV.style.display = 'none'; me.wallError = bad; log(bad); } else { wallOn = true; wallAt = 0; wallV.style.display = ''; } });
  }
  const dig = m => { mediaEl.style.clipPath = m && reel() ? 'polygon(evenodd,0 0,' + W + 'px 0,' + W + 'px ' + H + 'px,0 ' + H + 'px,0 0,' + [[m.x, m.y], [m.x, m.y + m.h], [m.x + m.w, m.y + m.h], [m.x + m.w, m.y], [m.x, m.y]].map(p => p[0] + 'px ' + p[1] + 'px').join() + ')' : ''; };

  /* ---- 三维车 */
  function carOn(box) {
    if (!box) { glV.style.display = 'none'; me.box = null; return; } glV.style.display = ''; glV.style.left = box[0] + 'px'; glV.style.top = box[1] + 'px'; glV.style.width = box[2] + 'px'; glV.style.height = box[3] + 'px'; glV.style.borderRadius = (customCluster() ? (me.set.zoneFrame ? 16 : 0) : th.car && th.car.radius || 0) + 'px'; me.box = box; size();
    if (!car) { try { car = me.car = Car3D(glEl, {gl: opt.gl}); if (car) { dress = Wrap(car, base); car.onready = () => dress(me.set); } fetch(base + 'web/models/traffic.bin').then(r => r.arrayBuffer()).then(b => car.traffic(b)).catch(() => 0); } catch (e) { car = null; if (window.Bridge && Bridge.log) Bridge.log('三维画面打不开：' + e.message); me.glError = e.message; } } load();
  }
  function size() { if (!me.box) return; const k = Soft.three ? (q < 1 ? .5 : 1) : q * (me.set.sharp || 1), w = Math.round(me.box[2] * k), h = Math.round(me.box[3] * k); if (glEl.width !== w || glEl.height !== h) { glEl.width = w; glEl.height = h; } }
  function load() { const id = me.set.car || 'tank400'; if (!car || model === id) return; model = id; const at = base + (id.slice(0, 3) === 'my.' ? 'cars/' + id.slice(3) + '/' : 'web/models/' + id + '/'); Promise.all([fetch(at + 'model.bin').then(r => r.arrayBuffer()), id.slice(0, 3) === 'my.' ? {} : fetch(at + 'template.json').then(r => r.json()).catch(() => ({}))]).then(r => { if (model === id) { car.load(r[0], r[1]); me.tpl = r[1]; } }).catch(e => { if (window.Bridge && Bridge.log) Bridge.log('车模打不开 ' + id + '：' + e.message); }); }

  /* ---- 最底下一层：远景图或自选背景。导航画面打开时在窗口位置挖一个洞 */
  function under() {
    if (customCluster()) { underV.style.display = 'none'; underEl.width = underEl.height = 16; return; }
    const d = wallDef(), on = th.scene || th.under || th.photo && !reel() || d; underV.style.display = on ? '' : 'none'; if (!on) { underEl.width = underEl.height = 16; return; } underEl.width = W; underEl.height = H; const g = underEl.getContext('2d'), s = me.scene, w = pick(th.window); if (th.under) th.under(g, D, me);
    if (s && d) { const k = Math.max(W / s.width, H / s.height) / (1 - 2 * (d.over == null ? .02 : d.over)); g.drawImage(s, (W - s.width * k) / 2, (H - s.height * k) / 2, s.width * k, s.height * k); } else if (s && th.scene) g.drawImage(s, th.scene.x, th.scene.y, th.scene.w || s.width, th.scene.h || s.height);
    if (me.mapped && w) { if (w.round) { g.globalCompositeOperation = 'destination-out'; g.beginPath(); g.arc(w.x + w.w / 2, w.y + w.h / 2, w.w / 2, 0, TAU); g.fill(); g.globalCompositeOperation = 'source-over'; } else g.clearRect(w.x, w.y, w.w, w.h); }
    put(underV);
  }
  /* ---- 换主题、换设置 */
  /* 刚投上和换主题时先藏起来（透出原厂画面），图片、车模、字体都好了再亮，不让人看到半成品。哪样坏了，等 4 秒也要亮 */
  let veil = 0; const light = () => { host.style.opacity = veil ? 0 : which === 'hud' && me.set.hudDim || 1; }, full = m => document.fonts && document.fonts.status === 'loading' ? false : customCluster() ? (!me.box || !car || car.ready) : wall && wallDef() && !wallOn && !me.wallError && me.set.motion !== false ? false : !(th.scene || th.photo && !reel() || wallDef()) || me.scene ? m || !th.car || !me.box || !car || car.ready : false;
  me.use = function (id) {
    if (!opt.now && (!th || id !== me.id)) { veil = performance.now(); host.style.transition = 'none'; light(); }
    if (which === 'hud') me.freeNow = me.free();
    const all = which === 'hud' ? HUDS : THEMES; th = me.th = all[id] || all[Object.keys(all)[0]]; me.id = th.id; ok = false; slowKey = ''; cam = null; propsOk = false; gf.clearRect(0, 0, W, H); gs.clearRect(0, 0, W, H);
    const t0 = th; me.scene = null; under(); wallSet(); dig(me.map());
    if (customCluster()) {
      const paintC = () => { gb.clearRect(0, 0, W, H); CustomCluster.drawBase(gb, D, me); put(baseV); ok = true; unit = D.pw.id; me.repaint = paintC; };
      paintC();
      const cz = CustomCluster.zoneOf(me, 'car3d');
      ZoneFX.style(glV, cz);
      carOn(cz ? [cz.x, cz.y, cz.w, cz.h] : null);
      if (car && cz) { Object.assign(car.look, LOOK0, {mats: {}, sky: '#18222e', hor: '#3a4a5c', gnd: '#0d1218', reflect: 0}); if (me.set.paint) car.look.paint = me.set.paint; car.props(null); }
      syncMedia();
      return;
    }
    const wd = wallDef(); if (th.scene || wd && !th.photo) img(ART + th.id + '/' + (wd ? wd.pic : th.scene.src || 'scene.webp'), i => { if (th === t0) { me.scene = i; under(); } }); if (th.photo) img(me.set.photo ? 'photo?v=' + me.set.photo : ART + 'retro/scene.webp', i => { if (th === t0) { me.scene = i; under(); } });
    const dim = th.wall ? me.set.wallDim || 0 : 0, paint = f => { gb.clearRect(0, 0, W, H); if (dim) { gb.fillStyle = 'rgba(0,0,0,' + dim + ')'; gb.fillRect(0, 0, W, H); const w = me.mapped && pick(th.window); if (w) gb.clearRect(w.x, w.y, w.w, w.h); } if (f) gb.drawImage(f, 0, 0, W, H); if (th.base) { gb.save(); th.base(gb, D, me); gb.restore(); } put(baseV); ok = true; unit = D.pw.id; me.repaint = () => paint(f); }; if (th.frame) img(ART + th.id + '/' + th.frame, i => { if (th === me.th && th.id === me.id) paint(i); }); else paint(null);
    ZoneFX.style(glV, null);
    carOn(th.car && pick(th.car.box)); if (car && th.car) { Object.assign(car.look, LOOK0, {mats: {}}, th.car.look || {}); if (me.set.paint && !(th.car.look || {}).paint) car.look.paint = me.set.paint; car.props(null); if (th.props) img(ART + th.id + '/' + (th.props.src || 'props.webp'), i => { if (i && th === me.th && car) { car.props(th.props, i); propsOk = true; } }); }
    syncMedia();
  };
  /* 字体用到了才装。装好以前写的字是系统字体，装好后重画一遍 */
  if (document.fonts && document.fonts.addEventListener) document.fonts.addEventListener('loadingdone', () => { P2.flush(); slowKey = ''; if (ok) me.repaint(); });
  const LOOK0 = car => 0; const base0 = {style: 'real', sky: '#8fa6bd', hor: '#d9e2ea', gnd: '#4a4d50', key: '#ffffff', keyDir: [-.45, .75, .35], box: 1.5, exposure: 1, ground: 1, g: [0, 0, 1, 0], c0: '#22262b', c1: '#ffffff', c2: '#33383e', fade: [6, 16, 1, 1], shadow: 1, reflect: 0, line: '#58e0ff', fill: 1, stripe: null, paint: null, outline: 0, glow: 1, beam: '#fff1da', bg: null, other: null}; Object.assign(LOOK0, base0);
  me.config = function (s) { const p = JSON.stringify(me.set), n = JSON.stringify(s); if (p === n) return; if (me.set.motion === false) tired = false; me.set = s; if (dress) dress(s); if (which === 'hud') { host.style.transformOrigin = '50% 50%'; host.style.transform = 'translate(' + (s.hudX || 0) + 'px,' + (s.hudY || 0) + 'px) scale(' + (s.hudZoom || 1) + ')'; light(); } const id = which === 'hud' ? s.hud : s.theme; if (id && id !== me.id || !th) me.use(id); else if (th) me.use(th.id); };

  /* ---- 镜头：行驶时跟在车后，停下来绕着看，开了哪扇门就转到哪边 */
  const SIDE = {doorFL: -2.25, doorRL: -.95, doorFR: 2.25, doorRR: .95, tail: .5, hood: 2.75};
  function shoot(dt) {
    const tc = !customCluster() && th.car || {};
    const c = tc.cam || {}, open = Object.keys(D.doors).filter(k => D.doors[k]); let v = D.gear === 'P' || D.gear == null || D.anyOpen && D.real < 4 ? 'park' : D.off && D.real < 45 ? 'trail' : 'drive'; if (tc.only) v = tc.only; if (me.force) v = me.force; me.view = v;
    let to; if (v === 'park') { me.orbit += dt * .22; const y = open.length ? SIDE[open[0]] + Math.sin(D.t * .35) * .12 : me.orbit; to = Object.assign({yaw: y, pitch: .08, dist: 13, at: [0, .95, 0], hor: .44}, c.park || {}); if (c.park && c.park.fix != null) to.yaw = c.park.fix; }
    else if (v === 'trail') to = Object.assign({yaw: .62 + Math.sin(D.t * .12) * .25, pitch: .08, dist: 13, at: [0, .95, 0], hor: .44}, c.park || {}, c.trail || {});
    else { const k = Math.min(1, D.real / 120); to = Object.assign({yaw: 0, pitch: .2, dist: 9.4, at: [0, 1, -3.2], fov: .62}, c.drive || {}); to.dist += k * 1.6; to.yaw += -D.steerF * .0009 + (D.turnL ? -.05 : 0) + (D.turnR ? .05 : 0); }
    /* 自动取景：近处的车轮不出窗口下沿，车身横过来也放得下 */
    if (v !== 'drive' && !(c.park && c.park.fov)) { const w = me.box[2] / me.box[3], dn = to.dist * Math.cos(to.pitch) - 2.5, h = to.at[1] + to.dist * Math.sin(to.pitch) + (to.gap || .2), a = h / (1 - to.hor) / dn, b = (to.wide || 6.3) / w / to.dist; to.fov = 2 * Math.atan(Math.max(a, b) / 2); }
    if (!cam) cam = JSON.parse(JSON.stringify(to)); const f = 1 - Math.exp(-dt / .55); let e = ((to.yaw - cam.yaw + Math.PI) % TAU + TAU) % TAU - Math.PI; cam.yaw += e * f; for (const k of ['pitch', 'dist', 'fov']) cam[k] += (to[k] - cam[k]) * f; cam.at = cam.at.map((x, i) => x + ((to.at[i] || 0) - x) * f); const hz = to.hor == null ? null : to.hor; cam.hor = hz == null ? null : cam.hor == null ? hz : cam.hor + (hz - cam.hor) * f; cam.sx = to.sx || 0; cam.sy = to.sy || 0;
    Object.assign(car.cam, cam);
  }
  function drive3d(dt) {
    for (const k in D.open) car.open[k] = D.open[k]; for (const k in D.lamp) car.lamp[k] = D.lamp[k]; car.steer = -D.steerF / 15.5 * RAD; car.run = D.run; car.spin = D.run / .405; car.curve = D.lane.curve; car.laneL = me.view === 'drive' ? D.lane.l : 0; car.laneR = me.view === 'drive' ? D.lane.r : 0; car.clear = me.view !== 'drive'; car.others = me.view === 'drive' ? D.cars.map(c => ({x: c.x + D.lane.curve * c.z * c.z, z: -c.z - (c.kind === 1 ? 2.1 : 0), a: c.a, truck: c.kind === 1, brake: 0, yaw: -Math.atan(2 * D.lane.curve * c.z)})) : [];
    car.pose(D, me.view === 'drive'); car.heave = D.real > 1 ? Math.sin(D.t * 9) * .003 * Math.min(1, D.real / 60) + (D.off ? Math.sin(D.t * 5.3) * .012 * Math.min(1, D.real / 15) : 0) : 0;
    car.lock.F = D.lockF ? 1 : 0; car.lock.C = D.lockC ? 1 : 0; car.lock.R = D.lockR ? 1 : 0; car.drive.engine = D.engOn ? .8 + .2 * Math.sin(D.t * 12) : 0; car.drive.motor = D.pwr != null ? Math.min(1, Math.abs(D.pwr) / 60) : 0;
    car.wheelTint = [0, 1, 2, 3].map(i => D.tyre[i].bad ? [1.4 * (.6 + .4 * Math.sin(D.t * 6)), .08, .04] : null); shoot(dt); if (!customCluster() && th.car && th.car.each) th.car.each(car, D, me); car.draw(D.t);
  }
  /* HUD 用：原厂 HUD 图层始终在最上且坦克 400 关掉总开关会直接灭屏，仅按用户设置 hudFree 决定是否满屏 */
  me.free = () => !!me.set.hudFree;
  /* 主题的窗口、车位可以跟着排法变 */
  const pick = v => typeof v === 'function' ? v(D, me) : v;
  /* 导航画面占了窗口：把窗口里的东西都藏起来，露出底下的投屏 */
  me.map = function () {
    if (customCluster()) { const q = CustomCluster.zoneOf(me, 'map'); return q && me.mapOk ? q : null; }
    const w = th && pick(th.window); if (which === 'hud' && me.set.hudCustom) return w && me.mapOk ? w : null; const n = me.set[which + 'Nav'] || 'turn'; return n === 'map' && w && me.mapOk ? w : null;
  };
  /* 这块屏要不要画转向提示：设置里没关，而且真的有导航数据 */
  const back = {on: true, icon: 'rear', dist: 0, road: ''};
  me.nav = () => { if (D.revs && D.rear != null) { back.dist = D.rear / 100; back.road = D.rear < 50 ? '太近了' : '后方'; return back; } if (customCluster() || which === 'hud' && me.set.hudCustom) return D.nav.on ? D.nav : null; return me.set[which + 'Nav'] !== 'off' && D.nav.on ? D.nav : null; };
  /* 告诉外面洞在屏上的哪里、要中控屏的哪一块。HUD 可以整个挪动缩放，洞跟着走 */
  let holeKey = ''; function hole(m) { let s = ''; if (m) { const k = which === 'hud' ? me.set.hudZoom || 1 : 1, dx = which === 'hud' ? me.set.hudX || 0 : 0, dy = which === 'hud' ? me.set.hudY || 0 : 0; s = JSON.stringify([Math.round((m.x - W / 2) * k + W / 2 + dx), Math.round((m.y - H / 2) * k + H / 2 + dy), Math.round(m.w * k), Math.round(m.h * k), me.set.mapPart || 'mid', m.opacity == null ? 100 : m.opacity, m.feather || 0]); } if (s === holeKey) return; holeKey = s; if (window.Bridge && Bridge.hole) Bridge.hole(s); }
  const fast = g => { g.clearRect(0, 0, W, H); if (customCluster()) { g.save(); CustomCluster.drawFast(g, D, me); g.restore(); } else if (th.fast) { g.save(); th.fast(g, D, me); g.restore(); } };
  me.frame = function () {
    const D = Live.D, t0 = performance.now(); if (!th || !ok) return; if (unit !== D.pw.id) me.repaint(); const cc = customCluster(), m = me.map(); if (which === 'hud') { const f = me.free(); if (f !== me.freeNow) { me.freeNow = f; me.use(th.id); return; } } if (!!m !== me.mapped) { me.mapped = !!m; if (!cc) glV.style.visibility = m ? 'hidden' : ''; under(); dig(m); wallAt = 0; if ((cc || th.wall) && me.repaint) me.repaint(); slowKey = ''; holeKey = ''; } hole(m);
    if (car && car.ready && (cc || !m) && (cc || th.car) && me.box) { drive3d(D.dt); put(glV); }
    if (wallOn && t0 - wallAt >= (Soft.three ? 62 : q < .9 ? 46 : 30)) { const dt = Live.step || Math.min(.1, wallAt ? (t0 - wallAt) / 1000 : .033); wallAt = t0; if (Live.at != null) wall.clock(Live.at); wall.draw(D, dt, {hole: m, intro: me.boot}); put(wallV); }
    const k = (cc ? CustomCluster.key(D, me) : (th.key || P2.key)(D, me)) + '|' + me.view + '|' + !!m;
    if (k !== slowKey || t0 - slowAt > 1000) { slowKey = k; slowAt = t0; gs.clearRect(0, 0, W, H); if (cc) { gs.save(); CustomCluster.drawSlow(gs, D, me); gs.restore(); } else if (th.slow) { gs.save(); th.slow(gs, D, me); gs.restore(); } if (which === 'cluster' && !cc) badge(gs);
      else if (D.demo) { const x = W / 2, y = H - 17; P2.pill(gs, x, y, 100, 22, '#ffb02c', null, 0, 10); P2.t(gs, '演示数据', x, y, 14, '#231500'); } put(slowV); }
    if (fastV.each) fastV.each(fast); else { fast(gf); put(fastV); }
    /* 亮起来的头一秒多：背景从左到右亮，表走一个来回。写出来的数不跟着走 */
    me.boot = opt.now || !bootAt ? 1 : Math.min(1, (t0 - bootAt) / 1700); me.sweep = me.boot < 1 ? Math.sin(Math.PI * me.boot) : 0; if (veil) me.boot = 0;
    if (veil && (full(m) || t0 - veil > 4000)) { veil = 0; bootAt = t0; host.style.transition = 'opacity .3s'; light(); }
    frames++; busy += performance.now() - t0; if (t0 - ft > 1000) { me.fps = Math.round(frames * 1000 / (t0 - ft)); me.cost = busy / frames; frames = 0; busy = 0; if (ft && !document.hidden && me.set.auto !== false && (car || wallOn)) { const was = q; if (me.fps < 36 && q > .7) q = Math.max(.7, +(q - .1).toFixed(2)); else if (me.fps > 52 && q < 1) q = Math.min(1, +(q + .05).toFixed(2)); if (q !== was) { size(); if (wallOn) wallSize(); }
      /* 已经降到最低了还是慢，而且一直慢：背景别动了，把力气留给车速和指针。重新打开“背景动起来”再试 */
      lag = wallOn && !opt.now && q <= .7 && me.fps < 20 ? lag + 1 : 0; if (lag > 5) { tired = true; log('背景动起来太慢，一秒 ' + me.fps + ' 帧，换成不动的'); wallSet(); } } ft = t0; me.q = q; }
  };
  function badge(g) {
    if (D.steerHeat) {
      if (th && th.partial) { if (!me.mapped) { P2.pill(g, 666, 510, 84, 28, 'rgba(18,14,10,.78)', 'rgba(255,154,46,.78)', 1.4, 14); P2.icon(g, 'steerHeat', 640, 510, 18, '#ff9a2e'); P2.t(g, '加热', 678, 511, 15, '#ffd7a3'); } }
      else { P2.pill(g, 1326, 586, 84, 28, 'rgba(18,14,10,.78)', 'rgba(255,154,46,.78)', 1.4, 14); P2.icon(g, 'steerHeat', 1300, 586, 18, '#ff9a2e'); P2.t(g, '加热', 1338, 587, 15, '#ffd7a3'); }
    }
    if (D.demo) { P2.rr(g, 905, 652, 110, 24, 12); g.fillStyle = 'rgba(255,170,30,.92)'; g.fill(); P2.t(g, '演示数据', 960, 665, 15, '#231500'); } else if (!D.live && Live.mode) P2.t(g, '没有实车数据', 960, 662, 16, 'rgba(255,255,255,.6)');
  }
  return me;
}
