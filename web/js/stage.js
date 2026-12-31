/* 一块屏的画面，从下往上叠：底图、会动的背景、三维车、主题自己的表、自绘的组件。仪表和 HUD 都用它。
   仪表可以只用主题，也可以在主题上、背景上或者透明底上摆组件；HUD 只有组件。 */
'use strict';
const THEMES = {};
function Theme(id, d) { d.id = id; THEMES[id] = d; }
const ART = 'web/art/';
function Stage(host, which, opt) {
  opt = opt || {}; const hud = which === 'hud', W = hud ? 480 : 1920, H = hud ? 240 : 720, base = opt.base || '/', D = Live.D, me = {which, W, H, fps: 0, host, D, set: {}, view: 'drive', orbit: 0, edit: !!opt.edit, fine: hud && opt.edit ? 2 : 1, sweep: 0, boot: 1};
  const el = (t, c) => { const e = document.createElement(t); e.className = c; e.style.position = 'absolute'; e.style.left = e.style.top = '0'; host.appendChild(e); return e; }, cv = (c, w, h) => { const e = el('canvas', c); e.width = w || 16; e.height = h || 16; return e; }, log = t => { if (window.Bridge && Bridge.log) Bridge.log(t); };
  const ask = (n, v) => { if (!me.edit && window.Bridge && Bridge[n]) Bridge[n](v); };
  host.style.cssText += ';position:relative;z-index:0;width:' + W + 'px;height:' + H + 'px;overflow:hidden';
  const underEl = cv('under'), wallEl = cv('wall'), reelEl = el('div', 'reel'), glEl = cv('gl'), baseEl = cv('base'), slowEl = cv('slow'), fastEl = cv('fast');
  const underV = Soft.view(underEl, false, true), wallV = Soft.view(wallEl, true, true), glV = Soft.view(glEl, true), baseV = Soft.view(baseEl), slowV = Soft.view(slowEl), fastV = Soft.view(fastEl), put = v => { if (v.push) v.push(); };
  const board = me.board = Board(host, me), TW = hud ? 40 : 104, TH = hud ? 16 : 20, tagEl = cv('tag', TW, TH), tagV = Soft.view(tagEl);
  reelEl.style.cssText = 'position:absolute;left:0;top:0;width:' + W + 'px;height:' + H + 'px;overflow:hidden;display:none'; wallV.style.width = W + 'px'; wallV.style.height = H + 'px'; wallV.style.display = glV.style.display = tagV.style.display = 'none'; tagV.style.zIndex = 60; tagV.style.left = hud ? '170px' : (W - TW) / 2 + 'px'; tagV.style.top = hud ? '58px' : '100px';
  const gb = baseEl.getContext('2d'), gs = slowEl.getContext('2d'), gf = fastEl.getContext('2d'); let car = null, dress = null, th = null, L = null, bg = 'none', slowKey = '', slowAt = 0, unit = '', ok = false, model = '', q = 1, half = false, cam = null, cuts = [], cutKey = '', themeKey = ''; const imgs = {};
  me.canvas = {base: baseEl, slow: slowEl, fast: fastEl, gl: glEl};
  const img = (src, f) => { if (imgs[src]) { if (imgs[src].ok) f(imgs[src]); else imgs[src].wait.push(f); return; } const i = new Image(); i.wait = [f]; imgs[src] = i; i.onload = () => { i.ok = true; i.wait.forEach(g => g(i)); }; i.onerror = () => { log('图片打不开 ' + src); i.wait.forEach(g => g(null)); }; i.src = base + src; };
  /* dials：主题自己的表也画；scenic：主题的背景要画 */
  const dials = () => !hud && bg === 'theme', scenic = () => dials() || !hud && bg === 'scene', pick = v => typeof v === 'function' ? v(D, me) : v, reel = () => scenic() && !!th && !!th.photo && me.set.photoSrc === 'list' && (me.set.mediaList || []).length > 0;

  /* ---- 图片、视频、地图、摄像头。车机上它们在网页底下，网页让出位置；编辑时画个样子代替 */
  const place = r => { const k = hud ? me.set.hudZoom || 1 : 1, dx = hud ? me.set.hudX || 0 : 0, dy = hud ? me.set.hudY || 0 : 0; return [Math.round((r.x - W / 2) * k + W / 2 + dx), Math.round((r.y - H / 2) * k + H / 2 + dy), Math.round(r.w * k), Math.round(r.h * k)]; }, solid = () => !hud && bg !== 'none';
  const deck = window.MediaDeck ? MediaDeck(which, base, {edit: me.edit, place, changed: () => { slowKey = ''; }}) : null; if (deck && document.addEventListener) document.addEventListener('visibilitychange', () => deck.pause(document.hidden || !!window.held));
  function syncMedia() {
    if (!deck) return; const l = board.all('media').map(o => Object.assign({host: o.box, z: o.i, solid: solid()}, o.q)); reelEl.style.display = reel() ? '' : 'none'; if (reel()) l.unshift({host: reelEl, x: 0, y: 0, w: W, h: H, z: -1, solid: true});
    deck.sync(l, me.set.mediaList || [], {sec: me.set.mediaSec, ver: me.set.mediaVer, dim: hud ? me.set.hudDim : 1, at: hud ? place({x: 0, y: 0, w: W, h: H}) : 0, paused: document.hidden || !!window.held});
  }
  const seat = {left: '左侧', right: '右侧', front: '前面', rear: '后面'}, camSay = {}; window.camState = (slot, t) => { camSay[slot] = t; }; let camKey = '', holeKey = '';
  function fake(o) {
    const k = o.q.k; o.fake = k === 'map' ? (g, w, h) => Factory.map(g, 0, 0, w, h, {heading: D.heading || 0, x: 0, y: D.run}) : (g, w, h) => { Factory.road(g, w, h, {run: D.run}, D.t); const f = Math.min(24, h * .12); P2.t(g, (seat[(o.q.p || {}).seat] || '左侧') + '摄像头', w / 2, h * .16, f, '#fff', {line: ['rgba(0,0,0,.6)', 4]}); };
  }
  function natives() {
    const maps = board.all('map'), cams = board.all('cam'), live = deck ? deck.live() : -1, films = board.all('media'); films.forEach((o, i) => { o.on = live >= 0 && live - (reel() ? 1 : 0) === i; });
    maps.forEach(o => { if (me.edit) { if (!o.fake) fake(o); o.stamp = '' + Math.floor(D.t); board.hint(o, ''); return; } o.on = me.mapOk; board.hint(o, me.mapOk ? '' : '还没有允许地图画面'); });
    cams.forEach((o, i) => { if (me.edit) { if (!o.fake) fake(o); o.stamp = '' + Math.floor(D.t * 2); return; } const s = camSay[i]; o.on = s === ''; board.hint(o, s == null ? (window.Bridge && Bridge.cam ? '正在打开摄像头' : '车机上才有摄像头') : s); });
    if (!me.edit) { const s = cams.length ? JSON.stringify(cams.map((o, i) => { const r = place(o.q), z = solid(); return {slot: i, seat: (o.q.p || {}).seat || 'left', x: r[0], y: r[1], w: r[2], h: r[3], opacity: z ? 100 : o.q.a, feather: z ? 0 : o.q.f, sides: o.q.fs || '', z: o.i}; })) : ''; if (s !== camKey) { camKey = s; for (const k in camSay) delete camSay[k]; ask('cam', s); } }
    const l = board.under(), w = me.mapped && me.window; if (w) l.unshift(Object.assign({i: -1, a: 100, f: 0, win: 1, r: w.round ? w.w / 2 : 18}, w)); return l;
  }
  /* 告诉外面地图铺在屏上的哪里、要中控屏的哪一块。HUD 可以整个挪动缩放，洞跟着走 */
  function hole() {
    const o = board.find('map'), r = o && o.on ? o.q : me.mapped ? me.window : null; let s = ''; if (r) { const p = place(r), z = solid(); s = JSON.stringify([p[0], p[1], p[2], p[3], o && (o.q.p || {}).part || me.set.mapPart || 'mid', z || r.a == null ? 100 : r.a, z ? 0 : r.f || 0, o ? o.i : -1, r.fs || '']); } if (s === holeKey) return; holeKey = s; ask('hole', s);
  }

  /* ---- 会动的背景。关了动效或者打不开时，底下那张不动的画还在 */
  let wall = null, wallOn = false, wallAt = 0, bootAt = 0, noWall = '', lag = 0, tired = false; const wallDef = () => !scenic() || !th || !th.wall || reel() ? null : pick(th.wall);
  const wallSize = () => { const k = Soft.three ? .5 : me.edit ? .4 : q < .8 ? .75 : 1; wall.size(W * k, H * k); };
  function wallSet() {
    const d = wallDef(), move = me.set.motion !== false && !tired; wallOn = false; lag = 0; me.wallError = tired ? '车机带不动。关掉再打开，可以重试' : noWall; if (d && move && !wall && !noWall) try { wall = Wall(wallEl, opt.gl); wall.back = wallSet; } catch (e) { me.wallError = noWall = e.message; log('背景动不了：' + e.message); }
    if (!d || !wall || !move) { wallV.style.display = 'none'; if (wall) wall.drop(); return; }
    wallSize(); wall.use(d, d.at != null ? base + d.at : base + ART + th.id + '/', bad => { if (bad) { wallV.style.display = 'none'; me.wallError = bad; log(bad); } else { wallOn = true; wallAt = 0; wallV.style.display = ''; } });
  }

  /* ---- 三维车 */
  function carOn(box, item, i) {
    if (!box) { glV.style.display = 'none'; me.box = null; return; } glV.style.display = ''; glV.style.left = box[0] + 'px'; glV.style.top = box[1] + 'px'; glV.style.width = box[2] + 'px'; glV.style.height = box[3] + 'px'; glV.style.borderRadius = (!item && th.car && th.car.radius || 0) + 'px'; glV.style.zIndex = item ? 10 + i : ''; Fade.css(glV, item); me.box = box; size();
    if (!car) { try { car = me.car = Car3D(glEl, {gl: opt.gl}); if (car) { dress = Wrap(car, base); car.onready = () => dress(me.set); } fetch(base + 'web/models/traffic.bin').then(r => r.arrayBuffer()).then(b => car.traffic(b)).catch(() => 0); } catch (e) { car = null; log('三维画面打不开：' + e.message); me.glError = e.message; } } load();
  }
  function size() { if (!me.box) return; const k = Soft.three ? (q < 1 ? .5 : 1) : me.edit ? .5 * me.fine * me.fine : q * (me.set.sharp || 1), w = Math.round(me.box[2] * k), h = Math.round(me.box[3] * k); if (glEl.width !== w || glEl.height !== h) { glEl.width = w; glEl.height = h; } }
  function load() { const id = me.set.car || 'tank400'; if (!car || model === id) return; model = id; const at = base + (id.slice(0, 3) === 'my.' ? 'cars/' + id.slice(3) + '/' : 'web/models/' + id + '/'); Promise.all([fetch(at + 'model.bin').then(r => r.arrayBuffer()), id.slice(0, 3) === 'my.' ? {} : fetch(at + 'template.json').then(r => r.json()).catch(() => ({}))]).then(r => { if (model === id) { car.load(r[0], r[1]); me.tpl = r[1]; } }).catch(e => log('车模打不开 ' + id + '：' + e.message)); }

  /* ---- 最底下一层：黑底、远景图或自选背景 */
  function under() {
    if (bg === 'black') { underV.style.display = ''; if (underEl.width !== W) { underEl.width = W; underEl.height = H; } const g = underEl.getContext('2d'); g.fillStyle = '#000'; g.fillRect(0, 0, W, H); cuts.forEach(n => Fade.cut(g, n, 0, 0)); put(underV); return; }
    const d = wallDef(), on = scenic() && (th.scene || th.under || th.photo && !reel() || d); underV.style.display = on ? '' : 'none'; if (!on) { underEl.width = underEl.height = 16; return; } underEl.width = W; underEl.height = H; const g = underEl.getContext('2d'), s = me.scene, w = me.window; if (th.under) th.under(g, D, me);
    if (s && d) { const k = Math.max(W / s.width, H / s.height) / (1 - 2 * (d.over == null ? .02 : d.over)); g.drawImage(s, (W - s.width * k) / 2, (H - s.height * k) / 2, s.width * k, s.height * k); } else if (s && th.scene && !dials()) { const k = Math.max(W / s.width, H / s.height); g.drawImage(s, (W - s.width * k) / 2, (H - s.height * k) * .5, s.width * k, s.height * k); } else if (s && th.scene) g.drawImage(s, th.scene.x, th.scene.y, th.scene.w || s.width, th.scene.h || s.height);
    cuts.forEach(n => { if (n.win && w.round) { g.save(); g.globalCompositeOperation = 'destination-out'; g.beginPath(); g.arc(w.x + w.w / 2, w.y + w.h / 2, w.w / 2, 0, TAU); g.fill(); g.restore(); } else Fade.cut(g, n, 0, 0); }); put(underV);
  }
  function dig() { const l = reel() ? cuts : []; reelEl.style.clipPath = l.length ? 'polygon(evenodd,0 0,' + W + 'px 0,' + W + 'px ' + H + 'px,0 ' + H + 'px,0 0' + l.map(m => ',' + [[m.x, m.y], [m.x, m.y + m.h], [m.x + m.w, m.y + m.h], [m.x + m.w, m.y], [m.x, m.y]].map(p => p[0] + 'px ' + p[1] + 'px').join() + ',0 0').join('') + ')' : ''; }

  /* ---- 换主题、换设置 */
  /* 刚投上和换主题时先藏起来（透出原厂画面），图片、车模、字体都好了再亮，不让人看到半成品。哪样坏了，等 4 秒也要亮 */
  let veil = 0; const light = () => { host.style.opacity = veil ? 0 : hud && me.set.hudDim || 1; };
  const full = () => document.fonts && document.fonts.status === 'loading' ? false : me.box && car && !car.ready && !me.mapped ? false : !scenic() ? true : wall && wallDef() && !wallOn && !me.wallError && me.set.motion !== false ? false : !(th.scene || th.photo && !reel() || wallDef()) || !!me.scene;
  const wipe = () => { gf.clearRect(0, 0, W, H); gs.clearRect(0, 0, W, H); put(fastV); put(slowV); slowKey = ''; };
  function dress3d() {
    const o = board.find('car3d'); if (o) { const q = o.q; carOn([q.x, q.y, q.w, q.h], q, o.i); if (!car) { board.hint(o, '三维画面打不开'); return; } const c = Parts.look(L.skin, (q.p || {}).c || L.c, hud), l = hud ? {style: 'holo', line: c.ac, fill: .9, sky: '#0a2a3a', hor: c.ac, gnd: '#04121a', keyDir: [-.4, .6, .6], g: [1, 0, 1, 0], c0: '#000000', c1: c.ac, fade: [5, 30, .5, 1], shadow: 0, other: '#ffffff', beam: '#000000', glow: .8, box: 1} : {sky: '#18222e', hor: '#3a4a5c', gnd: '#0d1218', g: [0, 0, 0, 0], ground: 0}; Object.assign(car.look, LOOK0, {mats: {}}, l); if (me.set.paint && !hud) car.look.paint = me.set.paint; car.props(null); return; }
    const t = dials() && th.car, t0 = th; carOn(t && pick(th.car.box)); if (!car || !t) return; Object.assign(car.look, LOOK0, {mats: {}}, th.car.look || {}); if (me.set.paint && !(th.car.look || {}).paint) car.look.paint = me.set.paint; car.props(null); if (th.props) img(ART + th.id + '/' + (th.props.src || 'props.webp'), i => { if (i && t0 === th && dials() && !board.find('car3d')) car.props(th.props, i); });
  }
  me.use = function () {
    const id = THEMES[me.set.theme] ? me.set.theme : Object.keys(THEMES)[0]; L = Templates.now(which, me.set); bg = hud ? 'none' : L ? L.bg : 'theme'; board.set(L);
    const s = me.set, k = hud ? 'hud' : JSON.stringify([id, bg, s.photo, s.photoSrc, s.photoSkin, s.photoFx, s.wallDim, s.motion, s.clusterNav, reel()]), fresh = k !== themeKey; me.id = hud ? s.hud : id; me.layout = L; slowKey = '';
    if (fresh) { const first = !themeKey; if (!opt.now && !me.edit) { veil = performance.now(); host.style.transition = 'none'; light(); } themeKey = k; th = me.th = hud ? {} : THEMES[id]; cam = null; me.scene = null; cuts = []; cutKey = ''; ok = false; retheme(first); }
    dress3d(); syncMedia();
  };
  function retheme() {
    const t0 = th, d = dials(); for (const [e, v] of [[baseEl, baseV], [slowEl, slowV], [fastEl, fastV]]) { v.style.display = d ? '' : 'none'; if (d && e.width !== W || !d && e.width !== 16) { e.width = d ? W : 16; e.height = d ? H : 16; } } if (hud) { ok = true; me.repaint = () => 0; return; }
    wipe(); me.window = pick(th.window); under(); wallSet(); dig(); const wd = wallDef();
    if (scenic()) { if (th.scene || wd && !th.photo) img(ART + th.id + '/' + (wd ? wd.pic : th.scene.src || 'scene.webp'), i => { if (th === t0) { me.scene = i; under(); } }); if (th.photo) img(me.set.photo ? 'photo?v=' + me.set.photo : ART + 'photo/scene.webp', i => { if (th === t0) { me.scene = i; under(); } }); }
    if (!d) { ok = true; me.repaint = () => 0; return; }
    const dim = th.wall ? me.set.wallDim || 0 : 0, paint = f => { gb.clearRect(0, 0, W, H); if (dim) { gb.fillStyle = 'rgba(0,0,0,' + dim + ')'; gb.fillRect(0, 0, W, H); const w = me.mapped && me.window; if (w) gb.clearRect(w.x, w.y, w.w, w.h); } if (f) gb.drawImage(f, 0, 0, W, H); if (th.base) { gb.save(); th.base(gb, D, me); gb.restore(); } cuts.forEach(n => { if (!n.win) Fade.cut(gb, n, 0, 0); }); put(baseV); ok = true; unit = D.pw.id; me.repaint = () => paint(f); };
    if (th.frame) img(ART + th.id + '/' + th.frame, i => { if (th === t0) paint(i); }); else paint(null);
  }
  /* 字体用到了才装。装好以前写的字是系统字体，装好后重画一遍 */
  if (document.fonts && document.fonts.addEventListener) document.fonts.addEventListener('loadingdone', () => { P2.flush(); slowKey = ''; board.flush(); if (ok) me.repaint(); });
  const LOOK0 = {style: 'real', sky: '#8fa6bd', hor: '#d9e2ea', gnd: '#4a4d50', key: '#ffffff', keyDir: [-.45, .75, .35], box: 1.5, exposure: 1, ground: 1, g: [0, 0, 1, 0], c0: '#22262b', c1: '#ffffff', c2: '#33383e', fade: [6, 16, 1, 1], shadow: 1, reflect: 0, line: '#58e0ff', fill: 1, stripe: null, paint: null, outline: 0, glow: 1, beam: '#fff1da', bg: null, other: null};
  let given = null, text = ''; me.config = function (s) {
    if (s === given && th) return; given = s; const n = JSON.stringify(s); if (n === text && th) return; text = n; if (me.set.motion === false) tired = false; me.set = s; if (dress) dress(s);
    if (hud) { host.style.transformOrigin = '50% 50%'; host.style.transform = 'translate(' + (s.hudX || 0) + 'px,' + (s.hudY || 0) + 'px) scale(' + (s.hudZoom || 1) + ')'; light(); holeKey = camKey = ''; } me.use();
  };

  /* ---- 镜头：行驶时跟在车后，停下来绕着看，开了哪扇门就转到哪边 */
  const SIDE = {doorFL: -2.25, doorRL: -.95, doorFR: 2.25, doorRR: .95, tail: .5, hood: 2.75}, HOLO = {cam: {drive: {pitch: .17, dist: 13.5, at: [0, 1, -3], fov: .54, hor: .26}, park: {pitch: .12, hor: .3}}};
  function shoot(dt) {
    const o = board.find('car3d'), tc = o ? hud ? HOLO : {} : th.car || {}, c = tc.cam || {}, open = Object.keys(D.doors).filter(k => D.doors[k]), rough = me.rough = D.off && D.real < (me.rough ? 48 : 40);
    let v = D.gear === 'P' || D.gear == null || D.anyOpen && D.real < 4 ? 'park' : rough ? 'trail' : 'drive'; if (tc.only) v = tc.only; const want = o && (o.q.p || {}).s; if (want) v = want; if (me.force) v = me.force; me.view = v;
    let to; if (v === 'park') { me.orbit += dt * .22; const y = open.length ? SIDE[open[0]] + Math.sin(D.t * .35) * .12 : me.orbit; to = Object.assign({yaw: y, pitch: .08, dist: 13, at: [0, .95, 0], hor: .44}, c.park || {}); if (c.park && c.park.fix != null) to.yaw = c.park.fix; }
    else if (v === 'trail') to = Object.assign({yaw: .62 + Math.sin(D.t * .12) * .25, pitch: .08, dist: 13, at: [0, .95, 0], hor: .44}, c.park || {}, c.trail || {});
    else { const k = Math.min(1, D.real / 120); to = Object.assign({yaw: 0, pitch: .2, dist: 9.4, at: [0, 1, -3.2], fov: .62}, c.drive || {}); to.dist += k * 1.6; to.yaw += -D.steerF * .0009 + (D.turnL ? -.05 : 0) + (D.turnR ? .05 : 0); }
    /* 自动取景：近处的车轮不出窗口下沿，车身横过来也放得下 */
    if (v !== 'drive' && !(c.park && c.park.fov)) { const w = me.box[2] / me.box[3], dn = to.dist * Math.cos(to.pitch) - 2.5, h = to.at[1] + to.dist * Math.sin(to.pitch) + (to.gap || .2), a = h / (1 - to.hor) / dn, b = (to.wide || 6.3) / w / to.dist; to.fov = 2 * Math.atan(Math.max(a, b) / 2); }
    if (!cam) cam = JSON.parse(JSON.stringify(to)); const f = 1 - Math.exp(-dt / .55); let e = ((to.yaw - cam.yaw + Math.PI) % TAU + TAU) % TAU - Math.PI; cam.yaw += e * f; for (const k of ['pitch', 'dist', 'fov']) cam[k] += (to[k] - cam[k]) * f; cam.at = cam.at.map((x, i) => x + ((to.at[i] || 0) - x) * f); const hz = to.hor == null ? null : to.hor; cam.hor = hz == null ? null : cam.hor == null ? hz : cam.hor + (hz - cam.hor) * f; cam.sx = to.sx || 0; cam.sy = to.sy || 0;
    Object.assign(car.cam, cam);
  }
  function drive3d(dt) {
    const go = me.view === 'drive'; for (const k in D.open) car.open[k] = D.open[k]; for (const k in D.lamp) car.lamp[k] = D.lamp[k]; car.steer = -D.steerF / 15.5 * RAD; car.run = D.run; car.spin = D.run / .405; car.curve = D.lane.curve; car.laneL = go ? D.lane.l : 0; car.laneR = go ? D.lane.r : 0; car.clear = !go; car.others = go ? D.cars.map(c => ({x: c.x + D.lane.curve * c.z * c.z, z: -c.z - (c.kind === 1 ? 2.1 : 0), a: c.a, truck: c.kind === 1, brake: 0, yaw: -Math.atan(2 * D.lane.curve * c.z)})) : [];
    car.pose(D, go); car.heave = D.real > 1 ? Math.sin(D.t * 9) * .003 * Math.min(1, D.real / 60) + (D.off ? Math.sin(D.t * 5.3) * .012 * Math.min(1, D.real / 15) : 0) : 0;
    car.lock.F = D.lockF ? 1 : 0; car.lock.C = D.lockC ? 1 : 0; car.lock.R = D.lockR ? 1 : 0; car.drive.engine = D.engOn ? .8 + .2 * Math.sin(D.t * 12) : 0; car.drive.motor = D.pwr != null ? Math.min(1, Math.abs(D.pwr) / 60) : 0;
    car.wheelTint = [0, 1, 2, 3].map(i => D.tyre[i].bad ? [1.4 * (.6 + .4 * Math.sin(D.t * 6)), .08, .04] : null); shoot(dt); const o = board.find('car3d'); if (!o && th.car && th.car.each) th.car.each(car, D, me); car.draw(D.t);
    const b = me.box, i = o ? o.i : -1, l = cuts.filter(n => n.i > i && !n.win); if (l.length) car.dig(l.map(n => [(n.x - b[0]) / b[2], (n.y - b[1]) / b[3], (n.x + n.w - b[0]) / b[2], (n.y + n.h - b[1]) / b[3]]));
  }
  /* 主题里的导航窗口要不要换成地图画面。排法里另外摆了地图组件，就用那个 */
  me.map = () => dials() && me.set.clusterNav === 'map' && me.mapOk && th && th.window && !board.find('map') ? me.window : null;
  /* 转向提示：设置里没关，而且真的有导航数据。倒车时换成后方距离 */
  const back = {on: true, icon: 'rear', dist: 0, road: ''}, rear = () => { if (!D.revs || D.rear == null) return null; back.dist = D.rear / 100; back.road = D.rear < 50 ? '太近了' : '后方'; return back; };
  me.nav = () => rear() || (me.set.clusterNav !== 'off' && D.nav.on ? D.nav : null); const forParts = Object.create(me); forParts.nav = () => rear() || (D.nav.on ? D.nav : null); board.stage = forParts;
  const fast = g => { g.clearRect(0, 0, W, H); if (th.fast) { g.save(); th.fast(g, D, me); g.restore(); } cuts.forEach(n => { if (!n.win) Fade.cut(g, n, 0, 0); }); };
  let ticks = 0, busy = 0, n3 = 0, ft = 0, drawn = 0, dtc = 0, good = 0, calm = 0, tag = '';
  me.frame = function () {
    const t0 = performance.now(); ticks++; pace(t0); dtc += D.dt; if (!th || !ok) return;
    /* HUD、编辑时和停着的时候，一秒画 30 次就够 */
    if (!opt.now && !veil && me.boot >= 1 && (hud || me.edit || D.park && !D.anyOpen) && t0 - drawn < 28) return; drawn = t0; const dt = Math.min(.1, dtc); dtc = 0;
    if (unit !== D.pw.id && dials()) me.repaint(); const mapped = !!me.map(); if (mapped !== me.mapped) { me.mapped = mapped; glV.style.visibility = mapped && !board.find('car3d') ? 'hidden' : ''; cutKey = null; }
    const l = natives(), k = JSON.stringify(l.map(n => [n.i, n.x, n.y, n.w, n.h, n.a, n.f, n.fs])); if (k !== cutKey) { cutKey = k; cuts = l; if (!hud) under(); dig(); wallAt = 0; if (dials()) me.repaint(); slowKey = ''; } hole();
    n3++; if (car && car.ready && me.box && (!me.mapped || board.find('car3d')) && !(half && n3 & 1)) { drive3d(half ? dt * 2 : dt); put(glV); }
    if (wallOn && t0 - wallAt >= (Soft.three ? 62 : me.edit ? 60 : q < .9 ? 46 : 30)) { const s = Live.step || Math.min(.1, wallAt ? (t0 - wallAt) / 1000 : .033); wallAt = t0; if (Live.at != null) wall.clock(Live.at); wall.draw(D, s, {holes: cuts.slice(0, 4), intro: me.boot, car: !board.find('car3d')}); put(wallV); }
    if (dials()) {
      const k = (th.key || P2.key)(D, me) + '|' + me.view + '|' + me.mapped; if (k !== slowKey || t0 - slowAt > 1000) { slowKey = k; slowAt = t0; gs.clearRect(0, 0, W, H); if (th.slow) { gs.save(); th.slow(gs, D, me); gs.restore(); } warm(gs); cuts.forEach(n => { if (!n.win) Fade.cut(gs, n, 0, 0); }); put(slowV); }
      if (fastV.each) fastV.each(fast); else { fast(gf); put(fastV); }
    }
    board.frame(D, t0); label();
    /* 亮起来的头一秒多：背景从左到右亮，表走一个来回。写出来的数不跟着走 */
    me.boot = opt.now || me.edit || !bootAt ? 1 : Math.min(1, (t0 - bootAt) / 1700); me.sweep = me.boot < 1 ? Math.sin(Math.PI * me.boot) : 0; if (veil) me.boot = 0; if (veil && (full() || t0 - veil > 4000)) { veil = 0; bootAt = t0; host.style.transition = 'opacity .3s'; light(); }
    busy += performance.now() - t0;
  };
  /* 每秒看一次快慢。先让三维车隔一帧画，再降清晰度；好几秒都很顺才慢慢升回去，免得来回跳 */
  function pace(t0) {
    if (t0 - ft <= 1000) return; me.fps = Math.round(ticks * 1000 / (t0 - ft)); me.cost = busy / ticks; ticks = 0; busy = 0; const first = !ft; ft = t0; me.q = q; me.half = half; if (first || document.hidden || opt.now || me.edit || !(car && me.box || wallOn)) return; const was = q;
    if (me.fps < 45) { good = 0; if (car && me.box && !half) half = true; else if (q > .7) q = Math.max(.7, +(q - .1).toFixed(2)); calm = 20; } else if (calm > 0) calm--; else if (me.fps > 54 && ++good > 4) { good = 0; if (q < 1) q = Math.min(1, +(q + .1).toFixed(2)); else half = false; calm = 8; }
    if (q !== was) { size(); if (wallOn) wallSize(); }
    /* 降到最低了还是慢，而且一直慢：背景别动了，把力气留给车速和指针。重新打开“背景动起来”再试 */
    lag = wallOn && q <= .7 && me.fps < 20 ? lag + 1 : 0; if (lag > 5) { tired = true; log('背景动起来太慢，一秒 ' + me.fps + ' 帧，换成不动的'); wallSet(); }
  }
  /* 主题上：方向盘加热开着时亮一个小标 */
  function warm(g) { if (!D.steerHeat || th.partial && me.mapped) return; const x = th.partial ? 666 : 1326, y = th.partial ? 510 : 586; P2.pill(g, x, y, 84, 28, 'rgba(18,14,10,.78)', 'rgba(255,154,46,.78)', 1.4, 14); P2.icon(g, 'steerHeat', x - 26, y, 18, '#ff9a2e'); P2.t(g, '加热', x + 12, y + 1, 15, '#ffd7a3'); }
  function label() { const t = me.edit || opt.quiet ? '' : D.demo ? '演示数据' : !D.live && Live.mode && !hud ? '没有实车数据' : ''; if (t === tag) return; tag = t; tagV.style.display = t ? '' : 'none'; if (!t) return; const g = tagEl.getContext('2d'); g.clearRect(0, 0, TW, TH); P2.rr(g, 0, 0, TW, TH, TH / 2); g.fillStyle = D.demo ? 'rgba(255,170,30,.94)' : 'rgba(20,26,33,.8)'; g.fill(); P2.t(g, hud ? '演示' : t, TW / 2, TH / 2 + 1, hud ? 12 : 14, D.demo ? '#231500' : 'rgba(255,255,255,.75)'); put(tagV); }
  return me;
}
