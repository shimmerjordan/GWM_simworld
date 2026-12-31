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

test('动力表随模式，实测过期后不留下转速，驻车怠速不估算', () => {
  const feed = signals();
  const d = feed({gear: 'P', speed: 0, eng: 2, power: 22, output: 35, hyb: 1});
  assert.equal(d.pw.id, 'power');
  feed({hyb: 0});
  assert.equal(d.pw.id, 'output');
  feed({hyb: 2, rpm: 888});
  assert.equal(d.pw.id, 'rpm');
  assert.equal(d.pw.text, '888');
  feed({gear: 'P', speed: 0, eng: 2}, {meter: 'rpm'}, 2100);
  assert.equal(d.pw.text, '--');
  assert.equal(d.rpmReal, false);
  feed({gear: 'D3', speed: 40}, {meter: 'rpm'}, 1200);
  assert.ok(d.rpmEst > 0);
  assert.match(d.pw.u, /估算/);
  feed({rpm: 1310}, {meter: 'rpm'});
  assert.equal(d.pw.text, '1310');
  assert.equal(d.pw.u, 'rpm');
});

function element() {
  return {style: {}, dataset: {}, children: [], appendChild(x) { this.children.push(x); }};
}

function display(which) {
  const calls = [], layer = element();
  const c = vm.createContext({
    Bridge: {video: json => calls.push(json ? JSON.parse(json) : null)},
    document: {createElement: element},
    setTimeout: () => 1, clearTimeout() {}
  });
  c.window = c;
  load(c, 'js/draw.js');
  load(c, 'js/media.js');
  load(c, 'themes/custom.js');
  const deck = c.MediaDeck(layer, which, '/');
  return {c, calls, layer, deck};
}

test('旧布局沿用全不透明，新布局的两个参数独立传给图片和视频', () => {
  const {c, layer, deck, calls} = display('cluster');
  const slots = c.CustomCluster.mediaZones({set: {clusterZones: 'media:1,2,100,60,35,25;media:4,6,200,100'}});
  assert.equal(slots[1].opacity, 100);
  assert.equal(slots[1].feather, 0);
  deck.sync(slots, [{n: 'x.mp4', k: 'v'}, {n: 'y.jpg', k: 'i'}]);
  assert.equal(calls.length, 1);
  assert.equal(calls[0].opacity, 35);
  assert.equal(calls[0].feather, 25);
  assert.equal(layer.children[0].style.opacity, '0.35');
  assert.match(layer.children[0].style.webkitMaskImage, /25%/);
  assert.equal(layer.children[1].style.webkitMaskImage, 'none');
  assert.equal(layer.children[1].children[0].src, '/media/y.jpg');
  c.mediaEnded(calls[0].seq, '');
  assert.equal(layer.children[0].children[0].src, '/media/y.jpg');
});

for (const which of ['hud', 'cluster']) test(which + ' 单路视频不反复起播，收回释放，旧回调无效', () => {
  const {c, calls, deck, layer} = display(which);
  const sync = () => deck.sync([{x: 50, y: 40, w: 120, h: 75, opacity: 80}], [{n: 'x.mp4', k: 'v'}],
    which === 'hud' ? {dim: .5, zoom: 1.2, dx: 5, dy: 10} : {});
  sync(); sync();
  assert.equal(calls.length, 1);
  assert.equal(calls[0].loop, true);
  assert.equal(calls[0].opacity, which === 'hud' ? 40 : 80);
  assert.equal(calls[0].x, which === 'hud' ? 17 : 50);
  deck.pause(true);
  assert.equal(calls[1], null);
  deck.pause(false);
  assert.ok(calls[2].seq > calls[0].seq);
  c.mediaEnded(calls[0].seq, 'stale');
  assert.equal(layer.children[0].children.length, 0);
  c.mediaEnded(calls[2].seq, 'error');
  assert.match(layer.children[0].children[0].textContent, /无法播放/);
  deck.stop();
  assert.equal(layer.style.display, 'none');
});
