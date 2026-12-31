/* 中控页。左边是能转能放大的三维车，右边选主题、投屏、导航和车型。 */
'use strict';
const $ = s => document.querySelector(s), D = Live.D, TAU = Math.PI * 2, RAD = Math.PI / 180, esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;'}[c]));
const qTab = (location.search.match(/[?&]tab=(cluster|hud|nav|car|cam|files|sys|about)\b/) || [])[1];
let S = null, tab = qTab || 'cluster', waits = {}, askN = 0;
/* 找核心办事。车机里走 Bridge，仿真器里走本机 HTTP */
window.got = (n, r) => { const w = waits[n]; delete waits[n]; if (w) r && r.error ? w[1](r) : w[0](r); };
const call = o => new Promise((ok, no) => { if (window.Bridge && Bridge.ask) { waits[++askN] = [ok, no]; Bridge.ask(askN, JSON.stringify(o)); } else fetch('/call', {method: 'POST', body: JSON.stringify(o)}).then(r => r.json()).then(r => r && r.error ? no(r) : ok(r)).catch(() => no({error: '应用没有在运行'})); });
const say = t => { const e = $('#say'); e.textContent = t; e.className = 'on'; clearTimeout(say.t); say.t = setTimeout(() => e.className = '', 3600); }, run = (o, t) => call(o).then(r => { if (t) say(t); poll(); return r; }, e => { say(e.error); poll(); return null; });
const keys = (r, list, end) => { r.innerHTML = ''; for (const q of list) { const b = document.createElement('button'); b.textContent = q[0]; if (q[2]) b.className = q[2]; b.onclick = () => { end(); if (q[1]) q[1](); }; r.appendChild(b); } };
const ask = (h, p, list) => { $('#ask h2').textContent = h; $('#ask p').textContent = p; keys($('#ask .r'), list, () => $('#ask').className = 'ask'); $('#ask').className = 'ask on'; };
/* 要打字的框，靠上放，键盘挡不住。fn 返回一个 Promise 就等它做成了再关 */
const type = (h, v, hint, fn, long) => {
  const e = document.createElement(long ? 'textarea' : 'input'), off = () => { e.blur(); $('#type').className = 'ask'; }, ok = () => { const s = e.value.trim(); if (!s && !long) return; Promise.resolve(fn(s)).then(off, x => say(x.error)); };
  $('#type h2').textContent = h; e.value = v; e.placeholder = hint; e.maxLength = long ? 500 : 120; const t = $('#type .t'); t.innerHTML = ''; t.appendChild(e); if (!long) e.onkeydown = q => { if (q.key === 'Enter') ok(); };
  const r = $('#type .r'); r.innerHTML = ''; [['取消', off, ''], ['好了', ok, 'go']].forEach(q => { const b = document.createElement('button'); b.textContent = q[0]; b.className = q[2]; b.onclick = q[1]; r.appendChild(b); }); $('#type').className = 'ask on'; e.focus(); if (!long) { const dot = v.lastIndexOf('.'); e.setSelectionRange(0, dot > 0 ? dot : v.length); }
};
/* 刚改的还没生效时，画面那边推来的是旧值，先不听它的 */
let fresh = 0; const web = set => { S.set = Object.assign({}, S.set, set); draw(); fresh++; return run({act: 'web', set}).then(r => { setTimeout(() => fresh--, 400); return r; }); };

/* ---------------------------------------------------------------- 主题、车、颜色 */
/* 最后一格：1 是背景会动的，其余带三维车。顺序和名字要和 Looks.java 里一样 */
const THEMES = [['titan', '出击', '机甲迎着强光，踩得越深越亮', '#7fe9ff', 1], ['rouge', '红夜', '湿地面映着红灯，刹车时尾灯跟着亮', '#ff3b5c', 1], ['rider', '夜骑', '雨夜霓虹，车越快雨越斜', '#25d8ff', 1], ['photo', '自选背景', '自己的图片、短视频', '#7cd4ff', 1],
  ['offroad', '越野', '铸铝表圈、戈壁黄昏，带坡度和三把锁', '#ff9a2e'], ['cat', '萌猫', '软陶表盘，猫脸会眨眼、看路，动力越大脸越红', '#ff9fb6'], ['race', '赛道', '一排功率灯、大挡位，带 G 值和零百计时', '#ff3a2c'], ['gt', '跑车', '碳纤维面板，中间一只黄色大表', '#ffd21f'], ['mecha', '机甲', '装甲板和六角仪表，窗口里是全息投影的车', '#5fe6ff'], ['neon', '霓虹', '雨夜街道，灯管表圈', '#ff4fd0'],
  ['jade', '国风', '玉盘鎏金、水墨远山，挡位用毛笔字', '#53c096'], ['retro', '复古', '胡桃木、镀铬表圈，滚轮里程表', '#d9ab58'], ['swiss', '平面', '大字和色块，最清楚，也最省性能', '#ff5040'], ['stock', '原厂加 3D', '原厂仪表全部保留，只在中间加一块', '#4aa8ff']];
const HUDS = [['clean', '清晰', '白字蓝线，信息最全'], ['mini', '极简', '只留车速、挡位和转向'], ['race', '赛道', '一排功率灯，斜体大字'], ['mecha', '机甲', '六角框、青色线条'], ['cat', '萌猫', '圆圆的字，旁边有只猫'], ['jade', '国风', '金字、毛笔挡位'], ['trail', '越野', '坡度、侧倾和三把锁']];
const HUD_ITEMS = [['nav', '转向提示'], ['map', '地图画面'], ['gear', '挡位'], ['energy', '油量电量'], ['power', '动力/转速'], ['speed', '车速'], ['info', '行车信息'], ['offroad', '越野姿态'], ['status', '续航告警'], ['turn', '转向灯'], ['heat', '加热空调'], ['tyre', '四轮胎压'], ['media', '图片/视频']];
const CLUSTER_ITEMS = [['speed', '车速'], ['power', '动力/转速'], ['gear', '挡位模式'], ['energy', '油量电量'], ['media', '图片/视频'], ['car3d', '3D 车模'], ['map', '地图画面'], ['nav', '转向提示'], ['offroad', '越野姿态'], ['tyre', '四轮胎压'], ['info', '行车信息'], ['status', '续航告警'], ['turn', '转向灯'], ['heat', '加热空调'], ['clock', '大时钟']];
const DEF_ZONES = 'heat:28,8,64,22;power:136,8,208,20;nav:28,36,86,156;gear:363,36,76,46;energy:363,86,76,106;status:48,200,386,26';
const DEF_CZONES = 'media:620,136,676,344;status:620,490,676,86';
const ZCFG = {
  cluster: {cKey: 'clusterCustom', zKey: 'clusterZones', W: 1920, H: 720, cw: 960, ch: 360, minW: 120, minH: 72, max: 10, snap: 10, def: DEF_CZONES, items: CLUSTER_ITEMS,
    title: '仪表自定义手绘区域（车机与手机同步）', sub: '透明底层叠加，默认无边框且避开原厂表盘/顶灯；媒体区始终在最底层，数据组件可叠放其上', reset: '避让原厂预设'},
  hud: {cKey: 'hudCustom', zKey: 'hudZones', W: 480, H: 240, cw: 960, ch: 480, minW: 28, minH: 18, max: 8, snap: 2, def: DEF_ZONES, items: HUD_ITEMS,
    title: 'HUD 自定义手绘区域（车机与手机同步）', sub: '默认无边框且位于原厂 HUD 之下，媒体区在最底层，空白区完全透出原厂画面', reset: '避让原厂预设'}
};
const zName = (kind, id) => { const list = (ZCFG[kind] || ZCFG.hud).items; for (let i = 0; i < list.length; i++) if (list[i][0] === id) return list[i][1]; return id; };
function parseZones(kind, raw) {
  const cfg = ZCFG[kind] || ZCFG.hud, s = raw == null ? cfg.def : '' + raw, out = []; if (!s) return out;
  s.split(';').forEach(p => {
    const k = p.indexOf(':'); if (k <= 0 || out.length >= cfg.max) return;
    const a = p.slice(k + 1).split(','); if (a.length !== 4 && a.length !== 6) return;
    const w = Math.max(cfg.minW, Math.min(cfg.W, Math.round(+a[2] || cfg.minW))), h = Math.max(cfg.minH, Math.min(cfg.H, Math.round(+a[3] || cfg.minH)));
    const x = Math.max(0, Math.min(cfg.W - w, Math.round(+a[0] || 0))), y = Math.max(0, Math.min(cfg.H - h, Math.round(+a[1] || 0)));
    out.push({what: p.slice(0, k), x: x, y: y, w: w, h: h, opacity: a.length === 6 ? +a[4] : 100, feather: +a[5] || 0});
  });
  return out;
}
const fmtZones = (kind, l) => l.slice(0, (ZCFG[kind] || ZCFG.hud).max).map(z => z.what + ':' + Math.round(z.x) + ',' + Math.round(z.y) + ',' + Math.round(z.w) + ',' + Math.round(z.h)
  + ((z.opacity == null || z.opacity === 100) && !z.feather ? '' : ',' + (z.opacity == null ? 100 : z.opacity) + ',' + (z.feather || 0))).join(';');
const zState = {cluster: {sel: 0, add: 0, edit: true}, hud: {sel: 0, add: 0, edit: false}}; let zDrag = null, zTimer = 0;
const fmtSize = n => n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : n >= 1024 ? Math.round(n / 1024) + ' KB' : n + ' B';
const PAINT = [['', '#e9ebee', '跟车型'], ['#f1f2f3', '#f1f2f3', '白'], ['#17191b', '#17191b', '黑'], ['#8b9197', '#8b9197', '灰'], ['#4a5a48', '#4a5a48', '军绿'], ['#b9a27a', '#b9a27a', '沙'], ['#2c4a6e', '#2c4a6e', '蓝'], ['#8e1f1c', '#8e1f1c', '红'], ['#d9731f', '#d9731f', '橙'], ['#e8b7c4', '#e8b7c4', '粉']];
/* 车衣怎么贴，名字和 Looks.java 里一样 */
const SKINS = [['', '原色 / 自选图'], ['ridge', '山脊等高线'], ['rally', '落日拉力'], ['dune', '荒漠迷彩'], ['aurora', '极光']];
const WRAPS = [['full', '整车'], ['tile', '平铺'], ['door', '车门'], ['hood', '机盖']];
let CARS = [{id: 'tank400'}, {id: 'suv'}], MINE = [];
const tplOf = {}; for (const c of CARS) fetch('/web/models/' + c.id + '/template.json').then(r => r.json()).then(t => { tplOf[c.id] = t; draw(); }).catch(() => 0);
const carName = id => tplOf[id] && tplOf[id].name || (id.slice(0, 3) === 'my.' ? id.slice(3) : id);

