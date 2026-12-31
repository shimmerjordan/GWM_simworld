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

test('动力表自己选：用电看功率，发动机转稳了看转速，没有实测转速看动力输出', () => {
  const feed = signals(), on = (v, sec, set) => { let d; for (let i = 0; i < sec * 20; i++) d = feed(v, set, 50); return d; };
  const run = {gear: 'D3', speed: 40, eng: 2, power: 22, output: 35};
  assert.equal(feed({gear: 'P', speed: 0, eng: 2, power: 22, output: 35, hyb: 1}).pw.id, 'power');
  assert.equal(feed({hyb: 0}).pw.id, 'output');
  // 刚打着火先不换，转稳了再换；熄一下又打着也不来回换
  const gas = Object.assign({}, run, {hyb: 2, rpm: 1310});
  assert.equal(on(gas, .5).pw.id, 'output');
  const d = on(gas, 1);
  assert.equal(d.pw.id, 'rpm');
  assert.equal(d.pw.text, '1310');
  assert.equal(d.pw.name, '转速');
  assert.equal(on(Object.assign({}, gas, {rpm: 0}), 3).pw.id, 'rpm');
  assert.equal(on(Object.assign({}, gas, {rpm: 0}), 3).pw.id, 'output');
  // 固定看转速：没有实测就按车速和挡位算，写明是估算；停着算不出来
  const est = on(Object.assign({}, run, {hyb: 2}), 3, {meter: 'rpm'});
  assert.equal(est.rpmReal, false);
  assert.ok(est.rpmEst > 0);
  assert.equal(est.pw.name, '估算转速');
  assert.equal(on({gear: 'P', speed: 0, eng: 2}, 3, {meter: 'rpm'}).pw.text, '--');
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
