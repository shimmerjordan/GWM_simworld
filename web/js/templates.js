/* 自带的模板。仪表 1920×720：底下透明的只用中间那块（612–1302 × 128–580），两边留给原厂的表。
   HUD 480×240：原厂的车速、限速、车道和前车在中间，所以只用左边 28–118、右边 360–441、顶上 5–32、底下 188–226。
   名字和 Looks.java 里的一样，测试会核对，也会核对 HUD 模板没有压到原厂的字。 */
'use strict';
const Templates = (function () {
  const it = (k, x, y, w, h, p, o) => Object.assign({k, x, y, w, h, a: 100, f: 0}, p ? {p} : null, o), L = {cluster: [], hud: []};
  const add = (which, id, name, tip, d, items) => L[which].push(Object.assign({id, name, tip, bg: 'none', skin: 'clean', c: ''}, d, {base: id, items}));

  /* ---- 仪表 */
  add('cluster', 'video', '中间放视频', '两边是原厂的表，中间放图片视频', {}, [it('media', 620, 136, 676, 344), it('plate', 620, 488, 676, 82), it('status', 632, 494, 652, 70)]);
  add('cluster', 'navi', '导航', '中间是地图，转向、红绿灯和车道叠在上面', {}, [it('map', 612, 128, 690, 452, null, {f: 6}), it('nav', 632, 146, 330, 104, {b: 'glass', hush: true}), it('light', 1110, 146, 170, 80, {b: 'glass', hush: true}), it('eye', 1030, 236, 250, 74, {b: 'glass', hush: true}), it('lane', 790, 466, 340, 66, {b: 'glass', hush: true}), it('tmc', 640, 548, 634, 18, {hush: true})]);
  add('cluster', 'music', '音乐歌词', '图片垫底，上面是歌名和歌词', {}, [it('media', 612, 128, 690, 452, null, {f: 9}), it('plate', 612, 128, 690, 452, null, {a: 50, f: 9}), it('music', 660, 160, 590, 150), it('plate', 700, 326, 516, 6, {s: 'line'}), it('lyric', 640, 344, 630, 190, {s: 'roll'})]);
  add('cluster', 'cams', '两侧影像', '左右后视镜的画面，下面是周围车辆', {}, [it('cam', 612, 130, 340, 226, {seat: 'left', b: 'line'}), it('cam', 962, 130, 340, 226, {seat: 'right', b: 'line'}), it('plate', 612, 364, 690, 214), it('radar', 780, 368, 354, 206), it('nav', 622, 392, 156, 160, {s: 'big', hush: true}), it('gear', 1140, 396, 150, 150)]);
  add('cluster', 'trail', '越野数据', '坡度侧倾、三把锁、胎压和方向', {skin: 'trail'}, [it('plate', 612, 128, 690, 452), it('compass', 700, 130, 514, 74), it('offroad', 620, 212, 676, 214, {locks: true}), it('tyre', 620, 436, 230, 140, {temp: true}), it('data', 862, 446, 240, 124, {d: ['alt', 'steer', 'out', 'clock']}), it('gball', 1140, 436, 146, 140)]);
  add('cluster', 'scene', '大表盘', '主题的背景上放两块大表和 3D 车', {bg: 'scene', skin: 'tech'}, [it('plate', 0, 540, 1920, 180, {s: 'down'}), it('speed', 206, 146, 420, 400, {s: 'dial', b: ''}), it('power', 1294, 146, 420, 400, {s: 'dial'}), it('car3d', 660, 250, 600, 310), it('nav', 745, 140, 430, 108, {b: 'glass', hush: true}), it('energy', 300, 566, 340, 70, {s: 'num'}), it('lyric', 680, 574, 560, 58), it('gear', 1290, 562, 300, 76)]);
  add('cluster', 'cinema', '全屏视频', '图片视频铺满，角上留车速', {bg: 'black'}, [it('media', 0, 0, 1920, 720), it('plate', 0, 400, 1920, 320, {s: 'down'}), it('speed', 220, 500, 330, 130, {s: 'num'}), it('lyric', 620, 540, 680, 90), it('energy', 1380, 520, 300, 110, {s: 'num'})]);
  add('cluster', 'bare', '只留车速', '黑底，一个大车速，别的都收起来', {bg: 'black', skin: 'mono'}, [it('speed', 610, 150, 700, 330, {s: 'num'}), it('power', 660, 500, 600, 60, {s: 'bar'}), it('nav', 230, 230, 330, 150, {hush: true}), it('gear', 1400, 230, 240, 170), it('status', 560, 580, 800, 54)]);

  /* ---- HUD */
  const top = (k, p) => it(k, 134, 6, 212, 24, p), foot = p => it('status', 66, 194, 350, 26, p);
  add('hud', 'clean', '清晰', '导航、挡位、油电都有', {}, [it('heat', 30, 8, 92, 22), top('power'), it('nav', 28, 38, 88, 148, {s: 'big'}), it('gear', 362, 36, 78, 58), it('energy', 362, 100, 78, 86), foot()]);
  add('hud', 'mini', '极简', '只有转向和挡位，没事时更空', {skin: 'mono', c: '#ffd24a'}, [it('nav', 28, 44, 88, 132, {s: 'big', hush: true}), it('gear', 368, 58, 66, 52, {s: 'big'}), foot({hush: true})]);
  add('hud', 'navi', '导航', '转向、红绿灯倒数、车道、剩余路程', {}, [it('lane', 134, 4, 212, 28, {hush: true}), it('nav', 28, 38, 88, 148, {s: 'big'}), it('light', 362, 38, 78, 40, {hush: true}), it('energy', 362, 86, 78, 100), it('tmc', 134, 188, 212, 8, {hush: true}), it('status', 66, 200, 350, 24)]);
  add('hud', 'map', '地图', '左边是地图画面，右边是转向', {}, [it('map', 28, 36, 90, 150), it('nav', 362, 38, 78, 110, {s: 'big', hush: true}), it('light', 362, 152, 78, 34, {hush: true}), foot()]);
  add('hud', 'lyric', '歌词', '底下两行歌词，左边还有转向', {c: '#ff9fb6'}, [it('music', 134, 6, 212, 22, {s: 'line'}), it('nav', 28, 38, 88, 146, {s: 'big', hush: true}), it('gear', 362, 36, 78, 58), it('energy', 362, 100, 78, 84), it('lyric', 40, 188, 400, 38)]);
  add('hud', 'trail', '越野', '坡度、侧倾、三把锁、胎压', {skin: 'trail'}, [it('compass', 134, 4, 212, 28), it('gball', 30, 38, 84, 72), it('tyre', 28, 116, 90, 70), it('gear', 362, 36, 78, 58), it('data', 362, 100, 78, 86, {d: ['alt', 'steer']}), it('offroad', 128, 188, 224, 38, {s: 'num'})]);
  add('hud', 'race', '赛道', '长功率条、G 值、转速', {skin: 'race'}, [it('power', 96, 4, 288, 28), it('gball', 30, 40, 84, 80), it('nav', 28, 126, 88, 58, {hush: true}), it('gear', 362, 38, 78, 70, {s: 'big'}), it('tyre', 360, 114, 82, 72, {s: 'grid'}), it('rpm', 66, 194, 350, 30)]);
  add('hud', 'mecha', '机甲', '切角框，青色线条', {skin: 'tech'}, [top('power'), it('nav', 26, 36, 92, 150, {s: 'big', b: 'line'}), it('gear', 360, 36, 82, 62, {b: 'line'}), it('energy', 360, 104, 82, 82, {b: 'line'}), foot()]);
  add('hud', 'cat', '萌猫', '圆圆的字，粉色', {skin: 'cat'}, [it('clock', 30, 8, 80, 24), top('power'), it('nav', 28, 38, 88, 148, {s: 'big'}), it('gear', 362, 36, 78, 58), it('energy', 362, 98, 78, 88, {s: 'rings'}), foot()]);
  add('hud', 'jade', '国风', '金字、宋体', {skin: 'jade'}, [it('compass', 150, 4, 180, 28), it('nav', 28, 38, 88, 148, {s: 'big'}), it('gear', 362, 36, 78, 66), it('energy', 362, 106, 78, 80), foot()]);

  /* 有哪些；按编号找一份（给的是复制品，改了不影响原来的） */
  return {list: which => L[which], get: (which, id) => { const t = L[which].filter(q => q.id === id)[0]; return t ? JSON.parse(JSON.stringify(t)) : null; },
    /* 现在用的是哪一份排法。仪表只用主题时是 null */
    now(which, set) { const id = set[which], own = set[which + 'Layout'], hud = which === 'hud'; if (!hud && !id) return null; return id === 'own' && own ? own : this.get(which, id) || (hud ? this.get('hud', 'clean') : null); }};
})();