/* ---------------------------------------------------------------- 右边 */
const TABS = [['cluster', '仪表'], ['hud', 'HUD'], ['nav', '导航'], ['car', '车辆'], ['cam', '摄像头'], ['files', '文件'], ['sys', '系统'], ['about', '关于']];
$('#tabs').innerHTML = TABS.map(t => '<button data-t=' + t[0] + '>' + t[1] + '</button>').join(''); $('#tabs').onclick = e => { const t = e.target.dataset.t; if (t) { if (t !== tab) { zState.hud.edit = false; zState.hud.add = 0; } tab = t; if (t === 'car') cars(); if (t === 'files') filesIn(); $('#body').scrollTop = 0; draw(); } };
const sw = (k, on) => '<div class="sw' + (on ? ' on' : '') + '" data-sw="' + k + '"></div>', seg = (k, v, l) => '<div class=seg>' + l.map(q => '<button data-seg="' + k + '" data-v="' + q[0] + '"' + (q[0] === v ? ' class=on' : '') + '>' + q[1] + '</button>').join('') + '</div>';
const LEAVE = t => '<div class=line><div class=x>离开本应用时收回画面<small>' + (t || (S.fgOnly ? '回到本应用时自动投回去' : '切到别的应用，画面也留着')) + '</small></div>' + sw('fgOnly', S.fgOnly) + '</div>';
const out = id => S && S.outs.filter(o => o.id === id)[0] || {state: 'off'};
function shot(id) {
  const o = out(id), n = o.name || id; let t, b, more = ''; if (o.state === 'on') { t = '正在显示'; b = '<button data-do=stop data-o=' + id + '>收回</button>'; more = LEAVE(); } else if (o.state === 'trial') { t = '画面正常吗？' + Math.max(0, Math.ceil(o.left / 1000)) + ' 秒后自动收回'; b = '<button data-do=stop data-o=' + id + '>不正常</button><button class=go data-do=confirm data-o=' + id + '>正常，保留</button>'; }
  else if (o.state === 'locked') { t = '锁住了：' + esc(o.lock); b = '<button data-do=unlock data-o=' + id + '>解锁</button>'; } else { t = o.pick < 0 ? '没有找到这块屏' : '现在是原厂画面'; b = '<button data-do=restore data-o=' + id + '>清掉残影</button><button class=go data-do=project data-o=' + id + (o.pick < 0 ? ' disabled' : '') + '>投到' + n + '</button>'; }
  return '<div class=box><div class=line><div class=x><b>' + n + '</b><small>' + t + '</small></div>' + b + '</div>' + more + '</div>';
}
const card = (k, q, on, dir) => '<div class="card' + (on ? ' on' : '') + '" data-card=' + k + ' data-v=' + q[0] + '><img src="/web/art/thumb/' + dir + q[0] + '.webp" alt=""><div class=n>' + q[1] + '<small>' + q[2] + '</small></div></div>', rng = (k, t, a, b, s, v, f) => '<div class=line><label class=k>' + t + '</label><input type=range data-r=' + k + ' min=' + a + ' max=' + b + ' step=' + s + ' value=' + v + '><output>' + f(v) + '</output></div>';
const FMT = {wallDim: v => v > 0 ? Math.round(v * 100) + '%' : '不压', hudX: v => (v > 0 ? '右 ' : v < 0 ? '左 ' : '') + Math.abs(v), hudY: v => (v > 0 ? '下 ' : v < 0 ? '上 ' : '') + Math.abs(v), hudZoom: v => Math.round(v * 100) + '%', hudDim: v => Math.round(v * 100) + '%', wrapSize: v => Math.round(v * 100) + '%', wrapX: v => side(v, S.set.wrapHow === 'hood' ? ['左 ', '右 '] : ['前 ', '后 ']), wrapY: v => side(v, S.set.wrapHow === 'hood' ? ['后 ', '前 '] : ['上 ', '下 '])};
const side = (v, n) => (v > 0 ? n[1] : v < 0 ? n[0] : '') + Math.round(Math.abs(v) * 100);
/* 旧版画法用的是另一套主题 */
const scr = o => { const p = out(o).pick, q = (S.screens || []).filter(x => x.id === p)[0]; return q ? '屏 ' + q.id + '，' + q.w + '×' + q.h : '没有找到'; };
const OLD = () => S.draw === 'old' ? '<div class=box><div class=line><div class=x>现在是旧版画法<small>旧版的主题在“采集和调试”里换，下面这些用不上</small></div><button data-do=tools>打开</button></div></div>' : '';
function zoneBox(kind, s) {
  const cfg = ZCFG[kind], st = zState[kind], on = !!s[cfg.cKey], zs = parseZones(kind, s[cfg.zKey]);
  if (st.sel >= zs.length) st.sel = Math.max(0, zs.length - 1);
  const cur = zs[st.sel];
  const editing = st.edit && (kind !== 'hud' || S.parked !== false);
  const switcher = kind === 'hud' ? '<button data-zkind=hud data-zdo=edit' + (S.parked === false ? ' disabled' : '') + '>' + (editing ? '完成编辑' : '编辑区域') + '</button>' : '';
  if (on && !editing) return '<div class=box style="margin-top:18px"><div class=line><div class=x><b>HUD 手绘区域 · 只读</b><small>滑动不会改动布局。停稳后可编辑区域或恢复模板。</small></div>' + switcher + sw(cfg.cKey, true) + '</div><canvas id=zonePad data-zkind=hud class=hpad style="pointer-events:none;touch-action:pan-y" width=960 height=480></canvas></div>';
  const slider = (k, label, max) => '<div class=line><label class=k>' + label + '</label><input type=range data-zprop=' + k + ' data-zkind=' + kind + ' min=0 max=' + max + ' step=1 value=' + cur[k] + '><span>' + cur[k] + '%</span></div>';
  if (!on) return '<div class=box style="margin-top:18px"><div class=line><div class=x><b>' + cfg.title + '</b><small>' + cfg.sub + '</small></div>' + sw(cfg.cKey, false) + '</div></div>';
  return '<div class=box style="margin-top:18px"><div class=line><div class=x><b>' + cfg.title + '</b><small>' + (st.add ? '请在下方画布按住拖动，画出一个新区域…' : '空白处拖动新建区域；点选区域后可拖动移位或拉四角调大小（最多 ' + cfg.max + ' 个）') + '</small></div>' + switcher + sw(cfg.cKey, true) + '</div>'
    + '<canvas id=zonePad data-zkind=' + kind + ' class=hpad width=' + cfg.cw + ' height=' + cfg.ch + '></canvas>'
    + '<div class=zbar><button data-zkind=' + kind + ' data-zdo=add' + (st.add ? ' class=on' : '') + (zs.length >= cfg.max ? ' disabled' : '') + '>' + (st.add ? '正在画新区域…' : '+ 画新区域') + '</button>'
    + (cur ? '<button class=bad data-zkind=' + kind + ' data-zdo=del>删除区域 ' + (st.sel + 1) + '</button>' : '')
    + '<button data-zkind=' + kind + ' data-zdo=frame' + (s.zoneFrame ? ' class=on' : '') + '>' + (s.zoneFrame ? '边框：开' : '边框：无') + '</button>'
    + '<button data-zkind=' + kind + ' data-zdo=reset>恢复模板</button><button data-zkind=' + kind + ' data-zdo=clear>清空重画</button></div>'
    + (zs.length ? '<div class=zbar style="margin-top:10px">' + zs.map((z, i) => '<button data-zkind=' + kind + ' data-zsel=' + i + (i === st.sel ? ' class=on' : '') + '>' + (i + 1) + ' · ' + esc(zName(kind, z.what)) + '</button>').join('') + '</div>' : '<p style="margin-top:12px">当前没有区域，直接在上方画布按住拖出一个框即可。</p>')
    + (cur ? slider('opacity', '不透明度', 100) + slider('feather', '边缘羽化', 50) + '<h3 style="margin-top:16px">区域 ' + (st.sel + 1) + ' 显示什么　<small style="color:var(--dm);font-weight:400">(' + cur.x + ',' + cur.y + '　' + cur.w + '×' + cur.h + ')</small></h3><div class=zgrid>' + cfg.items.map(q => '<button data-zkind=' + kind + ' data-zwhat=' + q[0] + (cur.what === q[0] ? ' class=on' : '') + '>' + q[1] + '</button>').join('') + '</div>' : '')
    + '</div>';
}
/* 背景会动的主题才有的设置。自选背景多几样：图从哪来、上面加什么、用哪套表 */
function wallBox(s) {
  const th = THEMES.filter(q => q[0] === s.theme)[0], own = s.theme === 'photo', list = own && s.photoSrc === 'list'; if (!th || !th[4] || s.clusterCustom) return '';
  return '<div class=box style="margin-top:18px">' + (own ? '<h3>背景用什么</h3>' + seg('photoSrc', s.photoSrc || 'one', [['one', '一张图片'], ['list', '图片视频轮播']]) + (list ? (S.media || []).length ? '' : '<p style="margin-top:14px">下面还没有添加图片或视频，先显示那一张图片。</p>' : '<div class=line style="margin-top:12px"><div class=x>图片<small>' + (s.photo ? '已经选了一张' : '还没有选，先用自带的') + '</small></div><button data-do=photo>选图片</button></div><h3 style="margin-top:20px">图上加什么</h3>' + seg('photoFx', s.photoFx || 'dust', [['none', '不加'], ['dust', '光点'], ['rain', '雨'], ['snow', '雪']])) + '<h3 style="margin-top:20px">表的样式</h3>' + seg('photoSkin', s.photoSkin || 'dial', [['dial', '圆表'], ['armor', '机甲框'], ['ring', '红圈表'], ['arc', '大弧表']]) + '<div style="height:12px"></div>' : '')
    + (list ? '' : '<div class=line><div class=x>背景动起来<small>' + (S.wall && s.motion !== false ? '现在没有动：' + esc(S.wall) : '关掉就是一张不动的图。车机带不动时会自己停') + '</small></div>' + sw('motion', s.motion !== false) + '</div>') + rng('wallDim', '压暗', 0, .6, .05, s.wallDim || 0, FMT.wallDim) + '</div>' + (list ? mediaBox(s) : '');
}
let transfer = '';
function mediaProgress(msg, pct) {
  transfer = '<small>' + esc(msg) + '</small>' + (pct == null ? '' :
    '<progress style="width:100%;height:12px" max="100"' + (pct >= 0 ? ' value="' + pct + '"' : '') + '></progress>');
  document.querySelectorAll('.mediaProgress').forEach(el => { el.innerHTML = transfer; });
}
function mediaBox(s) {
  const list = S && S.media || [], ver = s.mediaVer ? '?v=' + encodeURIComponent(s.mediaVer) : '';
  return '<div class=box style="margin-top:18px"><div class=line><div class=x><b>轮播图片与短视频（' + list.length + ' / 24）</b><small>按顺序轮播。图片会缩到 1920×1080 以内，视频不出声音</small></div><button class=go data-do=pickMedia>+ 上传图片/视频</button></div><div class=mediaProgress>' + transfer + '</div>'
    + '<div style="margin-top:14px">' + seg('mediaSec', String(s.mediaSec || 8), [['5', '5 秒'], ['8', '8 秒'], ['15', '15 秒'], ['30', '30 秒']]) + '</div>'
    + '<div style="margin-top:10px">' + seg('mediaFit', s.mediaFit || 'cover', [['cover', '铺满裁切'], ['contain', '完整居中']]) + '</div>'
    + (list.length ? '<div class=mlist>' + list.map((m, i) => '<div class=mrow>'
      + (m.kind === 'vid' ? '<div class=mvid>视频</div>' : '<img class=mthumb src="/media/' + encodeURIComponent(m.name) + ver + '" alt="">')
      + '<div class=mmeta><b>' + esc(m.name) + '</b><small>' + (m.kind === 'vid' ? '短视频' : '静态图片') + ' · ' + fmtSize(m.size || 0) + '</small></div>'
      + '<div class=mops>'
      + (i > 0 ? '<button data-do=mUp data-o="' + esc(m.name) + '">↑</button>' : '')
      + (i < list.length - 1 ? '<button data-do=mDown data-o="' + esc(m.name) + '">↓</button>' : '')
      + '<button class=bad data-do=mDel data-o="' + esc(m.name) + '">删除</button></div></div>').join('') + '</div>'
      : '<p style="margin-top:12px">还没有上传图片或短视频（支持 JPG/PNG/WebP/GIF 和 ≤30MB 的 MP4/WebM，手机端也可同步上传）。</p>')
    + '</div>';
}
/* 车衣：自己的图片贴到三维车上。拖滑块时左边的车跟着变 */
function wrapBox(s) {
  const on = !!s.wrap || !!s.wrapSkin, h = s.wrapHow || 'full', hood = h === 'hood';
  return '<div class=box><div class=line>' + (s.wrap && !s.wrapSkin ? '<img class=mthumb src="/wrap?v=' + esc(s.wrap) + '" alt="">' : '') + '<div class=x><b>车衣</b><small>' + (on ? '透明的地方露出车身颜色' : '选一张自己的图片，贴到三维车上') + '</small></div>' + (on ? '<button data-do=wrapOff>揭掉</button>' : '') + '<button class=go data-do=wrapPic>' + (on ? '换一张' : '选图片') + '</button></div>'
    + '<div style="margin-top:14px">' + seg('wrapSkin', s.wrapSkin || '', SKINS) + '</div>'
    + (on ? '<div style="margin:16px 0 8px">' + seg('wrapHow', h, WRAPS) + '</div>' + rng('wrapSize', '大小', .3, 3, .05, s.wrapSize || 1, FMT.wrapSize) + (h === 'tile' ? '' : rng('wrapX', hood ? '左右' : '前后', -1, 1, .02, s.wrapX || 0, FMT.wrapX) + rng('wrapY', hood ? '前后' : '上下', -1, 1, .02, s.wrapY || 0, FMT.wrapY)) + (h === 'full' || h === 'door' ? '<div class=line><div class=x>两边对称<small>图案都朝车头。图里有字就别开，右边的字会反</small></div>' + sw('wrapFlip', !!s.wrapFlip) + '</div>' : '') : '') + '</div>';
}
/* 车身姿态：坡度要先在平地上记一次水平 */
function poseBox() {
  const q = (S.sources || []).filter(x => x.name === '姿态')[0]; return '<div class=box><h3>车身姿态</h3><p>加速抬头、刹车点头、转弯侧倾，前轮跟着方向盘转。</p><div class=line><div class=x>上下坡和左右斜<small>' + esc(q ? q.state : '没有收到姿态数据') + '</small></div>' + (q && q.action ? '<button data-do=source data-o=姿态>' + esc(q.action) + '</button>' : '') + '</div></div>';
}
function heatBox() {
  const sh = S && S.steerHeat || {};
  const st = sh.busy ? '正在切换…' : sh.learning ? '标定中：请手动点一次空调 → 方向盘加热' : sh.on === true ? '已开启' : sh.on === false ? '已关闭' : '未收到实时状态（需连 QNX）';
  const sub = (sh.service ? '无障碍辅助已开启' + (sh.learned > 0 ? '（已标定 ' + sh.learned + ' 步）' : '（自动识别）') : '尚未开启车机无障碍辅助权限（仅停车 P 挡可用）') + (sh.msg ? ' · ' + sh.msg : '');
  return '<div class=box><h3>方向盘加热（手机可远程控制）</h3><div class=line><div class=x><b>' + esc(st) + '</b><small>' + esc(sub) + '</small></div>'
    + '<button' + (sh.service && sh.on !== true ? ' class=go' : '') + ' data-do=heatOn' + (sh.busy ? ' disabled' : '') + '>打开加热</button>'
    + '<button' + (sh.service && sh.on === true ? ' class=go' : '') + ' data-do=heatOff' + (sh.busy ? ' disabled' : '') + '>关闭加热</button></div>'
    + '<div class=zbar style="margin-top:10px">'
    + (sh.service ? '' : '<button class=on data-do=heatSet>去开启无障碍</button>')
    + '<button data-do=heatLearn' + (sh.learning ? ' class=on' : '') + (!sh.service || sh.busy ? ' disabled' : '') + '>' + (sh.learning ? '取消标定' : '标定空调按钮') + '</button>'
    + (sh.learned > 0 ? '<button data-do=heatClear' + (sh.busy ? ' disabled' : '') + '>清除标定</button>' : '')
    + '<button data-do=heatDump' + (!sh.service || sh.busy ? ' disabled' : '') + '>查看空调控件树</button></div></div>';
}
/* ---- 摄像头：看有哪几路、认位置、打转向弹出、悬浮窗、手机远程看 */
const SEAT = [['front', '前'], ['rear', '后'], ['left', '左'], ['right', '右']], seatName = k => (SEAT.filter(q => q[0] === k)[0] || ['', ''])[1]; let eye = null, eyesOn = false;
const cseg = (k, v, l) => '<div class=seg>' + l.map(q => '<button data-cset="' + k + '" data-v="' + q[0] + '"' + (q[2] ? ' disabled' : '') + ('' + q[0] === '' + v ? ' class=on' : '') + '>' + q[1] + '</button>').join('') + '</div>', cline = (t, x) => '<div class="line opt"><label class=k>' + t + '</label>' + x + '</div>';
const crng = (k, t, a, b, s, v) => '<div class=line><label class=k>' + t + '</label><input type=range data-cr=' + k + ' min=' + a + ' max=' + b + ' step=' + s + ' value=' + v + '><output>' + CFMT[k](v) + '</output></div>', CFMT = {zoom: v => (+v).toFixed(1) + ' 倍', x: v => (v > 0 ? '右 ' : v < 0 ? '左 ' : '') + Math.round(Math.abs(v) * 100), y: v => (v > 0 ? '下 ' : v < 0 ? '上 ' : '') + Math.round(Math.abs(v) * 100)};
function camBox(C) {
  const l = C.list || [], head = (t, sub, b) => '<div class=box><div class=line><div class=x><b>' + t + '</b><small>' + sub + '</small></div>' + (b || '') + '</div>';
  if (C.trouble) return head('摄像头', esc(C.trouble), C.locked ? '<button class=go data-do=camAgain>再试</button>' : l.length ? '<button class=go data-do=camAsk>允许</button>' : '') + (l.length ? '' : '<p>系统里一路都没有列出来，所以远程看和转向小窗都用不了。悬浮窗还可以放小仪表。</p>') + '</div>';
  if (C.hold) return head('找到 ' + l.length + ' 路摄像头', esc(C.hold)) + '</div>';
  if (!(C.good > 0 || eyesOn)) return head('找到 ' + l.length + ' 路摄像头', '第一次打开先停好车。要是车机因此重启，下次会先停用，不会反复重启', '<button class=go data-do=camOpen>打开看看</button>') + '</div>';
  const me = l.filter(q => q.id === eye)[0];
  return '<div class=box><h3>' + l.length + ' 路摄像头　<small>' + (me ? '再点一下画面，看全部' : '点一路，告诉它是哪边') + '</small></h3><div class="cams' + (me ? ' one' : '') + '">' + (me ? [me] : l).map(q => '<div class="cam' + (q.id === eye ? ' on' : '') + '" data-eye="' + esc(q.id) + '"><p>' + esc(q.bad || '正在打开…') + '</p><img data-cam="' + esc(q.id) + '" alt=""><b' + (q.seat ? ' class=ok' : '') + '>' + esc(q.name) + '</b></div>').join('') + '</div>'
    + (me ? '<h3 style="margin-top:22px">“' + esc(me.name) + '”是哪边</h3><div class=seg>' + SEAT.concat([['', '不用']]).map(q => '<button data-seat="' + q[0] + '"' + (me.seat === q[0] ? ' class=on' : '') + '>' + q[1] + '</button>').join('') + '</div><div class=line style="margin-top:14px"><div class=x>画面方向不对时调<small>' + esc(me.about) + (me.look.turn ? '，已转 ' + me.look.turn + '°' : '') + '</small></div><button data-look=turn>转 90°</button><button data-look=flip' + (me.look.flip ? ' class=go' : '') + '>左右翻</button></div>' + crng('zoom', '放大', 1, 3, .1, me.look.zoom) + (me.look.zoom > 1 ? crng('x', '左右', -1, 1, .05, me.look.x) + crng('y', '上下', -1, 1, .05, me.look.y) : '') : '') + '</div>';
}
function camPage() {
  const C = S.cams || {set: {}, list: [], bad: {}, who: []}, q = C.set, B = C.bad || {}, has = k => (C.list || []).some(x => x.seat === k), Z = [[0, '小'], [1, '中'], [2, '大']], need = C.need ? '<div class=line><div class=x>' + esc(C.need) + '<small>小窗要靠它才能显示在别的应用上面</small></div><button class=go data-do=camWindow>去允许</button></div>' : '', bad = k => B[k] ? '<p class=no>' + esc(B[k]) + '</p>' : '', sides = has('left') && has('right');
  return camBox(C) + '<div class=box><div class=line><div class=x><b>打转向时弹出那一侧</b><small>' + (sides ? '离开本应用也会弹。点一下画面就收，双闪不弹' : '先在上面认好“左”和“右”') + '</small></div>' + '<div class="sw' + (q.turn ? ' on' : '') + '" data-csw=turn></div></div>' + (q.turnAt !== 'cluster' ? need : '')
    + (sides ? cline('显示在', cseg('turnAt', q.turnAt, [['center', '中控'], ['cluster', '仪表'], ['both', '两块都要']])) + cline('位置', cseg('turnPos', q.turnPos, [['side', '靠那一侧'], ['mid', '中间']])) + cline('大小', cseg('turnSize', q.turnSize, Z)) + cline('灭灯后', cseg('turnKeep', q.turnKeep, [[0, '马上收'], [2, '多留 2 秒'], [5, '多留 5 秒']])) + bad('center') + bad('cluster') + '<div class=line><div class=x>试一下<small>不打转向也能看，8 秒后自己收</small></div><button data-do=camTry data-o=left>左</button><button data-do=camTry data-o=right>右</button></div>' : '') + '</div>'
    + '<div class=box><div class=line><div class=x><b>悬浮窗</b><small>一直浮在别的应用上面，离开本应用也在。按住能拖，点一下露出 ×</small></div><div class="sw' + (q.float ? ' on' : '') + '" data-csw=float></div></div>' + (q.float || !C.need ? '' : need) + cline('放什么', cseg('floatWhat', q.floatWhat, [['gauge', '小仪表']].concat(SEAT.map(k => [k[0], k[1], !has(k[0])])))) + cline('大小', cseg('floatSize', q.floatSize, Z)) + bad('float') + '</div>'
    + '<div class=box><div class=line><div class=x><b>手机远程看</b><small>' + (C.who && C.who.length ? '正在看：' + esc(C.who.join('、')) : '在手机“座舱助手”的“摄像头”里看。有人看时，中控上方有提示') + '</small></div><div class="sw' + (q.remote ? ' on' : '') + '" data-csw=remote></div></div></div>';
}
/* 小图一张接一张地取，离开这一页就停 */
setInterval(() => { if (tab !== 'cam' || document.hidden || window.held) return; document.querySelectorAll('#body img[data-cam]').forEach(e => { if (e.wait) return; e.wait = 1; e.onload = () => { e.style.opacity = 1; setTimeout(() => { e.wait = 0; }, 70); }; e.onerror = () => { e.style.opacity = 0; setTimeout(() => { e.wait = 0; }, 500); }; e.src = '/cam/' + encodeURIComponent(e.dataset.cam) + '?t=' + Date.now(); }); }, 60);
const camDo = (o, t) => run(o, t).then(r => { if (r && r.cams) { S.cams = r.cams; draw(); } if (r && r.msg) say(r.msg); return r; }), cset = (k, v) => { S.cams.set = Object.assign({}, S.cams.set, {[k]: v}); draw(); return camDo({act: 'camSet', set: {[k]: v}}); };
const PAGE = {
  cam: camPage, files: filesPage, about: aboutPage,
  cluster: s => {
    const cards = (m, c) => '<div class="grid' + c + '">' + THEMES.filter(q => !!q[4] === m).map(q => card('theme', q, s.theme === q[0], '')).join('') + '</div>', g = '<h3 class=cap>背景会动</h3>' + cards(true, ' h') + wallBox(s) + '<h3 class=cap>带三维车</h3>' + cards(false, ''), z = zoneBox('cluster', s) + (s.clusterCustom ? mediaBox(s) : '');
    return shot('cluster') + OLD() + (s.clusterCustom ? z + '<div style="margin-top:18px"></div>' + g : g + z) + '<div class=box style="margin-top:18px"><h3>动力表显示什么</h3>' + seg('meter', s.meter, [['auto', '跟随动力模式'], ['output', '动力输出 %'], ['power', '电功率 kW'], ['rpm', '推算转速']]) + '<p style="margin-top:14px">' + (s.meter === 'auto' ? '纯电优先显示电功率，混动和智能优先显示动力输出。有实测发动机转速且运转时优先显示转速。' : s.meter === 'rpm' ? '按 265/65 R18 轮胎和 9AT 齿比推算，仅 D/M 挡直驱行驶时显示数值（熄火显 0，怠速或 4L 显 --）' : s.meter === 'power' ? '只算电池这一侧，发动机驱动时几乎不动' : '和原厂动力表一样，发动机和电机都算。负数是能量回收') + '</p></div>';
  },
  hud: s => { const g = '<div class="grid h">' + HUDS.map(q => card('hud', q, s.hud === q[0], 'hud-')).join('') + '</div>', z = zoneBox('hud', s) + (s.hudCustom ? mediaBox(s) : ''); return shot('hud') + OLD() + (s.hudCustom ? z + '<div style="margin-top:18px"></div>' + g : g + z) + '<div class=box style="margin-top:18px"><h3>整体偏移和亮度</h3>' + rng('hudX', '左右', -60, 60, 1, s.hudX, FMT.hudX) + rng('hudY', '上下', -40, 40, 1, s.hudY, FMT.hudY) + rng('hudZoom', '大小', .8, 1.2, .01, s.hudZoom, FMT.hudZoom) + rng('hudDim', '亮度', .3, 1, .05, s.hudDim, FMT.hudDim) + '</div>' + (s.hudCustom ? '' : '<div class=box><div class=line><div class=x>整屏都给我们用（坦克 400 请保持关闭）<small>坦克 400 原厂 HUD 关掉总开关会直接灭屏且无法关单组件，关闭此项才会避开原厂字</small></div>' + sw('hudFree', s.hudFree) + '</div><p>原厂 HUD 硬件图层在安卓副屏之上，软件无法覆盖。保持关闭时，画面只显示在原厂车速、限速和辅助驾驶四周的避让区。</p></div>'); },
  nav: s => { const N = [['off', '不显示'], ['turn', '转向提示'], ['map', '地图画面']], n = S.nav || {}; return '<div class=box><h3>地图画面（推荐，兼容原厂高德）</h3><div class=line><div class=x>' + (esc(s.mapMessage || (s.mapOk ? '已允许，正在共享中控画面' : '尚未共享中控画面'))) + '<small>在中控点「允许地图画面」，再在安卓弹窗点「立即开始」。会共享中控内容，请留意隐私。授权后，普通主题选「地图画面」，手绘布局需添加地图区域，再打开导航。</small></div>' + (s.mapOk ? '<button data-do=mapStop>停止</button>' : '<button class=go data-do=mapAsk>允许地图画面</button>') + '</div><div style="margin-top:16px">' + seg('mapPart', s.mapPart, [['all', '整个屏'], ['left', '左边一半'], ['mid', '中间'], ['right', '右边一半']]) + '</div></div><div class=box><h3>仪表显示方式</h3>' + seg('clusterNav', s.clusterNav, N) + '</div><div class=box><h3>HUD 显示方式</h3>' + seg('hudNav', s.hudNav, N) + (s.hudNav === 'map' && !s.hudFree ? '<p style="margin-top:14px">原厂 HUD 无法关闭单个组件，HUD 仅右侧避让区可用于小窗地图；大尺寸地图建议投在仪表中间窗口。</p>' : '') + '</div>' + (s.clusterNav === 'off' && s.hudNav === 'off' ? '' : '<div class=box>' + LEAVE(S.fgOnly ? '现在一打开导航应用，仪表和 HUD 就变回原厂。要一直看转向提示，把它关掉。投地图画面时不会收回' : '') + '</div>') + '<div class=box><h3>转向提示（需高德公版广播）</h3><div class=line><div class=x>' + (D.nav.on ? '正在收到：' + esc(D.nav.road || '') : '现在没有收到') + '<small>' + esc(n.turn || '原厂「高德地图长城版」不发标准转向广播；用原厂导航请选上方「地图画面」，或另装高德车机公版') + '</small></div>' + (n.widget != null ? '<button data-do=widget>' + (n.widget ? '换一个来源' : '从原厂地图取') + '</button>' : '') + '</div></div>'; },
  car: s => heatBox() + '<div class=box><h3>车型</h3>' + CARS.map(c => c.id).concat(MINE.map(c => 'my.' + c.id)).map(id => { const t = tplOf[id] || {}; return '<div class=line><div class=x>' + esc(carName(id)) + '<small>' + esc(t.credit || (id.slice(0, 3) === 'my.' ? '自己导入的' : '')) + '</small></div>' + (id.slice(0, 3) === 'my.' ? '<button class=bad data-do=dropCar data-o="' + id.slice(3) + '">删除</button>' : '') + (s.car === id ? '<button class=go>正在用</button>' : '<button data-do=useCar data-o="' + id + '">使用</button>') + '</div>'; }).join('') + '</div><div class=box><h3>车身颜色</h3><div class=cols>' + PAINT.map(q => '<i data-paint="' + q[0] + '" title="' + q[2] + '"' + (s.paint === q[0] ? ' class=on' : '') + ' style="background:' + (q[0] ? q[1] : 'linear-gradient(135deg,#f1f2f3 50%,#33383d 50%)') + '"></i>').join('') + '</div></div>' + wrapBox(s) + poseBox() + '<div class=box><h3>用别的车型</h3><div class=line><div class=x>导入车型文件<small>在电脑仿真器的“车型模板”里做好，把 .car 文件放进车机的 Download 文件夹</small></div><button data-do=carFiles>查找</button></div></div>',
  sys: s => '<div class=box><h3>数据</h3>' + (S.sources || []).map(q => '<div class=line><div class=x>' + esc(q.name) + '<small>' + esc(q.state) + '</small></div>' + (q.action ? '<button data-do=source data-o="' + esc(q.name) + '">' + esc(q.action) + '</button>' : '') + '</div>').join('') + (S.qnx ? '' : '<div class=line><div class=x>实车数据<small>没有连接，画面上只有手机和车机自己的数据</small></div><button class=go data-do=qnx>连接</button></div>') + '</div><div class=box><div class=line><div class=x>开机后自动投屏<small>只投确认过画面正常的屏</small></div>' + sw('auto', S.auto) + '</div>' + LEAVE() + '</div>' + '<div class=box><h3>投到哪块屏</h3>' + ['cluster', 'hud'].map(o => '<div class=line><div class=x>' + (out(o).name || '') + '<small>' + scr(o) + '</small></div><button data-do=pick data-o=' + o + '>换一块</button></div>').join('') + '</div>' + (S.draw != null ? '<div class=box><h3>画法</h3>' + seg('draw', S.draw, [['', '自动'], ['soft', '兼容'], ['old', '旧版']]) + '<p style="margin-top:14px">画面不正常时才换，下次投屏生效。兼容画法慢一些，旧版没有三维车。</p></div>' : '') + '<div class=box><h3>演示数据</h3>' + seg('demo', s.demo, [['', '关'], ['drive', '行驶'], ['trail', '越野'], ['park', '停车']]) + '</div><div class=box><div class=line><div class=x>恢复原厂画面<small>收回仪表和 HUD，并清掉残影</small></div><button class=bad data-do=restoreAll>恢复</button></div><div class=line><div class=x>采集和调试<small>采集实车数据、看日志、连手机</small></div><button data-do=tools>打开</button></div></div><div class=box>' + VER() + '<p>' + esc((tplOf[s.car] || {}).credit || '') + '</p><p>' + esc((tplOf[s.car] || {}).link || '') + '</p></div>'
};
/* 应用自己的新版：有就问，下载时看进度，换好了或者退回来了说一声 */
const VER = () => { const u = S.up; if (!u) return '<p>座舱工坊 ' + esc(S.version) + '</p>'; const f = u.step === 'find'; return '<div class=line style="margin-bottom:12px"><div class=x>座舱工坊 ' + esc(S.version) + '<small>' + esc(f ? '正在查…' : u.step ? '' : u.why || (u.can ? '有新版 ' + u.ver : '')) + '</small></div><button data-do=look' + (f ? ' disabled' : '') + '>检查更新</button></div>'; };
let upKeys = '', upText = ''; function news() {
  const u = S && S.up || {}, v = u.ver || '', mb = n => (n / 1048576).toFixed(1), e = $('#up'), on = S && S.outs.some(o => o.state === 'on'); let h = '', p = '', l = [];
  if (u.did) { say('已更新到 ' + u.did); call({act: 'update', do: 'ok'}).catch(() => 0); }
  if (u.back) { h = u.back + ' 打不开，已退回 ' + u.now; p = '原因：' + u.fault; l = [['知道了', 'ok', 'go']]; }
  else if (u.step === 'get') { h = '正在下载 ' + v; p = u.total ? mb(u.done) + ' / ' + mb(u.total) + ' MB' : '正在连接…'; l = [['取消', 'later']]; }
  else if (u.step === 'use') { h = '正在换上 ' + v; p = '应用会自己重新打开，几秒就好。'; }
  else if (u.step === 'hold') { h = v + ' 下载好了'; p = u.why + '。'; l = [['以后再说', 'later'], ['换上', 'go', 'go']]; }
  else if (u.step === 'told') { h = '更新到 ' + v; p = u.why + '。'; l = [['再试一次', 'get'], ['知道了', 'ok', 'go']]; }
  else if (u.step === 'bad') { h = v ? '没有更新成' : '没有查到新版'; p = u.why + '。'; l = [['关闭', 'ok'], ['再试一次', v && u.can ? 'get' : 'look', 'go']]; }
  else if (u.ask && S.parked !== false) { h = '有新版 ' + v; p = '现在是 ' + u.now + '。' + (on ? '更新时仪表和 HUD 会先变回原厂，几秒后自己投回去。' : '') + '\n\n' + u.notes; l = [['忽略此版本', 'skip'], ['以后再说', 'later'], ['更新', 'get', 'go']]; }
  if (upText !== h + p) { upText = h + p; $('#up h2').textContent = h; $('#up p').textContent = p; } $('#up .bar').style.display = u.step === 'get' && u.total ? '' : 'none'; $('#up .bar i').style.width = (u.total ? u.done * 100 / u.total : 0) + '%';
  const k = JSON.stringify(l); if (k !== upKeys) { upKeys = k; keys($('#up .r'), l.map(q => [q[0], () => { upKeys = ''; run({act: 'update', do: q[1]}); }, q[2]]), () => { e.className = 'ask'; }); } e.className = h ? 'ask on' : 'ask';
}
let shown = '', barred = ''; function draw() {
  document.querySelectorAll('#tabs button').forEach(b => b.className = b.dataset.t === tab ? 'on' : ''); if (!S) return; const th = THEMES.filter(q => q[0] === S.set.theme)[0]; document.documentElement.style.setProperty('--ac', th ? th[3] : '#ff9a2e');
  const h = PAGE[tab](S.set); if (h !== shown && !busy) { const y = $('#body').scrollTop; $('#body').innerHTML = shown = h; $('#body').scrollTop = y; bindZonePad(); } else if ((tab === 'hud' || tab === 'cluster') && !zDrag) paintZonePad();
  const b = tab === 'files' ? filesBar() : ''; if (b !== barred) { barred = b; $('#bar').innerHTML = b; $('#bar').className = b ? 'on' : ''; }
}
function paintZonePad(list, draft) {
  const pad = $('#zonePad'); if (!pad || !S) return; const kind = pad.dataset.zkind || 'hud', cfg = ZCFG[kind], st = zState[kind], g = pad.getContext('2d'), zs = list || parseZones(kind, S.set[cfg.zKey]);
  const sx = cfg.cw / cfg.W, sy = cfg.ch / cfg.H;
  g.save(); g.setTransform(sx, 0, 0, sy, 0, 0); g.clearRect(0, 0, cfg.W, cfg.H);
  g.fillStyle = '#090d12'; g.fillRect(0, 0, cfg.W, cfg.H);
  g.strokeStyle = 'rgba(255,255,255,.045)'; g.lineWidth = 1 / sx;
  const gx = kind === 'hud' ? 40 : 120, gy = kind === 'hud' ? 40 : 90;
  for (let x = gx; x < cfg.W; x += gx) { g.beginPath(); g.moveTo(x, 0); g.lineTo(x, cfg.H); g.stroke(); }
  for (let y = gy; y < cfg.H; y += gy) { g.beginPath(); g.moveTo(0, y); g.lineTo(cfg.W, y); g.stroke(); }
  if (kind === 'hud') {
    g.setLineDash([4, 4]); g.strokeStyle = 'rgba(255,255,255,.22)'; g.strokeRect(25, 2, 416, 226);
    const oem = [[120, 89, 100, 48, '原厂车速'], [152, 143, 39, 42, '限速'], [225, 33, 132, 101, '原厂车道/前车']];
    g.font = '600 11px "Noto Sans SC",sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle';
    for (let i = 0; i < oem.length; i++) {
      const o = oem[i]; g.fillStyle = 'rgba(255,90,72,.09)'; g.fillRect(o[0], o[1], o[2], o[3]);
      g.strokeStyle = 'rgba(255,106,88,.42)'; g.strokeRect(o[0], o[1], o[2], o[3]);
      g.fillStyle = 'rgba(255,160,148,.62)'; g.fillText(o[4], o[0] + o[2] / 2, o[1] + o[3] / 2);
    }
    g.setLineDash([]);
  } else {
    g.setLineDash([12, 10]); g.strokeStyle = 'rgba(255,255,255,.22)'; g.lineWidth = 2;
    g.strokeRect(612, 128, 690, 452);
    const oemC = [[185, 160, 396, 392, '原厂左表'], [1335, 160, 392, 392, '原厂右表'], [405, 56, 965, 72, '原厂顶灯/挡位'], [490, 586, 940, 52, '原厂油电条']];
    g.font = '600 30px "Noto Sans SC",sans-serif'; g.textAlign = 'center'; g.textBaseline = 'middle';
    for (let i = 0; i < oemC.length; i++) {
      const o = oemC[i]; g.fillStyle = 'rgba(255,90,72,.08)'; g.fillRect(o[0], o[1], o[2], o[3]);
      g.strokeStyle = 'rgba(255,106,88,.42)'; g.strokeRect(o[0], o[1], o[2], o[3]);
      g.fillStyle = 'rgba(255,160,148,.62)'; g.fillText(o[4], o[0] + o[2] / 2, o[1] + o[3] / 2);
    }
    g.setLineDash([]);
  }
  const ac = getComputedStyle(document.documentElement).getPropertyValue('--ac').trim() || '#ff9a2e';
  const fBig = kind === 'hud' ? 12 : 34, fSub = kind === 'hud' ? 10 : 24, hs = kind === 'hud' ? 4.5 : 14;
  g.textAlign = 'center'; g.textBaseline = 'middle';
  /* 媒体区固定在最底层，先画媒体区再画前景数据区，与实屏层级完全一致 */
  const order = []; for (let i = 0; i < zs.length; i++) if (zs[i].what === 'media') order.push(i); for (let i = 0; i < zs.length; i++) if (zs[i].what !== 'media') order.push(i);
  for (let oi = 0; oi < order.length; oi++) {
    const i = order[oi], z = zs[i], on = i === st.sel, isM = z.what === 'media';
    g.fillStyle = on ? 'rgba(255,154,46,.24)' : isM ? 'rgba(130,210,160,.16)' : 'rgba(91,192,255,.15)';
    g.fillRect(z.x, z.y, z.w, z.h);
    g.strokeStyle = on ? ac : isM ? '#6fe3a4' : '#5bc0ff'; g.lineWidth = (on ? 2.2 : 1.4) / sx;
    g.strokeRect(z.x, z.y, z.w, z.h);
    g.fillStyle = on ? '#ffffff' : '#d6eeff'; g.font = '700 ' + fBig + 'px "Noto Sans SC",sans-serif';
    const lbl = (i + 1) + '·' + zName(kind, z.what);
    g.save(); g.beginPath(); g.rect(z.x + 2 / sx, z.y + 2 / sy, Math.max(0, z.w - 4 / sx), Math.max(0, z.h - 4 / sy)); g.clip();
    const showDim = on && z.h * sy >= 68;
    g.fillText(lbl, z.x + z.w / 2, z.y + z.h / 2 - (showDim ? fSub * .65 : 0));
    if (showDim) { g.font = '500 ' + fSub + 'px "Barlow Condensed",sans-serif'; g.fillStyle = 'rgba(255,255,255,.78)'; g.fillText(z.w + '×' + z.h, z.x + z.w / 2, z.y + z.h / 2 + fSub * .8); }
    g.restore();
    if (on) {
      g.fillStyle = ac;
      [[z.x, z.y], [z.x + z.w, z.y], [z.x, z.y + z.h], [z.x + z.w, z.y + z.h]].forEach(p => g.fillRect(p[0] - hs, p[1] - hs, hs * 2, hs * 2));
    }
  }
  if (draft && draft.w >= cfg.minW * .3 && draft.h >= cfg.minH * .3) {
    g.setLineDash([5 / sx, 3 / sx]); g.fillStyle = 'rgba(95,208,142,.22)'; g.fillRect(draft.x, draft.y, draft.w, draft.h);
    g.strokeStyle = '#5fd08e'; g.lineWidth = 2 / sx; g.strokeRect(draft.x, draft.y, draft.w, draft.h); g.setLineDash([]);
    g.fillStyle = '#eafff2'; g.font = '700 ' + fBig + 'px "Barlow Condensed",sans-serif';
    g.fillText(draft.w + '×' + draft.h, draft.x + draft.w / 2, draft.y + draft.h / 2);
  }
  g.restore();
}
function bindZonePad() {
  const pad = $('#zonePad'); if (!pad) return; paintZonePad();
  const kind = pad.dataset.zkind || 'hud', cfg = ZCFG[kind], st = zState[kind];
  if (!st.edit || kind === 'hud' && S.parked === false) return;
  const pt = e => { const r = pad.getBoundingClientRect(); return [Math.max(0, Math.min(cfg.W, (e.clientX - r.left) * cfg.W / (r.width || cfg.W))), Math.max(0, Math.min(cfg.H, (e.clientY - r.top) * cfg.H / (r.height || cfg.H)))]; };
  const snap = v => Math.round(v / cfg.snap) * cfg.snap, hit = cfg.W * (15 / 480);
  const pushLive = s => {
    const ch = {}; ch[cfg.cKey] = true; ch[cfg.zKey] = s;
    S.set = Object.assign({}, S.set, ch);
    if (!zTimer) zTimer = setTimeout(() => { zTimer = 0; const p = {}; p[cfg.cKey] = true; p[cfg.zKey] = S.set[cfg.zKey]; call({act: 'web', set: p}).catch(() => 0); }, 60);
  };
  pad.onpointerdown = e => {
    if (!S) return; pad.setPointerCapture(e.pointerId); busy = 1;
    const p = pt(e), lx = p[0], ly = p[1], zs = parseZones(kind, S.set[cfg.zKey]);
    if (!st.add && zs[st.sel]) {
      const z = zs[st.sel], cs = [['nw', z.x, z.y], ['ne', z.x + z.w, z.y], ['sw', z.x, z.y + z.h], ['se', z.x + z.w, z.y + z.h]];
      for (let i = 0; i < cs.length; i++) if (Math.abs(lx - cs[i][1]) <= hit && Math.abs(ly - cs[i][2]) <= hit) {
        zDrag = {id: e.pointerId, kind: cs[i][0], zkind: kind, zs: zs, idx: st.sel, ox: lx, oy: ly, bx: z.x, by: z.y, bw: z.w, bh: z.h}; return;
      }
    }
    if (!st.add) {
      /* 前景数据组件优先命中，底层媒体区次之，方便在背景图上叠加并拖动数据组件 */
      for (let pass = 0; pass < 2; pass++) {
        for (let i = zs.length - 1; i >= 0; i--) {
          const z = zs[i];
          if ((z.what === 'media') !== (pass === 1)) continue;
          if (lx >= z.x && lx <= z.x + z.w && ly >= z.y && ly <= z.y + z.h) {
            st.sel = i; zDrag = {id: e.pointerId, kind: 'move', zkind: kind, zs: zs, idx: i, ox: lx, oy: ly, bx: z.x, by: z.y, bw: z.w, bh: z.h};
            paintZonePad(zs); return;
          }
        }
      }
    }
    if (zs.length >= cfg.max) { busy = 0; st.add = 0; say('最多可画 ' + cfg.max + ' 个区域'); draw(); return; }
    zDrag = {id: e.pointerId, kind: 'new', zkind: kind, zs: zs, ox: snap(lx), oy: snap(ly), draft: {x: snap(lx), y: snap(ly), w: 0, h: 0}};
  };
  pad.onpointermove = e => {
    if (!zDrag || zDrag.id !== e.pointerId) return;
    const p = pt(e), lx = snap(p[0]), ly = snap(p[1]), d = zDrag;
    if (d.kind === 'new') {
      const x0 = Math.min(d.ox, lx), y0 = Math.min(d.oy, ly), x1 = Math.max(d.ox, lx), y1 = Math.max(d.oy, ly);
      d.draft = {x: x0, y: y0, w: x1 - x0, h: y1 - y0}; paintZonePad(d.zs, d.draft); return;
    }
    const z = d.zs[d.idx], dx = snap(p[0] - d.ox), dy = snap(p[1] - d.oy);
    if (d.kind === 'move') {
      z.x = Math.max(0, Math.min(cfg.W - z.w, d.bx + dx)); z.y = Math.max(0, Math.min(cfg.H - z.h, d.by + dy));
    } else {
      let x0 = d.bx, y0 = d.by, x1 = d.bx + d.bw, y1 = d.by + d.bh;
      if (d.kind.indexOf('w') >= 0) x0 = Math.max(0, Math.min(x1 - cfg.minW, d.bx + dx));
      if (d.kind.indexOf('e') >= 0) x1 = Math.min(cfg.W, Math.max(x0 + cfg.minW, d.bx + d.bw + dx));
      if (d.kind.indexOf('n') >= 0) y0 = Math.max(0, Math.min(y1 - cfg.minH, d.by + dy));
      if (d.kind.indexOf('s') >= 0) y1 = Math.min(cfg.H, Math.max(y0 + cfg.minH, d.by + d.bh + dy));
      z.x = x0; z.y = y0; z.w = x1 - x0; z.h = y1 - y0;
    }
    paintZonePad(d.zs); pushLive(fmtZones(kind, d.zs));
  };
  const finish = e => {
    if (!zDrag || zDrag.id !== e.pointerId) return;
    const d = zDrag; zDrag = null; busy = 0; clearTimeout(zTimer); zTimer = 0;
    const save = zs => { const ch = {}; ch[cfg.cKey] = true; ch[cfg.zKey] = fmtZones(kind, zs); shown = ''; web(ch); };
    if (d.kind === 'new') {
      st.add = 0;
      if (d.draft.w >= cfg.minW && d.draft.h >= cfg.minH && d.zs.length < cfg.max) {
        const used = {}; d.zs.forEach(q => { used[q.what] = 1; });
        let pickWhat = cfg.items[0][0]; for (let i = 0; i < cfg.items.length; i++) if (!used[cfg.items[i][0]]) { pickWhat = cfg.items[i][0]; break; }
        d.zs.push({what: pickWhat, x: d.draft.x, y: d.draft.y, w: d.draft.w, h: d.draft.h});
        st.sel = d.zs.length - 1; save(d.zs); return;
      }
      shown = ''; draw(); return;
    }
    save(d.zs);
  };
  pad.onpointerup = finish; pad.onpointercancel = finish;
}
let busy = 0; const cars = () => call({act: 'cars'}).then(r => { MINE = r.cars || []; for (const c of MINE) tplOf['my.' + c.id] = c; draw(); }, () => 0);
const DO = {
  camOpen: () => { eyesOn = true; draw(); }, camAsk: () => camDo({act: 'camAsk'}), camAgain: () => camDo({act: 'camAgain'}), camWindow: () => camDo({act: 'camWindow'}), camTry: o => camDo({act: 'camTry', side: o}),
  project(o) { const q = out(o), go = p => call({act: 'project', out: o, display: q.pick, parked: p}).then(poll, e => { if (e.why === 'ask') ask('车停好了吗？', '第一次投' + q.name + '要停好车、挂 P 挡。\n投上去以后有 15 秒看画面正不正常，不点“正常，保留”就自动收回。', [['取消'], ['停好了', () => go(true), 'go']]); else { say(e.error); poll(); } }); go(false); },
  stop: o => { const t = out(o).state === 'trial'; run({act: 'stop', out: o}).then(r => { if (r && t && S.draw != null && S.draw !== 'old') ask('换一种画法再试？', '可能是这台车机显示不了现在的画法。换一种，再投一次看看。', [['不用了'], ['换', () => run({act: 'draw', v: S.draw ? 'old' : 'soft'}, '已换，再投一次'), 'go']]); }); }, confirm: o => run({act: 'confirm', out: o}, '已保留，下次直接投'), unlock: o => run({act: 'unlock', out: o}), restore: o => run({act: 'restore', out: o}, '已清掉'), restoreAll: () => run({act: 'restoreAll'}, '已恢复原厂画面'), qnx: () => run({act: 'qnxlink', on: true}), source: o => run({act: 'source', name: o}), tools: () => run({act: 'tools'}), look: () => run({act: 'update', do: 'look'}), mapAsk: () => run({act: 'mapAsk'}), mapStop: () => run({act: 'mapStop'}), widget: () => run({act: 'widget'}),
  heatOn: () => call({act: 'steerHeat', on: true}).then(r => { if (r && r.msg) say(r.msg); poll(); }, e => { say(e.error); poll(); }),
  heatOff: () => call({act: 'steerHeat', on: false}).then(r => { if (r && r.msg) say(r.msg); poll(); }, e => { say(e.error); poll(); }),
  heatSet: () => call({act: 'steerHeatSettings'}).then(r => { if (r && r.msg) say(r.msg); poll(); }, e => { say(e.error); poll(); }),
  heatLearn: () => call({act: 'steerHeatLearn', on: !(S && S.steerHeat && S.steerHeat.learning)}).then(r => { if (r && r.msg) say(r.msg); poll(); }, e => { say(e.error); poll(); }),
  heatClear: () => call({act: 'steerHeatClear'}).then(r => { if (r && r.msg) say(r.msg); poll(); }, e => { say(e.error); poll(); }),
  heatDump: () => call({act: 'steerHeatDump'}).then(r => { if (r && r.msg) say(r.msg); poll(); }, e => { say(e.error); poll(); }),
  pick: o => ask(out(o).name + '投到哪块屏？', '自动认出来的一般是对的。投上去看不到画面时，再换一块试。', [['取消']].concat((S.screens || []).slice(0, 5).map(q => ['屏 ' + q.id + '　' + q.w + '×' + q.h, () => run({act: 'pick', out: o, display: q.id})]))),
  useCar: o => web({car: o}), dropCar: o => ask('删除这个车型？', carName('my.' + o), [['取消'], ['删除', () => call({act: 'dropCar', id: o}).then(() => { cars(); poll(); }), 'bad']]),
  carFiles: () => call({act: 'carFiles'}).then(r => { const l = r.files || []; if (!l.length) return ask('没有找到车型文件', '把 .car 文件放进车机的 Download 文件夹再来。', [['知道了']]); ask('选一个车型文件', '', [['取消']].concat(l.slice(0, 4).map(f => [f.name, () => run({act: 'takeCar', path: f.path}, '已导入').then(cars)]))); }, e => say(e.error)),
  photo: () => pickPic(false), wrapPic: () => pickPic(true), wrapOff: () => web({wrap: '', wrapSkin: ''}),
  pickMedia: () => {
    if (S.pick) return call({act: 'pickMedia'}).then(r => { const l = r.files; if (!l) return; if (!l.length) return ask('没有找到图片或视频', '把 jpg/png/webp/gif 图片或 mp4/webm 短视频放进车机 Download 目录，或直接用手机「座舱助手」上传。', [['知道了']]); ask('选择图片或短视频', '', [['取消']].concat(l.slice(0, 6).map(f => [f.name, () => run({act: 'takeMedia', path: f.path}, '已添加到轮播库')]))); }, e => say(e.error));
    const i = document.createElement('input'); i.type = 'file'; i.accept = 'image/jpeg,image/png,image/webp,image/gif,video/mp4,video/webm'; i.multiple = true; i.onchange = () => i.files.length && uploadMediaFiles(Array.prototype.slice.call(i.files)); i.click();
  },
  mUp: o => run({act: 'mediaMove', name: o, dir: -1}),
  mDown: o => run({act: 'mediaMove', name: o, dir: 1}),
  mDel: o => ask('删除这个轮播文件？', o, [['取消'], ['删除', () => run({act: 'mediaDrop', name: o}, '已删除'), 'bad']])
};
/* 选一张图片当背景（wrap 为假）或车衣 */
function pickPic(wrap) {
  if (S.pick) return call({act: 'pickPhoto', wrap}).then(r => { const l = r.files; if (!l) return; if (!l.length) return ask('没有找到图片', '把图片放进车机的 Download 文件夹再来。', [['知道了']]); ask('选一张图片', '', [['取消']].concat(l.slice(0, 4).map(f => [f.name, () => run({act: 'takePhoto', path: f.path, wrap}, '已换上')]))); }, e => say(e.error));
  const i = document.createElement('input'); i.type = 'file'; i.accept = 'image/*'; i.onchange = () => i.files[0] && (wrap ? wrapPic : photo)(i.files[0]); i.click();
}
/* 车衣整张留着，透明的地方也留着，长边缩到 2048 */
function wrapPic(f) { const u = URL.createObjectURL(f), i = new Image(); i.onload = () => { const c = document.createElement('canvas'), k = Math.min(1, 2048 / Math.max(i.width, i.height)); c.width = Math.max(1, Math.round(i.width * k)); c.height = Math.max(1, Math.round(i.height * k)); c.getContext('2d').drawImage(i, 0, 0, c.width, c.height); URL.revokeObjectURL(u); const b = c.toDataURL('image/webp', .9); call({act: 'save', kind: 'wrap', at: 0, last: true, data: b.slice(b.indexOf(',') + 1)}).then(() => web({wrap: '' + Date.now(), wrapSkin: ''}), e => say(e.error)); }; i.onerror = () => say('这张图片打不开'); i.src = u; }
/* 图片缩到 1920×720 再存，省内存 */
function photo(f) { const u = URL.createObjectURL(f), i = new Image(); i.onload = () => { const c = document.createElement('canvas'), k = Math.max(1920 / i.width, 720 / i.height); c.width = 1920; c.height = 720; c.getContext('2d').drawImage(i, (1920 - i.width * k) / 2, (720 - i.height * k) / 2, i.width * k, i.height * k); URL.revokeObjectURL(u); const b = c.toDataURL('image/jpeg', .9); call({act: 'save', kind: 'photo', at: 0, last: true, data: b.slice(b.indexOf(',') + 1)}).then(() => web({photo: '' + Date.now()}), e => say(e.error)); }; i.onerror = () => say('这张图片打不开'); i.src = u; }
/* 仿真器网页上传轮播图片/短视频：图片先缩到 1920×1080 以内，视频直接分块上传 */
function bytesToB64(u8) { let s = ''; for (let i = 0; i < u8.length; i += 8192) s += String.fromCharCode.apply(null, u8.subarray(i, Math.min(u8.length, i + 8192))); return btoa(s); }
function sendMediaBytes(name, u8) {
  const CHUNK = 196608;
  function step(at) {
    const end = Math.min(u8.length, at + CHUNK), last = end >= u8.length;
    const pct = Math.min(99, Math.floor(at * 100 / Math.max(1, u8.length)));
    mediaProgress('上传 ' + name + ' · ' + pct + '%  ' + fmtSize(at) + ' / ' + fmtSize(u8.length), pct);
    return call({act: 'save', kind: 'media', name: name, at: at, last: last, data: bytesToB64(u8.subarray(at, end))}).then(r => {
      if (!last) return step(end);
      mediaProgress('已保存 ' + name + ' · 100%', 100);
      return r;
    });
  }
  return step(0);
}
function cleanMediaName(raw, fallbackExt) {
  const m = (raw || '').match(/\.([a-z0-9]+)$/i), ext = (m ? m[1].toLowerCase() : fallbackExt || 'jpg');
  const stem = (raw || 'media').replace(/\.[^.]+$/, '').replace(/[^a-zA-Z0-9\u4e00-\u9fa5_-]+/g, '_').slice(0, 32) || ('m_' + (Date.now() % 100000));
  return stem + '_' + (Date.now() % 10000).toString(36) + '.' + ext;
}
function uploadMediaFiles(files) {
  let chain = Promise.resolve(), okN = 0;
  files.forEach((f, i) => {
    chain = chain.then(() => {
      mediaProgress('正在准备 ' + (i + 1) + ' / ' + files.length + ' · ' + f.name, -1);
      if (f.size > 31457280) { say(f.name + ' 超过 30 MB，已跳过'); return; }
      const lo = f.name.toLowerCase(), staticImg = /\.(jpe?g|png|webp)$/.test(lo);
      if (staticImg) {
        return new Promise(res => {
          const u = URL.createObjectURL(f), img = new Image();
          img.onload = () => {
            const k = Math.min(1, 1920 / img.width, 1080 / img.height), w = Math.max(1, Math.round(img.width * k)), h = Math.max(1, Math.round(img.height * k));
            const c = document.createElement('canvas'); c.width = w; c.height = h; c.getContext('2d').drawImage(img, 0, 0, w, h); URL.revokeObjectURL(u);
            const png = /\.png$/.test(lo), du = c.toDataURL(png ? 'image/png' : 'image/jpeg', .86), raw = atob(du.slice(du.indexOf(',') + 1)), u8 = new Uint8Array(raw.length);
            for (let j = 0; j < raw.length; j++) u8[j] = raw.charCodeAt(j);
            sendMediaBytes(cleanMediaName(f.name, png ? 'png' : 'jpg'), u8).then(() => { okN++; res(); }, e => { say(e.error || '上传失败'); res(); });
          };
          img.onerror = () => { URL.revokeObjectURL(u); say(f.name + ' 打不开'); res(); };
          img.src = u;
        });
      }
      if (!/\.(gif|mp4|webm)$/.test(lo)) { say('不支持 ' + f.name); return; }
      return new Promise(res => {
        const rd = new FileReader();
        rd.onload = () => sendMediaBytes(cleanMediaName(f.name, lo.slice(lo.lastIndexOf('.') + 1)), new Uint8Array(rd.result)).then(() => { okN++; res(); }, e => { say(e.error || '上传失败'); res(); });
        rd.onerror = () => { say(f.name + ' 读取失败'); res(); };
        rd.readAsArrayBuffer(f);
      });
    });
  });
  chain.then(() => {
    mediaProgress('已保存 ' + okN + ' / ' + files.length + ' 个文件' + (okN === files.length ? ' · 100%' : '，其余文件未上传'), Math.floor(okN * 100 / files.length));
    poll();
  }, () => mediaProgress('上传中断，请检查连接'));
}
const press = e => {
  const f = e.target.closest('[data-root],[data-fd],[data-fsort],[data-ck],[data-f]'); if (f && !f.disabled) return filesClick(f); const a = e.target.closest('[data-fold],[data-what],[data-ab]'); if (a && !a.disabled) return aboutClick(a.dataset);
  const x = e.target.closest('[data-cset],[data-csw],[data-seat],[data-look],[data-eye],[data-do],[data-seg],[data-card],[data-sw],[data-paint],[data-zdo],[data-zsel],[data-zwhat]'); if (!x || x.disabled) return; const d = x.dataset;
  if (d.zdo === 'edit') {
    if (S.parked === false) return;
    zState.hud.edit = !zState.hud.edit; zState.hud.add = 0; shown = ''; draw(); return;
  }
  if (d.zkind === 'hud' && (!zState.hud.edit || S.parked === false)) return;
  if (d.zsel != null) { const k = d.zkind || 'hud', st = zState[k]; st.sel = +d.zsel; st.add = 0; shown = ''; draw(); return; }
  if (d.zwhat) {
    const k = d.zkind || 'hud', cfg = ZCFG[k], st = zState[k], zs = parseZones(k, S.set[cfg.zKey]);
    if (zs[st.sel]) {
      zs[st.sel].what = d.zwhat; st.add = 0; shown = '';
      const ch = {}; ch[cfg.cKey] = true; ch[cfg.zKey] = fmtZones(k, zs); web(ch);
      if (d.zwhat === 'map' && !S.set.mapOk) DO.mapAsk();
    }
    return;
  }
  if (d.zdo) {
    const k = d.zkind || 'hud', cfg = ZCFG[k], st = zState[k], zs = parseZones(k, S.set[cfg.zKey]);
    const save = nl => { const ch = {}; ch[cfg.cKey] = true; ch[cfg.zKey] = fmtZones(k, nl); shown = ''; web(ch); };
    if (d.zdo === 'add') { st.add = st.add ? 0 : 1; shown = ''; draw(); }
    else if (d.zdo === 'frame') { shown = ''; web({zoneFrame: !S.set.zoneFrame}); }
    else if (d.zdo === 'del' && zs[st.sel]) { zs.splice(st.sel, 1); st.sel = Math.max(0, Math.min(st.sel, zs.length - 1)); st.add = 0; save(zs); }
    else if (d.zdo === 'reset') ask('恢复默认区域模板？', '只替换这块屏的区域布局，保留已上传的图片和视频。', [['取消'], ['恢复', () => {
      if (!st.edit) return;
      st.sel = 0; st.add = 0; st.edit = k !== 'hud'; shown = ''; web({[cfg.cKey]: true, [cfg.zKey]: cfg.def});
    }, 'go']]);
    else if (d.zdo === 'clear') { st.sel = 0; st.add = 1; const ch = {}; ch[cfg.cKey] = true; ch[cfg.zKey] = ''; shown = ''; web(ch); }
    return;
  }
  if (d.cset) return cset(d.cset, isNaN(d.v) ? d.v : +d.v); if (d.csw) return cset(d.csw, !S.cams.set[d.csw]); if (d.eye) { eye = eye === d.eye ? null : d.eye; return draw(); } if (d.seat != null) return camDo({act: 'camSeat', id: eye, seat: d.seat});
  if (d.look) { const k = S.cams.list.filter(q => q.id === eye)[0].look; return camDo({act: 'camLook', id: eye, look: d.look === 'turn' ? {turn: (k.turn + 90) % 360} : {flip: !k.flip}}); }
  if (d.do) return DO[d.do](d.o); if (d.paint != null) return web({paint: d.paint}); if (d.card) return web({[d.card]: d.v}); if (d.seg === 'demo') return run({act: 'demo', on: !!d.v, scene: d.v || 'drive'}); if (d.seg === 'draw') return run({act: 'draw', v: d.v});
  if (d.seg === 'mediaSec') return web({mediaSec: +d.v});
  if (d.seg === 'wrapHow') { web({wrapHow: d.v, wrapX: 0, wrapY: 0, wrapSize: 1}); mode = 'auto'; return wrapSee(d.v); }
  if (d.seg) { web({[d.seg]: d.v}); if (d.v === 'map' && !S.set.mapOk) DO.mapAsk(); return; } if (d.sw === 'auto') return run({act: 'auto', on: !S.auto}, !S.auto && S.fgOnly ? '已打开。离开本应用时，画面也留着' : ''); if (d.sw === 'fgOnly') return run({act: 'fgonly', on: !S.fgOnly}); if (d.sw) { if (d.sw === 'hudCustom') zState.hud.edit = false; zState.hud.add = 0; zState.cluster.add = 0; shown = ''; return web({[d.sw]: !S.set[d.sw]}); }
};
/* 手指还按着，触摸就被系统收走了：滑块不会再报松手 */
$('#body').addEventListener('touchcancel', () => setTimeout(() => { if (busy && !zDrag) { busy = 0; draw(); } }, 0));
$('#pic img').onerror = () => { if ($('#pic img').getAttribute('src')) $('#pic p').textContent = '这张图片打不开'; };
$('#body').addEventListener('click', press); $('#bar').addEventListener('click', press); $('#pic').addEventListener('click', () => { $('#pic').className = ''; $('#pic img').removeAttribute('src'); });
function zoneSlider(e) {
  const el = e.target, k = el.dataset.zprop, kind = el.dataset.zkind;
  if (!k || !kind) return;
  const st = zState[kind], cfg = ZCFG[kind], zs = parseZones(kind, S.set[cfg.zKey]);
  if (!st.edit || !zs[st.sel] || kind === 'hud' && S.parked === false) return;
  zs[st.sel][k] = +el.value;
  el.nextElementSibling.textContent = el.value + '%';
  if (e.type === 'input') { busy = 1; paintZonePad(zs); }
  else { busy = 0; web({[cfg.zKey]: fmtZones(kind, zs)}); }
}
$('#body').addEventListener('input', zoneSlider);
$('#body').addEventListener('change', zoneSlider);
document.addEventListener('visibilitychange', () => {
  if (document.hidden && zState.hud.edit) {
    zState.hud.edit = false; zState.hud.add = 0; zDrag = null; busy = 0; clearTimeout(zTimer); zTimer = 0;
    if (S) { shown = ''; draw(); }
  }
});
let rt = 0; $('#body').addEventListener('input', e => { const c = e.target.dataset.cr; if (c) { busy = 1; const v = +e.target.value; e.target.nextElementSibling.textContent = CFMT[c](v); clearTimeout(rt); rt = setTimeout(() => call({act: 'camLook', id: eye, look: {[c]: v}}).catch(() => 0), 150); return; } const k = e.target.dataset.r; if (!k) return; busy = 1; const v = +e.target.value; e.target.nextElementSibling.textContent = FMT[k](v); if (k.slice(0, 4) === 'wrap') { S.set = Object.assign({}, S.set, {[k]: v}); wrapSee(S.set.wrapHow); } clearTimeout(rt); rt = setTimeout(() => call({act: 'web', set: {[k]: v}}).catch(() => 0), 40); }); $('#body').addEventListener('change', e => { const c = e.target.dataset.cr; if (c) { busy = 0; clearTimeout(rt); camDo({act: 'camLook', id: eye, look: {[c]: +e.target.value}}); return; } const k = e.target.dataset.r; if (!k) return; busy = 0; web({[k]: +e.target.value}); });
let pt = 0, heard = null; function poll() { clearTimeout(pt); return call({act: 'state'}).then(r => { const first = !S; S = r; const q = r.say; if (q && q[0] !== heard) { if (heard != null && q[1]) say(q[1]); heard = q[0]; } draw(); news(); filesTick(); noticeTick(); if (first && window.Bridge && Bridge.ready) Bridge.ready(); }, e => { if (S) S.outs = []; $('#top').dataset.e = e.error || ''; }).then(() => { pt = setTimeout(poll, S && (S.job && !S.job.over || S.tell && S.tell.busy || S.outs.some(o => o.state === 'trial') || S.up && S.up.step || S.steerHeat && (S.steerHeat.busy || S.steerHeat.learning)) ? 300 : 1000); }); }

