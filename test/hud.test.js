/* node --test test/hud.test.js  HUD 的模板让不让得开原厂的字，平时和原厂只留车速限速时都查。无需车机或网络。 */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const c = vm.createContext({document: {createElement: () => ({getContext: () => null}), fonts: {load() {}, check: () => true}}});
c.window = c;
for (const f of ['draw', 'parts', 'factory', 'templates']) vm.runInContext(readFileSync(path.join(__dirname, '../web/js', f + '.js'), 'utf8'), c, {filename: f + '.js'});
const {Templates, Factory, Parts, P2} = vm.runInContext('({Templates, Factory, Parts, P2})', c), BOX = Factory.BOX;

const ids = Templates.list('hud').map(t => t.id), plain = x => JSON.parse(JSON.stringify(x));
const set = (o = {}) => Object.assign({hud: 'clean', hudMid: true, hudX: 0, hudY: 0, hudZoom: 1}, ...Object.keys(BOX).map(k => ({[k]: BOX[k][0]})), o);
const hits = (q, r, d) => q.x < r[0] + r[2] - d && r[0] < q.x + q.w - d && q.y < r[1] + r[3] - d && r[1] < q.y + q.h - d;
/* 每个组件都在看得见的范围里，也不压原厂的字。平时那些字是照实拍量的，差一两个像素不算 */
function clear(l, s) {
  const zones = Factory.zones('hud', s);
  for (const q of l.items) {
    const who = l.id + ' 的 ' + q.k + ' ' + [q.x, q.y, q.w, q.h] + '，设置 ' + JSON.stringify(s);
    assert.ok(q.x >= 25 && q.x + q.w <= 442 && q.y >= 2 && q.y + q.h <= 228, '出了看得见的范围：' + who);
    assert.ok(q.w >= 16 && q.h >= 8, '太小：' + who);
    for (const r of zones) assert.ok(!hits(q, r, s.hudMid ? .6 : 2), '压到原厂的' + r[4] + '：' + who);
  }
}

test('两种排法都不压原厂的字', () => {
  assert.equal(ids.length, 10);
  for (const hudMid of [false, true]) for (const id of ids) clear(Templates.get('hud', id, set({hudMid})), set({hudMid}));
});

test('只留车速和限速时，还是那个模板，转向大得多', () => {
  const area = l => l.items.filter(q => q.k === 'nav').map(q => q.w * q.h)[0];
  for (const id of ids) {
    const a = Templates.get('hud', id), b = Templates.get('hud', id, set());
    for (const k of ['id', 'name', 'base', 'skin', 'c', 'bg']) assert.equal(a[k], b[k], id + ' 的 ' + k + ' 变了');
    assert.notDeepEqual(plain(a.items), plain(b.items), id + ' 没有大的排法');
    if (area(a)) assert.ok(area(b) > area(a) * 1.5, id + ' 的转向没有变大');
  }
});

test('框挪了、改了大小也让得开：挪 30 以内一样不少，挪到头转向还在', () => {
  const steps = (k, n) => Array.from({length: n}, (_, i) => Math.round(BOX[k][1] + (BOX[k][2] - BOX[k][1]) * i / (n - 1))), kinds = l => l.items.map(q => q.k).join();
  for (const id of ids) {
    const all = kinds(Templates.get('hud', id, set()));
    for (const hudBoxX of [210, 225, 240, 255, 270]) for (const hudBoxY of [110, 125, 140, 155, 170]) {
      const s = set({hudBoxX, hudBoxY}), l = Templates.get('hud', id, s);
      clear(l, s);
      assert.equal(kinds(l), all, id + ' 少了东西，框在 ' + hudBoxX + ',' + hudBoxY);
    }
    for (const hudBoxX of steps('hudBoxX', 5)) for (const hudBoxY of steps('hudBoxY', 6)) for (const hudBoxW of steps('hudBoxW', 4)) for (const hudBoxH of steps('hudBoxH', 4)) {
      const s = set({hudBoxX, hudBoxY, hudBoxW, hudBoxH}), l = Templates.get('hud', id, s), nav = l.items.filter(q => q.k === 'nav')[0];
      clear(l, s);
      if (id !== 'trail') assert.ok(nav && nav.w >= 56 && nav.h >= 60, id + ' 的转向没地方了：' + JSON.stringify(s));
    }
  }
});

test('整个画面挪了、缩放了，原厂的字不跟着动，照样让得开', () => {
  for (const id of ids) for (const hudX of [-60, -20, 0, 20, 60]) for (const hudY of [-40, 0, 40]) for (const hudZoom of [.8, 1, 1.2]) {
    const s = set({hudX, hudY, hudZoom});
    clear(Templates.get('hud', id, s), s);
  }
  const r = Factory.zones('hud', set({hudX: 10, hudY: -6, hudZoom: 1.2}))[0];
  /* 反过来挪回去，要正好是屏上的框 */
  assert.deepEqual([(r[0] - 240) * 1.2 + 250, (r[1] - 120) * 1.2 + 114, r[2] * 1.2, r[3] * 1.2].map(Math.round), [170, 85, 140, 110]);
});

