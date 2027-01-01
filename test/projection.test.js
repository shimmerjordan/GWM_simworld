/* node --test test/projection.test.js  无需车机或网络。 */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function load(c, file) {
  const src = readFileSync(path.join(__dirname, '../web', file), 'utf8');
  return vm.runInContext(src, c, {filename: file});
}

function signals() {
  let now = 60000;
  const c = vm.createContext({performance: {now: () => now}});
  load(c, 'js/live.js');
  const live = vm.runInContext('Live', c);
  live.at = 33;
  return (values, set = {}, ms = 20) => {
    now += ms;
    const v = {};
    for (const [k, val] of Object.entries(values)) v[k] = [val, now];
    live.apply({now, link: now, v, set});
    return live.frame();
  };
}

test('退出演示立即使用 P 挡零速，清除转向灯、插值和旧车速', () => {
  const feed = signals();
  const d = feed({}, {demo: 'drive'});
  assert.ok(d.demo && d.spd > 0 && d.turnR);
  feed({gear: 'P', speed: 0, turn: 0, shown: 2});
  assert.equal(d.demo, false);
  assert.equal(d.kmh, '0');
  assert.equal(d.turnR || d.turnL, false);
  assert.equal(d.lamp.turnR, 0);
  assert.equal(feed({}, {}, 2100).kmh, '--');
  feed({}, {demo: 'park'});
  assert.equal(d.blink, 0);
  assert.equal(feed({}).kmh, '--');
});

test('动力表自己选：混动看转速和电功率，纯电看电功率，没有实测转速看能量输出', () => {
  const feed = signals(), on = (v, sec, set) => { let d; for (let i = 0; i < sec * 20; i++) d = feed(v, set, 50); return d; };
  const run = {gear: 'D3', speed: 40, eng: 2, power: 22, output: 35}, both = d => (d.split ? 'rpm+power' : d.pw.id);
  let d = on(Object.assign({}, run, {hyb: 1, rpm: 0}), 1);
  assert.equal(both(d), 'power');
  assert.equal(d.pw.text + d.pw.u, '22kW');
  assert.equal(d.ot.text, '35');
  // 混动：发动机停了又转，两样的位置都不换。转速五十一格
  d = on(Object.assign({}, run, {hyb: 2, rpm: 1310}), 3);
  assert.equal(both(d), 'rpm+power');
  assert.deepEqual([d.rp.text, d.el.text, d.ot.text, d.rp.real], ['1300', '22', '35', true]);
  d = on(Object.assign({}, run, {hyb: 2, rpm: 0, eng: 0, power: -12, output: -18}), 8);
  assert.equal(both(d), 'rpm+power');
  assert.deepEqual([d.rp.text, d.el.text, d.ot.text], ['0', '-12', '-18']);
  assert.ok(d.el.k < 0 && d.ot.k < 0 && d.rp.k < .001);
  // 转速断一下不换，断久了才换
  assert.equal(both(on(Object.assign({}, run, {hyb: 2}), 2)), 'rpm+power');
  assert.equal(both(on(Object.assign({}, run, {hyb: 2}), 5)), 'output');
  // 不知道是混动还是纯电：发动机转过就当混动
  const other = signals(), blind = (v, n) => { let q; for (let i = 0; i < n; i++) q = other(v, {}, 50); return both(q); };
  assert.equal(blind(Object.assign({}, run, {rpm: 0, eng: 0}), 60), 'output');
  assert.equal(blind(Object.assign({}, run, {rpm: 1400}), 60), 'rpm+power');
  // 固定看转速：没有实测就按车速和挡位算，写明是估算；停着算不出来
  const est = on(Object.assign({}, run, {hyb: 2}), 3, {meter: 'rpm'});
  assert.equal(est.rpmReal, false);
  assert.ok(est.rpmEst > 0);
  assert.equal(est.pw.name, '估算转速');
  assert.equal(on({gear: 'N', speed: 0, eng: 2}, 3, {meter: 'rpm'}).pw.text, '--');
});