/* ---------------------------------------------------------------- 左边的三维车 */
const cv = $('#c'), hold = $('#hold'), LOOK = {sky: '#667f98', hor: '#dce6f0', gnd: '#1b2026', key: '#fffaf2', keyDir: [-.48, .78, .42], box: 1.55, exposure: 1.06, g: [0, 0, 1, 0], c0: '#191e24', c1: '#eef4fa', c2: '#2d333a', fade: [6, 24, .8, 1], shadow: 1, reflect: 0, other: '#76808a'}, ROAD = {g: [1, .7, 1, 0], c0: '#2b333b', c1: '#eef4f9', fade: [18, 80, 1.12, 1]};
let car = null, dress = null, model = '', way = 0, q = 1, fr = 0, ft = 0, seen = 0, hand = -1e9, xray = 0, mode = 'auto'; const cam = {yaw: .7, pitch: .13, dist: 9.6, at: [0, .92, 0], fov: .5, hor: null, sx: 0, sy: .16}, to = Object.assign({}, cam);
const VIEWS = [['auto', '自动'], ['front', '车头'], ['left', '左侧'], ['right', '右侧'], ['back', '车尾'], ['top', '俯视'], ['xray', '看底盘']], POSE = {front: [2.75, .1], left: [-1.57, .05], right: [1.57, .05], back: [.42, .12], top: [.0, 1.25], xray: [.8, .42]};
$('#view').innerHTML = VIEWS.map(v => '<button data-v=' + v[0] + '>' + v[1] + '</button>').join(''); const see = v => { mode = v; hand = -1e9; if (POSE[v]) { to.yaw = near2(cam.yaw, POSE[v][0]); to.pitch = POSE[v][1]; to.dist = v === 'top' ? 13 : 9.6; } mark(); }; $('#view').onclick = e => { if (e.target.dataset.v) see(e.target.dataset.v); };
/* 调车衣时停在看得见的那一面，自己转到别处的不动 */
const wrapSee = h => { if (mode === 'auto') see(h === 'hood' ? 'front' : h === 'tile' ? 'back' : 'left'); };
const near2 = (a, b) => a + ((b - a + Math.PI) % TAU + TAU) % TAU - Math.PI, mark = () => document.querySelectorAll('#view button').forEach(b => b.className = b.dataset.v === mode ? 'on' : '');
/* 手指：一根转，两根放大 */
const pts = {}; let gap = 0, vel = 0; hold.addEventListener('pointerdown', e => { pts[e.pointerId] = [e.clientX, e.clientY]; hold.setPointerCapture(e.pointerId); gap = 0; vel = 0; if (mode === 'auto') { mode = 'free'; mark(); } });
hold.addEventListener('pointermove', e => { const p = pts[e.pointerId]; if (!p) return; const dx = e.clientX - p[0], dy = e.clientY - p[1], k = Object.keys(pts); p[0] = e.clientX; p[1] = e.clientY; hand = performance.now(); if (k.length === 1) { to.yaw -= dx * .006; vel = -dx * .006; to.pitch = Math.max(.02, Math.min(1.4, to.pitch + dy * .005)); } else { const a = pts[k[0]], b = pts[k[1]], g = Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1])); if (gap) zoom(gap / g); gap = g; } });
const up = e => { delete pts[e.pointerId]; gap = 0; }; hold.addEventListener('pointerup', up); hold.addEventListener('pointercancel', up); hold.addEventListener('wheel', e => { zoom(e.deltaY > 0 ? 1.08 : .926); hand = performance.now(); if (mode === 'auto') { mode = 'free'; mark(); } e.preventDefault(); }, {passive: false}); hold.addEventListener('dblclick', () => { mode = 'auto'; mark(); });
const zoom = k => { to.dist = Math.max(5.4, Math.min(16, to.dist * k)); };
function load(id) { if (!car || model === id) return; model = id; const my = id.slice(0, 3) === 'my.'; if (my && !tplOf[id]) cars(); const at = my ? '/cars/' + id.slice(3) + '/' : '/web/models/' + id + '/'; Promise.all([fetch(at + 'model.bin').then(r => { if (!r.ok) throw new Error(r.status); return r.arrayBuffer(); }), my ? null : fetch(at + 'template.json').then(r => r.json()).catch(() => null)]).then(r => { if (model === id) { car.load(r[0], r[1]); seen = 0; } }).catch(e => say('车模打不开：' + e.message)); }
let face = cv; function size() { if (Soft.three) q = q < 1 ? .5 : 1; const w = Math.round(hold.clientWidth * q), h = Math.round(hold.clientHeight * q); if (cv.width !== w || cv.height !== h) { cv.width = w; cv.height = h; } }
/* 自动看哪边：开了门转过去，跑起来跟在车后，停着慢慢转 */
const SIDE = {doorFL: -2.25, doorRL: -.95, doorFR: 2.25, doorRR: .95, tail: .5, hood: 2.75};
function shoot(dt, now) {
  const drive = mode === 'auto' && D.live && !D.anyOpen && (D.real > 3 || D.gear != null && D.gear !== 'P'); if (mode === 'free' && now - hand > 25000 && !Object.keys(pts).length) { mode = 'auto'; mark(); }
  if (mode === 'auto') { const o = Object.keys(D.doors).filter(k => D.doors[k]); if (o.length) { to.yaw = near2(cam.yaw, SIDE[o[0]]); to.pitch = .14; to.dist = 9.6; } else if (drive) { to.yaw = near2(cam.yaw, (D.turnL ? -.12 : 0) + (D.turnR ? .12 : 0)); to.pitch = D.revs ? .62 : .19; to.dist = D.revs ? 13.5 : 19; } else { to.yaw += dt * .16; to.pitch = .13; to.dist = 9.6; } } else if (!Object.keys(pts).length && Math.abs(vel) > .0005) { to.yaw += vel; vel *= .93; }
  const f = 1 - Math.exp(-dt / (mode === 'free' ? .07 : .5)); for (const k of ['yaw', 'pitch', 'dist']) cam[k] += (to[k] - cam[k]) * f; const top = Math.max(0, Math.min(1, (cam.pitch - .3) / .7)), dz = !drive ? 0 : D.revs ? 1 : -4.6; cam.at[2] += (dz - cam.at[2]) * f; const w = hold.clientWidth / hold.clientHeight; cam.fov = 2 * Math.atan(7.3 / w / 9.6 / 2 * (1 + top * .25)); cam.hor = null; const sy = drive ? .16 : .16 + .1 * top; cam.sy += (sy - cam.sy) * f; Object.assign(car.cam, cam); return drive;
}
const TAGS = {}; const tag = (k, c) => { let e = TAGS[k]; if (!e) { e = TAGS[k] = document.createElement('div'); e.className = 'tag ' + (c || ''); $('#tags').appendChild(e); e.k = ''; } return e; }, putTag = (e, p, html, on) => { if (e.k !== html) { e.innerHTML = html; e.k = html; } const v = on && p ? 1 : 0; if (e.v !== v) { e.style.opacity = v; e.v = v; } if (v) e.style.transform = 'translate(' + Math.round(p[0]) + 'px,' + Math.round(p[1]) + 'px) translate(-50%,-50%)'; };
const NM = {doorFL: ['左前门', -1.15, 1.5, -.3], doorFR: ['右前门', 1.15, 1.5, -.3], doorRL: ['左后门', -1.15, 1.5, .75], doorRR: ['右后门', 1.15, 1.5, .75], tail: ['尾门', 0, 2.15, 2.4], hood: ['机盖', 0, 1.7, -1.9]};
function three(dt, now) {
  if (!car || !car.ready || document.hidden) return; size(); const drive = shoot(dt, now), road = drive || D.real > 3; way += ((road ? 1 : 0) - way) * Math.min(1, dt / .4); Object.assign(car.look, LOOK, way > .02 ? ROAD : null, {paint: S && S.set.paint || null}); if (way > .02) car.look.fade = [ROAD.fade[0], 8 + (ROAD.fade[1] - 8) * way, ROAD.fade[2], 1];
  for (const k in D.open) car.open[k] = D.open[k]; for (const k in D.lamp) car.lamp[k] = D.lamp[k]; car.steer = -D.steerF / 15.5 * RAD; car.run = D.run; car.spin = D.run / (car.meta.radius || .4); car.curve = road ? D.lane.curve : 0; car.laneL = D.lane.l * way; car.laneR = D.lane.r * way; car.pose(D, drive); car.others = road ? D.cars.map(c => ({x: c.x + D.lane.curve * c.z * c.z, z: -c.z - (c.kind === 1 ? 2.1 : 0), a: c.a, truck: c.kind === 1, brake: 0, yaw: -Math.atan(2 * D.lane.curve * c.z)})) : [];
  xray += ((mode === 'xray' ? .24 : 0) - xray) * Math.min(1, dt / .25); car.xray = xray; car.lock.F = D.lockF ? 1 : 0; car.lock.C = D.lockC ? 1 : 0; car.lock.R = D.lockR ? 1 : 0; car.drive.engine = D.engOn ? .8 + .2 * Math.sin(D.t * 12) : 0; car.drive.motor = D.pwr != null ? Math.min(1, Math.abs(D.pwr) / 60) : 0; car.wheelTint = [0, 1, 2, 3].map(i => D.tyre[i].bad ? [1.4 * (.6 + .4 * Math.sin(D.t * 6)), .08, .04] : null); car.draw(D.t); if (face.push) face.push();
  const m = car.meta, ax = Array.isArray(m.axle) ? m.axle : [-m.axle, m.axle], still = !drive; for (let i = 0; i < 4; i++) { const y = D.tyre[i], s = i % 2 ? 1 : -1, front = i < 2, vis = s * Math.sin(cam.yaw) > -.35; const e = tag('t' + i), p = car.project([s * (m.track + .95), .42, ax[front ? 0 : 1] + (front ? -.25 : .25)]); e.className = 'tag' + (y.bad ? ' bad' : ''); putTag(e, p, '<b>' + (y.p == null ? '--' : y.p.toFixed(1)) + '</b>' + (y.t == null ? '' : '<small>' + y.t + '°</small>'), still && y.p != null && (vis || cam.pitch > .7)); }
  putTag(tag('rear', 'door'), D.rear == null ? null : car.project([0, .15, 2.55 + Math.min(2.5, D.rear / 100) / 2]), D.rear == null ? '' : (D.rear / 100).toFixed(1) + ' m', D.revs && D.rear != null);
  for (const k in NM) { const n = NM[k]; putTag(tag(k, 'door'), car.project([n[1], n[2], n[3]]), n[0] + '开着', D.doors[k]); }
}
let last = 0, it = 0, topH = '', spdH = '', infoH = ''; const n0 = (v, d) => v == null ? '--' : v.toFixed(d || 0), AVM_NM = {front: '前', rear: '后', left: '左', right: '右'}; function text() {
  const w = D.warn.length ? '<p class=w>' + D.warn.slice(0, 3).join('　') + '</p>' : '';
  const ac = D.acOn || D.acRearOn ? '<b class=ac>空调 ' + (D.acOn ? (D.acFan > 0 ? D.acFan + '档' : '开') + (D.acAuto ? ' 自动' : '') : '前关') + (D.acRearOn ? ' · 后排' + (D.acRearFan > 0 ? D.acRearFan + '档' : '开') : '') + (D.acKw != null && D.acKw > .05 ? ' ' + D.acKw.toFixed(1) + 'kW' : '') + '</b>' : '';
  const avm = D.avmOn ? '<b class=ac>360环视' + (AVM_NM[D.avmView] ? ' · ' + AVM_NM[D.avmView] : '') + '</b>' : '';
  const heat = D.steerHeat ? '<b class=hot>方向盘加热 开</b>' : '';
  const eng = D.engOn ? '<b>发动机在转' + (D.rpmEst != null ? ' · 推算 ' + D.rpmEst + ' rpm' : '') + '</b>' : '';
  const tH = '<h1>' + esc(S ? carName(S.set.car) : '') + '</h1><p>' + (!S ? esc($('#top').dataset.e || '正在连接') : !D.live ? '没有实车数据' : [D.lock == null ? '' : D.lock > 0 ? '<b>已上锁</b>' : '<b>没上锁</b>', D.mode ? '<b>' + D.mode + '</b>' : '', D.four ? '<b>' + D.four + '</b>' : '', D.hyb ? '<b>' + D.hyb + '</b>' : '', eng, heat, ac, avm].join('')) + '</p>' + (D.demo ? '<p style="color:var(--ac)">演示数据</p>' : w);
  if (tH !== topH) { topH = tH; $('#top').innerHTML = tH; }
  const sH = D.live ? '<b>' + D.kmh + '</b><span>km/h</span><i>' + (D.gear || '') + (D.gearN || '') + '</i>' : '';
  if (sH !== spdH) { spdH = sH; $('#spd').innerHTML = sH; }
  const old = D.faded ? ' class=old' : '', bar = (v, c) => '<div class=bar><i style="width:' + (v || 0) + '%;background:' + c + '"></i></div>';
  const iH = '<div' + old + '><label>油</label><b>' + n0(D.fuel) + '</b><small>%</small> <small>' + n0(D.dte) + ' km</small>' + bar(D.fuel, D.fuel <= 10 ? 'var(--no)' : 'var(--ac)') + '</div><div' + old + '><label>电</label><b>' + n0(D.soc) + '</b><small>%</small> <small>' + n0(D.ev) + ' km</small>' + bar(D.soc, D.soc <= 10 ? 'var(--no)' : 'var(--ok)') + '</div><div' + old + '><label>总续航</label><b>' + n0(D.range) + '</b><small>km</small></div><div><label>' + D.pw.name + '</label><b>' + D.pw.text + '</b><small>' + D.pw.u + '</small></div><div' + old + '><label>总里程</label><b>' + n0(D.odo) + '</b><small>km</small> <small>本次 ' + n0(D.trip, 1) + '</small></div>';
  if (iH !== infoH) { infoH = iH; $('#info').innerHTML = iH; }
}
function loop(now) {
  requestAnimationFrame(loop); if (window.held || document.hidden) return; const idle = !(D.real > 0) && now - hand > 1500 && !D.anyOpen && mode !== 'auto'; if (idle && q < 1) q = 1; if (idle && now - last < 90) return; const dt = Math.min(.1, (now - last) / 1000 || .016); last = now; Live.frame();
  if (S && Live.set && !busy && !fresh) { const was = S.set.hudZones + '|' + S.set.hudCustom + '|' + S.set.clusterZones + '|' + S.set.clusterCustom + '|' + !!S.set.zoneFrame + '|' + S.set.mediaVer; S.set = Object.assign({}, S.set, Live.set); if ((tab === 'hud' || tab === 'cluster') && was !== S.set.hudZones + '|' + S.set.hudCustom + '|' + S.set.clusterZones + '|' + S.set.clusterCustom + '|' + !!S.set.zoneFrame + '|' + S.set.mediaVer) { if (S.set.mediaVer !== was.split('|')[5]) poll(); else draw(); } }
  if (S) { load(S.set.car || 'tank400'); if (dress) dress(S.set); } three(dt, now); if (now - it > 200) { it = now; text(); if (tab === 'nav') draw(); }
  fr++; if (now - ft > 1000) { const f = fr * 1000 / (now - ft); fr = 0; ft = now; if (seen++ > 3 && !idle) { if (f < 30 && q > .8) q = Math.max(.8, +(q - .05).toFixed(2)); else if (f > 44 && q < 1) q = Math.min(1, +(q + .05).toFixed(2)); } if (window.Bridge && Bridge.stat) Bridge.stat(JSON.stringify({fps: Math.round(f), q, view: mode, theme: 'center'})); }
}
mark(); Live.connect(); poll(); if (tab === 'files') filesIn(); requestAnimationFrame(loop); Soft.probe(() => { try { face = Soft.view(cv, true); face.style.width = face.style.height = ''; car = Car3D(cv); if (!car) throw new Error('这台机器的网页内核不支持三维'); dress = Wrap(car, '/'); fetch('/web/models/traffic.bin').then(r => r.arrayBuffer()).then(b => car.traffic(b)).catch(() => 0); } catch (e) { car = null; hold.innerHTML = '<p style="position:absolute;left:0;right:0;top:44%;text-align:center;color:var(--dm)">三维车显示不了：' + esc(e.message) + '</p>'; } });
