/* 中控的“文件”页：看、删、改名、复制、移动车机里的文件。S、call、say、ask、draw 在 center.js 里 */
'use strict';
const F = {root: '', path: '', items: null, bad: '', roots: [], pick: {}, clip: null, sort: 'at', most: 200, job: 0};
const KIND = [['pic', /\.(jpe?g|png|webp|gif|bmp|heic)$/i], ['vid', /\.(mp4|mkv|webm|mov|avi|ts|3gp|flv)$/i], ['snd', /\.(mp3|flac|wav|m4a|aac|ogg|ape|opus|wma)$/i], ['apk', /\.apk$/i], ['zip', /\.(zip|rar|7z|tar|gz|car)$/i]], kindOf = n => (KIND.filter(k => k[1].test(n))[0] || ['doc'])[0];
const seen2 = n => /\.(jpe?g|png|webp|gif|bmp)$/i.test(n), two = n => (n < 10 ? '0' : '') + n, when = t => { const d = new Date(t); return d.getFullYear() + '-' + two(d.getMonth() + 1) + '-' + two(d.getDate()) + ' ' + two(d.getHours()) + ':' + two(d.getMinutes()); };
const gb = n => n >= 1e9 ? (n / 1e9).toFixed(1) + ' GB' : n >= 1e6 ? (n / 1e6).toFixed(1) + ' MB' : n >= 1e3 ? Math.round(n / 1e3) + ' KB' : (n || 0) + ' B', fdo = (d, o) => call(Object.assign({act: 'files', do: d}, o));
const picked = () => Object.keys(F.pick), inTo = n => (F.path ? F.path + '/' : '') + n, rootOf = id => F.roots.filter(r => r.id === id)[0] || {name: id, write: false};
/* 整个存储排最前，再是 U 盘 */
const tidy = l => l.filter(r => r.id === 'disk').concat(l.filter(r => r.id.slice(0, 3) === 'usb'), l.filter(r => r.id !== 'disk' && r.id.slice(0, 3) !== 'usb'));
function go(root, path) {
  const same = root === F.root && path === F.path; F.root = root; F.path = path; F.pick = {}; if (!same) { F.items = null; F.most = 200; $('#body').scrollTop = 0; } draw();
  return fdo('list', {root, path}).then(r => { if (F.root !== root || F.path !== path) return; F.items = r.items; F.roots = tidy(r.roots); F.bad = ''; draw(); }, e => { F.items = []; F.bad = e.error; draw(); });
}
/* 第一次进来：有整个存储就从它开始，没有权限就从应用自己的文件夹开始 */
const filesIn = () => { if (F.root) return go(F.root, F.path); fdo('list', {root: 'inbox', path: ''}).then(r => { F.roots = tidy(r.roots); go(F.roots.some(q => q.id === 'disk') ? 'disk' : F.roots.some(q => q.id === 'shared') ? 'shared' : 'inbox', ''); }, e => { F.items = []; F.bad = e.error; draw(); }); };
const BY = {at: (a, b) => b.at - a.at, name: (a, b) => a.name.localeCompare(b.name, 'zh'), size: (a, b) => b.size - a.size};
function filesPage() {
  const R = rootOf(F.root), all = R.all > 0 && (F.root === 'disk' || F.root.slice(0, 3) === 'usb' || F.root === 'shared') ? '剩 ' + gb(R.free) + '，共 ' + gb(R.all) : '', l = (F.items || []).slice().sort((a, b) => a.dir !== b.dir ? (a.dir ? -1 : 1) : BY[F.sort](a, b)), fixed = F.root === 'themes' || F.root === 'images' || F.root === 'media';
  const disk = (S.sources || []).filter(q => q.name === '存储' && q.action)[0];
  return (disk ? '<div class=box><div class=line><div class=x>还看不到整个车机存储<small>允许以后，U 盘和下载目录也能看</small></div><button class=go data-do=source data-o=存储>去允许</button></div></div>' : '')
    + '<div class="zbar roots">' + F.roots.map(r => '<button data-root="' + esc(r.id) + '"' + (r.id === F.root ? ' class=on' : '') + '>' + esc(r.name) + '</button>').join('') + '</div>'
    + '<div class="line path">' + (F.path ? '<button data-fd=up>‹ 上一层</button>' : '') + '<div class=x>' + esc(F.path ? F.path.split('/').join(' › ') : R.name) + '<small>' + (F.path ? esc(R.name) : esc(all) + (all && !R.write ? '，' : '') + (R.write || !F.root ? '' : '只能看')) + '</small></div>' + (R.write && !fixed ? '<button data-fd=mkdir>新建文件夹</button>' : '') + '</div>'
    + (l.length > 1 ? '<div class="seg sort">' + [['at', '最近的在前'], ['name', '按名字'], ['size', '大的在前']].map(q => '<button data-fsort=' + q[0] + (F.sort === q[0] ? ' class=on' : '') + '>' + q[1] + '</button>').join('') + '</div>' : '')
    + (F.bad ? '<div class=box><p class=no>' + esc(F.bad) + '</p></div>' : F.items == null ? '<p class=empty>正在读…</p>' : !l.length ? '<p class=empty>这里是空的</p>' : l.slice(0, F.most).map(q => { const k = q.dir ? 'dir' : kindOf(q.name), m = q.name.match(/\.([a-z0-9]{1,4})$/i);
      return '<div class="fr' + (F.pick[q.name] ? ' on' : '') + '" data-f="' + esc(q.name) + '"><i class="fi ' + k + '">' + (q.dir ? '' : m ? m[1] : '') + '</i><div class=x><b>' + esc(q.name) + '</b><small>' + when(q.at) + (q.dir ? '' : '　' + gb(q.size)) + '</small></div><i class=ck data-ck="' + esc(q.name) + '"></i></div>'; }).join('')
      + (l.length > F.most ? '<button class=wide data-fd=more>还有 ' + (l.length - F.most) + ' 个，接着显示</button>' : '') + (l.length >= 3000 ? '<p class=empty>太多了，只列出 3000 个</p>' : ''));
}
/* 底下那一条：正在做的事、选中了几个、复制到哪里 */
function filesBar() {
  const j = S && S.job, n = picked().length, w = rootOf(F.root).write;
  if (j && !j.over) return '<div class=x>正在' + j.what + '　' + esc(j.name) + '<div class=bar><i style="width:' + Math.min(100, j.total ? j.done * 100 / j.total : 0) + '%"></i></div></div><button data-fd=stop>停下</button>';
  if (F.clip) return '<div class=x>' + (F.clip.move ? '移动 ' : '复制 ') + F.clip.names.length + ' 个到哪里？<small>打开要放的文件夹，再点“放这里”</small></div><button data-fd=drop>取消</button><button class=go data-fd=paste' + (w ? '' : ' disabled') + '>放这里</button>';
  if (n) return '<div class=x>选了 ' + n + ' 个</div>' + (n === 1 && /\.apk$/i.test(picked()[0]) ? '<button data-fd=apk>安装</button>' : '') + (n === 1 && w ? '<button data-fd=name>改名</button>' : '') + '<button data-fd=copy>复制</button>' + (w ? '<button data-fd=move>移动</button><button class=bad data-fd=kill>删除</button>' : '') + '<button data-fd=none>取消</button>';
  return '';
}
const paths = () => picked().map(inTo), fdone = p => p.then(r => { poll(); return r; }, e => { say(e.error); poll(); });
const FD = {
  up: () => go(F.root, F.path.split('/').slice(0, -1).join('/')), more: () => { F.most += 400; draw(); }, none: () => { F.pick = {}; draw(); }, drop: () => { F.clip = null; draw(); }, stop: () => fdone(fdo('stop')),
  copy: () => { F.clip = {root: F.root, names: paths()}; F.pick = {}; draw(); }, move: () => { FD.copy(); F.clip.move = 1; draw(); },
  paste: () => { const k = F.clip; F.clip = null; fdone(fdo(k.move ? 'move' : 'copy', {root: k.root, paths: k.names, toRoot: F.root, toPath: F.path}).catch(e => { F.clip = k; throw e; })); },
  mkdir: () => type('新建文件夹', '', '名字', v => fdo('mkdir', {root: F.root, path: inTo(v)}).then(() => go(F.root, F.path))),
  name: () => { const n = picked()[0]; type('改名', n, '新名字', v => v === n ? null : fdo('rename', {root: F.root, path: inTo(n), name: v}).then(() => go(F.root, F.path))); },
  apk: () => run({act: 'install', root: F.root, path: paths()[0]}).then(r => { if (r && r.msg) say(r.msg); FD.none(); }),
  kill: () => { const l = paths(); fdo('count', {root: F.root, paths: l}).then(r => ask('删除“' + picked()[0] + '”' + (l.length > 1 ? '等 ' + l.length + ' 个' : '') + '？', (r.dirs ? '里面一共 ' : '') + (r.more ? '超过 ' : '') + r.files + ' 个文件，' + gb(r.bytes) + '。\n删掉就没了，车机没有回收站。', [['取消'], ['删除', () => { F.pick = {}; fdone(fdo('delete', {root: F.root, paths: l})); }, 'bad']]), e => say(e.error)); }
};
/* 做完一件就重新读一遍，再说一声结果 */
function filesTick() { const j = S.job; if (!j) return; if (!j.over) { F.job = j.id; return; } if (F.told === j.id) return; F.told = j.id; if (j.msg) say(j.msg); if (tab === 'files') go(F.root, F.path); }
function filesClick(x) {
  const d = x.dataset;
  if (d.root) return go(d.root, ''); if (d.fd) return FD[d.fd](); if (d.fsort) { F.sort = d.fsort; return draw(); }
  if (d.ck != null || F.clip == null && picked().length) { const n = d.ck != null ? d.ck : d.f; if (F.clip) return; if (F.pick[n]) delete F.pick[n]; else F.pick[n] = 1; return draw(); }
  const q = F.items.filter(i => i.name === d.f)[0]; if (!q) return; if (q.dir) return go(F.root, inTo(q.name)); if (F.clip) return;
  if (seen2(q.name) && q.size < 4e7) { $('#pic').className = 'on'; $('#pic p').textContent = q.name + '　' + gb(q.size); $('#pic img').src = '/file/' + encodeURIComponent(F.root) + '/' + inTo(q.name).split('/').map(encodeURIComponent).join('/'); return; }
  F.pick[q.name] = 1; draw();
}
