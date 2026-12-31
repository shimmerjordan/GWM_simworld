/* “影像”页上半部分：看有哪几路摄像头、认位置、打转向弹出、悬浮窗、手机远程看。S.cams 是核心给的状况 */
'use strict';
const SEAT = [['front', '前'], ['rear', '后'], ['left', '左'], ['right', '右']]; let eye = null, eyesOn = false;
const CFMT = {zoom: v => (+v).toFixed(1) + ' 倍', x: v => (v > 0 ? '右 ' : v < 0 ? '左 ' : '') + Math.round(Math.abs(v) * 100), y: v => (v > 0 ? '下 ' : v < 0 ? '上 ' : '') + Math.round(Math.abs(v) * 100)};
const cseg = (k, v, l) => '<div class=seg>' + l.map(q => '<button data-do=cset data-k=' + k + ' data-v="' + q[0] + '"' + (q[2] ? ' disabled' : '') + ('' + q[0] === '' + v ? ' class=on' : '') + '>' + q[1] + '</button>').join('') + '</div>', cline = (t, x) => '<div class=line><label>' + t + '</label>' + x + '</div>', csw = (k, on) => '<div class="sw' + (on ? ' on' : '') + '" data-do=csw data-v=' + k + '></div>';
const crng = (k, t, a, b, s, v) => '<div class=sld><label>' + t + '</label><input type=range data-cr=' + k + ' min=' + a + ' max=' + b + ' step=' + s + ' value=' + v + '><output>' + CFMT[k](v) + '</output></div>';
function camBox(C) {
  const l = C.list || [], one = (t, sub, b) => '<div class=box>' + row(t, sub, b || '') + '</div>';
  if (C.trouble) return one('摄像头', C.trouble, C.locked ? btn('再试', 'camAgain', '', 'go') : l.length ? btn('允许', 'camAsk', '', 'go') : '');
  if (C.hold) return one('找到 ' + l.length + ' 路摄像头', C.hold);
  if (!(C.good > 0 || eyesOn)) return one('找到 ' + l.length + ' 路摄像头', '第一次打开先停好车', btn('打开看看', 'camOpen', '', 'go'));
  const me = l.filter(q => q.id === eye)[0];
  return '<div class=box><h3>摄像头</h3><p>' + (me ? '再点一下画面，看全部' : '点一路，选它是哪边') + '</p><div class="cams' + (me ? ' one' : '') + '">' + (me ? [me] : l).map(q => '<div class="cam' + (q.id === eye ? ' on' : '') + '" data-do=eye data-v="' + esc(q.id) + '"><p>' + esc(q.bad || '正在打开…') + '</p><img data-cam="' + esc(q.id) + '" alt=""><b' + (q.seat ? ' class=ok' : '') + '>' + esc(q.name) + '</b></div>').join('') + '</div>'
    + (me ? '<div class=seg>' + SEAT.concat([['', '不用']]).map(q => '<button data-do=seat data-v="' + q[0] + '"' + (me.seat === q[0] ? ' class=on' : '') + '>' + q[1] + '</button>').join('') + '</div>' + row('画面方向不对', me.about + (me.look.turn ? '，已转 ' + me.look.turn + '°' : ''), btn('转 90°', 'camTurn') + btn('左右翻', 'camFlip', '', me.look.flip ? 'go' : '')) + crng('zoom', '放大', 1, 3, .1, me.look.zoom) + (me.look.zoom > 1 ? crng('x', '左右', -1, 1, .05, me.look.x) + crng('y', '上下', -1, 1, .05, me.look.y) : '') : '') + '</div>';
}
function camPage() {
  const C = S.cams || {set: {}, list: [], bad: {}, who: []}, q = C.set, B = C.bad || {}, has = k => (C.list || []).some(x => x.seat === k), Z = [[0, '小'], [1, '中'], [2, '大']], need = C.need ? row(C.need, '有了它，小窗才能显示在别的应用上面', btn('去允许', 'camWindow', '', 'go')) : '', bad = k => B[k] ? '<p class=no>' + esc(B[k]) + '</p>' : '', sides = has('left') && has('right');
  return camBox(C) + '<div class=box>' + row('打转向时弹出那一侧', sides ? '点一下画面就收，双闪不弹' : '先在上面选好左和右', csw('turn', q.turn)) + (q.turn && sides ? (q.turnAt !== 'cluster' ? need : '')
    + cline('显示在', cseg('turnAt', q.turnAt, [['center', '中控'], ['cluster', '仪表'], ['both', '两块都要']])) + cline('位置', cseg('turnPos', q.turnPos, [['side', '靠那一侧'], ['mid', '中间']])) + cline('大小', cseg('turnSize', q.turnSize, Z)) + cline('灭灯后', cseg('turnKeep', q.turnKeep, [[0, '马上收'], [2, '留 2 秒'], [5, '留 5 秒']])) + bad('center') + bad('cluster') + row('试一下', '8 秒后自己收', btn('左', 'camTry', 'left') + btn('右', 'camTry', 'right')) : '') + '</div>'
    + '<div class=box>' + row('悬浮窗', '浮在别的应用上面。按住能拖，点一下露出 ×', csw('float', q.float)) + (q.float ? need + cline('放什么', cseg('floatWhat', q.floatWhat, [['gauge', '小仪表']].concat(SEAT.map(k => [k[0], k[1], !has(k[0])])))) + cline('大小', cseg('floatSize', q.floatSize, Z)) + bad('float') : '') + '</div>'
    + '<div class=box>' + row('手机远程看', C.who && C.who.length ? '正在看：' + C.who.join('、') : '有人看时，中控上方有提示', csw('remote', q.remote)) + '</div>';
}
/* 小图一张接一张地取，离开这一页就停 */
setInterval(() => { if (tab !== 'eyes' || document.hidden || window.held) return; document.querySelectorAll('#body img[data-cam]').forEach(e => { if (e.wait) return; e.wait = 1; e.onload = () => { e.style.opacity = 1; setTimeout(() => { e.wait = 0; }, 70); }; e.onerror = () => { e.style.opacity = 0; setTimeout(() => { e.wait = 0; }, 500); }; e.src = '/cam/' + encodeURIComponent(e.dataset.cam) + '?t=' + Date.now(); }); }, 60);
const camDo = (o, t) => run(o, t).then(r => { if (r && r.cams) { S.cams = r.cams; draw(); } return r; }), cset = (k, v) => { S.cams.set = Object.assign({}, S.cams.set, {[k]: v}); draw(); return camDo({act: 'camSet', set: {[k]: v}}); }, eyeLook = f => { const k = S.cams.list.filter(q => q.id === eye)[0]; if (k) camDo({act: 'camLook', id: eye, look: f(k.look)}); };
const CAM_DO = {
  camOpen: () => { eyesOn = true; draw(); }, camAsk: () => camDo({act: 'camAsk'}), camAgain: () => camDo({act: 'camAgain'}), camWindow: () => camDo({act: 'camWindow'}), camTry: v => camDo({act: 'camTry', side: v}), eye: v => { eye = eye === v ? null : v; draw(); }, seat: v => camDo({act: 'camSeat', id: eye, seat: v}), camTurn: () => eyeLook(k => ({turn: (k.turn + 90) % 360})), camFlip: () => eyeLook(k => ({flip: !k.flip})),
  cset: (v, el) => cset(el.dataset.k, isNaN(v) ? v : +v), csw: v => cset(v, !S.cams.set[v])
};