test('挂进 P 看用电，充电看充了多少，一离开 P 就换回来', () => {
  const feed = signals(), on = (v, sec, set) => { let d; for (let i = 0; i < sec * 20; i++) d = feed(v, set, 50); return d; };
  const park = {gear: 'P', speed: 0, eng: 0, hyb: 2, rpm: 0, power: 2.5, output: 0, use: {k: 'park', kw: 2.63, ac: 2.1, low: .38, kwh: .84, back: 0, min: 35, avg: 1.44, left: 20.1, soc: 92}};
  let d = on(Object.assign({}, park, {gear: 'D1', speed: 20}), 3);
  assert.ok(d.split);
  // 倒车、挂 D 时路过一下 P 不算
  assert.ok(on(park, 1).split);
  d = on(park, 3);
  assert.equal(d.split, false);
  assert.deepEqual([d.pw.id, d.pw.name, d.pw.text, d.pw.u], ['use', '用电', '2.6', 'kW']);
  assert.ok(Math.abs(d.pw.p - 69.45) < .5, '刻度：2 是 60，4 是 90');
  assert.deepEqual([d.us.now, d.us.ac, d.us.sum, d.us.time, d.us.left, d.us.back, d.us.name], ['2.6', '2.1', '0.84', '35 分钟', '20 小时', '', '这次停车']);
  d = on(Object.assign({}, park, {power: -6.6, use: {k: 'charge', kw: -6.6, kwh: 3.21, min: 95, soc: 61}}), 3);
  assert.deepEqual([d.pw.id, d.pw.name, d.pw.text, d.us.sum, d.us.time, d.us.ac], ['use', '充电', '6.6', '3.21', '1 小时 35 分', '--']);
  assert.ok(d.pw.p < 0);
  assert.ok(on(Object.assign({}, park, {gear: 'R'}), .1).split);
  // 选了固定一种，停着照样看用电
  assert.equal(on(park, 3, {meter: 'output'}).pw.id, 'use');
  assert.equal(on(Object.assign({}, park, {gear: 'D1'}), 1, {meter: 'output'}).pw.id, 'output');
  // 断了写 --，不写 0
  d = feed({}, {}, 7000);
  assert.deepEqual([d.pw.text, d.el.text, d.ot.text, d.us.now, d.us.ac, d.us.on], ['--', '--', '--', '--', '--', false]);
});

test('往电池里充时写明是回收还是充电，稳住半秒多才换，往外给电就马上不写', () => {
  const feed = signals(), on = (v, sec) => { let d; for (let i = 0; i < sec * 20; i++) d = feed(v, {}, 50); return d; };
  const run = {gear: 'D3', speed: 40, eng: 2, hyb: 2, rpm: 1500}, go = (power, output, sec) => on(Object.assign({}, run, {power, output}), sec).el;
  assert.equal(go(22, 35, 3).word, '');
  assert.equal(go(-12, -18, 3).word, '回收');
  // 发动机边带车边充。晃一下不换
  assert.equal(go(-12, 30, .5).word, '回收');
  assert.equal(go(-12, 30, 2).word, '充电');
  const e = go(22, 35, 1);
  assert.equal(e.word, '');
  assert.ok(e.text[0] !== '-');
  // 没有能量输出时算回收，没有电功率就什么都不写
  assert.equal(go(-12, undefined, 9).word, '回收');
  assert.equal(go(undefined, 30, 9).word, '');
});

function element(tag) {
  const e = {tag, style: {}, dataset: {}, children: [], parentNode: null,
    appendChild(x) { e.children.push(x); x.parentNode = e; }, removeChild(x) { e.children.splice(e.children.indexOf(x), 1); x.parentNode = null; }};
  Object.defineProperty(e, 'innerHTML', {get: () => '', set() { e.children.forEach(x => { x.parentNode = null; }); e.children = []; }});
  return e;
}

