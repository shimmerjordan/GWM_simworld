/* 自带的模板。仪表 1920×720：底下透明的只用中间那块（612–1302 × 128–580），两边留给原厂的表。
   HUD 480×240：原厂的车速、限速、车道和前车在中间，所以只用左边 28–118、右边 360–441、顶上 5–32、底下 188–226。
   原厂只留车速和限速时（设置里的 hudMid），同一个模板换成 MID 里的大排法。
   名字和 Looks.java 里的一样，测试会核对，也会核对 HUD 模板没有压到原厂的字。 */
'use strict';
const Templates = (function () {
  const it = (k, x, y, w, h, p, o) => Object.assign({k, x, y, w, h, a: 100, f: 0}, p ? {p} : null, o), L = {cluster: [], hud: []};
  const add = (which, id, name, tip, d, items) => L[which].push(Object.assign({id, name, tip, bg: 'none', skin: 'clean', c: ''}, d, {base: id, items}));

  /* ---- 仪表 */
  add('cluster', 'video', '中间放视频', '两边是原厂的表，中间放图片视频', {}, [it('media', 620, 136, 676, 344), it('plate', 620, 488, 676, 82), it('status', 632, 494, 652, 70)]);
  add('cluster', 'navi', '导航', '中间是地图，转向、红绿灯和车道叠在上面', {}, [it('map', 612, 128, 690, 452, null, {f: 6}), it('nav', 632, 146, 330, 104, {b: 'glass', hush: true}), it('light', 1110, 146, 170, 80, {b: 'glass', hush: true}), it('eye', 1030, 236, 250, 74, {b: 'glass', hush: true}), it('lane', 790, 466, 340, 66, {b: 'glass', hush: true}), it('tmc', 640, 548, 634, 18, {hush: true})]);
  add('cluster', 'music', '音乐歌词', '图片垫底，上面是歌名和歌词', {}, [it('media', 612, 128, 690, 452, null, {f: 9}), it('plate', 612, 128, 690, 452, null, {a: 50, f: 9}), it('music', 660, 160, 590, 150), it('plate', 700, 326, 516, 6, {s: 'line'}), it('lyric', 640, 344, 630, 190, {s: 'roll'})]);
  add('cluster', 'cams', '两侧影像', '左右后视镜的画面，下面是转向、车速和挡位', {}, [it('cam', 612, 130, 340, 226, {seat: 'left', b: 'line'}), it('cam', 962, 130, 340, 226, {seat: 'right', b: 'line'}), it('plate', 612, 364, 690, 214), it('speed', 790, 386, 334, 170), it('nav', 622, 392, 156, 160, {s: 'big', hush: true}), it('gear', 1140, 396, 150, 150)]);
  add('cluster', 'trail', '越野数据', '坡度侧倾、三把锁、胎压和方向', {skin: 'trail'}, [it('plate', 612, 128, 690, 452), it('compass', 700, 130, 514, 74), it('offroad', 620, 212, 676, 214, {locks: true}), it('tyre', 620, 436, 230, 140, {temp: true}), it('data', 862, 446, 240, 124, {d: ['alt', 'steer', 'out', 'clock']}), it('gball', 1140, 436, 146, 140)]);
  add('cluster', 'scene', '大表盘', '主题的背景上放两块大表和 3D 车', {bg: 'scene', skin: 'tech'}, [it('plate', 0, 540, 1920, 180, {s: 'down'}), it('speed', 206, 146, 420, 400, {s: 'dial', b: ''}), it('power', 1294, 146, 420, 400, {s: 'dial'}), it('car3d', 660, 250, 600, 310), it('nav', 745, 140, 430, 108, {b: 'glass', hush: true}), it('energy', 300, 566, 340, 70, {s: 'num'}), it('lyric', 680, 574, 560, 58), it('gear', 1290, 562, 300, 76)]);
  add('cluster', 'cinema', '全屏视频', '图片视频铺满，角上留车速', {bg: 'black'}, [it('media', 0, 0, 1920, 720), it('plate', 0, 400, 1920, 320, {s: 'down'}), it('speed', 220, 500, 330, 130, {s: 'num'}), it('lyric', 620, 540, 680, 90), it('energy', 1380, 520, 300, 110, {s: 'num'})]);
  add('cluster', 'bare', '只留车速', '黑底，一个大车速，别的都收起来', {bg: 'black', skin: 'mono'}, [it('speed', 610, 150, 700, 330, {s: 'num'}), it('power', 660, 500, 600, 60, {s: 'bar'}), it('nav', 230, 230, 330, 150, {hush: true}), it('gear', 1400, 230, 240, 170), it('status', 560, 580, 800, 54)]);

  /* ---- HUD。没导航时左边空着，不写字 */
  const big = {s: 'big', hush: true}, top = (k, p) => it(k, 134, 6, 212, 24, p), foot = p => it('status', 66, 194, 350, 26, p);
  add('hud', 'clean', '清晰', '导航、挡位、油电都有', {}, [it('clock', 30, 6, 80, 26), top('power'), it('nav', 28, 38, 88, 148, big), it('gear', 362, 36, 78, 58), it('energy', 362, 100, 78, 86), foot()]);
  add('hud', 'mini', '极简', '只有转向和挡位，没事时更空', {skin: 'mono', c: '#ffd24a'}, [it('nav', 28, 44, 88, 132, big), it('gear', 368, 58, 66, 52, {s: 'big'}), foot({hush: true})]);
  add('hud', 'navi', '导航', '转向、红绿灯倒数、车道、剩余路程', {}, [it('lane', 134, 4, 212, 28, {hush: true}), it('nav', 28, 38, 88, 148, big), it('light', 362, 38, 78, 40, {hush: true}), it('energy', 362, 86, 78, 100), it('tmc', 134, 188, 212, 8, {hush: true}), it('status', 66, 200, 350, 24)]);
  add('hud', 'map', '地图', '左边是地图画面，右边是转向', {}, [it('map', 28, 36, 90, 150), it('nav', 362, 38, 78, 110, big), it('light', 362, 152, 78, 34, {hush: true}), foot()]);
  add('hud', 'lyric', '歌词', '底下两行歌词，左边还有转向', {c: '#ff9fb6'}, [it('music', 134, 6, 212, 22, {s: 'line'}), it('nav', 28, 38, 88, 146, big), it('gear', 362, 36, 78, 58), it('energy', 362, 100, 78, 84), it('lyric', 40, 188, 400, 38)]);
  add('hud', 'trail', '越野', '坡度、侧倾、三把锁、胎压', {skin: 'trail'}, [it('compass', 134, 4, 212, 28), it('gball', 30, 38, 84, 72), it('tyre', 28, 116, 90, 70), it('gear', 362, 36, 78, 58), it('data', 362, 100, 78, 86, {d: ['steer', 'range']}), it('offroad', 128, 188, 224, 38, {s: 'num'})]);
  add('hud', 'race', '赛道', '长功率条、G 值、转速', {skin: 'race'}, [it('power', 96, 4, 288, 28), it('gball', 30, 40, 84, 80), it('nav', 28, 126, 88, 58, {hush: true}), it('gear', 362, 38, 78, 70, {s: 'big'}), it('tyre', 360, 114, 82, 72, {s: 'grid'}), it('rpm', 66, 194, 350, 30)]);
  add('hud', 'mecha', '机甲', '切角框，青色线条', {skin: 'tech'}, [top('power'), it('nav', 26, 36, 92, 150, {s: 'big', hush: true, b: 'line'}), it('gear', 360, 36, 82, 62, {b: 'line'}), it('energy', 360, 104, 82, 82, {b: 'line'}), foot()]);
  add('hud', 'cat', '萌猫', '圆圆的字，粉色', {skin: 'cat'}, [it('clock', 30, 6, 80, 26), top('power'), it('nav', 28, 38, 88, 148, big), it('gear', 362, 36, 78, 58), it('energy', 362, 98, 78, 88, {s: 'rings'}), foot()]);
  add('hud', 'jade', '国风', '金字、宋体', {skin: 'jade'}, [it('compass', 150, 4, 180, 28), it('nav', 28, 38, 88, 148, big), it('gear', 362, 36, 78, 66), it('energy', 362, 106, 78, 80), foot()]);

  /* ---- HUD 的大排法：原厂只在中间留车速和限速时用。还是那个模板，字更大。
     free() 算出框外面能用的地方，左、中、右三栏，中间那栏被框分成上下两截。要一块拿走一块，所以框挪了、改了大小也排得下 */
  function free(set) {
    const r = Factory.zones('hud', set)[0], n = Math.round, X = [28, n(r[0]) - 4, n(r[0] + r[2]) + 4, 440], Y = [n(r[1]) - 4, n(r[1] + r[3]) + 4], t = [5, 5, 5], b = [226, 226, 226];
    return {
      /* 原厂车速那一行的高度 */
      y: n(r[1] + r[3] * .26),
      /* 从第 i 栏到第 j 栏横着一行，高 h。up 是先看上面，放不下就换一边；两边都没地方就不要了 */
      row(i, j, h, up) {
        let T = 0, B = 240; for (let k = i; k <= j; k++) { T = Math.max(T, t[k]); B = Math.min(B, b[k]); } const a = Y[0] - T, c = B - Y[1], top = up ? a >= h || a >= c : c < h && a > c, q = Math.min(h, top ? a : c), y = top ? T : B - q; if (q < 12) return null;
        for (let k = i; k <= j; k++) if (top) t[k] = y + q + 4; else b[k] = y - 4; const x = X[i] + (i ? 8 : 0); return [x, y, X[j + 1] - x, q];
      },
      /* 第 i 栏从上往下的一块，占剩下的几成，不写就全要。整个画面挪到一边又缩小时，那一栏窄得放不下东西，就不要了 */
      col(i, k) { const y = t[i], h = Math.round((b[i] - y) * (k || 1)), w = X[i + 1] - X[i]; t[i] = y + h + 4; return w < 40 ? null : [X[i], y, w, h]; }
    };
  }
  const put = (k, r, p) => r && it(k, r[0], r[1], r[2], r[3], p), num = {s: 'num'};
  /* 一块里居中的一小块：四边各留 6，最高 h */
  const inner = (r, h) => { if (!r) return null; const q = Math.min(h, r[3] - 12); return [r[0] + 6, r[1] + Math.round((r[3] - q) / 2), r[2] - 12, q]; };
  /* 转向只有导航时才有，占的地方又大：没导航时那里放 k，开始导航就由转向的底板盖住 */
  const turn = (r, k, p, h) => [put(k, inner(r, h), p), put('nav', r, {s: 'big', b: 'solid', hush: true})];
  const MID = {
    clean(z) { const f = z.row(0, 2, 27), w = z.row(1, 2, 50, 1); return [put('power', w)].concat(turn(z.col(0), 'clock', null, 46), put('gear', z.col(2, .5)), put('energy', z.col(2), num), put('status', f)); },
    mini(z) { const f = z.row(0, 2, 27), g = z.col(2); return [put('nav', z.col(0), big), put('gear', g && [g[0] + 20, z.y - 30, g[2] - 20, 60], {s: 'big'}), put('status', f, {hush: true})]; },
    navi(z) { const f = z.row(1, 2, 27), l = z.row(1, 2, 60, 1), r = z.col(2); return [put('lane', l, {hush: true})].concat(turn(z.col(0), 'compass', {s: 'text'}, 84), put('energy', inner(r, 84), num), put('light', r, {b: 'solid', hush: true}), put('status', f)); },
    map(z) { const f = z.row(1, 2, 27), l = z.row(1, 1, 64, 1); return [put('map', z.col(0)), put('light', l && [l[0] + 8, l[1], l[2] - 16, l[3]], {hush: true})].concat(turn(z.col(2), 'clock', null, 46), put('status', f)); },
    lyric(z) { const l = z.row(0, 2, 66, 1); return [put('lyric', l)].concat(turn(z.col(0), 'music', null, 74), put('gear', z.col(2, .5)), put('energy', z.col(2), num)); },
    trail(z) { const c = z.row(1, 2, 44, 1); return [put('compass', c), put('offroad', z.col(0, .48), num), put('tyre', z.col(0), {temp: true}), put('gear', z.col(2, .64)), put('data', z.col(2), {d: ['steer', 'range']})]; },
    race(z) { const w = z.row(0, 2, 54, 1), r = z.row(1, 2, 30), l = z.col(0), g = z.col(2); return [put('power', w)].concat(turn(l, 'gball', null, l && l[2] - 36), put('gear', inner(g, 64), {s: 'big'}), put('rpm', r)); },
    mecha(z) { const f = z.row(0, 2, 27), w = z.row(1, 2, 50, 1), l = z.col(0); return [put('power', w), put('gball', l, {b: 'line'}), put('nav', l, {s: 'big', b: 'solid', hush: true}), put('gear', z.col(2, .5), {b: 'line'}), put('energy', z.col(2), {s: 'num', b: 'line'}), put('status', f)]; },
    cat(z) { const f = z.row(0, 2, 27), w = z.row(1, 2, 50, 1); return [put('power', w)].concat(turn(z.col(0), 'clock', null, 46), put('gear', z.col(2, .46)), put('energy', z.col(2), {s: 'rings'}), put('status', f)); },
    jade(z) { const f = z.row(0, 2, 27); z.row(2, 2, 16, 1); return turn(z.col(0), 'compass', {s: 'rose'}, 150).concat(put('gear', z.col(2, .52)), put('energy', z.col(2), num), put('status', f)); }
  };

  /* 网页不认识的组件丢掉：自己存的排法里可能还有以前的 */
  const known = l => l.items.every(q => Parts.all[q.k]) ? l : Object.assign({}, l, {items: l.items.filter(q => Parts.all[q.k])});
  return {
    /* 有哪些 */
    list: which => L[which],
    /* 按编号找一份，给的是复制品，改了不影响原来的。HUD 照 set 里说的原厂显示什么，给平时的或者大的排法 */
    get(which, id, set) { const t = L[which].filter(q => q.id === id)[0]; return t ? JSON.parse(JSON.stringify(which === 'hud' && set && set.hudMid ? Object.assign({}, t, {items: MID[id](free(set)).filter(Boolean)}) : t)) : null; }, known,
    /* 现在用的是哪一份排法。仪表只用主题时是 null */
    now(which, set) {
      const id = set[which], own = set[which + 'Layout'], hud = which === 'hud'; if (!hud && !id) return null; const l = id === 'own' && own ? known(own) : this.get(which, id, set) || (hud ? this.get('hud', 'clean', set) : null);
      /* 对准原厂的字时，在 HUD 上把框画出来。用四条细线拼：整个的边框会跟着样式变斜、切角 */
      if (!hud || !set.hudMid || !set.hudAim) return l; const [x, y, w, h] = Factory.zones('hud', set)[0].slice(0, 4).map(Math.round);
      return Object.assign({}, l, {items: l.items.concat([[x, y, w, 2], [x, y + h - 2, w, 2], [x, y, 2, h], [x + w - 2, y, 2, h]].map(r => put('plate', r, {s: 'frame', c: '#ffffff'})))});
    }};
})();
