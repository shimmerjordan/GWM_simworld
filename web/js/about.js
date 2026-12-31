/* 中控的“关于”页：免费说明、使用说明、上报日志、交流群、支持作者、致谢。内容在 web/about/about.json，手机应用用的是同一份 */
'use strict';
let ABOUT = null; const A = {open: -1, what: '', text: ''};
fetch('/web/about/about.json').then(r => r.json()).then(r => { ABOUT = r; draw(); }).catch(() => 0);
const site = u => u.replace(/^https?:\/\/(www\.)?/, '').replace(/\/$/, ''), code = q => '<div><img src="/web/about/' + q.img + '" alt=""><b>' + q.title + '</b><small>' + q.text + '</small></div>';
function tellBox() {
  const t = S.tell || {}, sent = t.id ? '<div class="note ok">已发给作者，编号 <b>' + esc(t.id) + '</b><br>在群里或 GitHub 上说这个编号就行，拍张照记下来。</div>' : t.why ? '<div class="note no">' + esc(t.why) + '</div>' : '';
  return '<div class=box><h3>上报日志</h3><p>哪方面的问题？</p><div class="zgrid five">' + ABOUT.what.map(w => '<button data-what="' + w + '"' + (A.what === w ? ' class=on' : '') + '>' + w + '</button>').join('') + '</div>'
    + '<div class=line style="margin-top:14px"><div class=x>' + (A.text ? esc(A.text) : '哪里不对') + '<small>' + (A.text ? '' : '说说当时在做什么、看到了什么') + '</small></div><button data-ab=text>' + (A.text ? '改' : '写几句') + '</button></div>'
    + '<div class=line><div class=x><small style="white-space:normal">' + esc(ABOUT.pack) + '</small></div><button data-ab=save' + (t.busy ? ' disabled' : '') + '>存成文件</button>' + (t.on ? '<button class=go data-ab=send' + (t.busy ? ' disabled' : '') + '>' + (t.busy ? '正在发…' : '发给作者') + '</button>' : '') + '</div>'
    + (t.on ? '' : '<p style="margin-top:12px">这个安装包不能直接发。存成文件，再发到群里。</p>') + sent + '</div>';
}
function aboutPage() {
  if (!ABOUT) return '<p class=empty>正在读…</p>';
  return '<div class=box><h3>免费软件</h3><p style="color:var(--tx)">' + ABOUT.notice + '</p><p>' + ABOUT.disclaim + '</p></div>'
    + '<div class=box><h3>使用说明</h3>' + ABOUT.guide.map((g, i) => '<div class="fold' + (A.open === i ? ' on' : '') + '" data-fold=' + i + '><b>' + g.t + '</b>' + (A.open === i ? g.p.map(p => '<p>' + p + '</p>').join('') : '') + '</div>').join('') + '</div>'
    + tellBox() + '<div class="box codes">' + [ABOUT.group, ABOUT.issues, ABOUT.thanks].map(code).join('') + '</div><div class=box><p>' + ABOUT.invite + '</p></div>'
    + '<div class=box><h3>致谢</h3>' + ABOUT.works.map(w => '<div class=work><b>' + w[0] + '</b><p>' + w[1] + '</p>' + (w[2] ? '<small>' + site(w[2]) + '</small>' : '') + '</div>').join('') + '<div class=work><b>作者</b><p>' + ABOUT.author + '</p><small>' + site(ABOUT.repo) + '</small></div></div>';
}
const AB = {
  text: () => type('哪里不对', A.text, '说说当时在做什么、看到了什么', v => { A.text = v; draw(); }, true),
  save: () => run({act: 'tell', do: 'save', what: A.what, text: A.text}).then(r => r && say(r.msg)),
  send: () => { if (!A.what && !A.text) return say('先选一类，或者写几句'); run({act: 'tell', do: 'send', what: A.what, text: A.text}); }
};
function aboutClick(d) { if (d.fold) { A.open = A.open === +d.fold ? -1 : +d.fold; return draw(); } if (d.what) { A.what = A.what === d.what ? '' : d.what; return draw(); } if (d.ab) return AB[d.ab](); }
/* 第一次打开、每次更新以后，先看一遍使用声明 */
let noticeOn = false; function noticeTick() { if (noticeOn || !ABOUT || !S.notice || qTab || $('#ask').className !== 'ask' || $('#up').className !== 'ask') return; noticeOn = true; ask('使用声明', ABOUT.notice + '\n\n' + ABOUT.disclaim + '\n\n' + ABOUT.invite, [['知道了', () => call({act: 'noticed'}), 'go']]); }