/* 车机上的播放器：calls 是叫它放的，空的是叫它停；late 是定好时间要做的 */
function player(which) {
  const calls = [], late = [], c = vm.createContext({
    Bridge: {video: json => calls.push(json ? JSON.parse(json) : null)}, document: {createElement: element, fonts: {load() {}}},
    setTimeout: f => late.push(f), clearTimeout: n => { if (n) late[n - 1] = null; }
  });
  c.window = c;
  load(c, 'js/draw.js');
  load(c, 'js/media.js');
  const slot = (o = {}) => Object.assign({host: element(), x: 50, y: 40, w: 120, h: 75, p: {}}, o);
  return {c, calls, late, slot, deck: c.MediaDeck(which, '/', {})};
}
const CLIP = {n: 'x.mp4', k: 'v'}, PIC = {n: 'y.jpg', k: 'i'};

test('视频交给车机的播放器，位置、层次、透明度和边缘跟着组件', () => {
  const {deck, calls, slot, c} = player('cluster');
  const s = [slot({a: 35, f: 25, fs: 'lr', z: 3}), slot({x: 4, y: 6})];
  deck.sync(s, [CLIP, PIC], {});
  const {seq, ...first} = calls[0];
  assert.deepEqual(first, {name: 'x.mp4', loop: false, contain: false, x: 50, y: 40, w: 120, h: 75, opacity: 35, feather: 25, sides: 'lr', z: 3});
  assert.equal(calls.length, 1);
  assert.equal(s[1].host.children[0].src, '/media/y.jpg');
  // 底下是不透明的网页时，整块不透明，由网页自己淡出
  s[0] = Object.assign({}, s[0], {solid: true});
  deck.sync(s, [CLIP, PIC], {});
  assert.equal(calls[calls.length - 1].opacity, 100);
  assert.equal(calls[calls.length - 1].feather, 0);
  // 放完换下一个
  c.mediaEnded(calls[calls.length - 1].seq, '');
  assert.equal(s[0].host.children[0].src, '/media/y.jpg');
});

for (const which of ['hud', 'cluster']) test(which + '：挪位置不从头放，停下要收回，旧的回话不算', () => {
  const {deck, calls, slot, c, late} = player(which), s = slot({a: 80}), sync = (o = {}) => deck.sync([s], [CLIP], Object.assign({dim: which === 'hud' ? .5 : 1}, o));
  sync(); sync();
  assert.equal(calls.length, 1);
  assert.equal(calls[0].loop, true);
  assert.equal(calls[0].opacity, which === 'hud' ? 40 : 80);
  s.x = 60; sync();
  assert.equal(calls[1].x, 60);
  assert.equal(calls[1].seq, calls[0].seq);
  sync({paused: true});
  assert.equal(calls[2], null);
  sync({paused: false});
  assert.ok(calls[3].seq > calls[0].seq);
  c.mediaEnded(calls[0].seq, 'stale');
  assert.equal(s.host.children.length, 0);
  c.mediaEnded(calls[3].seq, 'error');
  assert.match(s.host.children[0].textContent, /放不了/);
  deck.stop();
  assert.equal(s.host.children.length, 0);
  assert.equal(late.filter(Boolean).length, 0);
});

test('一块屏同时只放一个视频：第二块改放图片，没有图片就写一句', () => {
  const {deck, calls, slot} = player('cluster'), s = [slot(), slot()];
  deck.sync(s, [CLIP, {n: 'z.mp4', k: 'v'}, PIC], {});
  assert.equal(calls.length, 1);
  assert.equal(s[1].host.children[0].src, '/media/y.jpg');
  const two = [slot(), slot()];
  deck.sync(two, [CLIP], {});
  assert.match(two[1].host.children[0].textContent, /一个视频/);
});

test('放指定的那个文件；文件没了就轮着放', () => {
  const {deck, calls, slot} = player('cluster');
  deck.sync([slot({p: {file: 'x.mp4', fit: 'contain'}})], [PIC, CLIP], {});
  assert.equal(calls[0].name, 'x.mp4');
  assert.equal(calls[0].loop, true);
  assert.equal(calls[0].contain, true);
  const s = slot({p: {file: '没有了.mp4'}});
  deck.sync([s], [PIC, CLIP], {});
  assert.equal(s.host.children[0].src, '/media/y.jpg');
});