test('对准用的框正好围住，只在只留车速和限速时画，不写进模板', () => {
  const s = set({hudAim: true}), l = Templates.now('hud', s), n = Templates.get('hud', 'clean', s).items.length, f = plain(l.items.slice(n));
  assert.deepEqual(f.map(q => [q.k, q.x, q.y, q.w, q.h]), [['plate', 170, 85, 140, 2], ['plate', 170, 193, 140, 2], ['plate', 170, 85, 2, 110], ['plate', 308, 85, 2, 110]]);
  assert.equal(Templates.now('hud', set({hudAim: true, hudMid: false})).items.length, Templates.get('hud', 'clean').items.length);
  assert.equal(Templates.now('hud', s).items.length, n + 4);
  assert.equal(Templates.now('cluster', Object.assign({cluster: 'navi'}, s)).items.length, Templates.get('cluster', 'navi').items.length);
});

test('自己拼的排法不跟着换；网页不认识的组件丢掉', () => {
  const own = {name: '', base: 'clean', bg: 'none', skin: 'clean', c: '', items: [{k: 'nav', x: 30, y: 40, w: 80, h: 90}, {k: 'gone', x: 1, y: 1, w: 50, h: 50}]};
  for (const hudMid of [false, true]) assert.deepEqual(plain(Templates.now('hud', set({hud: 'own', hudLayout: own, hudMid})).items), [own.items[0]]);
  assert.equal(own.items.length, 2);
  const ok = Object.assign({}, own, {items: own.items.slice(0, 1)});
  assert.equal(Templates.known(ok), ok);
  for (const w of ['cluster', 'hud']) for (const t of Templates.list(w)) for (const mid of [false, true]) for (const q of Templates.get(w, t.id, set({hudMid: mid})).items) assert.ok(Parts.all[q.k], t.id + ' 用了没有的组件 ' + q.k);
});

test('示意的原厂 HUD：照实拍的位置画；两个显示都关掉，车速和限速挪到框的中间', () => {
  /* 记下每段字写在屏上哪里 */
  const said = []; let at = [0, 0]; const g = new Proxy({}, {get: (_, k) => (x, y) => { if (k === 'save' || k === 'restore') at = [0, 0]; if (k === 'translate') at = [x, y]; }, set: () => true});
  P2.t = (_, t, x, y) => said.push([t, at[0] + x, at[1] + y]); P2.rr = () => 0;
  const draw = (drv, navi, shown) => { said.length = 0; at = [0, 0]; Factory.hudOver(g, {on: true, shown, limit: 60, in: {hudSw: 1, hudDrv: drv, hudNavi: navi}}); return plain(said); };
  const near = (a, b) => { assert.equal(a.length, b.length); a.forEach((q, i) => { assert.equal(q[0], b[i][0]); assert.ok(Math.abs(q[1] - b[i][1]) < 1.5 && Math.abs(q[2] - b[i][2]) < 1.5, q + ' 该在 ' + b[i]); }); };
  /* 平时：2026-12-29 的实拍。居中：2027-01-01 的实拍。都是停着，车速 0；数字和 km/h 量的是底边，限速量的是圆心 */
  for (const [d, n] of [[1, 1], [1, 0], [0, 1]]) { at = [0, 0]; near(draw(d, n, 0), [['O', 170, 121], ['km/h', 170.5, 137], [60, 171.5, 164.5]]); }
  near(draw(0, 0, 0), [['O', 240, 127.5], ['km/h', 240, 145.5], [60, 242, 173]]);
  /* 三位数是推算的：每个数字占一样宽，也在框里 */
  const x = draw(0, 0, 188).slice(0, 3).map(q => q[1]), half = 21.5, b = Factory.zones('hud', set())[0];
  assert.ok(Math.abs(x[0] + x[2] - 480) < .1 && x[0] - half >= b[0] && x[2] + half <= b[0] + b[2], '三位数的车速出了框：' + x);
  /* 预览照设置里的框画 */
  Factory.use(set({hudBoxX: 210, hudBoxY: 150}));
  const s = Factory.from({spd: 88, limit: 60, cars: []}), box = [140, 95, 140, 110];
  assert.equal(s.in.hudDrv + s.in.hudNavi, 0);
  said.length = 0; at = [0, 0];
  Factory.hudOver(g, s);
  for (const q of said) assert.ok(q[1] > box[0] && q[1] < box[0] + box[2] && q[2] > box[1] && q[2] < box[1] + box[3], '不在框里：' + q);
  Factory.use(set({hudMid: false}));
  assert.equal(Factory.from({spd: 1, cars: []}).in.hudDrv, 1);
});
